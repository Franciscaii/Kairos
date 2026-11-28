package cl.seguimientoprecio;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import java.io.IOException;
import java.util.concurrent.*;

public final class PriceJob extends JobService {
    private static final int JOB_ID = 101;
    private static final String CHANNEL = "price_drops";
    static final ExecutorService TRACKING = Executors.newSingleThreadExecutor();
    static final ExecutorService LOOKUP = Executors.newSingleThreadExecutor();
    record Review(int completed, int total, int failed) {}
    private Future<?> work;

    static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB_ID) == null) {
            scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, PriceJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setPeriodic(TimeUnit.HOURS.toMillis(6))
                .build());
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        work = TRACKING.submit(() -> {
            try { refresh(getApplicationContext(), false, progress -> {}); }
            finally { if (!Thread.currentThread().isInterrupted()) jobFinished(params, false); }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (work != null) work.cancel(true);
        return true;
    }

    static Review refresh(Context context, boolean manual, java.util.function.Consumer<Review> report) {
        int failed = 0;
        int completed = 0;
        try (PriceStore store = new PriceStore(context)) {
            String today = PriceStore.today();
            var due = store.products();
            if (!manual) due.removeIf(product -> product.day().equals(today) && product.error() == null);
            for (PriceStore.Product product : due) {
                if (Thread.currentThread().isInterrupted()) break;
                try {
                    PriceReader.Quote quote = BrowserPricePage.lookup(context, product.url(), null);
                    if (Thread.currentThread().isInterrupted()) break;
                    if (!product.currency().equals(quote.currency()))
                        throw new IOException("La tienda cambió la moneda del producto.");
                    if (!PriceReader.sameProduct(product.url(), product.sku(), product.name(), quote))
                        throw new IOException("La página cambió de producto o de variante.");
                    if (store.record(product, quote.price(), quote.image())) notifyDrop(context, product, quote);
                } catch (IOException e) {
                    if (Thread.currentThread().isInterrupted()) break;
                    store.error(product.id(), PriceReader.errorMessage(e));
                    failed++;
                }
                report.accept(new Review(++completed, due.size(), failed));
            }
            return new Review(completed, due.size(), failed);
        }
    }

    static void configureNotifications(Context context) {
        NotificationChannel channel = new NotificationChannel(CHANNEL,
            AppLanguage.english(context) ? "Price drops" : "Rebajas de precio", NotificationManager.IMPORTANCE_DEFAULT);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    private static void notifyDrop(Context context, PriceStore.Product product, PriceReader.Quote quote) {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        configureNotifications(context);
        Intent open = new Intent(context, MainActivity.class).putExtra("product", product.id())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, (int) product.id(), open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String detail = product.name() + " · " + PriceStore.money(quote.price(), product.currency());
        Notification notification = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle((AppLanguage.english(context) ? "Price drop · " : "Rebaja del ")
                + PriceStore.percent(product.initial(), quote.price()))
            .setContentText(detail).setStyle(new Notification.BigTextStyle().bigText(detail))
            .setContentIntent(pending).setAutoCancel(true).build();
        context.getSystemService(NotificationManager.class).notify(Long.toString(product.id()), 1, notification);
    }
}