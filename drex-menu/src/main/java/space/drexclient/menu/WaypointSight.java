package space.drexclient.menu;

import java.lang.reflect.*;
import java.util.WeakHashMap;

final class WaypointSight {
    private final WeakHashMap<WorldAtlas.Place,Sample> cache=new WeakHashMap<>();
    private static final class Sample {long expires;boolean visible;}
    private Constructor<?> context,vector;
    private Method clip,hitType;
    private Object block,fluid;
    private boolean sampled;
    void nextFrame(){sampled=false;}
    boolean visible(GameAccess a,Object world,Object player,Object eye,WorldAtlas.Place mark,double x,double y,double z,double dx,double dy,double dz)throws Exception{
        long now=System.nanoTime();
        Sample sample=cache.computeIfAbsent(mark,k->new Sample());
        if(now<sample.expires||sampled)return sample.visible;
        sampled=true;
        if(context==null){
            Class<?> vec=a.cls("vec3");
            vector=vec.getConstructor(double.class,double.class,double.class);
            for(Method m:a.cls("blockView").getMethods()){
                if(m.getParameterCount()!=1)continue;
                for(Constructor<?> c:m.getParameterTypes()[0].getConstructors()){
                    Class<?>[] p=c.getParameterTypes();
                    if(p.length!=5||p[0]!=vec||p[1]!=vec||!p[2].isEnum()||!p[3].isEnum()||!p[4].isInstance(player))continue;
                    for(Method type:m.getReturnType().getMethods()){
                        if(type.getParameterCount()!=0||!type.getReturnType().isEnum())continue;
                        if(type.getReturnType().getEnumConstants().length!=3)continue;
                        context=c;clip=m;hitType=type;block=p[2].getEnumConstants()[2];fluid=p[3].getEnumConstants()[0];break;
                    }
                    if(context!=null)break;
                }
                if(context!=null)break;
            }
            if(context==null)throw new NoSuchMethodException("World raycast unavailable");
        }
        double length=Math.sqrt(dx*dx+dy*dy+dz*dz),factor=Math.min(1,768/Math.max(1,length));
        Object end=vector.newInstance(x+dx*factor,y+dy*factor,z+dz*factor);
        Object hit=clip.invoke(world,context.newInstance(eye,end,block,fluid,player));
        sample.visible=((Enum<?>)hitType.invoke(hit)).ordinal()==0;
        sample.expires=now+400000000L;
        return sample.visible;
    }
}
