package space.drexclient.menu;

import java.io.*;
import java.lang.reflect.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;

/** A scoped loader for client mods whose startup only registers void Fabric event callbacks. */
public final class LiveEvents {
    private static final ThreadLocal<Session> opening = new ThreadLocal<>();
    private static final List<Slot> slots = new ArrayList<>();
    private static final String EVENT = "net/fabricmc/fabric/api/event/Event";
    private static final String REGISTER = "(Ljava/lang/Object;)V";
    private static final String BRIDGE = "space/drexclient/menu/LiveEvents";

    private static class Slot {
        final Object event;
        final Class<?> type;
        volatile Object target;
        Slot(Object event, Class<?> type) { this.event=event; this.type=type; }
        Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if(method.getDeclaringClass()==Object.class) {
                if(method.getName().equals("equals"))return proxy==args[0];
                if(method.getName().equals("hashCode"))return System.identityHashCode(proxy);
                return "Drex live event";
            }
            Object current=target;
            if(current!=null)try { return method.invoke(current,args); }
            catch(InvocationTargetException e){throw e.getCause();}
            return null;
        }
    }
    public static void register(Object event,Object listener)throws Exception {
        Session session=opening.get();
        if(session==null)throw new IllegalStateException("Outside client initialization");
        Class<?>[] interfaces=listener.getClass().getInterfaces();
        if(interfaces.length!=1)throw new IOException("Ambiguous callback");
        Class<?> type=interfaces[0];
        if(!Modifier.isPublic(type.getModifiers()) || !type.getName().startsWith("net.fabricmc.fabric.api."))throw new IOException("Unsupported event interface");
        for(Method m:type.getMethods())if(Modifier.isAbstract(m.getModifiers()) && m.getReturnType()!=void.class)
            throw new IOException("Event requires a return value");
        Slot slot=null;
        for(Slot s:slots)if(s.event==event && s.type==type && s.target==null){slot=s;break;}
        if(slot==null){
            slot=new Slot(event,type);
            Object proxy=java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},slot::invoke);
            Class.forName(EVENT.replace('/','.'),false,type.getClassLoader()).getMethod("register",Object.class).invoke(event,proxy);
            slots.add(slot);
        }
        session.owned.add(slot);slot.target=listener;
    }
    static final class Session implements Closeable {
        final URLClassLoader loader;
        final List<Slot> owned=new ArrayList<>();
        Session(URLClassLoader loader){this.loader=loader;}
        public void close()throws IOException{
            for(Slot s:owned)s.target=null;
            owned.clear();loader.close();
        }
    }
    static Session start(Path file,String entry,ClassLoader parent)throws Exception{
        byte[] original;
        try(JarFile jar=new JarFile(file.toFile())){
            JarEntry member=jar.getJarEntry(entry.replace('.','/')+".class");
            if(member==null || member.getSize()>2097152)throw new IOException("Missing or oversized entrypoint");
            try(InputStream in=jar.getInputStream(member);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                ProfileMods.copy(in,out,2097152);original=out.toByteArray();
            }
        }
        byte[] patched=instrument(original);
        URLClassLoader loader=new URLClassLoader(new URL[]{file.toUri().toURL()},parent){
            @Override protected Class<?> findClass(String name)throws ClassNotFoundException{
                if(name.equals(entry))return defineClass(name,patched,0,patched.length);
                return super.findClass(name);
            }
        };
        Session s=new Session(loader);
        try{
            // Fail closed when another loader already owns any copy of this entrypoint.
            Class<?> cls=Class.forName(entry,false,loader);
            if(cls.getClassLoader()!=loader)throw new IOException("Entrypoint already loaded at startup");
            opening.set(s);
            Class<?> api=Class.forName("net.fabricmc.api.ClientModInitializer",false,parent);
            api.getMethod("onInitializeClient").invoke(api.cast(cls.getConstructor().newInstance()));
            if(s.owned.isEmpty())throw new IOException("No supported event registrations");
            return s;
        }catch(Exception|LinkageError e){s.close();throw e;}
        finally{opening.remove();}
    }
    private static byte[] instrument(byte[] bytes)throws IOException{
        ClassReader cr=new ClassReader(bytes); ClassWriter cw=new ClassWriter(cr,0);
        final boolean[] valid={true}, found={false};
        cr.accept(new ClassVisitor(Opcodes.ASM9,cw){
            @Override public void visit(int version,int access,String name,String sig,String parent,String[] impl){
                if(!"java/lang/Object".equals(parent))valid[0]=false;
                super.visit(version,access,name,sig,parent,impl);
            }
            @Override public MethodVisitor visitMethod(int access,String name,String desc,String sig,String[] errors){
                MethodVisitor mv=super.visitMethod(access,name,desc,sig,errors);
                if(name.equals("<clinit>"))valid[0]=false;
                boolean ctor=name.equals("<init>"), init=name.equals("onInitializeClient")&&desc.equals("()V");
                if(!ctor&&!init)return mv;
                if(init)found[0]=true;
                return new MethodVisitor(Opcodes.ASM9,mv){
                    @Override public void visitMethodInsn(int op,String owner,String method,String descriptor,boolean itf){
                        if(init && op==Opcodes.INVOKEVIRTUAL && owner.equals(EVENT) && method.equals("register") && descriptor.equals(REGISTER)){
                            super.visitMethodInsn(Opcodes.INVOKESTATIC,BRIDGE,"register","(Ljava/lang/Object;Ljava/lang/Object;)V",false);return;
                        }
                        if(!(ctor && op==Opcodes.INVOKESPECIAL && owner.equals("java/lang/Object") && method.equals("<init>")))valid[0]=false;
                        super.visitMethodInsn(op,owner,method,descriptor,itf);
                    }
                    @Override public void visitFieldInsn(int op,String owner,String name,String desc){
                        if(!init || op!=Opcodes.GETSTATIC || !owner.startsWith("net/fabricmc/fabric/api/") || !desc.equals("L"+EVENT+";"))valid[0]=false;
                        super.visitFieldInsn(op,owner,name,desc);
                    }
                    @Override public void visitInvokeDynamicInsn(String n,String d,Handle b,Object... args){
                        if(!init || !"java/lang/invoke/LambdaMetafactory".equals(b.getOwner()))valid[0]=false;
                        super.visitInvokeDynamicInsn(n,d,b,args);
                    }
                    @Override public void visitTypeInsn(int op,String t){valid[0]=false;super.visitTypeInsn(op,t);}
                    @Override public void visitInsn(int op){if(op!=Opcodes.RETURN)valid[0]=false;super.visitInsn(op);}
                };
            }
        },0);
        if(!valid[0]||!found[0])throw new IOException("Mod requires normal Fabric startup");
        return cw.toByteArray();
    }
}
