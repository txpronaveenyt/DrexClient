package space.drexclient.menu;

import java.io.*;
import java.lang.reflect.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Version-dependent calls used by the game screens. */
final class GameAccess {
    final ClassLoader loader;
    final Properties names = new Properties();
    final Map<String,Class<?>> classes = new HashMap<>();
    final Map<Class<?>,Map<String,Method>> methods = new HashMap<>();
    final Map<String,Field> fields = new HashMap<>();
    final Object mc, font;
    final File directory;
    final boolean mods, modMenuInstalled, replay;
    final boolean modern;
    private int textureSequence;
    private Object cube;
    private final long panoramaStart = System.nanoTime();
    GameAccess(Object screen) throws Exception {
        this(screen, false);
    }

    GameAccess(Object source, boolean findOwner) throws Exception {
        Class<?> base=source.getClass();
        loader=base.getClassLoader();
        while (base.getSuperclass()!=null && !base.getName().matches(
                "net\\.minecraft\\.class_(442|433|309|332)|euw|eul|fof|fny|gsd|grx|enm|fgn|gfi|eox|fhz|gir")) base=base.getSuperclass();
        String n=base.getName();
        boolean intermediary=n.startsWith("net.minecraft.class_");
        boolean recordInputs=false;
        if(intermediary)try{Class.forName("net.minecraft.class_11908",false,loader);recordInputs=true;}catch(ClassNotFoundException ignored){}
        modern=recordInputs||n.equals("gsd")||n.equals("grx")||n.equals("gfi")||n.equals("gir");
        String schema=modern?(intermediary?"fabric111":"vanilla111"):intermediary?"fabric":
                n.equals("euw")||n.equals("eul")||n.equals("enm")||n.equals("eox")?"120":"121";
        try(InputStream in=GameAccess.class.getResourceAsStream("/"+schema+".properties")){names.load(in);}
        if (findOwner) {
            Class<?> client = cls("mc");
            Object owner = null;
            for (Field f : base.getDeclaredFields()) {
                if (f.getType() == client && !Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    owner = f.get(source);
                    break;
                }
            }
            if (owner == null) throw new IllegalStateException("No Minecraft client on game object");
            mc = owner;
        } else mc=field("screen","client").get(source);
        font=field("mc","mcFont").get(mc);
        directory=(File)field("mc","gameDir").get(mc);
        mods=loaded("fabricloader"); modMenuInstalled=loaded("modmenu"); replay=loaded("replaymod");
    }
    Class<?> cls(String key) throws Exception {
        if(!classes.containsKey(key))classes.put(key,Class.forName(names.getProperty(key),false,loader));
        return classes.get(key);
    }
    Field field(String owner,String key) throws Exception {
        if(!fields.containsKey(key)){
            Field f=cls(owner).getDeclaredField(names.getProperty(key));
            f.setAccessible(true);fields.put(key,f);
        }
        return fields.get(key);
    }
    Method method(Class<?> owner,String key,Class<?>... args) throws Exception {
        Map<String,Method> byName=methods.computeIfAbsent(owner, ignored -> new HashMap<>());
        Method m=byName.get(key);
        if(m==null){m=owner.getMethod(names.getProperty(key),args);m.setAccessible(true);byName.put(key,m);}
        return m;
    }
    Object get(String owner,String key,Object obj) throws Exception {return field(owner,key).get(obj);}
    Object call(Object obj,String key) throws Exception {return method(obj.getClass(),key).invoke(obj);}
    String caption(Object b) throws Exception {
        Object msg=call(b,"label");return (String)cls("textClass").getMethod("getString").invoke(msg);
    }
    String translation(Object b) throws Exception {
        Object content=method(cls("textClass"),"content").invoke(call(b,"label"));
        return cls("translation").isInstance(content)?(String)call(content,"key"):"";
    }
    Object current() throws Exception {return get("mc","current",mc);}
    void screen(Object s) throws Exception {method(cls("mc"),"setScreen",cls("screen")).invoke(mc,s);}
    void rect(Object g,int x,int y,int w,int h,int color) throws Exception {
        if(w>0 && h>0)method(cls("ctx"),"fill",int.class,int.class,int.class,int.class,int.class).invoke(g,x,y,x+w,y+h,color);
    }
    void text(Object g,String s,int x,int y,int c) throws Exception {
        method(cls("ctx"),"center",cls("font"),String.class,int.class,int.class,int.class).invoke(g,font,s,x,y,c);
    }
    void scaledText(Object ctx,String text,int x,int y,int color,int scale) throws Exception {
        if(scale==1){
            text(ctx,text,x,y,color);
            return;
        }
        Object pose=call(ctx,"matrices");
        if(modern){
            Class<?> stack=pose.getClass();
            stack.getMethod("pushMatrix").invoke(pose);
            try{
                stack.getMethod("translate",float.class,float.class).invoke(pose,(float)x,(float)y);
                stack.getMethod("scale",float.class,float.class).invoke(pose,(float)scale,(float)scale);
                text(ctx,text,0,0,color);
            }finally{stack.getMethod("popMatrix").invoke(pose);}
        }else{
            call(pose,"pushPose");
            try{
                method(pose.getClass(),"translatePose",float.class,float.class,float.class)
                        .invoke(pose,(float)x,(float)y,0f);
                method(pose.getClass(),"scalePose",float.class,float.class,float.class)
                        .invoke(pose,(float)scale,(float)scale,1f);
                text(ctx,text,0,0,color);
            }finally{call(pose,"popPose");}
        }
    }
    int width(String s) throws Exception{return (int)method(cls("font"),"fontWidth",String.class).invoke(font,s);}
    boolean loaded(String name){
        try{
            Class<?> f=Class.forName("net.fabricmc.loader.api.FabricLoader",false,loader);
            return (boolean)f.getMethod("isModLoaded",String.class).invoke(f.getMethod("getInstance").invoke(null),name);
        }catch(ReflectiveOperationException e){return false;}
    }
    List<String[]> installedMods() throws Exception {
        Class<?> api=Class.forName("net.fabricmc.loader.api.FabricLoader",false,loader);
        Class<?> container=Class.forName("net.fabricmc.loader.api.ModContainer",false,loader);
        Class<?> metadata=Class.forName("net.fabricmc.loader.api.metadata.ModMetadata",false,loader);
        Collection<?> entries=(Collection<?>)api.getMethod("getAllMods").invoke(api.getMethod("getInstance").invoke(null));
        List<String[]> result=new ArrayList<>();
        for(Object entry:entries){
            Object info=container.getMethod("getMetadata").invoke(entry);
            result.add(new String[]{(String)metadata.getMethod("getName").invoke(info),
                (String)metadata.getMethod("getDescription").invoke(info)});
        }
        result.sort((left,right)->left[0].compareToIgnoreCase(right[0]));
        return result;
    }
    void modMenu(Object parent) throws Exception {
        Class<?> t=Class.forName("com.terraformersmc.modmenu.gui.ModsScreen",true,loader);
        screen(t.getConstructor(cls("screen")).newInstance(parent));
    }
    void replayViewer() throws Exception {
        Class<?> mod=Class.forName("com.replaymod.replay.ReplayModReplay",true,loader);
        Class<?> viewer=Class.forName("com.replaymod.replay.gui.screen.GuiReplayViewer",true,loader);
        Object gui=viewer.getConstructor(mod).newInstance(mod.getField("instance").get(null));
        viewer.getMethod("display").invoke(gui);
    }
    private final SortedMap<String,Object> itemCatalog=new TreeMap<>();
    private final Map<String,Object> stacks=new HashMap<>();
    SortedMap<String,Object> items()throws Exception{
        if(itemCatalog.isEmpty()){
            Object registry=get("registries","itemRegistry",null);
            Method id=method(cls("registry"),"itemId",Object.class);
            for(Object item:(Iterable<?>)registry){
                String name=id.invoke(registry,item).toString();
                if(!name.equals("minecraft:air"))itemCatalog.put(name,item);
            }
        }
        return itemCatalog;
    }
    void itemIcon(Object ctx,String id,int x,int y)throws Exception{
        if(id.isEmpty())return;
        Object stack=stacks.get(id);
        if(stack==null){
            Object item=items().get(id);if(item==null)return;
            stack=method(cls("item"),"defaultStack").invoke(item);stacks.put(id,stack);
        }
        method(cls("ctx"),"drawStack",cls("stack"),int.class,int.class).invoke(ctx,stack,x,y);
    }
    void smallItem(Object ctx,String id,int x,int y)throws Exception{
        if(id.isEmpty())return;
        Object pose=call(ctx,"matrices");
        if(modern){
            Class<?> stack=Class.forName("org.joml.Matrix3x2fStack",false,loader);
            stack.getMethod("pushMatrix").invoke(pose);
            try{
                stack.getMethod("translate",float.class,float.class).invoke(pose,(float)x,(float)y);
                stack.getMethod("scale",float.class,float.class).invoke(pose,.5f,.5f);
                itemIcon(ctx,id,0,0);
            }finally{stack.getMethod("popMatrix").invoke(pose);}
            return;
        }
        call(pose,"pushPose");
        try{
            method(pose.getClass(),"translatePose",float.class,float.class,float.class).invoke(pose,(float)x,(float)y,0f);
            method(pose.getClass(),"scalePose",float.class,float.class,float.class).invoke(pose,.5f,.5f,1f);
            itemIcon(ctx,id,0,0);
        }finally{call(pose,"popPose");}
    }
    private Object atlas;
    void icon(Object g,int index,int x,int y,int size) throws Exception {
        if(atlas==null)try(InputStream in=GameAccess.class.getResourceAsStream("/controls.png")){
            Class<?> image=cls("image"),tex=cls("texture");
            Object pixels=method(image,"read",InputStream.class).invoke(null,in);
            atlas=registerTexture(newTexture(pixels),"controls");
        }
        blit(g,atlas,x,y,size,size,index*24f,0f,24,24,768,24);
    }
    Object newTexture(Object img)throws Exception{
        if(modern)return cls("texture").getConstructor(java.util.function.Supplier.class,cls("image")).newInstance((java.util.function.Supplier<String>)()->"DrexClient",img);
        return cls("texture").getConstructor(cls("image")).newInstance(img);
    }
    Object registerTexture(Object texture,String name)throws Exception{
        Object manager=call(mc,"manager");
        if(modern){
            Object key=id("drex:"+name+"_"+(++textureSequence));
            method(manager.getClass(),"registerTex",cls("id"),cls("baseTex")).invoke(manager,key,texture);
            return key;
        }
        return method(manager.getClass(),"upload",String.class,cls("texture")).invoke(manager,"drex_"+name,texture);
    }
    void blit(Object g,Object texture,int x,int y,int w,int h,float u,float v,int rw,int rh,int tw,int th)throws Exception{
        if(modern){
            method(cls("ctx"),"blit",cls("pipeline"),cls("id"),int.class,int.class,float.class,float.class,int.class,int.class,int.class,int.class,int.class,int.class)
                .invoke(g,get("pipelines","guiPipeline",null),texture,x,y,u,v,w,h,rw,rh,tw,th);
        }else method(cls("ctx"),"textureDraw",cls("id"),int.class,int.class,int.class,int.class,float.class,float.class,int.class,int.class,int.class,int.class)
                .invoke(g,texture,x,y,w,h,u,v,rw,rh,tw,th);
    }
    void panorama(Object sc,Object g)throws Exception{
        if(modern){
            Method m=cls("screen").getDeclaredMethod(names.getProperty("background"),cls("ctx"),float.class);
            m.setAccessible(true);m.invoke(sc,g,1f);return;
        }
        panorama();
    }
    Object id(String path) throws Exception {
        Class<?> id=cls("id");
        try{return id.getConstructor(String.class).newInstance(path);}
        catch(NoSuchMethodException e){return method(id,"idOf",String.class).invoke(null,path);}
    }
    void panorama() throws Exception {
        if(cube==null){
            Class<?> img=cls("image"),tex=cls("texture");
            Object cm=cls("cube").getConstructor(cls("id")).newInstance(id("drex:textures/panorama"));
            Object[] faces=(Object[])get("cube","faces",cm);
            Object manager=call(mc,"manager"),resources=call(mc,"resources");
            Method open=cls("factory").getMethod("open",cls("id"));
            Method buffer=Class.forName("org.lwjgl.system.MemoryUtil",false,loader).getMethod("memByteBuffer",long.class,int.class);
            for(int i=0;i<faces.length;i++){
                Object src=id("minecraft:textures/gui/title/background/panorama_"+i+".png");
                try(InputStream stream=(InputStream)open.invoke(resources,src)){
                    Object pixels=method(img,"read",InputStream.class).invoke(null,stream);
                    int count=(int)call(pixels,"imageW")*(int)call(pixels,"imageH")*4;
                    ByteBuffer bytes=(ByteBuffer)buffer.invoke(null,field("image","pixels").getLong(pixels),count);
                    for(int k=0;k<count;k+=4){
                        byte gray=(byte)(((bytes.get(k)&255)*54+(bytes.get(k+1)&255)*183+(bytes.get(k+2)&255)*19)>>8);
                        bytes.put(k,gray);bytes.put(k+1,gray);bytes.put(k+2,gray);
                    }
                    faces[i]=method(manager.getClass(),"upload",String.class,tex).invoke(manager,"drex_face_"+i,tex.getConstructor(img).newInstance(pixels));
                }
            }
            cube=cm;
        }
        method(cls("cube"),"drawCube",cls("mc"),float.class,float.class,float.class).invoke(cube,mc,10f,(float)(((System.nanoTime()-panoramaStart)*3.0e-9)%360.0),1f);
    }
}
