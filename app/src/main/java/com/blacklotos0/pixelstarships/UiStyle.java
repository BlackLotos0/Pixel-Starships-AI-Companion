package com.blacklotos0.pixelstarships;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.Button;
import android.view.View;

/** Small shared dark space-themed UI palette, no extra rendering dependencies. */
final class UiStyle {
    static final int BACKGROUND = 0xff101922;
    static final int SURFACE = 0xff1d2b39;
    static final int BORDER = 0xff3e596a;
    static final int TEXT = 0xffeef4f8;
    static final int MUTED = 0xffb5c8d4;
    static final int ACCENT = 0xff86e0e5;
    static GradientDrawable rounded(View view, int color, int border) {
        float density = view.getResources().getDisplayMetrics().density;
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(10 * density);
        shape.setStroke(Math.max(1, Math.round(density)), border);
        return shape;
    }
    static void button(Button button, boolean selected) {
        int bg = selected ? 0xff285a65 : SURFACE;
        int border = selected ? ACCENT : BORDER;
        button.setAllCaps(false);
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
                new int[]{0xff73818a,selected ? ACCENT : TEXT}));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4086e0e5), rounded(button,bg,border),null));
    }
    private UiStyle() {}
}
