package space.drexclient.menu;

import java.io.*;
import java.lang.reflect.*;
import java.net.Proxy;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Prepares all identity-dependent services before committing them on the render thread. */
final class LiveSession {
    private final GameAccess game;
    private final Properties mapping = new Properties();
    private final Map<Field,Object> values = new LinkedHashMap<>();
    LiveSession(GameAccess game) throws Exception {
        this.game = game;
        Class<?> type = game.cls("sessionType");
        String version = null;
        for (Constructor<?> c : type.getDeclaredConstructors()) {
            Class<?>[] args = c.getParameterTypes();
            if(args.length >= 5 && args[0] == String.class)
                version = args.length == 5 ? "1.21.11" : args[1] == UUID.class ? "1.21.1" : "1.20.1";
        }
        String suffix = type.getName().startsWith("net.minecraft.class_") ? "-fabric" : "";
        try(InputStream in = LiveSession.class.getResourceAsStream("/switch-"+version+suffix+".properties")){
            if(in==null)throw new IOException("Unsupported Minecraft session");
            mapping.load(in);
        }
    }
    private Class<?> cls(String name) throws Exception { return Class.forName(name,true,game.loader); }
    private String key(String name){return mapping.getProperty(name);}
    private Field field(String name)throws Exception{
        Field field=game.cls("mc").getDeclaredField(key(name));field.setAccessible(true);return field;
    }
    private Class<?> type(String name)throws Exception{return field(name).getType();}
    private void put(String name,Object value)throws Exception{values.put(field(name),value);}
    private Object fromGame(String name)throws Exception{return game.cls("mc").getMethod(key(name)).invoke(game.mc);}
    boolean disconnected()throws Exception{return game.get("mc","world",game.mc)==null && fromGame("getConnection")==null;}
    void prepare(String name,boolean online,String rawId,String token)throws Exception{
        UUID id=UUID.fromString(rawId.replaceFirst("^([0-9a-fA-F]{8})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{12})$","$1-$2-$3-$4-$5"));
        Class<?> userType=type("user"), mc=game.cls("mc");
        Object session=null;
        for(Constructor<?> c:userType.getConstructors()){
            Class<?>[] p=c.getParameterTypes();
            if((p.length!=5&&p.length!=6)||p[0]!=String.class)continue;
            Object[] args={name,p[1]==String.class?id.toString():id,token,Optional.empty(),Optional.empty(),null};
            if(p.length==6)args[5]=p[5].getField(key(online?"msa":"offline")).get(null);
            session=c.newInstance(Arrays.copyOf(args,p.length));break;
        }
        if(session==null)throw new ReflectiveOperationException("Session constructor");
        Class<?> auth=cls("com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService");
        Proxy proxy=(Proxy)fromGame("getProxy");
        Object provider=key("services")!=null&&!online ? auth.getMethod("createOffline",Proxy.class).invoke(null,proxy) : auth.getConstructor(Proxy.class).newInstance(proxy);
        Class<?> api=type("userApiService");
        Object userApi=online ? auth.getMethod("createUserApiService",String.class).invoke(provider,token) : api.getField("OFFLINE").get(null);
        Object sessionService;
        if(key("services")!=null){
            Class<?> services=type("services");
            Object service=services.getMethod(key("Services_create"),auth,File.class).invoke(null,provider,game.directory);
            put("services",service);sessionService=services.getMethod(key("Services_sessionService")).invoke(service);
        }else sessionService=fromGame("getMinecraftSessionService");
        Class<?> serviceApi=cls("com.mojang.authlib.minecraft.MinecraftSessionService");
        if(key("profileFuture")!=null){
            Object profile=online?serviceApi.getMethod("fetchProfile",UUID.class,boolean.class).invoke(sessionService,id,true):null;
            put("profileFuture",CompletableFuture.completedFuture(profile));
            Object properties=online?api.getMethod("fetchProperties").invoke(userApi):api.getField("OFFLINE_PROPERTIES").get(null);
            put("userPropertiesFuture",CompletableFuture.completedFuture(properties));
        }else{
            Object properties=type("profileProperties").getConstructor().newInstance();
            if(online){
                Class<?> profile=cls("com.mojang.authlib.GameProfile");
                Object value=userType.getMethod(key("User_getGameProfile")).invoke(session);
                Object filled=serviceApi.getMethod("fillProfileProperties",profile,boolean.class).invoke(sessionService,value,false);
                properties=profile.getMethod("getProperties").invoke(filled);
            }
            put("profileProperties",properties);
        }
        put("userApiService",userApi);
        put("playerSocialManager",type("playerSocialManager").getConstructor(mc,api).newInstance(game.mc,userApi));
        put("telemetryManager",type("telemetryManager").getConstructor(mc,api,userType).newInstance(game.mc,userApi,session));
        put("profileKeyPairManager",type("profileKeyPairManager").getMethod(key("ProfileKeyPairManager_create"),api,userType,Path.class).invoke(null,userApi,session,game.directory.toPath()));
        Class<?> env=cls(key("env"));
        put("reportingContext",type("reportingContext").getMethod(key("ReportingContext_create"),env,api).invoke(null,env.getMethod(key("ReportEnvironment_local")).invoke(null),userApi));
        put("user",session);
    }
    void apply()throws Exception{
        if(!disconnected())throw new IllegalStateException("Leave the world before switching.");
        Map<Field,Object> previous=new LinkedHashMap<>();
        try{
            for(Map.Entry<Field,Object> change:values.entrySet()){
                Field f=change.getKey();
                previous.put(f,f.get(game.mc));
                f.set(game.mc,change.getValue());
            }
            fromGame("updateTitle");
        }catch(Exception e){
            for(Map.Entry<Field,Object> old:previous.entrySet())old.getKey().set(game.mc,old.getValue());
            throw e;
        }
    }
}
