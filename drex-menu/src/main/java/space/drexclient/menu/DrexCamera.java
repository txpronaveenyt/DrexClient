package space.drexclient.menu;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/** State shared by the Drex input hooks and Fabric's per-frame camera hooks. */
public final class DrexCamera {
    private static final Set<Integer> movement = new HashSet<>();
    private static Object player, world;
    private static boolean detached, initialize, holding;
    private static double x,y,z,heading,pitch, factor=4, current=1;
    private static long moved, zoomed;
    private static Method position;
    private static Field vx,vy,vz;
    static void reset() {
        movement.clear(); detached=false; holding=false; player=null; world=null;
        current=1; zoomed=0;
    }
    static void check(Object activeWorld) {
        if (world!=null && world!=activeWorld) reset();
    }
    static boolean input(GameAccess game,HudModules prefs,int key,int action) throws Exception {
        if (key==90 && prefs.enabled("cameraZoom",true)) {
            holding=action!=0;
            return true;
        }
        if (key==67 && prefs.enabled("cameraFree",true)) {
            if (action==1) {
                if(detached) reset();
                else {
                    Object local=game.get("mc","player",game.mc);
                    if(local==null)return false;
                    Class.forName("net.minecraft.class_304",false,game.loader).getMethod("method_1437").invoke(null);
                    player=local;world=game.get("mc","world",game.mc);
                    detached=true;initialize=true;movement.clear();
                }
            }
            return true;
        }
        if(detached && (key==87||key==83||key==65||key==68||key==32||key==340||key==344||key==341)) {
            if(action==0)movement.remove(key);else movement.add(key);
            return true;
        }
        return false;
    }
    public static boolean detached(){return detached;}
    public static boolean scroll(double steps) {
        if(!holding||!Double.isFinite(steps)||steps==0)return false;
        factor=Math.max(1.25,Math.min(32,factor*Math.pow(1.25,steps)));
        return true;
    }
    public static double fov(double original) {
        long now=System.nanoTime();
        double dt=zoomed==0?1.0/60:Math.min(.12,(now-zoomed)*1e-9);
        zoomed=now;double target=holding?factor:1;
        current+=(target-current)*(-Math.expm1(-14*dt));
        if(Math.abs(target-current)<.0001)current=target;
        return original/current;
    }
    public static boolean turn(Object entity,double dx,double dy) {
        if(!detached||entity!=player)return false;
        heading+=dx*.15;pitch=Math.max(-90,Math.min(90,pitch+dy*.15));
        return true;
    }
    static final double[] pose=new double[5];
    public static double[] frame(Object camera,float yaw,float angle) {
        if(!detached)return null;
        try {
            long now=System.nanoTime();
            if(initialize){
                if(position==null){
                    try{position=camera.getClass().getMethod("method_71156");}
                    catch(NoSuchMethodException older){position=camera.getClass().getMethod("method_19326");}
                    Class<?> vec=position.getReturnType();
                    vx=vec.getField("field_1352");vy=vec.getField("field_1351");vz=vec.getField("field_1350");
                }
                Object pos=position.invoke(camera);x=vx.getDouble(pos);y=vy.getDouble(pos);z=vz.getDouble(pos);
                heading=yaw;pitch=angle;initialize=false;moved=now;
            }
            double step=Math.min(.10,(now-moved)*1e-9)*(movement.contains(341)?18:7);moved=now;
            int f=axis(87,83),r=axis(68,65),u=(movement.contains(32)?1:0)-(movement.contains(340)||movement.contains(344)?1:0);
            step/=Math.max(1,Math.sqrt(f*f+r*r+u*u));double a=Math.toRadians(heading);
            x+=(r*Math.cos(a)-f*Math.sin(a))*step;z+=(r*Math.sin(a)+f*Math.cos(a))*step;y+=u*step;
            pose[0]=x;pose[1]=y;pose[2]=z;pose[3]=heading;pose[4]=pitch;return pose;
        }catch(ReflectiveOperationException ex){reset();return null;}
    }
    private static int axis(int positive,int negative){return (movement.contains(positive)?1:0)-(movement.contains(negative)?1:0);}
}
