package space.drexclient.menu;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Installs the bundled shaderpack into the active profile and applies options through Iris. */
final class PrismShaders {
    static final String PACK="DrexShaders.zip";
    private static InputStream asset(String path) throws IOException {
        InputStream stream=PrismShaders.class.getResourceAsStream("/drexshaders/"+path);
        if(stream==null)throw new IOException("Missing shader asset "+path);
        return stream;
    }
    static void install(Path directory) throws IOException {
        Files.createDirectories(directory);
        Path tmp=Files.createTempFile(directory,"drex-prism-",".tmp");
        try {
            try(InputStream in=asset(PACK)){Files.copy(in,tmp,StandardCopyOption.REPLACE_EXISTING);}
            Files.move(tmp,directory.resolve(PACK),StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
    private static Class<?> find(ClassLoader loader,String... names){
        for(String name:names)try{return Class.forName(name,false,loader);}catch(ClassNotFoundException|LinkageError ignored){}
        return null;
    }
    static String renderer(ClassLoader loader){
        Class<?> iris=find(loader,"net.irisshaders.iris.Iris","net.coderbot.iris.Iris");
        if(iris!=null && find(loader,"net.caffeinemc.mods.sodium.client.SodiumClientMod","me.jellysquid.mods.sodium.client.SodiumClientMod")!=null)try{
            iris.getMethod("getIrisConfig");iris.getMethod("getShaderpacksDirectory");iris.getMethod("reload");
            iris.getMethod("queueShaderPackOptionsFromProperties",Properties.class);iris.getMethod("getStoredError");
            return "Iris";
        }catch(ReflectiveOperationException|LinkageError ignored){}
        Class<?> of=find(loader,"net.optifine.shaders.Shaders");
        if(of!=null)try{
            of.getMethod("setShaderPack",String.class);of.getMethod("storeConfig");of.getMethod("uninit");
            of.getField("shadersConfig");return "OptiFine";
        }catch(ReflectiveOperationException|LinkageError ignored){}
        return "";
    }
    static boolean selected(ClassLoader loader,String renderer,boolean fallback){
        try{
            if("Iris".equals(renderer)){
                Object config=find(loader,"net.irisshaders.iris.Iris","net.coderbot.iris.Iris").getMethod("getIrisConfig").invoke(null);
                Class<?> type=config.getClass();
                Optional<?> name=(Optional<?>)type.getMethod("getShaderPackName").invoke(config);
                return (Boolean)type.getMethod("areShadersEnabled").invoke(config) && PACK.equals(name.orElse(null));
            }
            if("OptiFine".equals(renderer)){
                Properties config=(Properties)find(loader,"net.optifine.shaders.Shaders").getField("shadersConfig").get(null);
                if(config!=null)return PACK.equals(config.getProperty("shaderPack"));
            }
        }catch(ReflectiveOperationException|LinkageError ignored){}
        return fallback;
    }
    private static Properties options(HudModules hud)throws IOException{
        boolean low=hud.enabled("fusion.low",false);
        String id=low?"Lowest_Mobile":"Ultra_Mobile";
        try(ZipInputStream zip=new ZipInputStream(asset(PACK))){
            for(ZipEntry entry;(entry=zip.getNextEntry())!=null;){
                if(!entry.getName().equals("shaders/shaders.properties"))continue;
                Properties profiles=new Properties(),result=new Properties();profiles.load(zip);
                String profile=profiles.getProperty("profile."+id);
                if(profile==null)throw new IOException("Missing profile "+id);
                for(String item:profile.trim().split("\\s+")){
                    if(item.startsWith("!"))result.setProperty(item.substring(1),"false");
                    else{int split=item.indexOf('=');
                        if(split<0)result.setProperty(item,"true");
                        else result.setProperty(item.substring(0,split),item.substring(split+1));}
                }
                result.setProperty("VOL_LIGHT",hud.enabled("fusion.rays."+id,!low)?(low?"1":"2"):"0");
                String[] dimensions={"MOON","WATER","END","NETHER"};
                for(String dimension:dimensions){
                    int level=Math.floorMod(hud.number("fusion."+dimension,2),4);
                    result.setProperty("DREX_"+dimension+"_RAYS",Integer.toString(level));
                }
                if(hud.number("fusion.clouds",0)>0)result.setProperty("V_CLOUDS",Integer.toString(hud.number("fusion.clouds",0)-1));
                if(hud.number("fusion.reflections",0)>0)result.setProperty("REFLECTION_SLIDER",Integer.toString(hud.number("fusion.reflections",0)-1));
                if(hud.number("fusion.bloom",0)>0)result.setProperty("BLOOM",Boolean.toString(hud.number("fusion.bloom",0)==2));
                return result;
            }
        }
        throw new IOException("Missing DrexShaders profiles");
    }
    static String apply(ClassLoader loader,File game,HudModules hud) throws Exception {
        String renderer=renderer(loader);
        if(renderer.isEmpty())return "Shaders unavailable in this profile";
        if("OptiFine".equals(renderer)){
            Class<?> shaders=find(loader,"net.optifine.shaders.Shaders");
            Properties config=(Properties)shaders.getField("shadersConfig").get(null);
            if(config==null){shaders.getMethod("loadConfig").invoke(null);config=(Properties)shaders.getField("shadersConfig").get(null);}
            String selected;
            if(hud.enabled("prism.enabled",false)){
                Path packs=new File(game,"shaderpacks").toPath();install(packs);
                Path tmp=Files.createTempFile(packs,"drex-options-",".tmp");
                try{try(OutputStream out=Files.newOutputStream(tmp)){options(hud).store(out,null);}
                    Files.move(tmp,packs.resolve(PACK+".txt"),StandardCopyOption.REPLACE_EXISTING);
                }finally{Files.deleteIfExists(tmp);}
                selected=PACK;
            }else{
                selected="OFF";
            }
            shaders.getMethod("setShaderPack",String.class).invoke(null,selected);
            shaders.getMethod("uninit").invoke(null);shaders.getMethod("storeConfig").invoke(null);
            return PACK.equals(selected)?"DrexShaders applied":"Shaders off";
        }
        Class<?> iris=find(loader,"net.irisshaders.iris.Iris","net.coderbot.iris.Iris");
        Object config=iris.getMethod("getIrisConfig").invoke(null);
        Class<?> type=config.getClass();
        boolean enabled=hud.enabled("prism.enabled",false);
        if(enabled){
            install((Path)iris.getMethod("getShaderpacksDirectory").invoke(null));
            type.getMethod("setShaderPackName",String.class).invoke(config,PACK);
            type.getMethod("setShadersEnabled",boolean.class).invoke(config,true);
            iris.getMethod("queueShaderPackOptionsFromProperties",Properties.class).invoke(null,options(hud));
        }else{
            type.getMethod("setShadersEnabled",boolean.class).invoke(config,false);
        }
        type.getMethod("save").invoke(config);
        iris.getMethod("reload").invoke(null);
        Optional<?> error=(Optional<?>)iris.getMethod("getStoredError").invoke(null);
        return error.isPresent()?"Shader error. See game log.":enabled?"DrexShaders applied":"Shaders off";
    }
}
