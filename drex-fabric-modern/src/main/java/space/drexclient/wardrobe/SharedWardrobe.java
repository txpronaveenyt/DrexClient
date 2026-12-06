package space.drexclient.wardrobe;

import com.google.gson.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.*;
import net.minecraft.util.Identifier;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public final class SharedWardrobe {
    public static final class Look {
        long next,seen; public long emoteUntil;public String emote;
        public final Map<String,Identifier> textures=new HashMap<>();
        public final Map<String,String> items=new HashMap<>();
    }
    private static final LinkedHashMap<UUID,Look> looks=new LinkedHashMap<>(32,.75f,true);
    private static final ThreadPoolExecutor io=new ThreadPoolExecutor(1,2,20,TimeUnit.SECONDS,new ArrayBlockingQueue<>(32),r->{Thread t=new Thread(r,"Drex wardrobe");t.setDaemon(true);return t;});
    private static final String provider=System.getProperty("drex.cosmetic.realm","microsoft");
    private static byte[] read(String url,int max)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(3000);c.setReadTimeout(4000);
        try{
            if(c.getResponseCode()==404)return null;
            if(c.getResponseCode()!=200)throw new IOException("Wardrobe request failed");
            try(InputStream in=c.getInputStream()){byte[] bytes=in.readNBytes(max+1);if(bytes.length>max)throw new IOException("Oversized wardrobe asset");return bytes;}
        }finally{c.disconnect();}
    }
    private static long nextPoll;
    private static boolean polling;
    private static final java.util.Set<String> EMOTES=java.util.Set.of("smile","heart","star","flame","rainbow");
    private static void poll(MinecraftClient mc,long now){
        if(polling||now<nextPoll)return;
        java.util.ArrayList<String> ids=new java.util.ArrayList<>();
        for(var e:looks.entrySet())if(now-e.getValue().seen<2000 && ids.size()<64)ids.add(e.getKey().toString());
        if(ids.isEmpty())return;
        polling=true;nextPoll=now+1100;
        try{io.execute(()->{
            try{
                byte[] bytes=read("https://api.drexclient.fun/v1/emotes?realm="+provider+"&ids="+String.join(",",ids),16384);
                if(bytes==null)return;
                JsonObject events=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                mc.execute(()->{for(String id:ids){
                    Look target=looks.get(UUID.fromString(id));if(target==null||!events.has(id))continue;
                    JsonArray event=events.getAsJsonArray(id);String name=event.get(0).getAsString();
                    if(EMOTES.contains(name)){long nowMs=System.currentTimeMillis();
                        long end=nowMs+Math.min(6,event.get(1).getAsInt())*1000L;
                        if(!name.equals(target.emote)||end-target.emoteUntil>1250){
                            target.emote=name;target.emoteUntil=end;
                        }}
                }});
            }catch(Exception ignored){}finally{mc.execute(()->polling=false);}
        });}catch(RejectedExecutionException ignored){polling=false;}
    }
    public static void playLocal(String id){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(mc.player==null||!EMOTES.contains(id))return;
        Look look=get(mc.player.getUuid());
        if(look!=null){look.emote=id;look.emoteUntil=System.currentTimeMillis()+6000;}
    }
    public static Look get(UUID id){
        MinecraftClient mc=MinecraftClient.getInstance();
        if(!mc.isOnThread())return null;
        Look look=looks.computeIfAbsent(id,k->new Look());
        if(looks.size()>128){
            Iterator<Look> it=looks.values().iterator();Look old=it.next();it.remove();
            old.textures.values().forEach(mc.getTextureManager()::destroyTexture);
        }
        long now=System.currentTimeMillis();
        look.seen=now;poll(mc,now);
        if(look.next<=now){
            look.next=now+60000;
            try{io.execute(()->fetch(mc,id,look));}catch(RejectedExecutionException e){look.next=now+5000;}
        }
        return look;
    }
    public static Identifier badge(UUID id){Look look=get(id);return look==null?null:look.textures.get("badge");}
    private static void fetch(MinecraftClient mc,UUID id,Look dest){
        Map<String,NativeImage> images=new HashMap<>();Map<String,String> items=new HashMap<>();
        try{
            byte[] raw=read("https://api.drexclient.fun/v1/profile/"+provider+"/"+id,16384);
            JsonObject obj=raw==null?new JsonObject():JsonParser.parseString(new String(raw,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for(String kind:List.of("skin","cape","badge","wings","pet","fist")){
                if(!obj.has(kind))continue;
                JsonObject meta=obj.getAsJsonObject(kind);String url=meta.get("texture").getAsString();
                if(!url.matches("https://cdn\\.drexclient\\.fun/assets/[a-z0-9]{1,64}\\.png"))continue;
                byte[] png=read(url,65536);if(png==null||png.length<24)continue;
                java.nio.ByteBuffer header=java.nio.ByteBuffer.wrap(png);
                int w=header.getInt(16),h=header.getInt(20);if(w<1||h<1||w>128||h>128)continue;
                images.put(kind,NativeImage.read(new ByteArrayInputStream(png)));items.put(kind,meta.get("id").getAsString());
            }
            mc.execute(()->{
                if(looks.get(id)!=dest){images.values().forEach(NativeImage::close);return;}
                dest.textures.values().forEach(mc.getTextureManager()::destroyTexture);dest.textures.clear();dest.items.clear();dest.items.putAll(items);
                images.forEach((k,img)->{
                    Identifier tex=Identifier.of("drex_cosmetics",id.toString()+"/"+k);
                    mc.getTextureManager().registerTexture(tex,new NativeImageBackedTexture(()->"Drex wardrobe",img));dest.textures.put(k,tex);
                });
            });
        }catch(Exception failure){images.values().forEach(NativeImage::close);}
    }
}
