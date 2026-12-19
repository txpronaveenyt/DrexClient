package space.drexclient.launcher.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import space.drexclient.launcher.R;

/** The Minecraft title panorama, viewed from a continuously turning camera. */
public final class WorldPanorama extends View {
    private final Paint world = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint tint = new Paint();
    private final Matrix camera = new Matrix();
    private final Matrix glassCamera = new Matrix();
    private final Paint glassImage = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint glassTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF glassBounds = new RectF();
    private final Path glassShape = new Path();
    private final Path glassEdge = new Path();
    private final int[] panoramaPosition = new int[2];
    private final int[] dockPosition = new int[2];
    private View dock;
    private Bitmap glassBitmap;
    private BitmapShader glassTexture;
    private boolean glassRtl;
    private Bitmap bitmap;
    private BitmapShader texture;
    private float scale;
    private long visibleSince;
    private long elapsed;

    public WorldPanorama(Context context, AttributeSet attrs) {
        super(context, attrs);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setBackgroundColor(Vault.BACKGROUND);
        glassBorder.setStyle(Paint.Style.STROKE);
        glassBorder.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * .8f));
        glassBorder.setColor(0x99e991b4);
    }

    public void setGlassDock(View dock) {
        this.dock = dock;
        if (dock != null && dock.getId() != View.NO_ID) {
            dock.addOnLayoutChangeListener((view, left, top, right, bottom,
                                            oldLeft, oldTop, oldRight, oldBottom) -> invalidate());
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (width <= 0 || height <= 0) return;
        if (bitmap == null) {
            bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.drex_launcher_panorama);
            if (bitmap == null) return;
            texture = new BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP);
            world.setShader(texture);
        }
        scale = Math.max(height * 1.20f / bitmap.getHeight(), width * 2.6f / bitmap.getWidth());
        tint.setShader(new LinearGradient(0, 0, width * .8f, height,
                new int[]{0xee100914, 0x88200919, 0xd9160a16},
                new float[]{0f, .51f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            if (visibleSince == 0) visibleSince = SystemClock.uptimeMillis();
            invalidate();
        } else if (visibleSince != 0) {
            elapsed += SystemClock.uptimeMillis() - visibleSince;
            visibleSince = 0;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (texture == null) return;
        boolean animated = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
        long time = elapsed;
        if (animated && visibleSince != 0) time += SystemClock.uptimeMillis() - visibleSince;
        float span = bitmap.getWidth() * scale;
        float x = getWidth() * .5f - span * (.54f + (time % 145000L) / 145000f);
        float y = (getHeight() - bitmap.getHeight() * scale) * .49f;
        camera.setScale(scale, scale);
        camera.postTranslate(x, y);
        texture.setLocalMatrix(camera);
        canvas.drawRect(0, 0, getWidth(), getHeight(), world);
        canvas.drawRect(0, 0, getWidth(), getHeight(), tint);
        drawGlassDock(canvas, x, y);
        if (visibleSince != 0 && animated) postInvalidateDelayed(32);
    }

    private void drawGlassDock(Canvas canvas, float x, float y) {
        if (dock == null || !dock.isShown() || dock.getWidth() == 0 || dock.getHeight() == 0) return;
        getLocationInWindow(panoramaPosition);
        dock.getLocationInWindow(dockPosition);
        int left = dockPosition[0] - panoramaPosition[0];
        int top = dockPosition[1] - panoramaPosition[1];
        int right = left + dock.getWidth();
        int bottom = top + dock.getHeight();
        boolean rtl = dock.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        if (glassBounds.left != left || glassBounds.top != top || glassBounds.right != right
                || glassBounds.bottom != bottom || glassRtl != rtl) {
            updateGlassShape(left, top, right, bottom, rtl);
        }

        if (glassBitmap == null) {
            Bitmap frosted = BitmapFactory.decodeResource(getResources(), R.drawable.drex_launcher_panorama_glass);
            glassBitmap = frosted != null ? frosted : bitmap;
            glassTexture = new BitmapShader(glassBitmap, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP);
            glassImage.setShader(glassTexture);
        }
        glassCamera.setScale(scale * bitmap.getWidth() / glassBitmap.getWidth(),
                scale * bitmap.getHeight() / glassBitmap.getHeight());
        glassCamera.postTranslate(x, y);
        glassTexture.setLocalMatrix(glassCamera);
        int frame = canvas.save();
        canvas.clipPath(glassShape);
        canvas.drawRect(glassBounds, glassImage);
        canvas.drawRect(glassBounds, glassTint);
        canvas.restoreToCount(frame);
        canvas.drawPath(glassEdge, glassBorder);
    }

    private void updateGlassShape(int left, int top, int right, int bottom, boolean rtl) {
        glassBounds.set(left, top, right, bottom);
        glassRtl = rtl;
        float wall = rtl ? right : left;
        float edge = rtl ? left : right;
        float bevel = Math.min(Vault.dp(getContext(), 11), (bottom - top) / 2f);
        float chamfer = edge + (rtl ? bevel : -bevel);
        glassEdge.reset();
        glassEdge.moveTo(wall, top);
        glassEdge.lineTo(chamfer, top);
        glassEdge.lineTo(edge, top + bevel);
        glassEdge.lineTo(edge, bottom - bevel);
        glassEdge.lineTo(chamfer, bottom);
        glassEdge.lineTo(wall, bottom);
        glassShape.set(glassEdge);
        glassShape.close();
        glassTint.setShader(new LinearGradient(left, top, right, bottom,
                new int[]{0xae77374f, 0xb6482a46, 0xa933244e},
                new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
    }
}
