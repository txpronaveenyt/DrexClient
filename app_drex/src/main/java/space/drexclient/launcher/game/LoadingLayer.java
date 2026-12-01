package space.drexclient.launcher.game;

import android.os.SystemClock;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import space.drexclient.launcher.CallbackBridge;
import space.drexclient.launcher.R;

/** Composited above the game surface while the opaque loading screen is active. */
public final class LoadingLayer extends FrameLayout {
    private ImageView logo;
    private Meter meter;
    private boolean moving;
    private long started;
    private final Runnable motion = new Runnable() {
        @Override public void run() {
            if (!moving) return;
            double phase = ((SystemClock.uptimeMillis() - started) % 2800L) * (2 * Math.PI / 2800);
            logo.setTranslationY((float)(-getHeight() * .008 * Math.sin(phase)));
            postOnAnimation(this);
        }
    };
    private int observer;
    private final Runnable sample = this::sync;

    LoadingLayer(Context context) {
        super(context);
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        final int id = observer = CallbackBridge.observeLoading();
        new Thread(() -> {
            int active = -1;
            while ((active = CallbackBridge.awaitLoading(id, active)) >= 0)
                post(() -> { if (observer == id) sync(); });
        }, "Drex loading screen").start();
        sync();
    }

    @Override protected void onDetachedFromWindow() {
        CallbackBridge.stopLoadingObserver(observer);
        observer = 0;
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (observer != 0) sync();
    }

    private void sync() {
        removeCallbacks(sample);
        int state = CallbackBridge.loadingProgress();
        if (state < 0 || getWindowVisibility() != VISIBLE) {
            CallbackBridge.loadingLayerVisible(observer, false);
            stop();
            return;
        }
        if (logo == null) {
            setBackgroundResource(R.drawable.drex_loading_sky);
            logo = new ImageView(getContext());
            logo.setImageResource(R.drawable.drex_loading_mark);
            logo.setScaleType(ImageView.ScaleType.FIT_XY);
            addView(logo);
            meter = new Meter(getContext());
            addView(meter);
        }
        setVisibility(VISIBLE);
        int fill = state & 1023, alpha = state >>> 10;
        if (meter.value != fill || meter.paint.getAlpha() != alpha) {
            meter.value = fill;
            meter.paint.setAlpha(alpha);
            meter.invalidate();
        }
        postDelayed(sample, 40);
    }

    private void stop() {
        removeCallbacks(sample);
        moving = false;
        removeCallbacks(motion);
        setVisibility(GONE);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (logo == null || getVisibility() != VISIBLE) return;
        int w = r-l, h = b-t;
        int span = Math.min(w*3/4, h);
        int x = (w-span)/2, y = Math.round(h*.48f)-span/8;
        logo.layout(x, y, x+span, y+span/4);
        int barY = Math.round(h*.72f), half = Math.max(2,h/80);
        meter.layout(x, barY-half, x+span, barY+half);
        if (!moving) {
            moving = true;
            started = SystemClock.uptimeMillis();
            postOnAnimation(motion);
        }
        CallbackBridge.loadingLayerVisible(observer, true);
    }

    private static final class Meter extends View {
        final Paint paint = new Paint();
        int value = -1;
        Meter(Context context) { super(context); paint.setColor(0xfff05a71); }
        @Override protected void onDraw(Canvas c) {
            int w=getWidth(), h=getHeight(), edge=Math.max(1,h/10), inset=edge*2;
            c.drawRect(0,0,w,edge,paint);
            c.drawRect(0,h-edge,w,h,paint);
            c.drawRect(0,edge,edge,h-edge,paint);
            c.drawRect(w-edge,edge,w,h-edge,paint);
            c.drawRect(inset,inset,inset+(w-2*inset)*value/1000f,h-inset,paint);
        }
    }
}
