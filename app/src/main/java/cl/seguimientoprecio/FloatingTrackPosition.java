package cl.seguimientoprecio;

import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

final class FloatingTrackPosition {
    private final SharedPreferences preferences;
    private final View area;
    private final View button;
    private final int inset;
    private final int slop;
    private float horizontal;
    private float vertical;
    private float downX;
    private float downY;
    private float startLeft;
    private float startTop;
    private boolean moved;
    private boolean interrupted;

    FloatingTrackPosition(SharedPreferences preferences, View area, View button, int inset) {
        this.preferences = preferences;
        this.area = area;
        this.button = button;
        this.inset = inset;
        slop = ViewConfiguration.get(button.getContext()).getScaledTouchSlop();
        horizontal = preferences.getFloat("trackButtonX", -1);
        vertical = preferences.getFloat("trackButtonY", -1);
        button.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> position());
        area.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> position());
        button.setOnTouchListener(this::touch);
    }

    private boolean touch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                startLeft = button.getX();
                startTop = button.getY();
                moved = false;
                interrupted = false;
                button.setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (interrupted) return true;
                float dx = event.getRawX() - downX;
                float dy = event.getRawY() - downY;
                if (!moved && Math.hypot(dx, dy) > slop) {
                    moved = true;
                    button.setPressed(false);
                }
                if (moved) {
                    horizontal = fraction(startLeft + dx, area.getWidth(), button.getWidth(), inset);
                    vertical = fraction(startTop + dy, area.getHeight(), button.getHeight(), inset);
                    position();
                }
                return true;
            case MotionEvent.ACTION_UP:
                button.setPressed(false);
                if (interrupted) return true;
                if (moved) {
                    preferences.edit().putFloat("trackButtonX", horizontal).putFloat("trackButtonY", vertical).apply();
                } else {
                    view.performClick();
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                interrupted = true;
                button.setPressed(false);
                horizontal = preferences.getFloat("trackButtonX", -1);
                vertical = preferences.getFloat("trackButtonY", -1);
                position();
                return true;
            default:
                return true;
        }
    }

    private void position() {
        if (area.getWidth() <= 0 || area.getHeight() <= 0 || button.getWidth() <= 0) return;
        float x = horizontal < 0 ? button.getLeft() : coordinate(horizontal, area.getWidth(), button.getWidth(), inset);
        float y = vertical < 0 ? button.getTop() : coordinate(vertical, area.getHeight(), button.getHeight(), inset);
        button.setTranslationX(x - button.getLeft());
        button.setTranslationY(y - button.getTop());
    }

    static float fraction(float position, int extent, int size, int inset) {
        int span = extent - size - inset * 2;
        return span <= 0 ? 0 : clamp((position - inset) / span);
    }

    static float coordinate(float fraction, int extent, int size, int inset) {
        return Math.min(inset, Math.max(0, extent - size))
            + clamp(fraction) * Math.max(0, extent - size - inset * 2);
    }

    private static float clamp(float value) { return Math.max(0, Math.min(1, value)); }
}
