package space.drexclient.menu;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.*;

/** Client-visible health and effects, rendered from the active world's entities. */
final class PlayerVitals {
    final GameAccess a;
    private final Object[] hearts=new Object[5];
    private static final String[] SPRITES={"container","full","half","absorbing_full","absorbing_half"};
    private Method label, fov;
    private long nextSample;
    private Object lastPlayer;
    private final List<Effect> rows=new ArrayList<>();
    boolean supported;
    PlayerVitals(GameAccess access) throws Exception {
        a=access;
        String schema=a.names.getProperty("mc");
        if(schema.startsWith("net.minecraft.class_")){
            String version=access.modern?"111":"120";
            if(!access.modern)try {
                Class.forName("net.minecraft.class_9779",false,a.loader);version="121";
            }catch(ClassNotFoundException ignored){}
            schema="fabric-"+version;
        }
        try(InputStream in=getClass().getResourceAsStream("/vitals-"+schema+".properties")){
            if(in!=null){a.names.load(in);supported=true;}
        }
    }
    private static Method declared(Class<?> owner,String name,Class<?>... args)throws Exception{
        Method method=owner.getDeclaredMethod(name,args);method.setAccessible(true);return method;
    }
    private static int units(double value,int maximum){
        return Math.max(0,Math.min(maximum,(int)Math.ceil(value)));
    }
    void drawPlayers(Object ctx,int width,int height,boolean health,BadgePresence badges,boolean absorption,int scale)throws Exception{
        Object world=a.get("mc","world",a.mc), self=a.get("mc","player",a.mc);
        if(world==null||self==null)return;
        List<?> players=(List<?>)a.call(world,"vPlayers");if(players.size()<2)return;
        Object renderer=a.get("mc","renderer",a.mc),cam=a.call(renderer,"camera"),pos=a.call(cam,"vCameraPos");
        if(fov==null)fov=declared(renderer.getClass(),a.names.getProperty("vFov"),a.cls("vCamera"),float.class,boolean.class);
        if(label==null)label=a.modern?declared(a.cls("vBaseRenderer"),a.names.getProperty("vLabel"),a.cls("entity"),double.class)
                :declared(a.cls("vBaseRenderer"),a.names.getProperty("vLabel"),a.cls("entity"));
        float tick=((Number)(a.names.containsKey("vCamTick")?a.call(cam,"vCamTick"):a.call(a.mc,"vOldTick"))).floatValue();
        double degrees=((Number)fov.invoke(renderer,cam,tick,true)).doubleValue();
        double focal=height*.5/Math.tan(Math.toRadians(degrees*.5));
        double yaw=Math.toRadians((float)a.call(cam,"cameraYaw")),pitch=Math.toRadians((float)a.call(cam,"cameraPitch"));
        double sy=Math.sin(yaw),cy=Math.cos(yaw),sp=Math.sin(pitch),cp=Math.cos(pitch);
        double ox=(double)a.get("vec3","vx",pos),oy=(double)a.get("vec3","vy",pos),oz=(double)a.get("vec3","vz",pos);
        Object dispatcher=a.call(a.mc,"vDispatch");
        for(Object player:players){
            if(player==self)continue;
            Object v=a.method(player.getClass(),"vLerp",float.class).invoke(player,tick);
            double dx=(double)a.get("vec3","vx",v)-ox,dz=(double)a.get("vec3","vz",v)-oz;
            double dy=(double)a.get("vec3","vy",v)-oy+((Number)a.call(player,"vHeight")).doubleValue()+.5;
            double dist=dx*dx+dy*dy+dz*dz,forward=dz*cy-dx*sy,depth=forward*cp-dy*sp;
            if(depth<.2 || dist>64*64)continue;
            int x=(int)Math.round(width*.5-focal*(dx*cy+dz*sy)/depth);
            int y=(int)Math.round(height*.5-focal*(dy*cp+forward*sp)/depth);
            if(x<0||x>=width||y<0||y>=height)continue;
            Object er=a.method(dispatcher.getClass(),"vRenderer",a.cls("entity")).invoke(dispatcher,player);
            if(!(boolean)(a.modern?label.invoke(er,player,dist):label.invoke(er,player)))continue;
            if(!(boolean)a.method(self.getClass(),"vCanSee",a.cls("entity")).invoke(self,player))continue;
            if(badges!=null){
                Object texture=badges.texture(a,(java.util.UUID)a.call(player,"uuid"));
                if(texture!=null){
                    Object name=player.getClass().getMethod("method_5476").invoke(player);
                    String labelText=(String)a.cls("textClass").getMethod("getString").invoke(name);
                    double unit=.025*focal/depth;
                    int size=Math.max(3,(int)Math.round(8*unit));
                    a.blit(ctx,texture,x-(int)Math.round(a.width(labelText)*unit/2)-size-2,y,size,size,0,0,32,32,32,32);
                }
            }
            if(!health)continue;
            int max=units(((Number)a.call(player,"vMax")).doubleValue(),80);
            int red=units(((Number)a.call(player,"vHealth")).doubleValue(),max);
            int gold=units(((Number)a.call(player,"vGold")).doubleValue(),80);
            int size=Math.min(12,Math.max(3,(int)Math.round(9*.025*focal/depth)));
            drawHearts(ctx,x,y-2,Math.max(2,size*scale/100),max,red,absorption?gold:0);
        }
    }
    private void drawHearts(Object ctx,int cx,int bottom,int size,int max,int hp,int absorption)throws Exception{
        int normal=(max+1)/2,total=normal+(absorption+1)/2;
        for(int i=0;i<total;i++){
            int column=i%10,row=i/10,count=Math.min(10,total-row*10),step=Math.max(2,size-1);
            int x=cx-((count-1)*step+size)/2+column*step,y=bottom-size-row*size;
            sprite(ctx,0,x,y,size);
            int points=i<normal?hp-i*2:absorption-(i-normal)*2;
            if(points>0)sprite(ctx,(i<normal?1:3)+(points==1?1:0),x,y,size);
        }
    }
    private void sprite(Object g,int index,int x,int y,int size)throws Exception{
        boolean legacy=Boolean.parseBoolean(a.names.getProperty("legacyHearts"));
        if(hearts[index]==null)hearts[index]=a.id(legacy?"minecraft:textures/gui/icons.png":
                "minecraft:textures/gui/sprites/hud/heart/"+SPRITES[index]+".png");
        int u=legacy?(index==0?16:index==1?52:index==2?61:index==3?160:169):0;
        a.blit(g,hearts[index],x,y,size,size,u,0,9,9,legacy?256:9,legacy?256:9);
    }
    static final class Effect {
        String name,level,time;
        int color,ticks,peak;
        Object icon;
        double fraction(){return ticks<0?1:Math.min(1,(double)ticks/Math.max(1,peak));}
    }
    private final Map<String,Effect> active=new HashMap<>();
    List<Effect> effects()throws Exception{
        Object player=a.get("mc","player",a.mc);long now=System.nanoTime();
        if(player==lastPlayer && now<nextSample)return rows;
        if(lastPlayer!=player)active.clear();lastPlayer=player;nextSample=now+100000000L;rows.clear();
        Set<String> seen=new HashSet<>();
        if(player!=null)for(Object fx:(Collection<?>)a.call(player,"vEffects")){
            String key=(String)a.call(fx,"vTranslation");
            String name=(String)a.method(a.cls("vTranslator"),"vTranslate",String.class,Object[].class).invoke(null,key,new Object[0]);
            int lv=(int)a.call(fx,"vLevel")+1,ticks=(int)a.call(fx,"vDuration");
            String[] roman={"I","II","III","IV","V","VI","VII","VIII","IX","X"};
            long sec=((long)ticks+19)/20;
            String time=ticks<0?"∞":String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);
            String identity=key+"#"+lv;seen.add(identity);
            Effect row=active.get(identity);
            if(row==null){
                row=new Effect();active.put(identity,row);
                String[] id=key.split("\\.",3);
                if(id.length==3)row.icon=a.id(id[1]+":textures/mob_effect/"+id[2]+".png");
                Object type=a.call(fx,"vType");
                if(a.names.containsKey("vHolder"))type=a.cls("vHolder").getMethod(a.names.getProperty("vValue")).invoke(type);
                row.color=0xff000000|((Number)a.call(type,"vColor")).intValue();
            }
            if(ticks>row.ticks||row.peak==0)row.peak=ticks;
            row.name=name;row.level=lv>0 && lv<=roman.length?roman[lv-1]:String.valueOf(lv);
            row.time=time;row.ticks=ticks;rows.add(row);
        }
        active.keySet().retainAll(seen);rows.sort((l,r)->l.name.compareTo(r.name));return rows;
    }
}
