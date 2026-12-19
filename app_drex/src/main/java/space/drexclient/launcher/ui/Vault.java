package space.drexclient.launcher.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class Vault {
    public static final int BACKGROUND = 0xff120f16;
    public static final int SURFACE = 0xff211923;
    public static final int RAISED = 0xff35212b;
    public static final int BORDER = 0xff48303b;
    public static final int RED = 0xffff5c78;
    public static final int WHITE = 0xfffcf4f6;
    public static final int MUTED = 0xffcdb7c1;

    private Vault() {}

    public static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable surface(Context context, int color, int border, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, radius));
        if (border != 0) background.setStroke(dp(context, 1), border);
        return background;
    }

    public static RippleDrawable ripple(Context context, boolean selected, boolean primary) {
        return new RippleDrawable(ColorStateList.valueOf(0x35ffffff),
                surface(context, primary ? 0xffae2846 : selected ? RAISED : SURFACE,
                        selected || primary ? RED : BORDER, 9), null);
    }

    public static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    public static LinearLayout row(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    public static TextView text(Context context, CharSequence value, int size, int color, boolean bold) {
        TextView label = new TextView(context);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return label;
    }

    public static Button button(Context context, String label, boolean primary, View.OnClickListener click) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setTextColor(WHITE);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(context, 42));
        padding(button, 12, 3, 12, 3);
        button.setBackground(ripple(context, false, primary));
        button.setOnClickListener(click);
        return button;
    }

    public static void padding(View view, int start, int top, int end, int bottom) {
        Context context = view.getContext();
        view.setPaddingRelative(dp(context, start), dp(context, top), dp(context, end), dp(context, bottom));
    }

    public static TextView line(Context context, String value, int size, int color, boolean bold) {
        TextView label = text(context, value, size, color, bold);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    public static LinearLayout header(Context context, String kicker, String title) {
        LinearLayout header = column(context);
        TextView subtitle = text(context, kicker, 10, RED, true);
        subtitle.setLetterSpacing(.14f);
        header.addView(subtitle);
        header.addView(text(context, title, 29, WHITE, true));
        return header;
    }

    public static ImageView image(Context context, int res, ImageView.ScaleType scale) {
        ImageView image = new ImageView(context);
        image.setImageResource(res);
        image.setScaleType(scale);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }
}
