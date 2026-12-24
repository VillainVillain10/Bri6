package com.browsez.browser;

import android.content.Context;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * GPU-only 60/120 Hz spring & motion engine for BrowseZ v1.1.0.
 * Automatically adapts to Performance Tier (Auto / Ultra / Balanced),
 * Animation Speed setting (smooth / fast / off), and Android Reduce Motion.
 */
public final class MotionEngine {

    private static final DecelerateInterpolator DECEL = new DecelerateInterpolator(2.0f);
    private static final OvershootInterpolator SPRING = new OvershootInterpolator(1.18f);

    private MotionEngine() {}

    public static boolean isReduced(Context ctx, Prefs prefs) {
        if (ctx == null || prefs == null) return false;
        String speed = prefs.getAnimSpeed();
        if ("off".equals(speed)) return true;
                try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
            return scale <= 0.05f;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static long duration(Context ctx, Prefs prefs, long baseMs) {
        if (isReduced(ctx, prefs)) return 0L;
        String speed = prefs.getAnimSpeed();
        if ("fast".equals(speed)) return Math.max(80L, Math.round(baseMs * 0.62f));
        return baseMs;
    }

    public static void animateSheetIn(View sheet, Context ctx, Prefs prefs) {
        if (sheet == null) return;
        long d = duration(ctx, prefs, 240L);
        if (d <= 0L) {
            sheet.setAlpha(1f);
            sheet.setTranslationY(0f);
            return;
        }
        sheet.setAlpha(0f);
        sheet.setTranslationY(UiDrawables.dp(ctx, 28));
        sheet.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(d)
                .setInterpolator(DECEL)
                .start();
    }

    public static void animatePopIn(View v, Context ctx, Prefs prefs) {
        if (v == null) return;
        long d = duration(ctx, prefs, 220L);
        if (d <= 0L) {
            v.setAlpha(1f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        v.setAlpha(0f);
        v.setScaleX(0.84f);
        v.setScaleY(0.84f);
        v.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(d)
                .setInterpolator(SPRING)
                .start();
    }

    public static void animatePress(View v, Context ctx, Prefs prefs) {
        if (v == null || isReduced(ctx, prefs)) return;
        long d = duration(ctx, prefs, 110L);
        v.animate().cancel();
        v.animate()
                .scaleX(0.93f)
                .scaleY(0.93f)
                .setDuration(d)
                .setInterpolator(DECEL)
                .withEndAction(() -> v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(d + 30L)
                        .setInterpolator(SPRING)
                        .start())
                .start();
    }

    public static void animateCrossfade(View v, Context ctx, Prefs prefs) {
        if (v == null) return;
        long d = duration(ctx, prefs, 160L);
        if (d <= 0L) {
            v.setAlpha(1f);
            return;
        }
        v.setAlpha(0.15f);
        v.animate().alpha(1f).setDuration(d).setInterpolator(DECEL).start();
    }
}
