package cl.seguimientoprecio;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

final class ProductImages {
    private static final ExecutorService FETCH = Executors.newFixedThreadPool(2);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(48);

    static void load(String address, ImageView view) {
        if (address.isEmpty()) return;
        Bitmap cached = CACHE.get(address);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        var target = new java.lang.ref.WeakReference<>(view);
        FETCH.execute(() -> {
            if (target.get() == null) return;
            Bitmap bitmap = CACHE.get(address);
            if (bitmap == null) bitmap = read(address);
            if (bitmap == null) return;
            CACHE.put(address, bitmap);
            Bitmap result = bitmap;
            ImageView image = target.get();
            if (image != null) image.post(() -> image.setImageBitmap(result));
        });
    }

    private static Bitmap read(String address) {
        HttpsURLConnection connection = null;
        try {
            URL url = URI.create(PriceReader.normalize(address)).toURL();
            for (InetAddress ip : InetAddress.getAllByName(url.getHost())) {
                if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                        || ip.isSiteLocalAddress() || ip.isMulticastAddress()) return null;
            }
            connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            if (connection.getResponseCode() != 200) return null;
            try (InputStream stream = connection.getInputStream()) {
                byte[] bytes = stream.readNBytes(2_000_001);
                if (bytes.length > 2_000_000) return null;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                if (options.outWidth <= 0 || options.outHeight <= 0) return null;
                options.inSampleSize = 1;
                while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 256)
                    options.inSampleSize *= 2;
                options.inJustDecodeBounds = false;
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            }
        } catch (IOException | IllegalArgumentException e) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
