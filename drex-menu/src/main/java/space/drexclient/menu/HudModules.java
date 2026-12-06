package space.drexclient.menu;

import java.io.*;
import java.util.*;
import java.text.SimpleDateFormat;

final class HudModules {
    static final String[] NAMES={"FPS","Coordinates","Direction","Clock","Memory","World day","Speed","Server","Biome","Ping","Resource packs","Game time","Player Health","Potion Timers"};
    static final String[] GROUP={"HUD","World","World","HUD","HUD","World","World","Network","World","Network","HUD","World","World","HUD"};
    final Properties prefs=new Properties();
    final File file;
    final int accent;
    final String[] values=new String[NAMES.length];
    private long sample;
    private Object lastWorld;
    private double lastX,lastZ;
    HudModules(File folder) throws IOException {
        Properties theme=new Properties();
        File colors=new File(folder,"theme.properties");
        if(colors.isFile())try(InputStream in=new FileInputStream(colors)){theme.load(in);}
        int selected=0xffec3657;
        try{selected=0xff000000|(Integer.parseInt(theme.getProperty("accent","ec3657"),16)&0xffffff);}
        catch(NumberFormatException ignored){}
        accent=selected;
        file=new File(folder,"modules.properties");
        if(file.isFile())try(InputStream in=new FileInputStream(file)){prefs.load(in);}
    }
    boolean enabled(String key,boolean def){return Boolean.parseBoolean(prefs.getProperty(key,String.valueOf(def)));}
    int number(String key,int def){try{return Integer.parseInt(prefs.getProperty(key));}catch(RuntimeException e){return def;}}
    void set(String key,Object value){prefs.setProperty(key,String.valueOf(value));}
    void save() throws IOException {
        File dir=file.getParentFile();
        if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())throw new IOException("Could not create settings directory");
        File tmp=File.createTempFile("modules",".tmp",dir);
        try {
            try(FileOutputStream out=new FileOutputStream(tmp)){prefs.store(out,"Drex HUD");out.getFD().sync();}
            if(!tmp.renameTo(file))throw new IOException("Could not save HUD settings");
        }finally{if(tmp.exists())tmp.delete();}
    }
    void update(GameAccess a) throws Exception {
        long now=System.nanoTime(); if(now-sample<450000000L)return;
        long previous=sample; sample=now;
        Object player=a.get("mc","player",a.mc),world=a.get("mc","world",a.mc);
        values[0]=a.call(a.mc,"fps")+" FPS";
        values[3]=new SimpleDateFormat("HH:mm",Locale.ROOT).format(new Date());
        Runtime r=Runtime.getRuntime();values[4]=(r.totalMemory()-r.freeMemory())/1048576+" MB";
        Arrays.fill(values,8,12,null);
        values[1]=values[2]=values[5]=values[6]=values[7]=null;
        if(player!=null && world!=null){
            double x=(double)a.call(player,"px"),y=(double)a.call(player,"py"),z=(double)a.call(player,"pz");
            values[1]=String.format(Locale.ROOT,"XYZ  %d  %d  %d",(int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z));
            values[2]=a.call(player,"facing").toString().toUpperCase(Locale.ROOT);
            values[5]="Day "+((long)a.call(world,"day")/24000L);
            if(lastWorld==world && previous>0)values[6]=String.format(Locale.ROOT,"%.1f m/s",Math.hypot(x-lastX,z-lastZ)*1e9/(now-previous));
            lastX=x;lastZ=z;
            if(enabled("Biome",false)){
                Object block=a.call(player,"pos");
                Object biome=a.method(world.getClass(),"getBiome",a.cls("posClass")).invoke(world,block);
                Optional<?> key=(Optional<?>)a.call(biome,"biomeKey");
                if(key.isPresent())values[8]=a.call(key.get(),"registryId").toString().replace("minecraft:","").replace('_',' ');
            }
            if(enabled("Ping",false)){
                Object net=a.call(a.mc,"netHandler");
                if(net!=null){
                    Object entry=a.method(net.getClass(),"playerEntry",UUID.class).invoke(net,a.call(player,"uuid"));
                    if(entry!=null)values[9]=a.call(entry,"ping")+" ms";
                }
            }
            if(enabled("Resource packs",false)){
                Collection<?> ids=(Collection<?>)a.call(a.call(a.mc,"packManager"),"packIds");
                values[10]=ids.size()+" packs";
            }
            long ticks=((long)a.call(world,"day")+6000)%24000;
            values[11]=String.format(Locale.ROOT,"%02d:%02d MC",ticks/1000,ticks%1000*60/1000);
            Object server=a.call(a.mc,"server");
            values[7]=server==null?"Singleplayer":String.valueOf(a.get("serverType","address",server));
        }
        lastWorld=world;
    }
    int pos(int i,String axis,int limit){
        int def=axis.equals("x")?2:3+i*6;
        int percent = Math.max(0, Math.min(100, number(axis+i,def)));
        return Math.round(percent / 100f * Math.max(0,limit));
    }
}
