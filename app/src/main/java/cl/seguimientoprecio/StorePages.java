package cl.seguimientoprecio;

import java.net.URI;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class StorePages {
    private static final Pattern LIST = Pattern.compile("(?is)<ol\\b([^>]*)>(.*?)</ol\\s*>");
    private static final Pattern SCRIPT = Pattern.compile("(?is)<script\\b([^>]*)>(.*?)</script\\s*>");
    private static final Pattern TAG = Pattern.compile("(?is)<[a-z][a-z0-9-]*\\b([^>]*)>");

    static boolean isProduct(String address) {
        URI uri = URI.create(address);
        String path = uri.getPath().toLowerCase(Locale.ROOT);
        return switch (store(uri)) {
            case "falabella.com", "sodimac.cl" -> path.matches("/(?:falabella|sodimac)-cl/(?:product|articulo)/\\d+(?:/.*)?");
            case "paris.cl", "tricot.cl" -> path.matches("/[^/]+-\\d+\\.html");
            case "cruzverde.cl" -> path.matches("/[^/]+/\\d+\\.html") || path.matches("/producto/[^/]+(?:/[^/]+)?/?");
            case "ripley.cl" -> path.matches("/[^/]+-\\d+p/?") || path.matches("/p/[^/]+/?");
            case "salcobrand.cl", "pichara.cl", "preunic.cl" -> path.matches("/products/[^/]+/?");
            case "tua.cl", "drsimi.cl" -> path.matches("/[^/]+/p/?");
            case "mercadolibre.cl" -> path.matches("/[^/]+/p/mlc\\d+/?") || path.matches("/mlc-\\d+(?:-[^/]+)?/?");
            default -> false;
        };
    }

    private static String store(URI address) {
        if (address.getHost() == null) return "";
        String[] labels = address.getHost().toLowerCase(Locale.ROOT).split("\\.");
        return labels.length < 2 ? "" : labels[labels.length - 2] + "." + labels[labels.length - 1];
    }

    static String displayName(String address) {
        URI uri = URI.create(address);
        return switch (store(uri)) {
            case "falabella.com" -> "Falabella";
            case "ripley.cl" -> "Ripley";
            case "cruzverde.cl" -> "Cruz Verde";
            case "paris.cl" -> "Paris";
            case "lider.cl" -> "Lider";
            case "mercadolibre.cl" -> "Mercado Libre";
            case "tricot.cl" -> "Tricot";
            case "hm.com" -> "H&M";
            case "natura.cl", "natura.com" -> "Natura";
            case "preunic.cl" -> "Preunic";
            case "salcobrand.cl" -> "Salcobrand";
            case "dbs.cl", "dbsbeautystore.cl" -> "DBS";
            case "sallybeauty.cl" -> "Sally Beauty";
            case "pichara.cl" -> "Pichara";
            case "tua.cl" -> "TUA";
            case "drsimi.cl" -> "Dr. Simi";
            case "sodimac.cl", "sodimac.com" -> "Sodimac";
            case "easy.cl" -> "Easy";
            default -> uri.getHost().replaceFirst("(?i)^www\\.", "");
        };
    }

    static String publicOffer(String html, String address, String sku) {
        if (!isProduct(address)) return "";
        return switch (store(URI.create(address))) {
            case "falabella.com", "sodimac.cl" -> {
                String internet = publicFalabellaPrice(html, "data-internet-price");
                if (!internet.isEmpty()) yield internet;
                String statePrice = storefrontStatePrice(html, sku);
                if (!statePrice.isEmpty()) yield statePrice;
                String event = publicFalabellaPrice(html, "data-event-price");
                yield event.isEmpty() ? publicFalabellaPrice(html, "data-normal-price") : event;
            }
            case "paris.cl" -> onlyAttribute(html, "data-cnstrc-item-price");
            default -> "";
        };
    }

    private static String publicFalabellaPrice(String html, String attribute) {
        Matcher lists = LIST.matcher(html);
        Set<String> prices = new HashSet<>();
        while (lists.find()) {
            String classes = PriceReader.attrs(lists.group(1)).getOrDefault("class", "");
            if (!Arrays.asList(classes.split("\\s+")).contains("pdp-prices")) continue;
            String price = onlyAttribute(lists.group(2), attribute);
            if (!price.isBlank()) prices.add(price);
        }
        return prices.size() == 1 ? prices.iterator().next() : "";
    }

    private static String storefrontStatePrice(String html, String sku) {
        if (sku.isBlank()) return "";
        Matcher scripts = SCRIPT.matcher(html);
        while (scripts.find()) {
            if (!"__NEXT_DATA__".equals(PriceReader.attrs(scripts.group(1)).get("id"))) continue;
            try {
                JSONObject data = new JSONObject(scripts.group(2)).getJSONObject("props")
                    .getJSONObject("pageProps").getJSONObject("productData");
                JSONArray variants = data.getJSONArray("variants");
                for (int i = 0; i < variants.length(); i++) {
                    JSONObject variant = variants.optJSONObject(i);
                    if (variant == null || !sku.equals(variant.optString("id"))) continue;
                    if (variant.has("isOnlineSellable") && !variant.optBoolean("isOnlineSellable")) return "";
                    JSONArray prices = variant.optJSONArray("prices");
                    if (prices == null) return "";
                    for (String type : List.of("internetPrice", "eventPrice", "normalPrice")) {
                        Set<String> found = new HashSet<>();
                        for (int j = 0; j < prices.length(); j++) {
                            JSONObject entry = prices.optJSONObject(j);
                            if (entry == null || entry.optBoolean("crossed") || !type.equals(entry.optString("type"))
                                    || PriceReader.restrictedPrice(entry.optString("label")))
                                continue;
                            JSONArray values = entry.optJSONArray("price");
                            if (values == null || values.length() != 1) continue;
                            String price = PriceReader.storeNumber(values.optString(0));
                            if (!price.isBlank()) found.add(price);
                        }
                        if (!found.isEmpty()) return found.size() == 1 ? found.iterator().next() : "";
                    }
                }
            } catch (JSONException ignored) {
                return "";
            }
        }
        return "";
    }

    static String structuredNumber(String address, String currency, String amount) {
        if (!"CLP".equalsIgnoreCase(currency) || !store(URI.create(address)).equals("cruzverde.cl")) return amount;
        String localized = PriceReader.storeNumber(amount);
        return localized.isEmpty() ? amount : localized;
    }

    private static String onlyAttribute(String html, String key) {
        Matcher tags = TAG.matcher(html);
        Set<String> values = new HashSet<>();
        while (tags.find()) {
            String raw = tags.group(1);
            if (!raw.contains(key)) continue;
            String price = PriceReader.storeNumber(PriceReader.attrs(raw).getOrDefault(key, ""));
            if (!price.isEmpty()) values.add(price);
        }
        return values.size() == 1 ? values.iterator().next() : "";
    }

    static String displayedSelector(String address) {
        if (!isProduct(address)) return "";
        return switch (store(URI.create(address))) {
            case "mercadolibre.cl" -> ".ui-pdp-price__second-line .andes-money-amount__fraction";
            case "cruzverde.cl", "tricot.cl" -> ".product-detail .prices .sales .value, .product-detail .prices .tri-sales";
            case "tua.cl", "drsimi.cl" -> "[class*='vtex-product-price-1-x-sellingPriceValue']";
            case "pichara.cl" -> "product-info .price .price-item--sale, product-info .price:not(.price--on-sale) .price-item--regular";
            case "salcobrand.cl" -> ".prices-content .normal .display-price";
            default -> "";
        };
    }

    static boolean internetLabel(String address) {
        return isProduct(address) && store(URI.create(address)).equals("ripley.cl");
    }
}
