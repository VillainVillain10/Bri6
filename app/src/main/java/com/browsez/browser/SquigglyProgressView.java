package com.browsez.browser;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * Ultra-smooth 60fps Android 13-16 Media-Player Squiggly Horizontal Progress Wave
 * with exponential ease-out interpolation, glowing front arrow tip (▸), and color-coded states:
 * - ACTIVE: Cyan -> Indigo (#38BDF8 -> #6366F1)
 * - PAUSED: Amber (#F59E0B)
 * - ERROR / FAILED: Crimson Red (#F43F5E)
 * - COMPLETE: Flattens to Emerald (#10B981)
 */
public class SquigglyProgressView extends View {

    public static final int STATE_ACTIVE = 0;
    public static final int STATE_PAUSED = 1;
    public static final int STATE_COMPLETE = 2;
    public static final int STATE_ERROR = 3;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();
    private final Path arrowPath = new Path();

    private float targetProgress = 0f;
    private float displayProgress = 0f;
    private float wavePhase = 0f;
    private float waveAmp = 1f;
    private int state = STATE_ACTIVE;
    private boolean compact = false;
    private long lastFrameMs = 0L;
    private int lastW = 0;

    public SquigglyProgressView(Context ctx) {
        this(ctx, false);
    }

    public SquigglyProgressView(Context ctx, boolean compact) {
        super(ctx);
        this.compact = compact;
        float d = ctx.getResources().getDisplayMetrics().density;

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeWidth((compact ? 2.2f : 2.8f) * d);
        trackPaint.setColor(0x3094A3B8);

        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);
        wavePaint.setStrokeWidth((compact ? 2.8f : 3.4f) * d);

        arrowPaint.setStyle(Paint.Style.FILL);
        arrowPaint.setColor(0xFF38BDF8);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    public void setCompactMode(boolean compact) {
        this.compact = compact;
        float d = getResources().getDisplayMetrics().density;
        trackPaint.setStrokeWidth((compact ? 2.2f : 2.8f) * d);
        wavePaint.setStrokeWidth((compact ? 2.8f : 3.4f) * d);
        postInvalidateOnAnimation();
    }

    public void setProgressPercent(int pct, boolean active) {
        this.targetProgress = Math.max(0f, Math.min(100f, pct));
        if (!active && pct >= 100) {
            this.state = STATE_COMPLETE;
        } else if (active) {
            this.state = STATE_ACTIVE;
        } else {
            this.state = STATE_PAUSED;
        }
        postInvalidateOnAnimation();
    }

    public void setProgress(float pct) {
        this.targetProgress = Math.max(0f, Math.min(100f, pct));
        if (this.targetProgress >= 100f && state != STATE_ERROR) {
            state = STATE_COMPLETE;
        }
        postInvalidateOnAnimation();
    }

    public void setState(int newState) {
        this.state = newState;
        postInvalidateOnAnimation();
    }

    public void setError(boolean isError) {
        this.state = isError ? STATE_ERROR : STATE_ACTIVE;
        postInvalidateOnAnimation();
    }

    public void reset() {
        this.targetProgress = 0f;
        this.displayProgress = 0f;
        this.waveAmp = 1f;
        this.state = STATE_ACTIVE;
        this.lastFrameMs = 0L;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = SystemClock.uptimeMillis();
        float dt = (lastFrameMs == 0L) ? 16f : Math.min(50f, Math.max(1f, now - lastFrameMs));
        lastFrameMs = now;

        // Frame-rate independent exponential ease-out interpolation (zero choppy jumps!)
        float lerp = 1f - (float) Math.exp(-dt * 0.015);
        displayProgress += (targetProgress - displayProgress) * lerp;
        if (Math.abs(targetProgress - displayProgress) < 0.2f) displayProgress = targetProgress;

        float targetAmp = (state == STATE_ACTIVE) ? 1f : 0f;
        waveAmp += (targetAmp - waveAmp) * (1f - (float) Math.exp(-dt * 0.012));

        if (state == STATE_ACTIVE) {
            wavePhase += dt * 0.0085f;
        }

        float d = getResources().getDisplayMetrics().density;
        float pad = (compact ? 4f : 7f) * d;
        float cy = h * 0.5f;
        float fillX = pad + (w - pad * 2f) * Math.max(0f, Math.min(1f, displayProgress / 100f));

        // 1. Flat remaining track
        c.drawLine(pad, cy, w - pad, cy, trackPaint);

        // 2. Color-coded stroke shader
        if (state == STATE_ERROR) {
            wavePaint.setShader(null);
            wavePaint.setColor(0xFFF43F5E);
            arrowPaint.setColor(0xFFFB7185);
        } else if (state == STATE_PAUSED) {
            wavePaint.setShader(null);
            wavePaint.setColor(0xFFF59E0B);
            arrowPaint.setColor(0xFFFBBF24);
        } else if (state == STATE_COMPLETE) {
            wavePaint.setShader(null);
            wavePaint.setColor(0xFF10B981);
            arrowPaint.setColor(0xFF34D399);
        } else {
            if (lastW != w || wavePaint.getShader() == null) {
                lastW = w;
                wavePaint.setShader(new LinearGradient(
                        0, 0, w, 0,
                        new int[]{0xFF38BDF8, 0xFF6366F1, 0xFF38BDF8},
                        null, Shader.TileMode.CLAMP));
            }
            arrowPaint.setColor(0xFF7DD3FC);
        }

        // 3. Flowing squiggly sine wave
        float ampPx = (compact ? 2.6f : 3.6f) * d * waveAmp;
        float freq = (compact ? 0.24f : 0.19f) / Math.max(0.5f, d);
        if (fillX > pad) {
            wavePath.reset();
            boolean first = true;
            for (float x = pad; x <= fillX; x += 2.2f * d) {
                float y = cy + (float) Math.sin((x - pad) * freq - wavePhase) * ampPx;
                if (first) { wavePath.moveTo(x, y); first = false; }
                else wavePath.lineTo(x, y);
            }
            wavePath.lineTo(fillX, cy);
            c.drawPath(wavePath, wavePaint);
        }

        // 4. Glowing Forward Arrow Tip (▸)
        float tipY = cy + (float) Math.sin((fillX - pad) * freq - wavePhase) * ampPx * 0.45f;
        float aSize = (compact ? 3.8f : 4.8f) * d;
        arrowPath.reset();
        arrowPath.moveTo(fillX - aSize * 0.8f, tipY - aSize * 0.78f);
        arrowPath.lineTo(fillX + aSize * 1.1f, tipY);
        arrowPath.lineTo(fillX - aSize * 0.8f, tipY + aSize * 0.78f);
        arrowPath.close();
        c.drawPath(arrowPath, arrowPaint);

        // Keep animating smoothly while active or still easing
        boolean needsNext = (state == STATE_ACTIVE)
                || Math.abs(targetProgress - displayProgress) >= 0.2f
                || Math.abs(targetAmp - waveAmp) >= 0.02f;
        if (needsNext && getWindowVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }
}
