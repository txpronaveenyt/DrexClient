package space.drexclient.launcher.input.handleview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.vectordrawable.graphics.drawable.VectorDrawableCompat;

import space.drexclient.launcher.R;

public class DrawerPullButton extends View {
    public DrawerPullButton(Context context) {super(context); init();}
    public DrawerPullButton(Context context, @Nullable AttributeSet attrs) {super(context, attrs); init();}

    private final Paint mBackgroundPaint = new Paint();
    private VectorDrawableCompat mDrawable;

    private void init(){
        mDrawable = VectorDrawableCompat.create(getContext().getResources(), R.drawable.drex_mark, null);
        setAlpha(0.88f);
        setContentDescription("Drex controls");
        mBackgroundPaint.setAntiAlias(true);
        mBackgroundPaint.setColor(0xD5142028);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float radius = getHeight() / 2f;
        canvas.drawRoundRect(0,0,getWidth(),getHeight(),radius,radius,mBackgroundPaint);
        int size = getHeight() - 2;
        int left = (getWidth() - size) / 2;
        mDrawable.setBounds(left,1,left + size,1 + size);
        mDrawable.draw(canvas);
    }

    // Move the button to the third quarter of the screen
    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        int parentWidth = ((View) getParent()).getWidth();
        setTranslationX((int)(parentWidth * 0.25));
    }
}
