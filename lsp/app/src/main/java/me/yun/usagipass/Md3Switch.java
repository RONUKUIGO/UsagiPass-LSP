package me.yun.usagipass;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * Material 3 Switch（自绘，无第三方依赖）。
 * 规格：轨道 52×32dp、圆角 16dp；滑块选中 24dp / 未选 16dp；
 * 选中态 track=primary、thumb=on-primary；未选 track=surface-container-highest + outline、thumb=outline。
 */
class Md3Switch extends View {

    interface OnCheckedChangeListener {
        void onCheckedChanged(Md3Switch v, boolean checked);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF outlineRect = new RectF();
    private final PathInterpolator easing = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private boolean checked;
    private float fraction;          // 0 = 关，1 = 开
    private ValueAnimator anim;
    private OnCheckedChangeListener listener;

    private int colorPrimary, onPrimary, trackOff, outline, thumbOff;

    Md3Switch(Context ctx) {
        super(ctx);
        init(ctx);
    }

    Md3Switch(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        init(ctx);
    }

    private void init(Context ctx) {
        Md3 t = new Md3(ctx);
        colorPrimary = t.primary;
        onPrimary = t.onPrimary;
        trackOff = t.surfaceContainerHighest;
        outline = t.outline;
        thumbOff = t.outline;
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(Md3.dp(ctx, 2));
        setClickable(true);
        setFocusable(true);
        setMinimumHeight(ceilDp(ctx, 48));
        setMinimumWidth(ceilDp(ctx, 52));
    }

    private static int ceilDp(Context ctx, float dp) {
        return (int) Math.ceil(Md3.dp(ctx, dp) - 1e-4f);
    }

    void setOnCheckedChangeListener(OnCheckedChangeListener l) {
        listener = l;
    }

    boolean isChecked() {
        return checked;
    }

    void setChecked(boolean value) {
        setChecked(value, false);
    }

    void setChecked(boolean value, boolean animate) {
        if (checked == value) {
            if (!animate && anim != null) {
                anim.cancel();
                anim = null;
                fraction = value ? 1f : 0f;
                invalidate();
            }
            return;
        }
        checked = value;
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        if (!animate) {
            fraction = value ? 1f : 0f;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(fraction, value ? 1f : 0f);
        anim.setDuration(180);
        anim.setInterpolator(easing);
        anim.addUpdateListener(a -> {
            fraction = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        fraction = checked ? 1f : 0f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        Context ctx = getContext();
        int desiredW = Math.max(
                getSuggestedMinimumWidth(),
                ceilDp(ctx, 52) + getPaddingLeft() + getPaddingRight());
        int desiredH = Math.max(
                getSuggestedMinimumHeight(),
                ceilDp(ctx, 48) + getPaddingTop() + getPaddingBottom());
        setMeasuredDimension(
                resolveSize(desiredW, widthMeasureSpec),
                resolveSize(desiredH, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        int availW = getWidth() - getPaddingLeft() - getPaddingRight();
        int availH = getHeight() - getPaddingTop() - getPaddingBottom();
        if (availW <= 0 || availH <= 0) return;

        Context ctx = getContext();
        float f = Math.max(0f, Math.min(1f, fraction));
        float w = Math.min(Md3.dp(ctx, 52), availW);
        float h = Math.min(Md3.dp(ctx, 32), availH);
        float left = getPaddingLeft() + (availW - w) / 2f;
        float top = getPaddingTop() + (availH - h) / 2f;
        trackRect.set(left, top, left + w, top + h);
        float trackRadius = Math.min(w, h) / 2f;

        // 轨道颜色随 fraction 插值
        trackPaint.setColor(blend(trackOff, colorPrimary, f));
        c.drawRoundRect(trackRect, trackRadius, trackRadius, trackPaint);

        // 2dp 描边内缩 halfStroke，确保描边外沿与 trackRect 对齐且不越界裁切
        int outlineAlpha = Math.round(255f * (1f - f));
        if (outlineAlpha > 0) {
            float stroke = Math.min(Md3.dp(ctx, 2), Math.min(w, h) / 2f);
            float halfStroke = stroke / 2f;
            outlineRect.set(
                    trackRect.left + halfStroke,
                    trackRect.top + halfStroke,
                    trackRect.right - halfStroke,
                    trackRect.bottom - halfStroke);
            if (outlineRect.width() > 0f && outlineRect.height() > 0f) {
                outlinePaint.setStrokeWidth(stroke);
                outlinePaint.setColor(outline);
                outlinePaint.setAlpha(outlineAlpha);
                float outlineRadius = Math.max(0f, trackRadius - halfStroke);
                c.drawRoundRect(outlineRect, outlineRadius, outlineRadius, outlinePaint);
            }
        }

        // 滑块：未选 16dp / 选中 24dp，随 fraction 插值
        float minThumbD = Md3.dp(ctx, 16);
        float maxThumbD = Md3.dp(ctx, 24);
        float thumbD = Math.min(minThumbD + (maxThumbD - minThumbD) * f, Math.min(w, h));
        float inset = Math.min(Md3.dp(ctx, 4), Math.max(0f, (w - thumbD) / 2f)); // 距边缘 4dp
        float cx = trackRect.left + inset + thumbD / 2f
                + Math.max(0f, w - thumbD - inset * 2f) * f;
        float cy = trackRect.centerY();
        thumbPaint.setColor(blend(thumbOff, onPrimary, f));
        c.drawCircle(cx, cy, thumbD / 2f, thumbPaint);
    }

    private static int blend(int from, int to, float t) {
        int a = 255;
        int r = (int) (android.graphics.Color.red(from) + (android.graphics.Color.red(to) - android.graphics.Color.red(from)) * t);
        int g = (int) (android.graphics.Color.green(from) + (android.graphics.Color.green(to) - android.graphics.Color.green(from)) * t);
        int b = (int) (android.graphics.Color.blue(from) + (android.graphics.Color.blue(to) - android.graphics.Color.blue(from)) * t);
        return android.graphics.Color.argb(a, r, g, b);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.Switch.class.getName());
        info.setCheckable(true);
        info.setChecked(checked);
    }

    @Override
    public boolean performClick() {
        if (!isEnabled()) return false;
        super.performClick();
        setChecked(!checked, true);
        if (listener != null) listener.onCheckedChanged(this, checked);
        return true;
    }
}
