package space.drexclient.menu;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Rasterizes textured cuboids to a single reusable Minecraft GUI texture. */
final class PlayerPreview {
    private static final int W=224,H=328;
    private final GameAccess a;
    private final ProfileSkins skins;
    private final float[] depth=new float[W*H];
    private final int[] colors=new int[W*H];
    private final long start=System.nanoTime();
    private long refresh;
    private Object texture,id;
    private ByteBuffer buffer; Object backingImage;
    private ProfileSkins.Look last;
    private double sin,cos;
    PlayerPreview(GameAccess game)throws Exception{a=game;skins=new ProfileSkins(game);}
    void draw(Object ctx,String user,int cx,int top,int height)throws Exception{
        draw(ctx,user,cx,top,height,false);
    }
    private boolean lastStudio;
    void draw(Object ctx,String user,int cx,int top,int height,boolean studio)throws Exception{
        if(height<=0)return;
        ProfileSkins.Look look=studio?skins.getStudio(user):skins.get(user);
        long now=System.nanoTime();
        boolean changed=now>=refresh||look!=last||studio!=lastStudio;
        if(changed){
            lastStudio=studio;
            double angle=-.28+.17*Math.sin((now-start)/2e9);sin=Math.sin(angle);cos=Math.cos(angle);
            Arrays.fill(colors,0);Arrays.fill(depth,Float.NEGATIVE_INFINITY);model(look,studio);
            last=look;refresh=now+65000000L;
        }
        int width=Math.max(1,height*W/H),left=cx-width/2;
        if(!software)try {
            if(backingImage!=null && a.field("image","pixels").getLong(backingImage)==0){texture=null;backingImage=null;buffer=null;}
            if(texture==null){
                Object img=a.cls("image").getConstructor(int.class,int.class,boolean.class).newInstance(W,H,true);
                backingImage=img;texture=a.newTexture(img);id=a.registerTexture(texture,"player_preview");buffer=ProfileSkins.memory(a,img,W*H*4);
                changed=true;
            }
            if(changed){
                buffer.position(0);
                for(int p:colors)buffer.put((byte)(p>>16)).put((byte)(p>>8)).put((byte)p).put((byte)(p>>>24));
                a.call(texture,"refreshTex");
            }
            a.blit(ctx,id,left,top,width,height,0,0,W,H,W,H);
            return;
        } catch(Exception | LinkageError e){software=true;}
        for(int y=0;y<height;y++){
            int row=(y*H/height)*W;
            for(int x=0;x<width;){
                int start=x,color=colors[row+x*W/width];
                while(++x<width && colors[row+x*W/width]==color){}
                if(color!=0)a.rect(ctx,left+start,top+y,x-start,1,color);
            }
        }
    }
    private boolean software;
    private void model(ProfileSkins.Look l,boolean studio){
        int arm=l.slim?3:4;boolean full=l.body!=null&&l.body.length==4096;
        box(l.body,0,0,-4,0,-4,8,8,8,0,false,0xffb18262);
        box(l.body,32,0,-4,0,-4,8,8,8,.5,false,0);
        box(l.body,16,16,-4,8,-2,8,12,4,0,false,0xff268686);
        box(l.body,40,16,-4-arm,8,-2,arm,12,4,0,false,0xffb18262);
        box(l.body,full?32:40,full?48:16,4,8,-2,arm,12,4,0,!full,0xffb18262);
        box(l.body,0,16,-4,20,-2,4,12,4,0,false,0xff434677);
        box(l.body,full?16:0,full?48:16,0,20,-2,4,12,4,0,!full,0xff434677);
        if(full){
            box(l.body,16,32,-4,8,-2,8,12,4,.24,false,0);
            box(l.body,40,32,-4-arm,8,-2,arm,12,4,.24,false,0);
            box(l.body,48,48,4,8,-2,arm,12,4,.24,false,0);
            box(l.body,0,32,-4,20,-2,4,12,4,.24,false,0);
            box(l.body,0,48,0,20,-2,4,12,4,.24,false,0);
        }
        int[] cape=l.cape==null&&studio?skins.studioCape:l.cape;
        if(cape!=null)box(cape,0,0,-5,8,-4,10,16,1,0,false,0);
    }
    private double[] point(double x,double y,double z){
        double side=x*cos+z*sin,front=z*cos-x*sin;
        return new double[]{W*.5+side*9.3,14+(y*.994+front*.11)*9.3,front*.994-y*.11};
    }
    private void box(int[] skin,int u,int v,int x,int y,int z,int w,int h,int d,double pad,boolean mirror,int fallback){
        double left=x-pad,right=x+w+pad,top=y-pad,bottom=y+h+pad,front=z+d+pad,back=z-pad;
        if(mirror){double temp=left;left=right;right=temp;}
        double[][] q={point(left,top,front),point(right,top,front),point(left,bottom,front),point(right,bottom,front),point(left,top,back),point(right,top,back),point(left,bottom,back),point(right,bottom,back)};
        face(skin,q[0],q[1],q[2],u+d,v+d,w,h,.98,fallback);
        face(skin,q[5],q[4],q[7],u+2*d+w,v+d,w,h,.87,fallback);
        face(skin,q[4],q[0],q[6],u,v+d,d,h,.78,fallback);
        face(skin,q[1],q[5],q[3],u+d+w,v+d,d,h,.9,fallback);
        face(skin,q[4],q[5],q[0],u+d,v,w,d,1,fallback);
        face(skin,q[2],q[3],q[6],u+d+w,v,w,d,.7,fallback);
    }
    private void face(int[] tex,double[] a,double[] b,double[] c,int u,int v,int w,int h,double light,int fallback){
        double ax=b[0]-a[0],ay=b[1]-a[1],bx=c[0]-a[0],by=c[1]-a[1],det=ax*by-ay*bx;
        if(Math.abs(det)<.01)return;
        int x0=(int)Math.max(0,Math.floor(a[0]+Math.min(ax,0)+Math.min(bx,0)));
        int x1=(int)Math.min(W-1,Math.ceil(a[0]+Math.max(ax,0)+Math.max(bx,0)));
        int y0=(int)Math.max(0,Math.floor(a[1]+Math.min(ay,0)+Math.min(by,0)));
        int y1=(int)Math.min(H-1,Math.ceil(a[1]+Math.max(ay,0)+Math.max(by,0)));
        for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){
            double dx=x+.5-a[0],dy=y+.5-a[1],s=(dx*by-dy*bx)/det,t=(ax*dy-ay*dx)/det;
            if(s<0||s>=1||t<0||t>=1)continue;
            int i=y*W+x;float z=(float)(a[2]+s*(b[2]-a[2])+t*(c[2]-a[2]));
            if(z<=depth[i])continue;
            int color=tex==null?fallback:tex[(v+(int)(t*h))*64+u+(int)(s*w)];
            if((color>>>24)<64)continue;
            depth[i]=z;colors[i]=0xff000000|((int)((color>>16&255)*light)<<16)|((int)((color>>8&255)*light)<<8)|(int)((color&255)*light);
        }
    }
}
