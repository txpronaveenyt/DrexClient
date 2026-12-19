package space.drexclient.launcher;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.widget.ImageView;
import space.drexclient.launcher.input.*;

public final class LayoutPreview extends ImageView {
    public LayoutPreview(Context context, AttributeSet attrs) { super(context,attrs); setScaleType(ScaleType.FIT_CENTER); }
    void clear(){setImageDrawable(null);}
    static Bitmap render(CustomControls layout, Point display){
        int w=Math.max(1,Math.max(display.x,display.y)),h=Math.max(1,Math.min(display.x,display.y));
        float scale=Math.min(1f,800f/w);
        Bitmap bitmap=Bitmap.createBitmap(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)),Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(bitmap); c.drawColor(0xff241e25); c.scale(scale,scale);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        for(ControlData b:layout.mControlDataList) draw(c,paint,b,w,h,false);
        for(ControlData b:layout.mJoystickDataList) draw(c,paint,b,w,h,true);
        for(ControlDrawerData drawer:layout.mDrawerDataList) draw(c,paint,drawer.properties,w,h,false);
        return bitmap;
    }
    private static void draw(Canvas c,Paint p,ControlData b,int w,int h,boolean stick){
        float x=b.insertDynamicPos(b.dynamicX,w,h),y=b.insertDynamicPos(b.dynamicY,w,h);
        float width=b.getWidth(),height=b.getHeight(), radius=stick?height/2:height*.18f;
        RectF r=new RectF(x,y,x+width,y+height);
        p.setColor(b.bgColor);p.setAlpha(Math.round(Color.alpha(b.bgColor)*Math.max(0,Math.min(1,b.opacity))));
        p.setStyle(Paint.Style.FILL);c.drawRoundRect(r,radius,radius,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,w/600f));p.setColor(0xffa88a99);c.drawRoundRect(r,radius,radius,p);
        p.setStyle(Paint.Style.FILL);p.setColor(-1);p.setTextSize(Math.min(height*.36f,w*.021f));p.setTextAlign(Paint.Align.CENTER);
        c.save();c.clipRect(r);c.drawText(stick?"◇":b.name==null?"":b.name,r.centerX(),r.centerY()- (p.ascent()+p.descent())/2,p);c.restore();
    }
}
