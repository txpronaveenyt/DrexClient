package space.drexclient.menu;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

final class ProfileSkins {
    static final class Look {
        final int[] body,cape;
        final boolean slim;
        Look(int[] body,int[] cape,boolean slim){this.body=body;this.cape=cape;this.slim=slim;}
    }
    private static final class Entry { volatile Look look; volatile long retry; }
    private final GameAccess game;
    private final Look fallback;
    final int[] studioCape;
    private final Map<String,Entry> entries=new LinkedHashMap<String,Entry>(16,.75f,true);
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Drex skins");t.setDaemon(true);return t;});
    ProfileSkins(GameAccess a)throws Exception{
        game=a;
        int[] pixels=null;
        try(InputStream in=a.loader.getResourceAsStream("assets/minecraft/textures/entity/player/wide/steve.png")){
            if(in!=null)pixels=decode(bytes(in));
        } catch(Exception | LinkageError ignored) {}
        fallback=new Look(pixels,null,false);
        try(InputStream in=ProfileSkins.class.getResourceAsStream("/studio-cape.png")){
            studioCape=decode(bytes(in));
        }
    }
    Look get(String name){
        if(!name.matches("[A-Za-z0-9_]{1,16}"))return fallback;
        String key=name.toLowerCase(Locale.ROOT);
        Entry e=entries.get(key);
        if(e==null){if(entries.size()>=32)entries.remove(entries.keySet().iterator().next());e=new Entry();entries.put(key,e);}
        if(e.retry<=System.currentTimeMillis()){
            final Entry target=e;target.retry=Long.MAX_VALUE;
            worker.execute(()->{
                long ttl=120000;
                try{target.look=lookup(name);ttl=900000;}catch(Exception ignored){}
                finally{target.retry=System.currentTimeMillis()+ttl;}
            });
        }
        return e.look==null?fallback:e.look;
    }
    private final File[] localFiles = new File[2];
    private final long[] localTimes = {Long.MIN_VALUE, Long.MIN_VALUE};
    private final long[] localSizes = {-1, -1};
    private final int[][] localPixels = new int[2][];
    private Look studioLook;
    private Look studioBase;
    private long nextLocalCheck;

    Look getStudio(String name) {
        Look base = get(name);
        long now = System.nanoTime();
        boolean changed = studioBase != base;
        if (nextLocalCheck == 0 || now - nextLocalCheck >= 0) {
            nextLocalCheck = now + 500_000_000L;
            changed |= updateLocal(0, "skin", 64);
            changed |= updateLocal(1, "cape", 32);
        }
        if (changed || studioLook == null) {
            studioBase = base;
            studioLook = new Look(localPixels[0] == null ? base.body : localPixels[0],
                    localPixels[1] == null ? base.cape : localPixels[1], base.slim);
        }
        return studioLook;
    }

    private boolean updateLocal(int index, String name, int height) {
        if (localFiles[index] == null)
            localFiles[index] = new File(game.directory, "config/drexclient/" + name + ".png");
        File file = localFiles[index];
        long modified = file.lastModified(), size = file.length();
        if (modified == localTimes[index] && size == localSizes[index]) return false;
        localTimes[index] = modified;
        localSizes[index] = size;
        localPixels[index] = null;
        if (size >= 24 && size <= 262144) {
            try (InputStream input = new FileInputStream(file)) {
                byte[] png = bytes(input);
                if (png.length >= 24 && ByteBuffer.wrap(png).getInt(20) == height)
                    localPixels[index] = decode(png);
            } catch (Exception | LinkageError ignored) {}
        }
        return true;
    }

    private byte[] bytes(InputStream in)throws IOException{
        ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;
        while((n=in.read(b))!=-1){if(data.size()+n>524288)throw new IOException("Texture too large");data.write(b,0,n);}
        return data.toByteArray();
    }
    private byte[] fetch(String url)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(5000);c.setReadTimeout(5000);
        try(InputStream in=c.getInputStream()){return bytes(in);}finally{c.disconnect();}
    }
    private Map<?,?> json(byte[] data)throws Exception{
        Class<?> g=Class.forName("com.google.gson.Gson",true,game.loader);
        return (Map<?,?>)g.getMethod("fromJson",String.class,Class.class).invoke(g.getConstructor().newInstance(),new String(data,StandardCharsets.UTF_8),Map.class);
    }
    private Look lookup(String name)throws Exception{
        String uuid=String.valueOf(json(fetch("https://api.minecraftservices.com/minecraft/profile/lookup/name/"+name)).get("id"));
        if(!uuid.matches("[a-fA-F0-9]{32}"))return fallback;
        Map<?,?> session=json(fetch("https://sessionserver.mojang.com/session/minecraft/profile/"+uuid));
        for(Object o:(List<?>)session.get("properties")){
            Map<?,?> p=(Map<?,?>)o;
            if(!"textures".equals(p.get("name")))continue;
            Map<?,?> textures=(Map<?,?>)json(Base64.getDecoder().decode((String)p.get("value"))).get("textures");
            Map<?,?> skin=(Map<?,?>)textures.get("SKIN");
            if(skin==null)return fallback;
            int[] body=texture(skin),cape=null;
            if(textures.get("CAPE") instanceof Map)try{cape=texture((Map<?,?>)textures.get("CAPE"));}catch(Exception ignored){}
            Map<?,?> meta=(Map<?,?>)skin.get("metadata");
            return new Look(body,cape,meta!=null&&"slim".equals(meta.get("model")));
        }
        return fallback;
    }
    private int[] texture(Map<?,?> tex)throws Exception{
        URI u=new URI((String)tex.get("url"));
        if(!"textures.minecraft.net".equalsIgnoreCase(u.getHost())||!u.getPath().matches("/texture/[a-fA-F0-9]{32,64}"))throw new IOException();
        return decode(fetch("https://textures.minecraft.net"+u.getPath()));
    }
    static ByteBuffer memory(GameAccess a,Object image,int size)throws Exception{
        java.lang.reflect.Field field=image.getClass().getDeclaredField(a.names.getProperty("pixels"));field.setAccessible(true);
        return (ByteBuffer)Class.forName("org.lwjgl.system.MemoryUtil",false,a.loader).getMethod("memByteBuffer",long.class,int.class).invoke(null,field.getLong(image),size);
    }
    private int[] decode(byte[] data)throws Exception{
        if(data.length<24)throw new IOException();
        ByteBuffer png=ByteBuffer.wrap(data);int w=png.getInt(16),h=png.getInt(20);
        if(w!=64||(h!=32&&h!=64))throw new IOException();
        Class<?> type=Class.forName(game.names.getProperty("image"),false,game.loader);
        Object image=type.getMethod(game.names.getProperty("read"),InputStream.class).invoke(null,new ByteArrayInputStream(data));
        try{
            int[] rgb=new int[w*h];ByteBuffer b=memory(game,image,rgb.length*4);
            for(int i=0;i<rgb.length;i++){int r=b.get()&255,g=b.get()&255,blue=b.get()&255;rgb[i]=b.get()<<24|r<<16|g<<8|blue;}
            return rgb;
        }finally{((AutoCloseable)image).close();}
    }
}
