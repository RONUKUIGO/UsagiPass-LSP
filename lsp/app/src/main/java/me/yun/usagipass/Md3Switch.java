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
        setMinimumHeight(Md3.dpi(ctx, 48));
        setMinimumWidth(Md3.dpi(ctx, 52));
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
        if (checked == value) return;
        checked = value;
        if (anim != null) anim.cancel();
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
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = Md3.dpi(getContext(), 52);
        int h = Md3.dpi(getContext(), 32);
        setMeasuredDimension(
                Math.max(w, getSuggestedMinimumWidth()),
                Math.max(h, getSuggestedMinimumHeight()));
    }

    @Override
    protected void onDraw(Canvas c) {
        Context ctx = getContext();
        float w = Md3.dp(ctx, 52);
        float h = Md3.dp(ctx, 32);
        float left = (getWidth() - w) / 2f;
        float top = (getHeight() - h) / 2f;
        trackRect.set(left, top, left + w, top + h);

        // 轨道颜色随 fraction 插值
        trackPaint.setColor(blend(trackOff, colorPrimary, fraction));
        c.drawRoundRect(trackRect, h / 2f, h / 2f, trackPaint);
        if (fraction < 0.99f) {
            outlinePaint.setColor(outline);
            outlinePaint.setAlpha((int) (255 * (1 - fraction)));
            c.drawRoundRect(trackRect, h / 2f, h / 2f, outlinePaint);
        }

        // 滑块：未选 16dp / 选中 24dp，随 fraction 插值
        float thumbD = Md3.dp(ctx, 16) + (Md3.dp(ctx, 24) - Md3.dp(ctx, 16)) * fraction;
        float inset = Md3.dp(ctx, 4) + (Md3.dp(ctx, 4) - Md3.dp(ctx, 4)) * fraction; // 距边缘 4dp
        float cx = trackRect.left + inset + thumbD / 2f
                + (w - thumbD - inset * 2) * fraction;
        float cy = trackRect.centerY();
        thumbPaint.setColor(blend(thumbOff, onPrimary, fraction));
        c.drawCircle(cx, cy, thumbD / 2f, thumbPaint);
    }

    private static int blend(int from, int to, float t) {
        int a = (int) (255 + (255 - 255) * t);
        int r = (int) (android.graphics.Color.red(from) + (android.graphics.Color.red(to) - android.graphics.Color.red(from)) * t);
        int g = (int) (android.graphics.Color.green(from) + (android.graphics.Color.green(to) - android.graphics.Color.green(from)) * t);
        int b = (int) (android.graphics.Color.blue(from) + (android.graphics.Color.blue(to) - android.graphics.Color.blue(from)) * t);
        return android.graphics.Color.argb(a, r, g, b);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        setChecked(!checked, true);
        if (listener != null) listener.onCheckedChanged(this, checked);
        return true;
    }
}
