package cl.seguimientoprecio;

import org.json.*;
import java.io.*;
import java.math.BigDecimal;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

final class PriceReader {
    record Quote(String name, String currency, BigDecimal price, String sku, String url, String image) {}
    enum PriceIssue { MISSING, AMBIGUOUS, UNAVAILABLE }

    static final class NoPriceException extends IOException {
        final String address;
        final PriceIssue issue;

        NoPriceException(String message, String address, PriceIssue issue) {
            super(message);
            this.address = address;
            this.issue = issue;
        }
    }
    private static final Pattern CARD_PRICE = Pattern.compile(
        "\\b(?:tarjeta|cmr|sb\\s*pay|cencosud\\s*pay|card|member|precio\\s+socio|precio\\s+club|cuotas?)\\b",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern INTERNET = Pattern.compile("\\b(?:internet|online|web)\\b",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final class OfferPrices {
        final Set<Quote> publicPrices = new LinkedHashSet<>();
        final Set<Quote> internet = new LinkedHashSet<>();
    }

    private static final Pattern SCRIPTS = Pattern.compile(
        "(?is)<script\\b([^>]*)>(.*?)</script\\s*>");
    private static final Pattern META = Pattern.compile("(?is)<meta\\b([^>]*)>");
    private static final Pattern ATTR = Pattern.compile(
        "([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");

    static String normalize(String input) throws IOException {
        try {
            URI uri = URI.create(input.trim().replaceFirst("#.*$", ""));
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443))
                throw new IllegalArgumentException();
            return uri.toASCIIString();
        } catch (IllegalArgumentException e) {
            throw new IOException("Usa el enlace HTTPS de la página del producto.");
        }
    }

    static String productKey(String input) {
        URI uri = URI.create(input);
        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) path = "/";
        String query = uri.getRawQuery();
        List<String> kept = new ArrayList<>();
        if (query != null) {
            for (String parameter : query.split("&", -1)) {
                String name = parameter.split("=", 2)[0].toLowerCase(Locale.ROOT);
                if (!name.startsWith("utm_") && !Set.of("gclid", "fbclid", "msclkid", "srsltid").contains(name))
                    kept.add(parameter);
            }
        }
        return "https://" + uri.getHost().toLowerCase(Locale.ROOT) + path
            + (kept.isEmpty() ? "" : "?" + String.join("&", kept));
    }

    static boolean sameProduct(String previousUrl, String previousSku, String previousName, Quote quote) {
        if (!productKey(previousUrl).equals(productKey(quote.url()))) return false;
        if (!previousSku.isBlank()) return previousSku.equals(quote.sku());
        return cleanName(previousName).equalsIgnoreCase(cleanName(quote.name()));
    }

    private static String cleanName(String name) {
        return name.trim().replaceAll("\\s+", " ");
    }

    static String errorMessage(IOException error) {
        if (error instanceof SocketTimeoutException) return "La tienda tardó en responder. Intenta revisar de nuevo.";
        if (error instanceof UnknownHostException || error instanceof ConnectException)
            return "No se pudo conectar con la tienda. Revisa tu conexión e inténtalo de nuevo.";
        String detail = error.getMessage();
        if ((error.getClass() == IOException.class || error instanceof NoPriceException) && detail != null && !detail.isBlank()) return detail;
        return "No se pudo leer la tienda. Intenta revisar de nuevo.";
    }

    static Quote read(String input) throws IOException {
        return readPage(input, PriceReader::parse);
    }

    static String readMaicaoImage(String input) throws IOException {
        if (!StorePages.isMaicaoProduct(input)) return "";
        String key = productKey(input);
        return readPage(input, (html, address) -> key.equals(productKey(address))
            ? StorePages.maicaoImage(html, address) : "");
    }

    private interface PageReader<T> {
        T parse(String html, String address) throws IOException;
    }

    private static <T> T readPage(String input, PageReader<T> reader) throws IOException {
        String address = normalize(input);
        for (int redirects = 0; redirects <= 5; redirects++) {
            URL url = URI.create(address).toURL();
            for (InetAddress ip : InetAddress.getAllByName(url.getHost())) {
                if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                        || ip.isSiteLocalAddress() || ip.isMulticastAddress())
                    throw new IOException("El enlace debe ser de una tienda pública.");
            }
            HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(9000);
            connection.setReadTimeout(9000);
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            connection.setRequestProperty("Accept-Language", "es-CL,es;q=0.9");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Kairos/1.6");
            try {
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String next = connection.getHeaderField("Location");
                    if (next == null) throw new IOException("La tienda devolvió un enlace incompleto.");
                    address = normalize(new URL(url, next).toString());
                    continue;
                }
                if (status != 200) throw new IOException("La tienda respondió con el código " + status + ".");
                try (InputStream stream = connection.getInputStream()) {
                    ByteArrayOutputStream data = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
                    int count;
                    while ((count = stream.read(buffer)) != -1) {
                        if (data.size() + count > 6_000_000 || System.nanoTime() - deadline > 0)
                            throw new IOException("La página tardó demasiado o es demasiado grande.");
                        data.write(buffer, 0, count);
                    }
                    return reader.parse(new String(data.toByteArray(), StandardCharsets.UTF_8), address);
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("La tienda devolvió demasiadas redirecciones.");
    }

    static Quote parse(String html, String address) throws IOException {
        return parse(html, address, "");
    }

    static Quote parse(String html, String address, String displayedInternetPrice) throws IOException {
        Quote maicao = StorePages.maicaoQuote(html, address);
        if (maicao != null) return maicao;

        List<JSONObject> products = new ArrayList<>();
        Map<String, JSONObject> references = new HashMap<>();
        Matcher scripts = SCRIPTS.matcher(html);
        while (scripts.find()) {
            if (!"application/ld+json".equalsIgnoreCase(attrs(scripts.group(1)).get("type"))) continue;
            String source = scripts.group(2).trim();
            if (source.startsWith("{&quot;") || source.startsWith("[{&quot;")) source = decodeHtml(source);
            try {
                collect(new JSONTokener(source).nextValue(), products, references, 0);
            } catch (JSONException ignored) {
                // Stores can publish independent malformed and valid blocks.
            }
        }
        if (products.size() > 1) {
            List<JSONObject> matching = products.stream()
                .filter(product -> describesAddress(product, address))
                .collect(java.util.stream.Collectors.toList());
            if (!matching.isEmpty()) products = matching;
        }

        Map<String, Set<String>> meta = readMeta(html);
        OfferPrices prices = new OfferPrices();
        for (JSONObject product : products) {
            collectOffers(product.opt("offers"), product, address, references, prices, 0);
        }
        Set<Quote> offers = prices.publicPrices;

        JSONObject primary = products.isEmpty() ? null : products.get(0);
        boolean oneProduct = primary != null && products.stream().allMatch(product -> product == primary
            || (!primary.optString("sku").isBlank() && primary.optString("sku").equals(product.optString("sku"))
                && cleanName(primary.optString("name")).equalsIgnoreCase(cleanName(product.optString("name")))));
        if (oneProduct && !offers.isEmpty()) {
            String image = metaValue(meta, "og:image");
            String name = primary.optString("name");
            String sku = primary.optString("sku");
            String visibleAmount = storeNumber(displayedInternetPrice);
            Quote visible = quote(name, "CLP", visibleAmount, sku, address, image);
            if (visible != null && StorePages.internetLabel(address)
                    && offers.stream().map(Quote::sku).distinct().count() == 1
                    && offers.stream().allMatch(offer -> offer.currency().equals("CLP"))) {
                Quote reference = offers.iterator().next();
                return new Quote(visible.name(), "CLP", visible.price(), reference.sku(), address,
                    reference.image().isEmpty() ? visible.image() : reference.image());
            }
            if (prices.internet.size() == 1) {
                Quote internet = prices.internet.iterator().next();
                if ((!sku.isBlank() && sku.equals(internet.sku()))
                        || offers.stream().map(Quote::sku).distinct().count() == 1)
                    return withImage(internet, image);
            }
            if (offers.size() == 1) return withImage(offers.iterator().next(), image);

            String publicPrice = storeNumber(StorePages.publicOffer(html, address, sku));
            List<Quote> matches = offers.stream().filter(offer -> "CLP".equals(offer.currency())
                && publicPrice.equals(offer.price().toPlainString()))
                .collect(java.util.stream.Collectors.toList());
            if (matches.size() == 1) return withImage(matches.get(0), image);
        }
        if (offers.size() > 1 || (primary != null && !oneProduct))
            throw new NoPriceException("La página tiene varios productos o precios. Abre la variante exacta.", address, PriceIssue.AMBIGUOUS);

        String type = metaValue(meta, "og:type");
        String amount = firstValue(meta, "product:price:amount", "og:price:amount");
        String currency = firstValue(meta, "product:price:currency", "og:price:currency");
        boolean productMetadata = !amount.isEmpty() && !currency.isEmpty() && StorePages.isProduct(address);
        if (primary != null && primary.has("offers") && !onlyOfferLinks(primary.opt("offers"), references)) {
            throw new NoPriceException("La oferta de esta página no tiene un precio disponible para seguir.", address, PriceIssue.UNAVAILABLE);
        }
        if (oneProduct || type.equals("product") || type.equals("og:product") || productMetadata) {
            String name = primary == null ? metaValue(meta, "og:title") : primary.optString("name");
            String sku = primary == null ? "" : primary.optString("sku");
            if (name.isBlank()) name = metaValue(meta, "og:title");
            Quote found = quote(name, currency, amount, sku, address, metaValue(meta, "og:image"));
            if (found != null) return found;
        }
        throw new NoPriceException("No encontré un precio público con moneda. Abre la ficha exacta del producto.", address, PriceIssue.MISSING);
    }

    private static Quote withImage(Quote quote, String fallback) {
        if (!quote.image().isEmpty() || fallback.isEmpty()) return quote;
        return new Quote(quote.name(), quote.currency(), quote.price(), quote.sku(), quote.url(),
            resolveImage(quote.url(), fallback));
    }

    private static boolean describesAddress(JSONObject product, String address) {
        String source = product.optString("url", product.optString("@id"));
        if (source.isBlank()) return false;
        try {
            URI current = URI.create(address);
            URI candidate = current.resolve(source);
            return current.getHost().equalsIgnoreCase(candidate.getHost())
                && current.getPath().equals(candidate.getPath());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean onlyOfferLinks(Object value, Map<String, JSONObject> refs) {
        if (value instanceof JSONObject object) {
            return object.length() == 1 && object.has("@id") && !refs.containsKey(object.optString("@id"));
        }
        return false;
    }

    static String storeNumber(String localized) {
        String text = localized.trim().replaceFirst("^(?:CLP\\s*)?\\$?\\s*", "");
        if (text.matches("\\d{1,3}(?:[.\\u00a0\\u202f ]\\d{3})+"))
            return text.replaceAll("[.\\u00a0\\u202f ]", "");
        return text.matches("\\d{1,15}(?:[.,]0{1,2})?") ? text.replaceFirst("[.,]0{1,2}$", "") : "";
    }

    private static String firstValue(Map<String, Set<String>> meta, String first, String second) {
        if (meta.containsKey(first)) return metaValue(meta, first);
        return metaValue(meta, second);
    }

    private static Map<String, Set<String>> readMeta(String html) {
        Map<String, Set<String>> meta = new HashMap<>();
        Matcher tags = META.matcher(html);
        while (tags.find()) {
            Map<String, String> attributes = attrs(tags.group(1));
            String property = attributes.get("property");
            String value = attributes.get("content");
            if (property != null && value != null)
                meta.computeIfAbsent(property.toLowerCase(Locale.ROOT), key -> new LinkedHashSet<>()).add(decodeHtml(value));
        }
        return meta;
    }

    private static void collect(Object value, List<JSONObject> products,
                                Map<String, JSONObject> references, int depth) {
        if (depth > 40) return;
        if (value instanceof JSONArray array) {
            for (int i = 0; i < array.length(); i++) collect(array.opt(i), products, references, depth + 1);
        } else if (value instanceof JSONObject object) {
            String id = object.optString("@id");
            if (!id.isBlank() && object.length() > 1)
                references.merge(id, object, (first, second) -> first.length() >= second.length() ? first : second);
            if (hasType(object.opt("@type"), "Product") || (hasType(object.opt("@type"), "ProductGroup")
                    && object.has("offers") && !object.has("hasVariant"))) products.add(object);
            collect(object.opt("@graph"), products, references, depth + 1);
            collect(object.opt("mainEntity"), products, references, depth + 1);
        }
    }

    private static boolean hasType(Object value, String type) {
        if (value instanceof JSONArray array) {
            for (int i = 0; i < array.length(); i++) if (hasType(array.opt(i), type)) return true;
        } else if (value instanceof String name) {
            return name.equals(type) || name.equals("https://schema.org/" + type)
                || name.equals("http://schema.org/" + type);
        }
        return false;
    }

    private static void collectOffers(Object value, JSONObject product, String address,
                                      Map<String, JSONObject> references, OfferPrices offers, int depth) {
        if (depth > 5) return;
        if (value instanceof JSONArray array) {
            for (int i = 0; i < array.length(); i++)
                collectOffers(array.opt(i), product, address, references, offers, depth + 1);
            return;
        }
        if (!(value instanceof JSONObject offer)) return;
        if (offer.length() == 1 && offer.has("@id")) {
            collectOffers(references.get(offer.optString("@id")), product, address, references, offers, depth + 1);
            return;
        }
        if (unavailable(offer.optString("availability")) || hasPriceCondition(offer)) return;
        if (hasType(offer.opt("@type"), "AggregateOffer")) {
            if (offer.has("offers")) {
                collectOffers(offer.opt("offers"), product, address, references, offers, depth + 1);
            } else if (offer.optInt("offerCount", 0) == 1
                    && offer.optString("lowPrice").equals(offer.optString("highPrice", offer.optString("lowPrice")))) {
                addOffer(offer.optString("lowPrice"), offer.optString("priceCurrency"), offer, product, address, offers, isInternetOffer(offer));
            }
            return;
        }
        String amount = offer.optString("price");
        String currency = offer.optString("priceCurrency");
        if (!amount.isBlank() && !currency.isBlank()) {
            addOffer(amount, currency, offer, product, address, offers, isInternetOffer(offer));
            return;
        }
        Object valueSpec = offer.opt("priceSpecification");
        JSONArray specifications = valueSpec instanceof JSONArray list ? list : new JSONArray().put(valueSpec);
        for (int i = 0; i < specifications.length(); i++) {
            if (!(specifications.opt(i) instanceof JSONObject spec)) continue;
            String type = spec.optString("priceType").replaceFirst("^.*/", "");
            if ((!type.isBlank() && !type.equals("SalePrice") && !isInternetOffer(spec)) || spec.has("referenceQuantity")
                    || spec.has("eligibleQuantity") || spec.has("validForMemberTier") || spec.has("billingDuration")
                    || spec.has("priceComponentType") || hasPriceCondition(spec)) continue;
            addOffer(spec.optString("price"), spec.optString("priceCurrency", currency),
                offer, product, address, offers, isInternetOffer(offer) || isInternetOffer(spec));
        }
    }

    static boolean unavailable(String value) {
        String availability = value.replaceFirst("^.*/", "");
        return Set.of("OutOfStock", "SoldOut", "Discontinued", "PreOrder", "PreSale", "BackOrder")
            .contains(availability);
    }

    private static void addOffer(String amount, String currency, JSONObject offer, JSONObject product,
                                 String address, OfferPrices offers, boolean internet) {
        Quote quote = quote(product.optString("name"), currency, StorePages.structuredNumber(address, currency, amount),
            offer.optString("sku", product.optString("sku")), address, imageValue(product.opt("image")));
        if (quote != null) {
            offers.publicPrices.add(quote);
            if (internet) offers.internet.add(quote);
        }
    }

    private static boolean hasPriceCondition(JSONObject offer) {
        return offer.has("validForMemberTier") || offer.has("eligibleQuantity")
            || restrictedPrice(priceLabel(offer))
            || (offer.optString("description").matches("(?isu).*(?:pagando con|exclusiv[oa] con|s[oó]lo con).*")
                && restrictedPrice(offer.optString("description")));
    }

    private static boolean isInternetOffer(JSONObject offer) {
        return INTERNET.matcher(priceLabel(offer)).find();
    }

    private static String priceLabel(JSONObject offer) {
        String type = offer.optString("priceType").replaceAll("(?<=[a-z])(?=[A-Z])", " ");
        return offer.optString("name") + " " + type;
    }

    static boolean restrictedPrice(String label) {
        String publicLabel = label.replaceAll("(?iu)\\b(?:sin tarjeta|todo(?:s)? medio(?:s)? de pago|cualquier tarjeta)\\b", "");
        return CARD_PRICE.matcher(publicLabel).find();
    }

    static Quote quote(String name, String currency, String amount, String sku, String address, String image) {
        currency = currency.trim().toUpperCase(Locale.ROOT);
        amount = amount.trim();
        if (name.isBlank() || !currency.matches("[A-Z]{3}") || !amount.matches("\\d{1,15}(?:\\.\\d{1,6})?"))
            return null;
        try {
            Currency.getInstance(currency);
            BigDecimal price = new BigDecimal(amount).stripTrailingZeros();
            return price.signum() > 0 ? new Quote(cleanName(name), currency, price, sku.trim(), address, resolveImage(address, image)) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String imageValue(Object value) {
        if (value instanceof JSONArray images) value = images.opt(0);
        if (value instanceof JSONObject image) return image.optString("contentUrl", image.optString("url"));
        return value instanceof String address ? address : "";
    }

    static String resolveImage(String address, String image) {
        if (image.isBlank()) return "";
        try {
            return normalize(URI.create(address).resolve(image).toString());
        } catch (IOException | IllegalArgumentException e) {
            return "";
        }
    }

    private static String metaValue(Map<String, Set<String>> meta, String key) {
        Set<String> values = meta.getOrDefault(key, Collections.emptySet());
        return values.size() == 1 ? values.iterator().next() : "";
    }

    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|quot|apos|amp|lt|gt|nbsp);");

    private static String decodeHtml(String value) {
        Matcher entity = ENTITY.matcher(value);
        return entity.replaceAll(match -> {
            String code = match.group(1);
            String decoded = switch (code) {
                case "quot" -> "\"";
                case "apos" -> "'";
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "nbsp" -> " ";
                default -> {
                    try {
                        int number = code.startsWith("#x")
                            ? Integer.parseInt(code.substring(2), 16) : Integer.parseInt(code.substring(1));
                        yield new String(Character.toChars(number));
                    } catch (IllegalArgumentException e) {
                        yield match.group();
                    }
                }
            };
            return Matcher.quoteReplacement(decoded);
        });
    }

    static Map<String, String> attrs(String text) {
        Map<String, String> result = new HashMap<>();
        Matcher attributes = ATTR.matcher(text);
        while (attributes.find()) {
            String value = attributes.group(2);
            if (value == null) value = attributes.group(3);
            if (value == null) value = attributes.group(4);
            result.put(attributes.group(1).toLowerCase(Locale.ROOT), value);
        }
        return result;
    }
}