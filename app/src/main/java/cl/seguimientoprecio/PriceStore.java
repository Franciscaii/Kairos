package cl.seguimientoprecio;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.math.*;
import java.text.NumberFormat;
import java.time.*;
import java.util.*;

final class PriceStore extends SQLiteOpenHelper {
    static final Locale CHILE = Locale.forLanguageTag("es-CL");
    record Product(long id, String url, String name, String currency, String sku,
                   BigDecimal initial, BigDecimal current, String day, String error, String image) {}
    record Reading(String day, BigDecimal price, boolean alert) {}

    PriceStore(Context context) { super(context, "prices.db", null, 2); }

    @Override public void onConfigure(SQLiteDatabase db) { db.setForeignKeyConstraintsEnabled(true); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE product(id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT UNIQUE NOT NULL,"
            + " name TEXT NOT NULL, currency TEXT NOT NULL, sku TEXT NOT NULL, initial TEXT NOT NULL,"
            + " current TEXT NOT NULL, day TEXT NOT NULL, error TEXT, image TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE TABLE reading(id INTEGER PRIMARY KEY AUTOINCREMENT, product_id INTEGER NOT NULL"
            + " REFERENCES product(id) ON DELETE CASCADE, day TEXT NOT NULL, price TEXT NOT NULL, alert INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX reading_product ON reading(product_id, id)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE product ADD COLUMN image TEXT NOT NULL DEFAULT ''");
    }

    static String today() { return LocalDate.now(ZoneId.of("America/Santiago")).toString(); }

    long add(PriceReader.Quote quote) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if (containsLink(quote.url())) return -1;
            ContentValues row = new ContentValues();
            row.put("url", quote.url());
            row.put("name", quote.name());
            row.put("currency", quote.currency());
            row.put("sku", quote.sku());
            row.put("image", quote.image());
            row.put("initial", quote.price().toPlainString());
            row.put("current", quote.price().toPlainString());
            String day = today();
            row.put("day", day);
            long id = db.insertWithOnConflict("product", null, row, SQLiteDatabase.CONFLICT_IGNORE);
            if (id != -1) insertReading(db, id, day, quote.price(), false);
            db.setTransactionSuccessful();
            return id;
        } finally { db.endTransaction(); }
    }

    boolean containsLink(String address) {
        String key = PriceReader.productKey(address);
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT url FROM product", null)) {
            while (rows.moveToNext()) {
                if (key.equals(PriceReader.productKey(rows.getString(0)))) return true;
            }
        }
        return false;
    }

    List<Product> products() {
        List<Product> result = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id,url,name,currency,sku,initial,current,day,error,image FROM product ORDER BY id DESC", null)) {
            while (rows.moveToNext()) result.add(new Product(rows.getLong(0), rows.getString(1),
                rows.getString(2), rows.getString(3), rows.getString(4), new BigDecimal(rows.getString(5)),
                new BigDecimal(rows.getString(6)), rows.getString(7), rows.getString(8), rows.getString(9)));
        }
        return result;
    }

    List<Reading> history(long id) {
        List<Reading> result = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT day,price,alert FROM reading WHERE product_id=? ORDER BY id DESC", args(id))) {
            while (rows.moveToNext()) result.add(new Reading(rows.getString(0),
                new BigDecimal(rows.getString(1)), rows.getInt(2) == 1));
        }
        return result;
    }

    boolean record(Product product, BigDecimal price, String image) {
        SQLiteDatabase db = getWritableDatabase();
        String day = today();
        boolean changed = price.compareTo(product.current()) != 0;
        boolean alert = price.compareTo(product.initial()) < 0 && price.compareTo(product.current()) < 0;
        db.beginTransaction();
        try {
            ContentValues row = new ContentValues();
            row.put("day", day);
            row.put("current", price.toPlainString());
            row.putNull("error");
            if (!image.isEmpty()) row.put("image", image);
            int updated = db.update("product", row, "id=?", args(product.id()));
            if (updated != 0 && (!day.equals(product.day()) || changed))
                insertReading(db, product.id(), day, price, alert);
            db.setTransactionSuccessful();
            return updated != 0 && alert;
        } finally { db.endTransaction(); }
    }

    private void insertReading(SQLiteDatabase db, long id, String day, BigDecimal price, boolean alert) {
        ContentValues row = new ContentValues();
        row.put("product_id", id);
        row.put("day", day);
        row.put("price", price.toPlainString());
        row.put("alert", alert ? 1 : 0);
        db.insertOrThrow("reading", null, row);
    }

    void saveMissingImage(long id, String image) {
        ContentValues row = new ContentValues();
        row.put("image", image);
        getWritableDatabase().update("product", row, "id=? AND image=''", args(id));
    }

    void error(long id, String message) {
        ContentValues row = new ContentValues();
        row.put("error", message);
        getWritableDatabase().update("product", row, "id=?", args(id));
    }

    void remove(long id) { getWritableDatabase().delete("product", "id=?", args(id)); }

    private static String[] args(long id) { return new String[]{Long.toString(id)}; }

    static String money(BigDecimal price, String currency) {
        NumberFormat format = NumberFormat.getNumberInstance(CHILE);
        format.setMaximumFractionDigits(Math.max(0, price.stripTrailingZeros().scale()));
        return currency + " " + format.format(price);
    }

    static String percent(BigDecimal initial, BigDecimal price) {
        BigDecimal difference = initial.subtract(price);
        BigDecimal percentage = difference.movePointRight(2).divide(initial, 2, RoundingMode.HALF_UP);
        if (percentage.signum() == 0 && difference.signum() > 0) return "<0,01 %";
        return NumberFormat.getNumberInstance(CHILE).format(percentage) + " %";
    }
}