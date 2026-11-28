package cl.seguimientoprecio;

import android.content.Context;
import android.graphics.*;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

final class PriceHistoryChart extends View {
    private final List<PriceStore.Reading> readings;
    private final String currency;
    private final DateTimeFormatter date;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String initialLabel;
    private final String dropLabel;
    private final boolean includesInitial;
    private final int accent;
    private final int ink;
    private final int muted;
    private final int border;
    private final float[] positions;
    private final double[] levels;
    private int selected;

    PriceHistoryChart(Context context, List<PriceStore.Reading> readings, String currency,
                      boolean english, boolean includesInitial, int accent, int ink, int muted, int border) {
        super(context);
        this.readings = readings;
        this.currency = currency;
        this.accent = accent;
        this.ink = ink;
        this.muted = muted;
        this.border = border;
        this.includesInitial = includesInitial;
        initialLabel = english ? "Initial" : "Inicial";
        dropLabel = english ? "Price drop" : "Rebaja";
        date = DateTimeFormatter.ofPattern("d MMM", english ? Locale.ENGLISH : PriceStore.CHILE);
        positions = new float[readings.size()];
        levels = new double[readings.size()];

        long firstDay = epoch(0);
        long lastDay = epoch(readings.size() - 1);
        var low = readings.get(0).price();
        var high = low;
        for (PriceStore.Reading reading : readings) {
            low = low.min(reading.price());
            high = high.max(reading.price());
        }
        var spread = high.subtract(low);
        for (int i = 0; i < readings.size(); i++) {
            long day = epoch(i);
            positions[i] = firstDay == lastDay
                ? (readings.size() == 1 ? 0.5f : (float) i / (readings.size() - 1))
                : (float) (day - firstDay) / (lastDay - firstDay);
            levels[i] = spread.signum() == 0 ? 0.5
                : readings.get(i).price().subtract(low).divide(spread, java.math.MathContext.DECIMAL64).doubleValue();
        }
        setFocusable(true);
        setClickable(true);
        select(readings.size() - 1);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float margin = 10 * density;
        float left = margin;
        float right = getWidth() - margin;
        float top = 41 * density;
        float bottom = getHeight() - 47 * density;
        if (left >= right || top >= bottom) return;

        paint.setColor(border);
        paint.setStrokeWidth(density);
        paint.setPathEffect(new DashPathEffect(new float[]{3 * density, 3 * density}, 0));
        for (int row = 0; row < 3; row++) {
            float y = top + (bottom - top) * row / 2;
            canvas.drawLine(0, y, getWidth(), y, paint);
        }
        paint.setPathEffect(null);

        Path trace = new Path();
        trace.moveTo(x(0, left, right), y(0, top, bottom));
        for (int i = 1; i < readings.size(); i++)
            trace.lineTo(x(i, left, right), y(i, top, bottom));

        if (readings.size() > 1) {
            Path area = new Path(trace);
            float base = getHeight() - 27 * density;
            area.lineTo(x(readings.size() - 1, left, right), base);
            area.lineTo(x(0, left, right), base);
            area.close();
            paint.setShader(new LinearGradient(0, top, 0, base, (accent & 0x00ffffff) | 0x40000000,
                accent & 0x00ffffff, Shader.TileMode.CLAMP));
            canvas.drawPath(area, paint);
            paint.setShader(null);
        }

        paint.setColor(accent);
        paint.setStrokeWidth(3 * density);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(trace, paint);
        paint.setStyle(Paint.Style.FILL);
        if (includesInitial) {
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(11 * density);
            paint.setColor(muted);
            float initialY = y(0, top, bottom) + (selected == 0 ? 18 : -16) * density;
            float initialX = Math.min(x(0, left, right), right - paint.measureText(initialLabel));
            canvas.drawText(initialLabel, initialX, initialY, paint);
            paint.setColor(accent);
            canvas.drawCircle(x(0, left, right), y(0, top, bottom), 5 * density, paint);
        }
        paint.setColor(accent);
        canvas.drawCircle(x(selected, left, right), y(selected, top, bottom), 7 * density, paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(x(selected, left, right), y(selected, top, bottom), 4 * density, paint);
        drawPrice(canvas, density, x(selected, left, right), y(selected, top, bottom), left, right);
        drawDates(canvas, density, left, right);
    }

    private void drawPrice(Canvas canvas, float density, float anchorX, float anchorY, float left, float right) {
        String value = MainActivity.money(readings.get(selected).price(), currency);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(13 * density);
        float padding = 7 * density;
        float width = paint.measureText(value) + padding * 2;
        float boxX = Math.max(left, Math.min(anchorX - width / 2, right - width));
        float base = anchorY - 14 * density;
        float radius = 13 * density;
        paint.setColor(ink);
        canvas.drawRoundRect(boxX, base - 22 * density, boxX + width, base, radius, radius, paint);
        paint.setColor(Color.WHITE);
        canvas.drawText(value, boxX + padding, base - 6 * density, paint);
    }

    private void drawDates(Canvas canvas, float density, float left, float right) {
        paint.setColor(muted);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(11 * density);
        float baseline = getHeight() - 8 * density;
        int last = readings.size() - 1;
        float nextSpace = 0;
        String lastLabel = date.format(LocalDate.ofEpochDay(epoch(last)));
        float lastX = getWidth() - paint.measureText(lastLabel);
        for (int slot = 0; slot < 4; slot++) {
            int i = last * slot / 3;
            if (slot > 0 && epoch(i) == epoch(last * (slot - 1) / 3) && slot < 3) continue;
            if (slot == 3 && epoch(0) == epoch(last)) break;
            if (slot < 3 && i > 0 && epoch(i) == epoch(last)) continue;
            String label = date.format(LocalDate.ofEpochDay(epoch(i)));
            float start = i == 0 ? 0 : i == last ? lastX : x(i, left, right) - paint.measureText(label) / 2;
            if (start < nextSpace || (i < last && start + paint.measureText(label) > lastX - 7 * density)) continue;
            canvas.drawText(label, start, baseline, paint);
            nextSpace = start + paint.measureText(label) + 8 * density;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (event.getAction() == MotionEvent.ACTION_UP) {
            float density = getResources().getDisplayMetrics().density;
            float margin = 10 * density;
            int nearest = selected;
            float best = Float.POSITIVE_INFINITY;
            for (int i = 0; i < readings.size(); i++) {
                float dx = x(i, margin, getWidth() - margin) - event.getX();
                float dy = y(i, 41 * density, getHeight() - 47 * density) - event.getY();
                float distance = dx * dx + dy * dy * 0.15f;
                if (distance < best || (distance == best && i > nearest)) {
                    best = distance;
                    nearest = i;
                }
            }
            select(nearest);
            performClick();
            announceForAccessibility(getContentDescription());
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override public boolean onKeyDown(int key, KeyEvent event) {
        if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
            int step = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
            select(Math.max(0, Math.min(selected + step, readings.size() - 1)));
            announceForAccessibility(getContentDescription());
            return true;
        }
        return super.onKeyDown(key, event);
    }

    private void select(int index) {
        selected = index;
        PriceStore.Reading reading = readings.get(index);
        String detail = date.format(LocalDate.parse(reading.day())) + " · " + MainActivity.money(reading.price(), currency);
        if (reading.alert()) detail += " · " + dropLabel;
        setContentDescription(detail);
        invalidate();
    }

    private long epoch(int index) {
        return LocalDate.parse(readings.get(index).day()).toEpochDay();
    }

    private float x(int index, float left, float right) { return left + positions[index] * (right - left); }

    private float y(int index, float top, float bottom) { return bottom - (float) levels[index] * (bottom - top); }
}
