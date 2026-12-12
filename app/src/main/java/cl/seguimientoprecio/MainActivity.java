package cl.seguimientoprecio;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.webkit.*;
import android.graphics.Bitmap;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import java.math.BigDecimal;
import android.widget.*;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.*;

public final class MainActivity extends Activity {
    private static final int WARNING = 0xffcf0d32;
    private static final int HISTORY_CARD_RADIUS = 6;
    private static final DateTimeFormatter ORIGINAL_PRICE_DATE =
        DateTimeFormatter.ofPattern("dd/MM/yy", PriceStore.CHILE);
    private static final int[][] THEMES = {
        {0xff18144e, 0xff5e5c84, 0xffeeeffa, 0xff512dd9, 0xff1394df, 0xff08c8c4},
        {0xff282b3d, 0xff565c72, 0xffeff0f5, 0xff34384e, 0xff49516d, 0xff647494},
        {0xff1e3900, 0xff506138, 0xfff6ffe5, 0xff1e3900, 0xff79d900, 0xffcaff19},
        {0xff49213c, 0xff724d68, 0xfffbf0f6, 0xff7d27d1, 0xffa725c4, 0xffdf3898},
        {0xff650025, 0xff81384f, 0xfffff1f6, 0xffa8003a, 0xfff0004e, 0xffff416c}
    };
    private static final int SEARCH = 0, TRACKING = 1, SETTINGS = 2, HISTORY = 3, THEME = 4;
    private static final int LIGHT = 0, DARK = 1, AUTO = 2;
    private static final int[] THEME_ORDER = {0, 2, 1, 4, 3};
    private int INK, MUTED, PAPER, ACCENT, BORDER, SURFACE, PRIMARY;
    private boolean dark;
    private boolean english;
    private int themeIndex;
    private int appearanceMode;
    private int screen = TRACKING;
    private View settingsPanel;
    private View themePanel;
    private ScrollView historyPanel;
    private LinearLayout historyContent;
    private long historyId = -1;
    private int historyRange = 1;
    private final LinearLayout[] navigation = new LinearLayout[3];
    private final ImageView[] navigationIcons = new ImageView[3];
    private final TextView[] navigationLabels = new TextView[3];
    private static final Pattern LINK = Pattern.compile("https://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);

    private LinearLayout cards;
    private EditText link;
    private EditText query;
    private ScrollView links;
    private FrameLayout browserPanel;
    private View browserBanner;
    private View systemBar;
    private WebView browser;
    private View searchHome;
    private FrameLayout webArea;
    private boolean viewingWeb;
    private boolean webFailed;
    private boolean clearWebHistory;
    private ImageButton trackPage;
    private boolean searching;
    private boolean busy;
    private boolean pageReady;
    private boolean resumed;
    private boolean pendingSavedConfirmation;
    private ImageButton addLink;

    private final Button[] filters = new Button[2];
    private int filter;

    @Override protected void onCreate(Bundle state) {
        appearanceMode = preferences().getInt("appearanceMode", LIGHT);
        boolean systemDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        dark = usesDarkMode(appearanceMode, systemDark);
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        english = AppLanguage.english(this);
        themeIndex = Math.max(0, Math.min(THEMES.length - 1, preferences().getInt("theme", 0)));
        int[] colors = THEMES[themeIndex];
        INK = dark ? 0xfff0edff : colors[0];
        MUTED = dark ? 0xffbbb9cf : colors[1];
        PAPER = dark ? 0xff141424 : colors[2];
        SURFACE = dark ? 0xff202036 : Color.WHITE;
        PRIMARY = dark ? colors[3] : colors[0];
        ACCENT = 0xff54e2cf;
        BORDER = dark ? 0xff3c3c58 : 0xffd7dbed;
        getWindow().setStatusBarColor(colors[3]);
        getWindow().setNavigationBarColor(SURFACE);
        getWindow().setNavigationBarContrastEnforced(false);
        LinearLayout shell = column();
        shell.setBackgroundColor(SURFACE);
        systemBar = new View(this);
        systemBar.setBackground(gradient(0));
        shell.addView(systemBar, new LinearLayout.LayoutParams(-1, 0));
        shell.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout());
            int keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
            systemBar.getLayoutParams().height = bars.top;
            systemBar.requestLayout();
            view.setPadding(bars.left, 0, bars.right, Math.max(bars.bottom, keyboard));
            return insets;
        });
        getWindow().setDecorFitsSystemWindows(false);
        FrameLayout content = new FrameLayout(this);
        content.setBackgroundColor(PAPER);
        shell.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        buildLinks();
        content.addView(links, new FrameLayout.LayoutParams(-1, -1));
        buildBrowser();
        content.addView(browserPanel, new FrameLayout.LayoutParams(-1, -1));

        settingsPanel = buildSettings();
        content.addView(settingsPanel, new FrameLayout.LayoutParams(-1, -1));
        themePanel = buildThemeScreen();
        content.addView(themePanel, new FrameLayout.LayoutParams(-1, -1));
        historyPanel = new ScrollView(this);
        historyPanel.setVerticalScrollBarEnabled(false);
        historyContent = column();
        historyPanel.addView(historyContent);
        content.addView(historyPanel, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout menu = new LinearLayout(this);
        menu.setPadding(dp(5), dp(7), dp(5), dp(6));
        menu.setBackgroundColor(SURFACE);
        navItem(SEARCH, t("Buscar", "Search"), R.drawable.ic_search, this::resetSearch);
        navItem(TRACKING, t("Seguimiento", "Tracking"), R.drawable.ic_tracking, () -> showScreen(TRACKING));
        navItem(SETTINGS, t("Ajustes", "Settings"), R.drawable.ic_settings, () -> showScreen(SETTINGS));
        menu.addView(row(navigation[SETTINGS], navigation[TRACKING], navigation[SEARCH]), new LinearLayout.LayoutParams(-1, -2));
        View menuDivider = new View(this);
        menuDivider.setBackgroundColor(BORDER);
        shell.addView(menuDivider, new LinearLayout.LayoutParams(-1, dp(1)));
        shell.addView(menu);
        setContentView(shell);
        if (state != null) {
            pendingSavedConfirmation = state.getBoolean("pendingSavedConfirmation");
            filter = Math.max(0, Math.min(filters.length - 1, state.getInt("filter")));
            query.setText(state.getString("query", ""));
            link.setText(state.getString("link", ""));
            Bundle web = state.getBundle("web");
            if (state.getBoolean("viewingWeb") && web != null && state.getBoolean("english") == english
                    && browser.restoreState(web) != null) showWeb(true);
        }
        int initial = state == null ? TRACKING : state.getInt("screen", TRACKING);
        if (initial == HISTORY) {
            historyRange = Math.max(0, Math.min(2, state.getInt("historyRange", 1)));
            if (!openHistory(state.getLong("historyId", -1))) showScreen(TRACKING);
        } else showScreen(initial);
        PriceJob.configureNotifications(this);
        PriceJob.schedule(this);
        handle(getIntent());
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        render();
        if (pendingSavedConfirmation) {
            pendingSavedConfirmation = false;
            showSavedConfirmation();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }

    private void handle(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (shared != null) {
                intent.setAction(null);
                submitLink(shared);
            }
        } else if (intent.hasExtra("product")) {
            long id = intent.getLongExtra("product", -1);
            intent.removeExtra("product");
            historyRange = 1;
            openHistory(id);
        }
    }

    private void buildLinks() {
        links = new ScrollView(this);
        links.setFillViewport(true);
        links.setVerticalScrollBarEnabled(false);
        LinearLayout page = column();
        page.setFocusableInTouchMode(true);
        links.addView(page);

        LinearLayout header = column();
        header.setPadding(dp(15), dp(17), dp(15), dp(18));
        header.setBackground(bannerBackground());
        append(header, heading("Kairós", tagline(), R.drawable.lupa_neon, 30), 0);
        link = field(t("Pega el link del producto", "Paste the product link"), true);
        leadingIcon(link, R.drawable.ic_link, THEMES[themeIndex][3]);
        addLink = iconButton(R.drawable.ic_send, 0xff18144e, shape(0xffffb641, 22),
            t("Añadir enlace", "Add link"), () -> submitLink(link.getText().toString()));
        append(header, inputPill(link, addLink), 13);
        link.setOnEditorActionListener((view, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_GO) return false;
            submitLink(link.getText().toString());
            return true;
        });
        append(page, header, 0);

        LinearLayout list = column();
        list.setPadding(dp(13), dp(15), dp(13), dp(18));
        String[] names = {t("Todos", "All"), t("Rebajas", "Price drops")};
        for (int i = 0; i < filters.length; i++) {
            int selected = i;
            filters[i] = button(names[i], SURFACE, INK, () -> {
                filter = selected;
                render();
            });
            filters[i].setTextSize(16);
            filters[i].setMinHeight(dp(43));
        }
        append(list, row(9, filters), 0);
        cards = column();
        append(list, cards, 13);
        append(page, list, 0);
    }

    private void buildBrowser() {
        browserPanel = new FrameLayout(this);
        browserPanel.setBackgroundColor(SURFACE);
        LinearLayout banner = column();
        banner.setPadding(dp(18), dp(16), dp(18), dp(16));
        banner.setBackground(bannerBackground());
        append(banner, heading("Kairós", tagline(), R.drawable.ic_search, 21), 0);
        browserBanner = banner;
        banner.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
            adjustBrowserTop());

        webArea = new FrameLayout(this);
        searchHome = buildSearchHome();
        webArea.addView(searchHome, new FrameLayout.LayoutParams(-1, -1));

        browser = new WebView(this);
        browser.setBackgroundColor(SURFACE);
        WebSettings settings = browser.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAlgorithmicDarkeningAllowed(dark);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !"https".equalsIgnoreCase(request.getUrl().getScheme());
            }

            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                pageReady = false;
                webFailed = false;
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (!viewingWeb || webFailed || !java.util.Objects.equals(url, view.getUrl())) return;
                if (clearWebHistory && "https".equals(Uri.parse(url).getScheme())) {
                    view.clearHistory();
                    clearWebHistory = false;
                }
                pageReady = true;
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (viewingWeb && request.isForMainFrame()) pageFailed();
            }

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (viewingWeb && request.isForMainFrame()) pageFailed();
            }

            private void pageFailed() {
                webFailed = true;
                pageReady = false;
                message(t("No se pudo cargar la página.", "The page could not load."));
            }
        });
        webArea.addView(browser, new FrameLayout.LayoutParams(-1, -1));
        trackPage = iconButton(R.drawable.ic_plus, Color.WHITE, gradient(32),
            t("Añadir producto al seguimiento", "Add product to tracking"), this::addOpenProduct);
        trackPage.setElevation(dp(9));
        FrameLayout.LayoutParams floating = new FrameLayout.LayoutParams(dp(57), dp(57), Gravity.BOTTOM | Gravity.END);
        floating.setMargins(dp(12), dp(12), dp(18), dp(12));
        webArea.addView(trackPage, floating);
        new FloatingTrackPosition(preferences(), webArea, trackPage, dp(12));
        browserPanel.addView(webArea, new FrameLayout.LayoutParams(-1, -1));
        browserPanel.addView(browserBanner, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        showWeb(false);
    }

    private View buildSearchHome() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = column();
        body.setPadding(dp(18), dp(24), dp(18), dp(78));
        body.setFocusableInTouchMode(true);
        scroll.addView(body);

        TextView wordmark = text("", 58, INK, true);
        wordmark.setGravity(Gravity.CENTER);
        wordmark.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        wordmark.setLetterSpacing(-0.055f);
        SpannableString brand = new SpannableString("Google");
        int[] google = {0xff4285f4, 0xffea4335, 0xfffbbc05, 0xff4285f4, 0xff34a853, 0xffea4335};
        for (int i = 0; i < brand.length(); i++)
            brand.setSpan(new ForegroundColorSpan(google[i]), i, i + 1, 0);
        wordmark.setText(brand);
        append(body, wordmark, 5);

        query = field(t("Busca un producto en Google", "Find a product on Google"), false);
        leadingIcon(query, R.drawable.ic_search, MUTED);
        query.setBackground(stroke(SURFACE, BORDER, 26, 1));
        query.setOnEditorActionListener((view, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            searchWeb(query.getText().toString());
            return true;
        });
        LinearLayout.LayoutParams input = new LinearLayout.LayoutParams(-1, dp(49));
        input.topMargin = dp(24);
        body.addView(query, input);

        TextView suggestionHeading = text(t("Sugerencias de búsqueda", "Suggested searches"), 16, INK, true);
        suggestionHeading.setAccessibilityHeading(true);
        append(body, suggestionHeading, 34);
        String[] suggestions = english
            ? new String[]{"wireless headphones", "casual sneakers", "450 ml travel mug", "laptop deals"}
            : new String[]{"audífonos inalámbricos", "zapatillas urbanas", "taza térmica 450 ml", "notebook en oferta"};
        for (int i = 0; i < suggestions.length; i++) {
            String suggestion = suggestions[i];
            Button item = button(suggestion, SURFACE, INK, () -> {
                query.setText(suggestion);
                searchWeb(suggestion);
            });
            item.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            item.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            item.setTextSize(15);
            item.setPadding(0, 0, 0, 0);
            leadingIcon(item, R.drawable.ic_trend, THEMES[themeIndex][3]);
            append(body, item, i == 0 ? 7 : 0);
            if (i < suggestions.length - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(BORDER);
                body.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
            }
        }
        return scroll;
    }

    private EditText field(String hint, boolean address) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | (address ? InputType.TYPE_TEXT_VARIATION_URI : 0));
        if (address) input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        else input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        input.setHint(hint);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setTextSize(15);
        input.setPadding(dp(14), 0, dp(10), 0);
        input.setBackgroundColor(Color.TRANSPARENT);
        return input;
    }

    private LinearLayout inputPill(EditText field, View action) {
        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(3), dp(5), dp(5), dp(5));
        pill.setBackground(shape(SURFACE, 28));
        pill.addView(field, new LinearLayout.LayoutParams(0, dp(44), 1));
        pill.addView(action, new LinearLayout.LayoutParams(dp(45), dp(39)));
        return pill;
    }

    private void addOpenProduct() {
        if (busy) return;
        if (!viewingWeb || !pageReady || !isStore(browser.getUrl())) {
            message(t("Abre la ficha del producto para seguir su precio.", "Open the product page to track its price."));
            return;
        }
        preview(browser.getUrl(), true);
    }

    private void showScreen(int next) {
        screen = next;
        searching = next == SEARCH;
        hideKeyboard();
        links.setVisibility(next == TRACKING ? View.VISIBLE : View.GONE);
        browserPanel.setVisibility(searching ? View.VISIBLE : View.GONE);
        settingsPanel.setVisibility(next == SETTINGS ? View.VISIBLE : View.GONE);
        themePanel.setVisibility(next == THEME ? View.VISIBLE : View.GONE);
        historyPanel.setVisibility(next == HISTORY ? View.VISIBLE : View.GONE);
        int selected = next == HISTORY ? TRACKING : next == THEME ? SETTINGS : next;
        for (int i = 0; i < navigation.length; i++) {
            boolean active = i == selected;
            navigation[i].setSelected(active);
            navigationLabels[i].setTextColor(active ? INK : MUTED);
            navigationIcons[i].setColorFilter(active ? ACCENT : MUTED);
            navigationIcons[i].setBackground(shape(active ? PRIMARY : SURFACE, 26));
        }

        updateStatusBar();
        if (next == TRACKING) render();
    }

    private void navItem(int index, String label, int icon, Runnable action) {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER);
        box.setContentDescription(label);
        box.setFocusable(true);
        box.setOnClickListener(view -> action.run());
        ImageView graphic = new ImageView(this);
        graphic.setImageResource(icon);
        graphic.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        graphic.setPadding(dp(8), dp(7), dp(8), dp(7));
        graphic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(graphic, new LinearLayout.LayoutParams(-1, dp(42)));
        TextView caption = text(label, 13, INK, true);
        caption.setGravity(Gravity.CENTER);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        append(box, caption, 3);
        navigation[index] = box;
        navigationIcons[index] = graphic;
        navigationLabels[index] = caption;
    }

    private void resetSearch() {
        browser.stopLoading();
        pageReady = false;
        query.setText("");
        showWeb(false);
        showScreen(SEARCH);
    }

    private void showWeb(boolean visible) {
        viewingWeb = visible;
        pageReady = false;
        browserBanner.setVisibility(visible ? View.GONE : View.VISIBLE);
        searchHome.setVisibility(visible ? View.GONE : View.VISIBLE);
        browser.setVisibility(visible ? View.VISIBLE : View.GONE);
        adjustBrowserTop();
        updateStatusBar();
    }

    private void adjustBrowserTop() {
        FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) webArea.getLayoutParams();
        int top = viewingWeb ? 0 : browserBanner.getHeight();
        if (layout.topMargin == top) return;
        layout.topMargin = top;
        webArea.setLayoutParams(layout);
    }

    private void updateStatusBar() {
        boolean browsing = screen == SEARCH && viewingWeb;
        systemBar.setBackground(browsing ? shape(SURFACE, 0) : gradient(0));
        getWindow().setStatusBarColor(browsing ? SURFACE : THEMES[themeIndex][3]);
        WindowInsetsController bars = getWindow().getInsetsController();
        if (bars == null) return;
        int nav = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        int status = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
        bars.setSystemBarsAppearance(dark ? 0 : nav | (browsing ? status : 0), nav | status);
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused == null) return;
        getSystemService(android.view.inputmethod.InputMethodManager.class)
            .hideSoftInputFromWindow(focused.getWindowToken(), 0);
        focused.clearFocus();
    }

    private void searchWeb(String value) {
        String input = value.trim();
        if (input.isEmpty()) return;
        Matcher matcher = LINK.matcher(input);
        String url = matcher.matches() ? matcher.group()
            : Uri.parse("https://www.google.cl/search").buildUpon().appendQueryParameter("q", input)
                .appendQueryParameter("hl", english ? "en" : "es").build().toString();
        openWeb(url);
    }

    private void openWeb(String url) {
        hideKeyboard();
        clearWebHistory = !viewingWeb;
        showWeb(true);
        browser.loadUrl(url);
    }

    private static boolean isStore(String url) {
        if (url == null) return false;
        Uri address = Uri.parse(url);
        String host = address.getHost();
        if (!"https".equalsIgnoreCase(address.getScheme()) || host == null) return false;
        return !(host.equals("google.cl") || host.endsWith(".google.cl")
            || host.equals("google.com") || host.endsWith(".google.com"));
    }

    private void open(String url) {
        showScreen(SEARCH);
        openWeb(url);
    }

    private void submitLink(String address) {
        showScreen(TRACKING);
        link.setText(address);
        links.smoothScrollTo(0, 0);
        preview(address, false);
    }

    private void goBackInBrowser() {
        if (!viewingWeb) showScreen(TRACKING);
        else if (!clearWebHistory && browser.canGoBack()) browser.goBack();
        else resetSearch();
    }

    @Override public void onBackPressed() {
        if (searching) goBackInBrowser();
        else if (screen == THEME) showScreen(SETTINGS);
        else if (screen != TRACKING) showScreen(TRACKING);
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("screen", screen);
        state.putBoolean("pendingSavedConfirmation", pendingSavedConfirmation);
        state.putLong("historyId", historyId);
        state.putInt("historyRange", historyRange);
        state.putInt("filter", filter);
        state.putBoolean("viewingWeb", viewingWeb);
        state.putString("query", query.getText().toString());
        state.putString("link", link.getText().toString());
        Bundle web = new Bundle();
        browser.saveState(web);
        state.putBundle("web", web);
        state.putBoolean("english", english);
    }

    @Override protected void onDestroy() {
        webArea.removeView(browser);
        browser.destroy();
        super.onDestroy();
    }

    private void preview(String input, boolean addDirectly) {
        Matcher matcher = LINK.matcher(input);
        if (!matcher.find()) {
            message(t("Pega el enlace HTTPS del producto o compártelo desde el navegador.", "Paste the HTTPS product link or share it from your browser."));
            return;
        }
        if (busy) {
            message(t("Espera a que termine la comprobación en curso.", "Wait for the current check to finish."));
            return;
        }
        hideKeyboard();
        String url = matcher.group();
        busy = true;
        updateControls();
        message(t("Consultando el precio en la tienda…", "Checking the price at the store…"));
        if (addDirectly) BrowserPricePage.capture(browser, url, snapshot -> findPrice(url, null, snapshot));
        else findPrice(url, link.getText().toString(), null);
    }

    private void findPrice(String url, String submittedLink, String snapshot) {
        PriceJob.LOOKUP.execute(() -> {
            try {
                String address = PriceReader.normalize(url);
                try (PriceStore store = new PriceStore(getApplicationContext())) {
                    if (store.containsLink(address)) throw new IOException("Ya sigues este producto.");
                }
                PriceReader.Quote quote = BrowserPricePage.lookup(getApplicationContext(), address, snapshot);
                try (PriceStore store = new PriceStore(getApplicationContext())) {
                    if (store.containsLink(quote.url())) throw new IOException("Ya sigues este producto.");
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    updateControls();
                    save(quote, submittedLink);
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    updateControls();
                    message(AppLanguage.priceError(this, PriceReader.errorMessage(e)));
                });
            }
        });
    }

    private void save(PriceReader.Quote quote, String submittedLink) {
        try (PriceStore store = new PriceStore(this)) {
            if (store.add(quote) == -1) {
                message(t("Ya estás siguiendo ese enlace.", "You are already tracking that link."));
                return;
            }
        }
        if (submittedLink != null) {
            if (submittedLink.contentEquals(link.getText())) link.setText("");
            filter = 0;
            if (screen == TRACKING) links.smoothScrollTo(0, 0);
        }
        if (screen == TRACKING) render();
        if (resumed) showSavedConfirmation();
        else pendingSavedConfirmation = true;
    }

    private void showSavedConfirmation() {
        Dialog dialog = new Dialog(this);
        LinearLayout content = modalContent(R.drawable.ic_check, PRIMARY, ACCENT,
            t("Se ha Guardado correctamente", "Saved successfully"), "");
        Button okay = modalButton(t("Aceptar", "OK"), PRIMARY, Color.WHITE, dialog::dismiss);
        append(content, okay, 23);
        dialog.setOnDismissListener(ignored -> requestNotificationsOnFirstSave());
        showModal(dialog, content);
    }

    private void requestNotificationsOnFirstSave() {
        if (!isFinishing() && !isDestroyed() && !isChangingConfigurations() && resumed && android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && !getPreferences(MODE_PRIVATE).getBoolean("asked", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 10);
        }
    }

    private void notificationSettings() {
        startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void updateControls() {
        addLink.setEnabled(!busy);
        trackPage.setEnabled(!busy);
        addLink.setAlpha(busy ? 0.55f : 1f);
        trackPage.setAlpha(busy ? 0.55f : 1f);
    }

    private void message(String detail) {
        Toast.makeText(this, detail, Toast.LENGTH_SHORT).show();
    }

    private void render() {
        cards.removeAllViews();
        for (int i = 0; i < filters.length; i++) {
            filters[i].setSelected(i == filter);
            style(filters[i], i == filter ? shape(PRIMARY, 28) : outline(28));
            filters[i].setTextColor(i == filter ? Color.WHITE : INK);
        }
        try (PriceStore store = new PriceStore(this)) {
            for (PriceStore.Product item : store.products()) {
                if (filter == 1 && !discounted(item)) continue;
                LinearLayout tile = card(11);
                View overview = productOverview(item, false);
                style(overview, shape(SURFACE, 12));
                overview.setOnClickListener(view -> open(item.url()));
                overview.setFocusable(true);
                overview.setScreenReaderFocusable(true);
                overview.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                    @Override public void onInitializeAccessibilityNodeInfo(
                            View view, android.view.accessibility.AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(view, info);
                        info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,
                            t("Abrir en la tienda", "Open in store")));
                    }
                });
                append(tile, overview, 0);
                Button delete = button(t("Eliminar", "Delete"), WARNING, Color.WHITE, () -> confirmRemove(item));
                Button history = button(t("Ver historial", "View history"), PRIMARY, Color.WHITE, () -> showHistory(item));
                append(tile, row(7, delete, history), 10);
                append(cards, tile, cards.getChildCount() == 0 ? 0 : 11);
            }
        }
    }

    private View productOverview(PriceStore.Product product, boolean history) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int size = history ? 72 : 84;
        LinearLayout.LayoutParams imageSize = new LinearLayout.LayoutParams(dp(size), dp(size));
        imageSize.rightMargin = dp(history ? 12 : 10);
        line.addView(productPhoto(product), imageSize);

        LinearLayout details = column();
        line.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        TextView name = text(product.name(), 17, INK, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setAccessibilityHeading(true);
        append(details, name, 0);
        if (!history) append(details, text(StorePages.displayName(product.url()), 13, MUTED, true), 3);
        boolean drop = discounted(product);
        int difference = product.current().compareTo(product.initial());
        if (!history && difference == 0) {
            append(details, text(t("Sin cambios de precio", "No price changes"), 13, MUTED, false), 3);
        }
        boolean showOriginal = !history && difference != 0;
        LinearLayout prices = new LinearLayout(this);
        prices.setGravity(Gravity.CENTER_VERTICAL);
        TextView original = text(money(product.initial(), product.currency()), 12, MUTED, false);
        if (drop) original.setPaintFlags(original.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        TextView current = text(money(product.current(), product.currency()), 24, INK, true);
        TextView tag = drop ? discountTag(product) : null;
        if (showOriginal && !fitsPriceRow(original, current, tag, size)) {
            append(details, original, 3);
        } else if (showOriginal) {
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
            gap.rightMargin = dp(5);
            prices.addView(original, gap);
        }
        boolean tagOnPriceRow = tag != null && fitsPriceRow(null, current, tag, size);
        if (!tagOnPriceRow && tag != null) current.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        prices.addView(current, new LinearLayout.LayoutParams(0, -2, 1));
        if (tagOnPriceRow) prices.addView(tag);
        append(details, prices, 2);
        if (tag != null && !tagOnPriceRow) {
            LinearLayout.LayoutParams tagSize = new LinearLayout.LayoutParams(-2, -2);
            details.addView(tag, tagSize);
        }
        return line;
    }

    private boolean fitsPriceRow(TextView original, TextView current, TextView tag, int photoSize) {
        int available = getResources().getDisplayMetrics().widthPixels - dp(photoSize + 73);
        float needed = current.getPaint().measureText(current.getText().toString());
        if (original != null) needed += original.getPaint().measureText(original.getText().toString()) + dp(5);
        if (tag != null) needed += tag.getPaint().measureText(tag.getText().toString()) + dp(22);
        return needed <= available;
    }

    private TextView discountTag(PriceStore.Product product) {
        String value = PriceStore.percent(product.initial(), product.current()).replace(" ", "");
        TextView badge = text("−" + value, 12, Color.WHITE, true);
        badge.setPadding(dp(11), dp(4), dp(8), dp(4));
        badge.setBackground(new android.graphics.drawable.Drawable() {
            private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            @Override public void draw(android.graphics.Canvas canvas) {
                var bounds = getBounds();
                float tip = dp(8);
                float radius = bounds.height() * 0.5f;
                var label = new android.graphics.Path();
                label.moveTo(bounds.left, bounds.exactCenterY());
                label.lineTo(bounds.left + tip, bounds.top);
                label.lineTo(bounds.right - radius, bounds.top);
                label.arcTo(bounds.right - 2 * radius, bounds.top, bounds.right, bounds.bottom, -90, 180, false);
                label.lineTo(bounds.left + tip, bounds.bottom);
                label.close();
                paint.setColor(WARNING);
                canvas.drawPath(label, paint);
            }

            @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
            @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        });
        return badge;
    }

    static String money(BigDecimal price, String currency) {
        String value = PriceStore.money(price, currency);
        return currency.equals("CLP") ? "$" + value.substring(4) : value;
    }

    private boolean discounted(PriceStore.Product product) {
        return product.current().compareTo(product.initial()) < 0;
    }

    private void showHistory(PriceStore.Product product) {
        historyRange = 1;
        openHistory(product.id());
    }

    private boolean openHistory(long id) {
        try (PriceStore store = new PriceStore(this)) {
            for (PriceStore.Product product : store.products()) {
                if (product.id() != id) continue;
                historyId = id;
                showScreen(HISTORY);
                renderHistory(product, store.history(id));
                historyPanel.scrollTo(0, 0);
                return true;
            }
        }
        return false;
    }

    private void renderHistory(PriceStore.Product product, List<PriceStore.Reading> readings) {
        historyContent.removeAllViews();
        LinearLayout header = column();
        header.setPadding(dp(18), dp(15), dp(18), dp(15));
        header.setBackground(bannerBackground());
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = iconButton(R.drawable.ic_back, Color.WHITE, shape(0x38ffffff, 24),
            t("Volver a seguimiento", "Back to tracking"), () -> showScreen(TRACKING));
        LinearLayout.LayoutParams backSize = new LinearLayout.LayoutParams(dp(40), dp(40));
        backSize.rightMargin = dp(11);
        heading.addView(back, backSize);
        TextView title = text(t("Historial de precios", "Price history"), 21, Color.WHITE, true);
        title.setAccessibilityHeading(true);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        append(header, heading, 0);
        append(historyContent, header, 0);
        LinearLayout body = column();
        body.setPadding(dp(15), dp(14), dp(15), dp(18));
        append(historyContent, body, 0);

        LinearLayout info = card(13, HISTORY_CARD_RADIUS);
        append(info, productOverview(product, true), 0);
        append(body, info, 0);
        append(body, productLinkCard(product.url()), 11);

        LinearLayout original = stat(t("Inicial", "Initial"),
            money(product.initial(), product.currency()), INK);
        if (!readings.isEmpty()) {
            LocalDate originalDate = LocalDate.parse(readings.get(readings.size() - 1).day());
            append(original, text(originalDate.format(ORIGINAL_PRICE_DATE), 12, MUTED, false), 4);
        }

        LocalDate today = LocalDate.parse(PriceStore.today());
        LocalDate since = switch (historyRange) {
            case 0 -> today.minusDays(6);
            case 1 -> today.minusMonths(1);
            default -> today.minusYears(1);
        };
        List<PriceStore.Reading> visible = new java.util.ArrayList<>();
        for (int i = readings.size() - 1; i >= 0; i--) {
            PriceStore.Reading reading = readings.get(i);
            if (!LocalDate.parse(reading.day()).isBefore(since)) visible.add(reading);
        }
        String lowest = "—";
        String averagePrice = "—";
        String highest = "—";
        if (!visible.isEmpty()) {
            java.math.BigDecimal low = visible.get(0).price();
            java.math.BigDecimal high = low;
            java.math.BigDecimal sum = java.math.BigDecimal.ZERO;
            for (PriceStore.Reading item : visible) {
                low = low.min(item.price());
                high = high.max(item.price());
                sum = sum.add(item.price());
            }
            int decimals = Math.max(0, java.util.Currency.getInstance(product.currency()).getDefaultFractionDigits());
            java.math.BigDecimal average = sum.divide(java.math.BigDecimal.valueOf(visible.size()),
                decimals, java.math.RoundingMode.HALF_UP);
            lowest = money(low, product.currency());
            averagePrice = money(average, product.currency());
            highest = money(high, product.currency());
        }
        LinearLayout statistics = row(6, original, stat(t("Más bajo", "Lowest"), lowest, dark ? ACCENT : 0xff087f7b),
            stat(t("Promedio", "Average"), averagePrice, INK), stat(t("Más alto", "Highest"), highest, INK));
        for (int i = 0; i < statistics.getChildCount(); i++) {
            statistics.getChildAt(i).getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT;
        }
        append(body, statistics, 11);

        LinearLayout graph = card(12, HISTORY_CARD_RADIUS);
        String[] ranges = {t("Semana", "Week"), t("Mes", "Month"), t("Año", "Year")};
        Button[] buttons = new Button[ranges.length];
        for (int i = 0; i < ranges.length; i++) {
            int selected = i;
            buttons[i] = button(ranges[i], i == historyRange ? PRIMARY : SURFACE,
                i == historyRange ? Color.WHITE : INK, () -> {
                    historyRange = selected;
                    renderHistory(product, readings);
                });
            buttons[i].setSelected(i == historyRange);
            buttons[i].setMinHeight(dp(36));
            style(buttons[i], i == historyRange ? shape(PRIMARY, 26) : outline(26));
        }
        append(graph, row(7, buttons), 0);
        if (visible.isEmpty()) append(graph, text(t("No hay lecturas en este período.",
            "There are no readings in this period."), 15, MUTED, false), 16);
        else {
            PriceHistoryChart chart = new PriceHistoryChart(this, visible, product.currency(), english,
                visible.size() == readings.size(), dark ? ACCENT : THEMES[themeIndex][3], PRIMARY, MUTED, BORDER);
            LinearLayout.LayoutParams chartSize = new LinearLayout.LayoutParams(-1, dp(212));
            chartSize.topMargin = dp(12);
            graph.addView(chart, chartSize);
        }
        append(body, graph, 11);
    }

    private LinearLayout productLinkCard(String url) {
        LinearLayout section = card(14, HISTORY_CARD_RADIUS);
        int radius = dp(HISTORY_CARD_RADIUS);
        GradientDrawable surface = shape(SURFACE, 0);
        surface.setCornerRadii(new float[]{0, 0, radius, radius, radius, radius, 0, 0});
        Drawable inset = new android.graphics.drawable.InsetDrawable(surface, dp(9), 0, 0, 0);
        section.setBackground(new android.graphics.drawable.LayerDrawable(
            new Drawable[]{shape(dark ? ACCENT : PRIMARY, HISTORY_CARD_RADIUS), inset}));
        section.setPadding(dp(22), dp(14), dp(14), dp(14));

        LinearLayout linkRow = new LinearLayout(this);
        linkRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout details = column();
        linkRow.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        TextView title = text(t("Enlace del producto", "Product link"), 16, INK, true);
        title.setAccessibilityHeading(true);
        append(details, title, 0);
        TextView address = text(url, 14, MUTED, false);
        address.setSingleLine(true);
        address.setEllipsize(TextUtils.TruncateAt.END);
        append(details, address, 6);

        ImageButton copy = iconButton(R.drawable.ic_copy, INK, shape(Color.TRANSPARENT, HISTORY_CARD_RADIUS),
            t("Copiar enlace del producto", "Copy product link"), () ->
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(title.getText(), url)));
        LinearLayout.LayoutParams copySize = new LinearLayout.LayoutParams(dp(48), dp(48));
        copySize.leftMargin = dp(8);
        linkRow.addView(copy, copySize);
        append(section, linkRow, 0);
        return section;
    }

    private LinearLayout stat(String label, String value, int color) {
        LinearLayout box = card(7, HISTORY_CARD_RADIUS);
        append(box, text(label, 12, MUTED, false), 0);
        append(box, text(value, 17, color, true), 4);
        return box;
    }

    private ImageView productPhoto(PriceStore.Product product) {
        ImageView photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setBackground(stroke(SURFACE, BORDER, 14, 1));
        photo.setClipToOutline(true);
        photo.setImageResource(android.R.drawable.ic_menu_gallery);
        photo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ProductImages.load(product, photo);
        return photo;
    }

    private LinearLayout card(int padding) {
        return card(padding, 24);
    }

    private LinearLayout card(int padding, int radius) {
        LinearLayout box = column();
        box.setPadding(dp(padding), dp(padding), dp(padding), dp(padding));
        box.setBackground(shape(SURFACE, radius));
        box.setElevation(dp(2));
        return box;
    }

    private View buildSettings() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout settings = column();
        scroll.addView(settings);
        LinearLayout banner = column();
        banner.setPadding(dp(18), dp(16), dp(18), dp(17));
        banner.setBackground(bannerBackground());
        append(banner, heading(t("Configuración", "Settings"), "", R.drawable.ic_settings, 22), 0);
        append(settings, banner, 0);
        settings.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 0.30f));
        LinearLayout options = column();
        options.setPadding(dp(16), dp(16), dp(16), dp(20));
        append(settings, options, 0);
        append(options, setting(t("Notificación", "Notifications"), R.drawable.ic_bell, this::notificationSettings), 0);
        append(options, setting(t("Tema", "Theme"), R.drawable.ic_palette, () -> showScreen(THEME)), 12);
        append(options, setting(t("Idioma", "Language"), R.drawable.ic_language, this::chooseLanguage), 12);
        settings.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 0.70f));
        return scroll;
    }

    private View setting(String label, int icon, Runnable action) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(18), dp(13), dp(18), dp(13));
        item.setBackground(shape(SURFACE, 50));
        item.setElevation(dp(3));
        ImageView symbol = new ImageView(this);
        symbol.setImageResource(icon);
        symbol.setColorFilter(Color.WHITE);
        symbol.setPadding(dp(17), dp(17), dp(17), dp(17));
        symbol.setBackground(shape(PRIMARY, 36));
        symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams bubble = new LinearLayout.LayoutParams(dp(63), dp(63));
        bubble.rightMargin = dp(20);
        item.addView(symbol, bubble);
        Button choice = button(label, SURFACE, INK, action);
        choice.setMinHeight(dp(43));
        choice.setTextSize(16);
        style(choice, outline(28));
        item.setOnClickListener(view -> action.run());
        item.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(choice, new LinearLayout.LayoutParams(0, -2, 1));
        return item;
    }

    static boolean usesDarkMode(int mode, boolean systemDark) {
        return mode == DARK || (mode == AUTO && systemDark);
    }

    private String[] themeNames() {
        return new String[]{t("Índigo", "Indigo"), t("Grafito", "Graphite"), t("Lima eléctrica", "Electric lime"),
            t("Uva", "Grape"), t("Cereza eléctrica", "Electric cherry")};
    }

    private View buildThemeScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout page = column();
        scroll.addView(page);

        LinearLayout banner = column();
        banner.setPadding(dp(18), dp(17), dp(18), dp(17));
        banner.setBackground(bannerBackground());
        append(banner, heading(t("Tema", "Theme"), "", R.drawable.ic_palette, 26), 0);
        append(page, banner, 0);

        LinearLayout options = column();
        options.setPadding(dp(18), dp(24), dp(18), dp(25));
        append(page, options, 0);
        append(options, sectionHeading(t("Modo", "Mode")), 0);
        LinearLayout modes = row(2, modeButton(LIGHT, t("Claro", "Light"), R.drawable.ic_sun),
            modeButton(DARK, t("Oscuro", "Dark"), R.drawable.ic_moon),
            modeButton(AUTO, t("Auto", "Auto"), R.drawable.ic_phone));
        modes.setPadding(dp(5), dp(5), dp(5), dp(5));
        modes.setBackground(shape(SURFACE, 30));
        modes.setElevation(dp(2));
        append(options, modes, 13);

        TextView hint = text(t("El modo oscuro funciona con cualquiera de los 5 colores.",
            "Dark mode works with all five colors."), 13, MUTED, false);
        append(options, hint, 12);
        append(options, sectionHeading(t("Color de la app", "App color")), 27);
        String[] names = themeNames();
        for (int index : THEME_ORDER) append(options, paletteRow(index, names[index]), 11);
        return scroll;
    }

    private TextView sectionHeading(String title) {
        TextView heading = text(title, 17, INK, true);
        heading.setAccessibilityHeading(true);
        return heading;
    }

    private Button modeButton(int mode, String label, int icon) {
        boolean active = appearanceMode == mode;
        int color = active ? Color.WHITE : INK;
        Button choice = button(label, SURFACE, color, () -> {
            if (appearanceMode == mode) return;
            preferences().edit().putInt("appearanceMode", mode).apply();
            recreate();
        });
        choice.setSelected(active);
        choice.setMinHeight(dp(44));
        choice.setTextSize(14);
        choice.setCompoundDrawablesRelative(tintedIcon(icon, color, 17), null, null, null);
        choice.setCompoundDrawablePadding(dp(4));
        choice.setPadding(dp(7), dp(7), dp(7), dp(7));
        style(choice, shape(active ? PRIMARY : SURFACE, 28));
        return choice;
    }

    private View paletteRow(int index, String name) {
        boolean active = index == themeIndex;
        int[] palette = THEMES[index];
        LinearLayout tile = new LinearLayout(this);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(11), dp(10), dp(19), dp(10));
        tile.setElevation(dp(2));
        tile.setSelected(active);
        style(tile, active ? stroke(SURFACE, INK, 40, 3) : shape(SURFACE, 40));
        tile.setContentDescription(name);
        tile.setFocusable(true);
        tile.setOnClickListener(view -> {
            if (index == themeIndex) return;
            preferences().edit().putInt("theme", index).apply();
            recreate();
        });

        ImageView swatch = new ImageView(this);
        GradientDrawable preview = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{palette[3], palette[5]});
        preview.setShape(GradientDrawable.OVAL);
        swatch.setBackground(preview);
        swatch.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        if (active) {
            swatch.setImageResource(R.drawable.ic_check);
            swatch.setColorFilter(Color.WHITE);
            swatch.setPadding(dp(13), dp(13), dp(13), dp(13));
        }
        swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams swatchSize = new LinearLayout.LayoutParams(dp(48), dp(48));
        swatchSize.rightMargin = dp(13);
        tile.addView(swatch, swatchSize);

        TextView label = text(name, 18, INK, true);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        for (int tone = 3; tone < palette.length; tone++) {
            View dot = new View(this);
            dot.setBackground(shape(palette[tone], 8));
            LinearLayout.LayoutParams marker = new LinearLayout.LayoutParams(dp(13), dp(13));
            marker.leftMargin = dp(5);
            tile.addView(dot, marker);
        }
        return tile;
    }

    private void chooseLanguage() {
        Dialog dialog = new Dialog(this);
        LinearLayout content = modalContent(R.drawable.ic_translate, PRIMARY, Color.WHITE,
            t("Idioma", "Language"), t("Elige el idioma de la app", "Choose the app language"));
        append(content, languageChoice(dialog, "Español", false), 19);
        append(content, languageChoice(dialog, "English", true), 11);
        Button cancel = modalButton(t("Cancelar", "Cancel"), SURFACE, MUTED, dialog::dismiss);
        append(content, cancel, 12);
        showModal(dialog, content);
    }

    private View languageChoice(Dialog dialog, String label, boolean value) {
        boolean active = english == value;
        FrameLayout option = new FrameLayout(this);
        option.setSelected(active);
        Button choice = modalButton(label, active ? PRIMARY : SURFACE, active ? Color.WHITE : INK, () -> {
            dialog.dismiss();
            if (english == value) return;
            preferences().edit().putBoolean("english", value).apply();
            browser.stopLoading();
            browser.clearHistory();
            recreate();
        });
        choice.setSelected(active);
        choice.setMinHeight(dp(51));
        if (active) choice.setPadding(dp(34), dp(8), dp(34), dp(8));
        else style(choice, outline(28));
        option.addView(choice, new FrameLayout.LayoutParams(-1, -2));
        if (active) {
            ImageView check = new ImageView(this);
            check.setImageResource(R.drawable.ic_check);
            check.setColorFilter(ACCENT);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams placement = new FrameLayout.LayoutParams(dp(19), dp(19),
                Gravity.CENTER_VERTICAL | Gravity.END);
            placement.setMarginEnd(dp(19));
            option.addView(check, placement);
        }
        return option;
    }

    private SharedPreferences preferences() { return AppLanguage.preferences(this); }

    private String t(String spanish, String translated) { return english ? translated : spanish; }

    private String tagline() {
        return t("Tus precios bajo la lupa", "Keep an eye on prices");
    }

    private View heading(String title, String subtitle, int artwork, int textSize) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(artwork);
        icon.setBackground(shape(0x36ffffff, 12));
        icon.setClipToOutline(true);
        if (artwork == R.drawable.lupa_neon) icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        else {
            icon.setColorFilter(Color.WHITE);
            icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        }
        int size = artwork == R.drawable.lupa_neon ? 46 : 37;
        LinearLayout.LayoutParams emblem = new LinearLayout.LayoutParams(dp(size), dp(size));
        emblem.rightMargin = dp(11);
        line.addView(icon, emblem);
        TextView name = text(title, textSize, Color.WHITE, true);
        name.setAccessibilityHeading(true);
        if (artwork == R.drawable.ic_search) {
            line.addView(name);
            TextView hint = text(subtitle, 12, 0xffedfcff, false);
            if (themeIndex == 2 || themeIndex == 4) hint.setShadowLayer(dp(3), 0, dp(1), 0xee101020);
            hint.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            LinearLayout.LayoutParams hintSize = new LinearLayout.LayoutParams(0, -2, 1);
            hintSize.leftMargin = dp(8);
            line.addView(hint, hintSize);
        } else {
            LinearLayout words = column();
            append(words, name, 0);
            if (!subtitle.isEmpty()) append(words, text(subtitle, 14, Color.WHITE, false), 0);
            line.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return line;
    }

    private GradientDrawable gradient(int radius) {
        int[] colors = THEMES[themeIndex];
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{colors[3], colors[4], colors[5]});
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private GradientDrawable bannerBackground() {
        GradientDrawable banner = gradient(0);
        int radius = dp(27);
        banner.setCornerRadii(new float[]{0, 0, 0, 0, radius, radius, radius, radius});
        return banner;
    }

    private GradientDrawable outline(int radius) {
        return stroke(SURFACE, INK, radius, 2);
    }

    private void confirmRemove(PriceStore.Product product) {
        Dialog dialog = new Dialog(this);
        LinearLayout content = modalContent(R.drawable.ic_trash, dark ? 0xff502135 : 0xfffce6ec,
            dark ? 0xffff849b : WARNING, t("¿Estás seguro?", "Are you sure?"),
            t("Se eliminará este producto y todo su historial de precios. Esta acción no se puede deshacer.",
                "This product and its entire price history will be deleted. This action cannot be undone."));
        Button cancel = modalButton(t("Cancelar", "Cancel"), SURFACE, INK, dialog::dismiss);
        style(cancel, outline(28));
        Button delete = modalButton(t("Eliminar", "Delete"), WARNING, Color.WHITE, () -> {
            try (PriceStore store = new PriceStore(this)) { store.remove(product.id()); }
            getSystemService(NotificationManager.class).cancel(Long.toString(product.id()), 1);
            dialog.dismiss();
            render();
        });
        append(content, row(10, cancel, delete), 24);
        showModal(dialog, content);
    }

    private LinearLayout modalContent(int icon, int circle, int iconColor, String title, String message) {
        LinearLayout content = column();
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(22), dp(25), dp(22), dp(22));
        ImageView mark = new ImageView(this);
        mark.setImageResource(icon);
        mark.setColorFilter(iconColor);
        mark.setPadding(dp(22), dp(22), dp(22), dp(22));
        mark.setBackground(shape(circle, 36));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        content.addView(mark, new LinearLayout.LayoutParams(dp(70), dp(70)));
        TextView heading = text(title, 24, INK, true);
        heading.setGravity(Gravity.CENTER);
        heading.setAccessibilityHeading(true);
        append(content, heading, 19);
        if (!message.isEmpty()) {
            TextView description = text(message, 15, MUTED, false);
            description.setGravity(Gravity.CENTER);
            description.setLineSpacing(dp(3), 1f);
            append(content, description, 9);
        }
        return content;
    }

    private Button modalButton(String label, int background, int foreground, Runnable action) {
        Button control = button(label, background, foreground, action);
        control.setTextSize(17);
        control.setMinHeight(dp(48));
        style(control, shape(background, 28));
        return control;
    }

    private void showModal(Dialog dialog, LinearLayout content) {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView container = new ScrollView(this);
        container.setVerticalScrollBarEnabled(false);
        container.setBackground(shape(SURFACE, 32));
        container.setClipToOutline(true);
        container.addView(content);
        dialog.setContentView(container);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0.60f);
        window.setGravity(Gravity.CENTER);
        dialog.show();
        int width = getWindowManager().getCurrentWindowMetrics().getBounds().width();
        window.setLayout(Math.min(dp(420), Math.round(width * 0.88f)), ViewGroup.LayoutParams.WRAP_CONTENT);
    }


    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void append(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private LinearLayout row(View... children) { return row(6, children); }

    private LinearLayout row(int gap, View... children) {
        LinearLayout layout = new LinearLayout(this);
        for (int i = 0; i < children.length; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            if (i < children.length - 1) params.rightMargin = dp(gap);
            layout.addView(children[i], params);
        }
        return layout;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        label.setIncludeFontPadding(false);
        return label;
    }

    private Button button(String label, int background, int foreground, Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setText(label);
        button.setTextSize(13);
        button.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(40));
        button.setMinimumHeight(0);
        button.setIncludeFontPadding(false);
        button.setPadding(dp(4), dp(7), dp(4), dp(7));
        style(button, shape(background, 13));
        button.setTextColor(foreground);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private ImageButton iconButton(int resource, int color, Drawable background, String label, Runnable action) {
        ImageButton icon = new ImageButton(this);
        icon.setStateListAnimator(null);
        icon.setContentDescription(label);
        icon.setPadding(dp(7), dp(7), dp(7), dp(7));
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setImageResource(resource);
        icon.setColorFilter(color);
        style(icon, background);
        icon.setOnClickListener(view -> action.run());
        return icon;
    }

    private void leadingIcon(TextView view, int resource, int color) {
        view.setCompoundDrawablesRelative(tintedIcon(resource, color, 19), null, null, null);
        view.setCompoundDrawablePadding(dp(12));
    }

    private Drawable tintedIcon(int resource, int color, int size) {
        Drawable icon = getDrawable(resource).mutate();
        icon.setTint(color);
        icon.setBounds(0, 0, dp(size), dp(size));
        return icon;
    }

    private void style(View view, Drawable fill) {
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000), fill, null));
    }

    private GradientDrawable stroke(int color, int outline, int radius, int width) {
        GradientDrawable drawable = shape(color, radius);
        drawable.setStroke(dp(width), outline);
        return drawable;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }
}
