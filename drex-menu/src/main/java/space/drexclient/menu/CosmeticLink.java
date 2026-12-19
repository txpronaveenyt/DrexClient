package space.drexclient.menu;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.lang.reflect.Method;

final class CosmeticLink {
    static final String API="https://api.drexclient.fun/v1/";
    static final String[] slots={"badge","skin","cape","wings","pet","fist"};
    static final String[][] catalog={{"drex","custom","crown","comet"},{"ranger","astral","cinder","custom","none"},{"ember","tide","eclipse","custom","none"},{"phoenix","frost","aurora","onyx","starfall","none"},{"wisp","fox","panda","bee","none"},{"flare","spark","none"}};
    final GameAccess a;
    final Object gson;
    final Method parse,encode;
    private String pending="", token="",identity="";
    private Path storage;
    CosmeticLink(GameAccess a)throws Exception{
        this.a=a;Class<?> cls=Class.forName("com.google.gson.Gson",true,a.loader);
        gson=cls.getConstructor().newInstance();parse=cls.getMethod("fromJson",String.class,Class.class);encode=cls.getMethod("toJson",Object.class);
    }
    Map call(String url,String bearer,byte[] body,String type)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(9000);c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type",type);if(!bearer.isEmpty())c.setRequestProperty("Authorization","Bearer "+bearer);
        c.setDoOutput(true);try{
            try(OutputStream out=c.getOutputStream()){out.write(body);}
            int status=c.getResponseCode();
            if(status==403)throw new IOException("Access denied · check account or premium");
            if(status==410)throw new IOException("Code expired · select Link again");
            if(status<200||status>=300)throw new IOException("Request failed · HTTP "+status);
            if(status==204)return Collections.emptyMap();
            try(InputStream in=c.getInputStream()){String raw=ProfileMods.text(in,32768);return raw.isEmpty()?Collections.emptyMap():(Map)parse.invoke(gson,raw,Map.class);}
        }finally{c.disconnect();}
    }
    Map json(String url,String key,String... pairs)throws Exception{
        Map<String,String> obj=new HashMap<>();for(int i=0;i<pairs.length;i+=2)obj.put(pairs[i],pairs[i+1]);
        return call(url,key,((String)encode.invoke(gson,obj)).getBytes(StandardCharsets.UTF_8),"application/json");
    }
    private String provider(){return System.getProperty("drex.cosmetic.realm","local");}
    private void identity(Object session)throws Exception{
        String id=provider()+"-"+String.valueOf(a.call(session,"cosUuid")).replace("-","");
        if(!id.equals(identity)){
            token="";pending="";storage=null;identity=id;
            String channel=System.getProperty("drex.account.channel","");
            if(!channel.isEmpty()&&id.matches("(ely|microsoft)-[a-fA-F0-9]{32}")){
                storage=new File(new File(channel).getParentFile(),"cosmetics-"+id).toPath();
                if(Files.isRegularFile(storage)&&Files.size(storage)<160)token=new String(Files.readAllBytes(storage),StandardCharsets.UTF_8);
            }
        }
    }
    String run(String action,String slot,String item)throws Exception{
        Object session=a.call(a.mc,"session");identity(session);
        if(action.equals("link")){
            String realm=provider();
            if(!realm.equals("ely")&&!realm.equals("microsoft")){
                if(Boolean.getBoolean("drex.cosmetic.elyOffline"))
                    throw new IOException("Ely.by is offline. Relaunch to link.");
                throw new IOException("Launch with Ely.by or Microsoft to link.");
            }
            String access=(String)a.call(session,"cosAccess");
            if(access==null || access.isEmpty() || access.equals("0"))
                throw new IOException("Session missing. Reopen from the launcher.");
            String username=(String)a.call(session,"user");
            Map start=json(API+"link","");String secret=(String)start.get("secret");
            String join=realm.equals("ely")?"https://authserver.ely.by/session/join":"https://sessionserver.mojang.com/session/minecraft/join";
            json(join,"","accessToken",access,"selectedProfile",String.valueOf(a.call(session,"cosUuid")).replace("-",""),"serverId",(String)start.get("challenge"));
            json(API+"link/prove",secret,"provider",realm,"username",username);pending=secret;
            return start.get("code")+"   ·   panel.drexclient.fun/link";
        }
        if(action.equals("claim")){
            if(pending.isEmpty())throw new IOException("Generate a link code first");
            Map result=json(API+"link/claim",pending);if(!result.containsKey("token"))return "Waiting for Discord confirmation";
            token=(String)result.get("token");pending="";
            if(storage!=null){Path tmp=Files.createTempFile(storage.getParent(),".wardrobe",null);
                try{Files.write(tmp,token.getBytes(StandardCharsets.UTF_8));Files.move(tmp,storage,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(tmp);}}
            return "Wardrobe linked";
        }
        if(token.isEmpty())throw new IOException("Link your account first");
        if(action.equals("emote")){json(API+"emote",token,"item",item);return "Playing "+item+" · G to close";}
        if(action.equals("redeem")){
            try{json(API+"redeem",token,"key",item);}
            catch(IOException e){
                if(e.getMessage().contains("HTTP 400"))throw new IOException("Key invalid or already used");
                if(e.getMessage().contains("HTTP 409"))throw new IOException("Already Premium · key still unused");
                if(e.getMessage().contains("HTTP 401"))throw new IOException("Link your account again");
                throw e;
            }
            return "Premium unlocked";
        }
        if(action.equals("upload")){
            Path file=new File(a.directory,"config/drexclient/"+slot+".png").toPath();
            if(!Files.isRegularFile(file)||Files.size(file)>1048576)throw new IOException("Import "+slot+".png in Wardrobe first");
            call(API+"upload/"+slot,token,Files.readAllBytes(file),"image/png");item="custom";
        }
        json(API+"equip",token,"kind",slot,"item",item);return "Equipped "+slot+" · "+item;
    }
}
