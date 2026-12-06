package space.drexclient.menu;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.zip.GZIPInputStream;

/** Draws the rotating six-sided title scene through the same GUI path as the menu icons. */
final class TitlePanorama {
    private static final int FACE = 512, WIDTH = 1024, HEIGHT = 512;
    private final GameAccess game;
    private final int[][] faces = new int[6][FACE * FACE];
    private final long start = System.nanoTime();
    private final int[] frame = new int[WIDTH * HEIGHT];
    private Object texture, id;
    private IntBuffer pixels; Object backingImage;
    private boolean simpleDraw, stripFailed;
    private Object strip;
    private long nextFrame;
    private Object resourceManager;
    private String selectedPacks;
    private long nextPackCheck;

    TitlePanorama(GameAccess game) throws Exception {
        this.game = game;
    }

    private void load(Object resources) throws Exception {
        try {
            loadSelectedPack(resources);
        } catch (Exception | LinkageError error) {
            // Recent client jars contain single-pixel placeholders without their downloaded assets.
            try (DataInputStream in = new DataInputStream(new GZIPInputStream(
                    TitlePanorama.class.getResourceAsStream("/title-cube.rgba.gz")))) {
                byte[] data = new byte[FACE * FACE * 4];
                for (int[] face : faces) {
                    in.readFully(data);
                    ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(face);
                }
            }
        }
    }

    private void loadSelectedPack(Object resources) throws Exception {
        Method open = null;
        for (Method method : game.cls("factory").getMethods()) {
            if (method.getReturnType() == InputStream.class && method.getParameterCount() == 1
                    && method.getParameterTypes()[0] == game.cls("id")) {
                open = method;
                break;
            }
        }
        if (open == null) throw new IOException("Cannot open panorama resources");
        for (int i = 0; i < faces.length; i++) {
            Object path = game.id("minecraft:textures/gui/title/background/panorama_" + i + ".png");
            try (InputStream in = (InputStream)open.invoke(resources, path);
                 AutoCloseable image = (AutoCloseable)game.method(game.cls("image"),"read",InputStream.class).invoke(null,in)) {
                int side = (int)game.call(image,"imageW");
                if (side < 2 || side != (int)game.call(image,"imageH") || side > 8192)
                    throw new IOException("Incomplete panorama face " + i);
                IntBuffer src = ProfileSkins.memory(game,image,side*side*4)
                        .order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
                for (int y=0; y<FACE; y++) for (int x=0; x<FACE; x++)
                    faces[i][y*FACE+x] = src.get((y*side/FACE)*side+x*side/FACE);
            }
        }
    }

    void draw(Object ctx, int w, int h) throws Exception {
        if (w<=0 || h<=0) return;
        long now=System.nanoTime();
        if (now>=nextFrame) {
            if(now>=nextPackCheck) {
                Object resources=null;
                String packs="";
                try {
                    resources=game.call(game.mc,"resources");
                    packs=String.valueOf(game.call(game.call(game.mc,"packManager"),"packIds"));
                } catch (Exception | LinkageError ignored) { }
                if(resources!=resourceManager || !packs.equals(selectedPacks)) {
                    load(resources);
                    resourceManager=resources;
                    selectedPacks=packs;
                }
                nextPackCheck=now+2000000000L;
            }
            if (!simpleDraw || stripFailed) project((now-start)*4e-11, (double)w/h);
            nextFrame=now+66000000L;
            if (!simpleDraw) try {
                if(backingImage!=null && game.field("image","pixels").getLong(backingImage)==0){texture=null;backingImage=null;pixels=null;}
            if (texture==null) {
                    Object img=game.cls("image").getConstructor(int.class,int.class,boolean.class)
                            .newInstance(WIDTH,HEIGHT,true);
                    backingImage=img;texture=game.newTexture(img);
                    id=game.registerTexture(texture,"title_panorama");
                    pixels=ProfileSkins.memory(game,img,WIDTH*HEIGHT*4).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
                }
                pixels.position(0);
                pixels.put(frame);
                game.call(texture,"refreshTex");
            } catch (Exception | LinkageError unavailable) { simpleDraw=true; }
        }
        if (!simpleDraw) try {
            game.blit(ctx,id,0,0,w,h,0,0,WIDTH,HEIGHT,WIDTH,HEIGHT);
            return;
        } catch (Exception | LinkageError unavailable) { simpleDraw=true; }
        if (!stripFailed) try {
            drawStrip(ctx,w,h,now);
            return;
        } catch (Exception | LinkageError unavailable) { stripFailed=true; }
        for (int y=0; y<32; y++) for (int x=0; x<64; x++) {
            int rgba=frame[((2*y+1)*HEIGHT/64)*WIDTH+(2*x+1)*WIDTH/128];
            int argb=0xff000000 | (rgba&255)<<16 | rgba&0xff00 | (rgba>>>16)&255;
            int left=x*w/64, top=y*h/32;
            game.rect(ctx,left,top,(x+1)*w/64-left,(y+1)*h/32-top,argb);
        }
    }

    // This path uses a regular GUI texture and needs no direct pixel-buffer access.
    private void drawStrip(Object ctx,int w,int h,long now) throws Exception {
        final int tw=2048, th=512;
        if (strip==null) try (InputStream in=TitlePanorama.class.getResourceAsStream("/title-strip.png")) {
            Object img=game.method(game.cls("image"),"read",InputStream.class).invoke(null,in);
            strip=game.registerTexture(game.newTexture(img),"title_strip");
        }
        int span=(int)Math.round(tw*Math.atan(.80*w/h)/Math.PI);
        double turns=(now-start)*4e-11/(2*Math.PI);
        double offset=(.5+turns-Math.floor(turns))*tw-span*.5;
        int u=Math.floorMod((int)offset,tw);
        int first=Math.min(span,tw-u);
        int split=(int)Math.round((double)w*first/span);
        game.blit(ctx,strip,0,0,split,h,u,0,first,th,tw,th);
        if(first<span)game.blit(ctx,strip,split,0,w-split,h,0,0,span-first,th,tw,th);
    }

    private void project(double yaw, double aspect) {
        double sin=Math.sin(yaw), cos=Math.cos(yaw);
        for (int y=0; y<HEIGHT; y++) {
            double row=((2.0*y+1)/HEIGHT-1)*.80;
            double down=row*.985+.174, forward=.985-row*.174;
            for (int x=0; x<WIDTH; x++) {
                double col=((2.0*x+1)/WIDTH-1)*aspect*.80;
                double dx=col*cos+forward*sin, dz=forward*cos-col*sin;
                double ax=Math.abs(dx), az=Math.abs(dz), ay=Math.abs(down);
                int face;
                double u,v,major;
                if (ay>ax && ay>az) {
                    face=down>0?5:4; major=ay; u=dx; v=down>0?-dz:dz;
                } else if (ax>az) {
                    face=dx>0?1:3; major=ax; u=dx>0?-dz:dz; v=down;
                } else {
                    face=dz>0?0:2; major=az; u=dz>0?dx:-dx; v=down;
                }
                int sx=Math.min(FACE-1,(int)((1+u/major)*(FACE/2)));
                int sy=Math.min(FACE-1,(int)((1+v/major)*(FACE/2)));
                frame[y*WIDTH+x]=faces[face][sy*FACE+sx];
            }
        }
    }
}
