package com.browsez.browser;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

/**
 * Google Play Store style circular-ring loader for BOTH Page Loading & Active Downloads.
 * - IDLE: Center icon at 1.0x, no ring.
 * - PENDING: Center icon scales to 0.72x; smooth rotating indeterminate arc spins around it.
 * - PROGRESS (0..100): Center icon at 0.72x; determinate 0..360 deg rounded circular sweep.
 * - COMPLETE: Full emerald/accent ring pulse + icon bounces back to 1.0x.
 */
public final class PlayRingLoaderView extends View {

    public static final int STATE_IDLE = 0;
    public static final int STATE_PENDING = 1;
    public static final int STATE_PROGRESS = 2;
    public static final int STATE_COMPLETE = 3;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();

    private Drawable iconDrawable;
    private int iconTint = Color.WHITE;
    private int ringColor = Color.parseColor("#38BDF8");
    private int completeColor = Color.parseColor("#10B981");
    private int trackColor = Color.argb(42, 255, 255, 255);

    private int state = STATE_IDLE;
    private float targetProgress = 0f;
    private float displayProgress = 0f;
    private float spinAngle = 0f;
    private float pulsePhase = 0f;

    private ValueAnimator spinAnimator;

    public PlayRingLoaderView(Context ctx) {
        super(ctx);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setColor(trackColor);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        ringPaint.setColor(ringColor);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    public void setIconRes(int resId) {
        Drawable d = ContextCompat.getDrawable(getContext(), resId);
        if (d != null) {
            iconDrawable = DrawableCompat.wrap(d.mutate());
            DrawableCompat.setTint(iconDrawable, iconTint);
        }
        invalidate();
    }

    public void setColors(int iconColor, int activeRingColor, int bgTrackColor) {
        this.iconTint = iconColor;
        this.ringColor = activeRingColor;
        this.trackColor = bgTrackColor;
        if (iconDrawable != null) {
            DrawableCompat.setTint(iconDrawable, iconTint);
        }
        trackPaint.setColor(trackColor);
        ringPaint.setColor(state == STATE_COMPLETE ? completeColor : ringColor);
        invalidate();
    }

    public void setIdle() {
        state = STATE_IDLE;
        targetProgress = 0f;
        displayProgress = 0f;
        stopSpin();
        invalidate();
    }

    public void setPending() {
        state = STATE_PENDING;
        ensureSpin();
        invalidate();
    }

    public void setProgress(int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        if (clamped <= 2) {
            setPending();
            return;
        }
        state = STATE_PROGRESS;
        targetProgress = clamped;
        ensureSpin();
        invalidate();
    }

    public void setComplete() {
        state = STATE_COMPLETE;
        targetProgress = 100f;
        displayProgress = 100f;
        pulsePhase = 0f;
        ensureSpin();
        invalidate();
    }

    public int getLoaderState() {
        return state;
    }

    private void ensureSpin() {
        if (spinAnimator != null && spinAnimator.isRunning()) return;
        spinAnimator = ValueAnimator.ofFloat(0f, 360f);
        spinAnimator.setDuration(900L);
        spinAnimator.setRepeatCount(ValueAnimator.INFINITE);
        spinAnimator.setInterpolator(new LinearInterpolator());
        spinAnimator.addUpdateListener(a -> {
            spinAngle = (float) a.getAnimatedValue();
            if (state == STATE_PROGRESS) {
                displayProgress += (targetProgress - displayProgress) * 0.22f;
                if (Math.abs(targetProgress - displayProgress) < 0.4f) {
                    displayProgress = targetProgress;
                }
            } else if (state == STATE_COMPLETE) {
                pulsePhase += 0.08f;
                if (pulsePhase >= 1f) {
                    setIdle();
                    return;
                }
            }
            invalidate();
        });
        spinAnimator.start();
    }

    private void stopSpin() {
        if (spinAnimator != null) {
            spinAnimator.cancel();
            spinAnimator = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopSpin();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        int size = Math.min(w, h);
        float stroke = Math.max(dp(2.2f), size * 0.075f);
        trackPaint.setStrokeWidth(stroke);
        ringPaint.setStrokeWidth(stroke);

        float pad = stroke * 0.7f + dp(1.5f);
        float left = (w - size) * 0.5f + pad;
        float top = (h - size) * 0.5f + pad;
        float right = (w + size) * 0.5f - pad;
        float bottom = (h + size) * 0.5f - pad;
        arcRect.set(left, top, right, bottom);

        float iconScale = (state == STATE_PENDING || state == STATE_PROGRESS) ? 0.66f : 1.0f;
        if (state == STATE_COMPLETE) {
            iconScale = 0.85f + 0.18f * (float) Math.sin(pulsePhase * Math.PI);
        }

        if (state == STATE_PENDING) {
            canvas.drawOval(arcRect, trackPaint);
            ringPaint.setColor(ringColor);
            ringPaint.setAlpha(255);
            float sweep = 75f + 45f * (float) Math.sin(Math.toRadians(spinAngle * 2f));
            canvas.drawArc(arcRect, spinAngle - 90f, sweep, false, ringPaint);
        } else if (state == STATE_PROGRESS) {
            canvas.drawOval(arcRect, trackPaint);
            ringPaint.setColor(ringColor);
            ringPaint.setAlpha(255);
            float sweep = Math.max(12f, (displayProgress / 100f) * 360f);
            canvas.drawArc(arcRect, -90f, sweep, false, ringPaint);
        } else if (state == STATE_COMPLETE) {
            ringPaint.setColor(completeColor);
            ringPaint.setAlpha((int) ((1f - pulsePhase) * 255f));
            canvas.drawOval(arcRect, ringPaint);
        }

        if (iconDrawable != null) {
            int baseIconSize = (int) (size * 0.56f * iconScale);
            int half = baseIconSize / 2;
            int cx = w / 2;
            int cy = h / 2;
            iconDrawable.setBounds(cx - half, cy - half, cx + half, cy + half);
            iconDrawable.draw(canvas);
        }
    }
}
