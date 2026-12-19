package space.drexclient.launcher.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;

/** Icon plates for the dock. The active plate spans the dock and has an angled corner. */
public final class DockButtonBackground extends Drawable {
    private final Context context;
    private final boolean selected;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF plate = new RectF();
    private final Path shape = new Path();
    private Shader gradient;
    private int opacity = 255;

    private DockButtonBackground(Context context, boolean selected) {
        this.context = context;
        this.selected = selected;
    }

    public static Drawable make(Context context) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected}, new DockButtonBackground(context, true));
        states.addState(new int[0], new DockButtonBackground(context, false));
        ColorStateList feedback = new ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0x95ff7ea8, 0x66ff9fbf});
        return new RippleDrawable(feedback, states, null);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        float height = Math.min(bounds.height() - Vault.dp(context, 6), Vault.dp(context, selected ? 32 : 29));
        float width = Math.min(bounds.width() - Vault.dp(context, 8), Vault.dp(context, selected ? 48 : 29));
        float cx = bounds.exactCenterX();
        float cy = bounds.exactCenterY();
        shape.reset();
        gradient = null;
        if (width <= 0 || height <= 0) return;
        plate.set(cx - width / 2f, cy - height / 2f, cx + width / 2f, cy + height / 2f);
        if (selected) {
            float bevel = Math.min(Vault.dp(context, 7), width / 3f);
            shape.moveTo(plate.left, plate.top);
            shape.lineTo(plate.right - bevel, plate.top);
            shape.lineTo(plate.right, plate.top + bevel);
            shape.lineTo(plate.right, plate.bottom);
            shape.lineTo(plate.left, plate.bottom);
            shape.close();
            gradient = new LinearGradient(plate.left, plate.top, plate.right, plate.bottom,
                    0xf8ad2d5a, 0xf5701d42, Shader.TileMode.CLAMP);
        } else {
            float radius = Vault.dp(context, 5);
            shape.addRoundRect(plate, radius, radius, Path.Direction.CW);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (shape.isEmpty()) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(selected ? 0xffffffff : 0xa31a131e);
        paint.setAlpha(Math.round(paint.getAlpha() * opacity / 255f));
        paint.setShader(gradient);
        canvas.drawPath(shape, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, Vault.dp(context, 1)));
        paint.setColor(selected ? 0xeaff96b9 : 0x68d995b1);
        paint.setAlpha(Math.round(paint.getAlpha() * opacity / 255f));
        canvas.drawPath(shape, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        opacity = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
