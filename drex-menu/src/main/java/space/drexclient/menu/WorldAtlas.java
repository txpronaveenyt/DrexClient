package space.drexclient.menu;

import java.io.*;
import java.lang.reflect.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;

/** Surface samples come only from loaded client chunks. One cell covers four blocks. */
final class WorldAtlas {
    final GameAccess a;
    final File root;
    Object world;
    File folder;
    int x,y,z,revision,scan;
    float yaw;
    long nextSample;
    private static final List<int[]> NEARBY=new ArrayList<>();
    static {
        for(int dz=-8;dz<=8;dz++)for(int dx=-8;dx<=8;dx++)NEARBY.add(new int[]{dx,dz});
        NEARBY.sort(Comparator.comparingInt(offset -> offset[0]*offset[0]+offset[1]*offset[1]));
    }
    final Map<Long,int[]> terrain=new HashMap<>();
    final List<Place> places=new ArrayList<>();
    static final int[] COLORS={0xffed4668,0xffffbb48,0xff79dd92,0xff58cef1,0xffb394ff,0xfff2f2ed};
    static final String[] COLOR_NAMES={"Rose","Amber","Mint","Sky","Violet","White"};
    static final class Place {
        final String name;final int x,y,z,color;final String icon;
        Place(String name,int x,int y,int z,int color,String icon){this.y=y;this.icon=icon;this.name=name;this.x=x;this.z=z;this.color=color;}
    }
    WorldAtlas(GameAccess a){this.a=a;root=new File(a.directory,"config/drexclient/atlas");}
    private static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    private static String scope(String id){return UUID.nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();}
    void update(boolean explore) throws Exception {
        Object w=a.get("mc","world",a.mc),p=a.get("mc","player",a.mc);
        if(w==null||p==null){world=null;return;}
        if(w!=world){
            Object server=a.call(a.mc,"localServer");String id;
            if(server!=null){
                Path path=(Path)a.method(server.getClass(),"savePath",a.cls("saveType")).invoke(server,a.get("saveType","rootPath",null));
                id="save:"+path.toAbsolutePath().normalize();
            }else{
                Object remote=a.call(a.mc,"server");if(remote==null){world=null;return;}
                id="server:"+a.get("serverType","address",remote);
            }
            String dimension=a.call(a.call(w,"worldKey"),"registryId").toString();
            folder=new File(new File(root,scope(id)),scope(dimension));Files.createDirectories(folder.toPath());
            terrain.clear();places.clear();load();scan=0;nextSample=0;revision++;world=w;
        }
        x=(int)Math.floor((double)a.call(p,"px"));y=(int)Math.floor((double)a.call(p,"py"));z=(int)Math.floor((double)a.call(p,"pz"));yaw=(float)a.call(p,"yaw");
        long now=System.nanoTime();if(!explore||now<nextSample)return;
        nextSample=now+120000000L;
        int cx=x>>4,cz=z>>4;
        if(cx!=lastCx||cz!=lastCz){scan=0;lastCx=cx;lastCz=cz;}
        for(int i=0;i<12;i++){
            int[] offset=NEARBY.get(scan);
            scan=(scan+1)%NEARBY.size();
            int xx=cx+offset[0],zz=cz+offset[1];long k=key(xx,zz);
            if(terrain.containsKey(k))continue;
            Object manager=a.call(w,"clientChunks");
            Object chunk=a.method(manager.getClass(),"realChunk",int.class,int.class,a.cls("chunkStatus"),boolean.class)
                    .invoke(manager,xx,zz,a.get("chunkStatus","fullStatus",null),false);
            if(chunk==null)continue;
            int[] colors=new int[16];
            for(int n=0;n<16;n++)colors[n]=surface(w,xx*16+(n%4)*4+2,zz*16+(n/4)*4+2);
            try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(new File(folder,"surface.bin"),true)))){
                out.writeInt(xx);out.writeInt(zz);for(int color:colors)out.writeInt(color);
            }
            terrain.put(k,colors);revision++;break;
        }
    }
    private int lastCx=Integer.MIN_VALUE,lastCz=Integer.MIN_VALUE;
    private Constructor<?> position;
    private int surface(Object w,int x,int z)throws Exception {
        int y=(int)a.method(a.cls("worldView"),"topY",a.cls("heightType"),int.class,int.class)
            .invoke(w,a.get("heightType","surface",null),x,z)-1;
        if(position==null)position=a.cls("posClass").getConstructor(int.class,int.class,int.class);
        Object pos=position.newInstance(x,y,z);
        Object state=a.method(a.cls("blockView"),"stateAt",a.cls("posClass")).invoke(w,pos);
        Object shade=a.method(state.getClass(),"mapShade",a.cls("blockView"),a.cls("posClass")).invoke(state,w,pos);
        int rgb=(int)a.get("shadeClass","rgb",shade);
        if(rgb==0)return 0x252730;
        int north=(int)a.method(a.cls("worldView"),"topY",a.cls("heightType"),int.class,int.class)
                .invoke(w,a.get("heightType","surface",null),x,z-1)-1;
        float light=Math.max(.72f,Math.min(1.08f,.91f+.06f*(y-north)));
        int r=(rgb>>16)&255,g=(rgb>>8)&255,b=rgb&255,luma=(54*r+183*g+19*b)>>8;
        return channel(r,luma,light)<<16 | channel(g,luma,light)<<8 | channel(b,luma,light);
    }
    private static int channel(int value,int luma,float light){
        return Math.min(255,Math.round((value*.74f+luma*.26f)*light+4));
    }
    int color(int x,int z){
        int[] row=terrain.get(key(x>>4,z>>4));
        return row==null?0x161920:row[((z&15)>>2)*4+((x&15)>>2)];
    }
    private void load()throws IOException{
        File map=new File(folder,"surface.bin");
        if(map.exists())try(RandomAccessFile in=new RandomAccessFile(map,"rw")){
            long len=in.length();in.setLength(len-len%72);
            while(in.getFilePointer()<in.length()){
                long k=key(in.readInt(),in.readInt());int[] row=new int[16];
                for(int i=0;i<16;i++)row[i]=in.readInt();terrain.put(k,row);
            }
        }
        File data=new File(folder,"places.bin");
        if(data.exists())try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(data)))){
            int count=in.readInt();boolean extended=count==-12;
            if(extended)count=in.readInt();
            if(count<0)throw new IOException("Unknown waypoint file format");
            for(int i=0;i<count;i++){String name=in.readUTF();int x=in.readInt(),z=in.readInt(),color=in.readUnsignedByte();
                int y=extended?in.readInt():Integer.MIN_VALUE;String icon=extended?in.readUTF():"";
                if(color<COLORS.length)places.add(new Place(name,x,y,z,color,icon));}
        }
    }
    void change(Place add,Place remove)throws IOException{
        List<Place> updated=new ArrayList<>(places);
        if(remove!=null)updated.remove(remove);if(add!=null)updated.add(add);
        File dst=new File(folder,"places.bin"),tmp=File.createTempFile("places",".tmp",folder);
        try{
            try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))){
                out.writeInt(-12);out.writeInt(updated.size());for(Place p:updated){out.writeUTF(p.name);out.writeInt(p.x);out.writeInt(p.z);out.writeByte(p.color);out.writeInt(p.y);out.writeUTF(p.icon);}
            }
            if(!tmp.renameTo(dst))throw new IOException("Could not save places");
            places.clear();places.addAll(updated);revision++;
        }finally{tmp.delete();}
    }
    static boolean outsideCircle(int x,int y,int side) {
        int dx=2*x+1-side,dy=2*y+1-side;
        return dx*dx+dy*dy>side*side;
    }

    final class Surface {
        boolean round;
        final int w,h;Object texture,id;ByteBuffer data; Object backingImage;long refresh;
        Surface(int w,int h){this.w=w;this.h=h;}
        void draw(Object g,int left,int top,int sizeX,int sizeY,int cx,int cz,double scale,double angle)throws Exception{
            if(backingImage!=null && a.field("image","pixels").getLong(backingImage)==0){texture=null;backingImage=null;data=null;}
            if(texture==null){
                Object img=a.cls("image").getConstructor(int.class,int.class,boolean.class).newInstance(w,h,true);
                backingImage=img;texture=a.newTexture(img);
                id=a.registerTexture(texture,"map");
                data=(ByteBuffer)Class.forName("org.lwjgl.system.MemoryUtil",false,a.loader).getMethod("memByteBuffer",long.class,int.class)
                        .invoke(null,a.field("image","pixels").getLong(img),w*h*4);
            }
            long now=System.nanoTime();
            if(now>=refresh){
                double cos=Math.cos(angle),sin=Math.sin(angle);
                for(int j=0;j<h;j++)for(int i=0;i<w;i++){
                    double dx=(i-w/2.0)*scale,dz=(j-h/2.0)*scale;
                    int n=(j*w+i)*4;
                    if(round && outsideCircle(i,j,w)) {
                        data.putInt(n,0);
                        continue;
                    }
                    int rgb=color((int)Math.floor(cx+dx*cos-dz*sin),(int)Math.floor(cz+dx*sin+dz*cos));
                    data.put(n,(byte)(rgb>>16));data.put(n+1,(byte)(rgb>>8));data.put(n+2,(byte)rgb);data.put(n+3,(byte)255);
                }
                a.call(texture,"refreshTex");refresh=now+100000000L;
            }
            a.blit(g,id,left,top,sizeX,sizeY,0f,0f,w,h,w,h);
        }
    }
}
