package space.drexclient.menu;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;

/** All Fabric lifecycle changes here run on the Minecraft client thread. */
final class LiveMods {
    private final ClassLoader game;
    private final Map<String,Active> active=new HashMap<>();
    private final Set<String> pending=new HashSet<>();
    private static final class Active {
        final LiveEvents.Session session;
        final Object container;
        final Path copy;
        Active(LiveEvents.Session s,Object c,Path p){session=s;container=c;copy=p;}
    }
    LiveMods(ClassLoader game){this.game=game;}
    String label(ProfileMods.Mod m){return pending.contains(m.id)?"Restart pending":active.containsKey(m.id)?"Live":m.enabled?"Enabled":"Disabled";}
    private Class<?> type(String name)throws ClassNotFoundException{return Class.forName(name,false,game);}
    private Class<?> meta(String name)throws ClassNotFoundException{return type("net.fabricmc.loader.impl.metadata."+name);}
    private String entry(ProfileMods manager,Path path)throws Exception{
        try(JarFile jar=new JarFile(path.toFile());InputStream in=jar.getInputStream(jar.getJarEntry("fabric.mod.json"))){
            Map m=ProfileMods.map(manager.json(ProfileMods.text(in,2<<20)));
            for(String k:new String[]{"mixins","accessWidener","jars","languageAdapters","provides","breaks","conflicts"})
                if(m.containsKey(k))throw new IOException("Startup-only metadata: "+k);
            if("server".equals(m.get("environment")))throw new IOException("Server mod");
            Map entries=ProfileMods.map(m.get("entrypoints"));
            if(entries.size()!=1)throw new IOException("Multiple entrypoint types");
            List names=ProfileMods.list(entries.get("client"));
            if(names.size()!=1 || !(names.get(0) instanceof String))throw new IOException("Custom entrypoints");
            Enumeration<JarEntry> files=jar.entries();
            while(files.hasMoreElements()){
                String n=files.nextElement().getName();
                if((n.startsWith("assets/") || n.startsWith("data/")) && !n.endsWith("/") && !n.equals(m.get("icon")))
                    throw new IOException("Game resource reload required");
            }
            return (String)names.get(0);
        }
    }
    private Object candidate(Path jar,Path config)throws Exception{
        Class<?> overrides=meta("VersionOverrides"),deps=meta("DependencyOverrides"),metadata=meta("LoaderModMetadata");
        Object parsed;
        try(JarFile j=new JarFile(jar.toFile());InputStream in=j.getInputStream(j.getJarEntry("fabric.mod.json"))){
            parsed=meta("ModMetadataParser").getMethod("parseMetadata",InputStream.class,String.class,List.class,overrides,deps,boolean.class)
                    .invoke(null,in,jar.toString(),Collections.emptyList(),overrides.getConstructor().newInstance(),deps.getConstructor(Path.class).newInstance(config),false);
        }
        Class<?> api=type("net.fabricmc.loader.api.FabricLoader"),mod=type("net.fabricmc.loader.api.ModContainer"),
                info=type("net.fabricmc.loader.api.metadata.ModMetadata"),dep=type("net.fabricmc.loader.api.metadata.ModDependency");
        Object fabric=api.getMethod("getInstance").invoke(null);
        for(Object d:(Collection<?>)info.getMethod("getDependencies").invoke(parsed)){
            Object kind=dep.getMethod("getKind").invoke(d);
            if(!((Enum<?>)kind).name().equals("DEPENDS"))continue;
            String id=(String)dep.getMethod("getModId").invoke(d);
            Optional<?> installed=(Optional<?>)api.getMethod("getModContainer",String.class).invoke(fabric,id);
            if(!installed.isPresent() || active.containsKey(id))throw new IOException("Dependency requires restart: "+id);
            Object v=info.getMethod("getVersion").invoke(mod.getMethod("getMetadata").invoke(installed.get()));
            if(!(boolean)dep.getMethod("matches",type("net.fabricmc.loader.api.Version")).invoke(d,v))throw new IOException("Dependency version: "+id);
        }
        Class<?> candidate=type("net.fabricmc.loader.impl.discovery.ModCandidateImpl");
        Method plain=candidate.getDeclaredMethod("createPlain",List.class,metadata,boolean.class,Collection.class);
        plain.setAccessible(true);
        Object c=plain.invoke(null,Collections.singletonList(jar),parsed,false,Collections.emptyList());
        return type("net.fabricmc.loader.impl.ModContainerImpl").getConstructor(candidate).newInstance(c);
    }
    @SuppressWarnings("unchecked")
    private void apply(ProfileMods manager,String id,ProfileMods.Mod desired)throws Exception{
        Class<?> impl=type("net.fabricmc.loader.impl.FabricLoaderImpl");
        Object fabric=impl.getField("INSTANCE").get(null);
        Field mapField=impl.getDeclaredField("modMap");mapField.setAccessible(true);
        Map<String,Object> ids=(Map<String,Object>)mapField.get(fabric);
        List<Object> containers=(List<Object>)impl.getMethod("getModsInternal").invoke(fabric);
        Active old=active.get(id);
        if(old==null && ids.containsKey(id))throw new IOException("Startup-loaded mod");
        if(old!=null){
            Class<?> info=type("net.fabricmc.loader.api.metadata.ModMetadata");
            Class<?> dep=type("net.fabricmc.loader.api.metadata.ModDependency");
            Class<?> container=type("net.fabricmc.loader.api.ModContainer");
            for(Object other:containers){
                if(other==old.container)continue;
                Object metadata=container.getMethod("getMetadata").invoke(other);
                for(Object d:(Collection<?>)info.getMethod("getDependencies").invoke(metadata)){
                    if(id.equals(dep.getMethod("getModId").invoke(d)) && ((Enum<?>)dep.getMethod("getKind").invoke(d)).name().equals("DEPENDS"))
                        throw new IOException("Another loaded mod requires "+id);
                }
            }
        }
        if(old!=null && ids.get(id)!=old.container)throw new IOException("Mod registry changed");
        if(desired==null || !desired.enabled){
            if(old!=null){ids.remove(id);containers.remove(old.container);active.remove(id);dispose(old);}
            return;
        }
        String entry=entry(manager,desired.path);
        Path copy=Files.createTempFile("drex-live-",".jar");copy.toFile().deleteOnExit();
        boolean committed=false;
        try{
            Files.copy(desired.path,copy,StandardCopyOption.REPLACE_EXISTING);
            Object container=candidate(copy,manager.folder.getParent().resolve("config"));
            ids.put(id,container);containers.add(container);
            if(old!=null)containers.remove(old.container);
            LiveEvents.Session session;
            try{session=LiveEvents.start(copy,entry,game);}
            catch(Exception|LinkageError error){
                containers.remove(container);
                if(old==null)ids.remove(id);
                else{containers.add(old.container);ids.put(id,old.container);}
                throw error;
            }
            active.put(id,new Active(session,container,copy));committed=true;
            if(old!=null)dispose(old);
        }finally{if(!committed)Files.deleteIfExists(copy);}
    }
    private void dispose(Active old){
        try{old.session.close();Files.deleteIfExists(old.copy);}catch(IOException e){e.printStackTrace();}
    }
    String reconcile(ProfileMods manager,List<ProfileMods.Mod> before,List<ProfileMods.Mod> after,String fallback){
        Map<String,ProfileMods.Mod> previous=new HashMap<>(),next=new HashMap<>();
        for(ProfileMods.Mod m:before)previous.put(m.id,m);
        for(ProfileMods.Mod m:after)next.put(m.id,m);
        Set<String> ids=new LinkedHashSet<>(previous.keySet());ids.addAll(next.keySet());
        int changed=0,restart=0;
        for(String id:ids){
            ProfileMods.Mod a=previous.get(id),b=next.get(id);
            if(a!=null && b!=null && a.path.equals(b.path) && a.version.equals(b.version) && a.modified==b.modified)continue;
            try{apply(manager,id,b);pending.remove(id);changed++;}
            catch(Exception|LinkageError ex){System.err.println("Drex live: "+id+" needs restart: "+ex);pending.add(id);restart++;}
        }
        if(changed==0 && restart==0)return fallback;
        return (changed==0?"":changed+" applied live")+(changed>0&&restart>0?" · ":"")+(restart==0?"":restart+" require restart");
    }
}
