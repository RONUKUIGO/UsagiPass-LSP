package me.yun.usagipass;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;

/**
 * Material 3 设计令牌（数值取自知识库 material3-docs 的 md.sys.* token）：
 *   颜色：styles__color__roles / token__COLOR（light/dark 两套）
 *   排版：md.sys.typescale.*（size / line-height / weight / tracking）
 *   形状：md.sys.shape.corner.{small=8, medium=12, large=16, full}
 *   间距：md.sys.measurement.space*（4dp 栅格）
 */
final class Md3 {

    // ---- 颜色（light / dark）----
    private final boolean dark;
    final int primary, onPrimary, primaryContainer, onPrimaryContainer;
    final int secondaryContainer, onSecondaryContainer;
    final int surface, onSurface, surfaceVariant, onSurfaceVariant;
    final int surfaceContainer, surfaceContainerHigh, surfaceContainerHighest;
    final int outline, outlineVariant;
    final int error;

    Md3(Context ctx) {
        dark = (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            primary = Color.parseColor("#A8C7FA");
            onPrimary = Color.parseColor("#062E6F");
            primaryContainer = Color.parseColor("#0842A0");
            onPrimaryContainer = Color.parseColor("#D3E3FD");
            secondaryContainer = Color.parseColor("#004A77");
            onSecondaryContainer = Color.parseColor("#C2E7FF");
            surface = Color.parseColor("#131314");
            onSurface = Color.parseColor("#E3E3E3");
            surfaceVariant = Color.parseColor("#444746");
            onSurfaceVariant = Color.parseColor("#C4C7C5");
            surfaceContainer = Color.parseColor("#1E1F20");
            surfaceContainerHigh = Color.parseColor("#282A2C");
            surfaceContainerHighest = Color.parseColor("#333537");
            outline = Color.parseColor("#8E918F");
            outlineVariant = Color.parseColor("#444746");
            error = Color.parseColor("#F2B8B5");
        } else {
            primary = Color.parseColor("#0B57D0");
            onPrimary = Color.parseColor("#FFFFFF");
            primaryContainer = Color.parseColor("#D3E3FD");
            onPrimaryContainer = Color.parseColor("#0842A0");
            secondaryContainer = Color.parseColor("#C2E7FF");
            onSecondaryContainer = Color.parseColor("#004A77");
            surface = Color.parseColor("#FFFFFF");
            onSurface = Color.parseColor("#1F1F1F");
            surfaceVariant = Color.parseColor("#E1E3E1");
            onSurfaceVariant = Color.parseColor("#444746");
            surfaceContainer = Color.parseColor("#F0F4F9");
            surfaceContainerHigh = Color.parseColor("#E9EEF6");
            surfaceContainerHighest = Color.parseColor("#DDE3EA");
            outline = Color.parseColor("#747775");
            outlineVariant = Color.parseColor("#C4C7C5");
            error = Color.parseColor("#B3261E");
        }
    }

    boolean isDark() {
        return dark;
    }

    // ---- 形状 ----
    static GradientDrawable rounded(Context ctx, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }

    /** MD3 填充按钮背景：全圆角 + 12% 白色 state layer */
    static android.graphics.drawable.Drawable filledButton(Context ctx, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setColor(color);
        shape.setCornerRadius(dp(ctx, 20));
        android.content.res.ColorStateList ripple =
                android.content.res.ColorStateList.valueOf(0x1FFFFFFF);
        return new android.graphics.drawable.RippleDrawable(ripple, shape, null);
    }

    // ---- 排版：把 md.sys.typescale 的角色应用到 TextView ----
    void applyType(android.widget.TextView v, String role) {
        float size, weight;
        float tracking = 0f;
        switch (role) {
            case "title-large":   size = 22; weight = 500; break;
            case "title-medium":  size = 16; weight = 700; break;
            case "title-small":   size = 14; weight = 700; break;
            case "body-large":    size = 16; weight = 400; break;
            case "body-medium":   size = 14; weight = 400; break;
            case "body-small":    size = 12; weight = 400; tracking = 0.01f; break;
            case "label-large":   size = 14; weight = 500; break;
            case "label-medium":  size = 12; weight = 500; tracking = 0.01f; break;
            case "label-small":   size = 11; weight = 500; tracking = 0.01f; break;
            default:              size = 14; weight = 400; break;
        }
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            android.graphics.Typeface base = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL);
            v.setTypeface(android.graphics.Typeface.create(base, (int) weight, false));
        } else {
            v.setTypeface(android.graphics.Typeface.create("sans-serif",
                    weight >= 600 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
        }
        v.setLetterSpacing(tracking);
        v.setIncludeFontPadding(false);
    }

    static float dp(Context ctx, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics());
    }

    static int dpi(Context ctx, float v) {
        return Math.round(dp(ctx, v));
    }

    /** touch target 最小 48dp（M3 无障碍要求） */
    static void minTouch(View v, Context ctx) {
        v.setMinimumHeight(dpi(ctx, 48));
    }
}
