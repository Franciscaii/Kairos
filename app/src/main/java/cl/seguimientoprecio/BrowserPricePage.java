package cl.seguimientoprecio;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.*;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.*;

final class BrowserPricePage {
    private static final class Ui {
        static final Handler HANDLER = new Handler(Looper.getMainLooper());
    }
    private static final String SNAPSHOT = """
        (function(selector, internetLabel) {
          const records = document.querySelectorAll(
            'meta[property^="og:"],meta[property^="product:"],script[type="application/ld+json"],ol.pdp-prices,[data-cnstrc-item-price]');
          let html = '';
          for (const record of records) {
            const markup = record.hasAttribute('data-cnstrc-item-price')
              ? record.cloneNode(false).outerHTML : record.outerHTML;
            if (html.length + markup.length <= 160000) html += markup;
          }
          const visible = node => node.getClientRects().length > 0
            && getComputedStyle(node).visibility === 'visible'
            && !node.closest('s,del,[aria-hidden="true"]');
          let display = selector ? Array.from(document.querySelectorAll(selector)).filter(visible)
            .map(node => node.textContent.trim()) : [];
          const internet = [];
          if (internetLabel) {
            const scope = document.querySelector('main') || document.body;
            const prices = Array.from(scope.querySelectorAll('span,p,div')).filter(node =>
              node.children.length === 0 && /^(?:precio )?internet(?: sin tarjeta)?$/i.test(node.textContent.trim()) && visible(node));
            for (const label of prices) {
              for (let current = label.parentElement, i = 0; current && i < 3; current = current.parentElement, i++) {
                if (/tarjeta|cmr|cuotas?/i.test(current.innerText.replace(/sin tarjeta/ig, ''))) break;
                const matches = current.innerText.match(/\\$\\s*[0-9]+(?:[.\\u00a0\\u202f ][0-9]{3})*/g) || [];
                if (matches.length === 1) { internet.push(matches[0]); break; }
                if (matches.length > 1) break;
              }
            }
          }
          const names = Array.from(document.querySelectorAll('h1')).filter(visible)
            .map(node => node.textContent.trim()).filter(Boolean);
          const product = document.querySelector('[itemtype$="/Product"]');
          const scope = product || document;
          const availability = scope.querySelector('[itemprop="availability"]');
          const sku = scope.querySelector('[itemprop="sku"]');
          const image = document.querySelector('meta[property="og:image"]');
          return {url:location.href, html, display:display.slice(0, 30), internet:internet.slice(0, 30),
            names:Array.from(new Set(names)).slice(0, 3),
            available:availability ? availability.content || availability.href || availability.textContent : '',
            sku:sku ? sku.content || sku.textContent.trim() : '',
            image:image ? image.content : ''};
        })
        """;

    static void capture(WebView web, String address, Consumer<String> result) {
        try {
            String current = PriceReader.normalize(web.getUrl() == null ? "" : web.getUrl());
            if (!PriceReader.productKey(address).equals(PriceReader.productKey(current))) {
                result.accept(null);
                return;
            }
            String code = SNAPSHOT + "(" + JSONObject.quote(StorePages.displayedSelector(address))
                + "," + StorePages.internetLabel(address) + ")";
            java.util.concurrent.atomic.AtomicBoolean finished = new java.util.concurrent.atomic.AtomicBoolean();
            Runnable timeout = () -> { if (finished.compareAndSet(false, true)) result.accept(null); };
            Ui.HANDLER.postDelayed(timeout, 3000);
            web.evaluateJavascript(code, value -> {
                if (!finished.compareAndSet(false, true)) return;
                Ui.HANDLER.removeCallbacks(timeout);
                result.accept(value);
            });
        } catch (IOException | IllegalArgumentException e) {
            result.accept(null);
        }
    }

    static PriceReader.Quote parse(String raw, String address) throws IOException {
        if (raw == null || raw.equals("null")) return null;
        try {
            Object value = new JSONTokener(raw).nextValue();
            if (value instanceof String json) value = new JSONTokener(json).nextValue();
            if (!(value instanceof JSONObject page)) return null;
            String current = PriceReader.normalize(page.optString("url"));
            if (!PriceReader.productKey(address).equals(PriceReader.productKey(current))) return null;

            JSONArray names = page.optJSONArray("names");
            String internetPrice = names != null && names.length() == 1
                ? uniquePrice(page.optJSONArray("internet")) : "";
            try {
                return PriceReader.parse(page.optString("html"), current, internetPrice);
            } catch (PriceReader.NoPriceException notFound) {
                if (notFound.issue != PriceReader.PriceIssue.MISSING || !StorePages.isProduct(current)
                        || PriceReader.unavailable(page.optString("available"))) throw notFound;
                if (names == null || names.length() != 1) throw notFound;
                String selected = internetPrice.isEmpty() ? uniquePrice(page.optJSONArray("display")) : internetPrice;
                PriceReader.Quote rendered = PriceReader.quote(names.optString(0), "CLP", selected,
                    page.optString("sku"), current, page.optString("image"));
                if (rendered != null) return rendered;
                throw notFound;
            }
        } catch (JSONException e) {
            return null;
        }
    }

    private static String uniquePrice(JSONArray prices) {
        if (prices == null) return "";
        String selected = "";
        for (int i = 0; i < prices.length(); i++) {
            String price = PriceReader.storeNumber(prices.optString(i));
            if (price.isEmpty()) continue;
            if (!selected.isEmpty() && !selected.equals(price)) return "";
            selected = price;
        }
        return selected;
    }

    static PriceReader.Quote lookup(Context context, String address, String currentPage) throws IOException {
        IOException renderedError = null;
        if (currentPage != null) {
            try {
                PriceReader.Quote quote = parse(currentPage, address);
                if (quote != null) return quote;
            } catch (IOException e) {
                renderedError = e;
                if (e instanceof PriceReader.NoPriceException noPrice && noPrice.issue == PriceReader.PriceIssue.UNAVAILABLE) throw e;
            }
        }
        try {
            return PriceReader.read(address);
        } catch (PriceReader.NoPriceException missing) {
            // An automatic WebView renders public product pages that returned HTML.
            // Access errors and redirects out of the product page are handled by the normal fetch path.
            if (missing.issue == PriceReader.PriceIssue.UNAVAILABLE || !StorePages.isProduct(missing.address)
                    || !PriceReader.productKey(address).equals(PriceReader.productKey(missing.address))) throw missing;
            String rendered = render(context, missing.address);
            PriceReader.Quote quote = parse(rendered, missing.address);
            if (quote != null) return quote;
            throw renderedError == null ? missing : renderedError;
        }
    }

    private static String render(Context context, String address) throws IOException {
        CompletableFuture<String> done = new CompletableFuture<>();
        Ui.HANDLER.post(() -> {
            if (done.isDone()) return;
            WebView web = new WebView(context.getApplicationContext());
            done.whenComplete((value, error) -> Ui.HANDLER.post(() -> {
                web.stopLoading();
                web.destroy();
            }));
            WebSettings settings = web.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            int width = android.view.View.MeasureSpec.makeMeasureSpec(420, android.view.View.MeasureSpec.EXACTLY);
            int height = android.view.View.MeasureSpec.makeMeasureSpec(840, android.view.View.MeasureSpec.EXACTLY);
            web.measure(width, height);
            web.layout(0, 0, 420, 840);
            web.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    if (!request.isForMainFrame()) return false;
                    try {
                        String target = PriceReader.normalize(request.getUrl().toString());
                        return !PriceReader.productKey(address).equals(PriceReader.productKey(target));
                    } catch (IOException e) {
                        return true;
                    }
                }

                @Override public void onPageFinished(WebView view, String url) {
                    if (done.isDone()) return;
                    Ui.HANDLER.postDelayed(() -> {
                        if (!done.isDone()) capture(web, address, done::complete);
                    }, 2500);
                }

                @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                          WebResourceResponse response) {
                    if (request.isForMainFrame()) done.complete(null);
                }

                @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                    if (request.isForMainFrame()) done.complete(null);
                }
            });
            web.loadUrl(address);
        });
        try {
            return done.get(13, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Se interrumpió la revisión.");
        } catch (TimeoutException | ExecutionException e) {
            return null;
        } finally {
            done.cancel(false);
        }
    }
}
