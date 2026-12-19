package space.drexclient.menu;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Session announcements are scoped to a server. No account token is used. */
final class BadgePresence {
    private static final String DEFAULT_URL="https://api.drexclient.fun/v1/presence";
    private static final long SECOND=1000000000L;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(task->{
        Thread t=new Thread(task,"Drex multiplayer badges");t.setDaemon(true);return t;
    });
    private final Map<UUID,String> tags=new HashMap<>();
    private volatile Session session;
    private long nextCheck,nextPost;
    private volatile boolean busy;

    private static final class Session {
        final String address,room,own;
        final UUID player;
        volatile Set<String> members=Collections.emptySet();
        volatile long expires;
        Session(String address,UUID player) throws Exception {
            this.address=address;this.player=player;
            room=hash("drex-room-v1/"+address);
            own=tag(player);
        }
        String tag(UUID id) throws Exception {return hash(room+"/"+id);}
    }
    static String hash(String s) throws Exception {
        byte[] bytes=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        char[] digits="0123456789abcdef".toCharArray(),out=new char[bytes.length*2];
        for(int i=0;i<bytes.length;i++){int n=bytes[i]&255;out[i*2]=digits[n>>>4];out[i*2+1]=digits[n&15];}
        return new String(out);
    }
    void clear() {
        if(session!=null){session=null;tags.clear();nextPost=0;}
    }
    void tick(GameAccess a,boolean enabled) {
        if(!enabled){clear();return;}
        long now=System.nanoTime();
        if(now<nextCheck)return;
        nextCheck=now+SECOND;
        try {
            Object server=a.call(a.mc,"server"),player=a.get("mc","player",a.mc);
            if(server==null || player==null || a.get("mc","world",a.mc)==null){clear();return;}
            String address=((String)a.get("serverType","address",server)).trim().toLowerCase(Locale.ROOT);
            if(address.endsWith(":25565") && (address.startsWith("[") || address.indexOf(':')==address.lastIndexOf(':')))
                address=address.substring(0,address.length()-6);
            UUID id=(UUID)a.call(player,"uuid");
            if(session==null || !id.equals(session.player) || !address.equals(session.address)){
                clear();session=new Session(address,id);
            }
            if(busy || now<nextPost)return;
            final Session here=session;
            busy=true;nextPost=now+15*SECOND;
            worker.execute(()->{
                try {
                    Set<String> active=heartbeat(here.room,here.own);
                    here.members=active;here.expires=System.nanoTime()+35*SECOND;
                } catch(Exception ignored) {
                    // A disconnected service cannot mark any additional players.
                } finally {busy=false;}
            });
        } catch(Exception | LinkageError e){clear();}
    }
    private static HttpURLConnection connect(String method) throws Exception {
        URL u=new URL(System.getProperty("drex.badges.url",DEFAULT_URL));
        if(!"https".equals(u.getProtocol()) && !("http".equals(u.getProtocol()) && "127.0.0.1".equals(u.getHost())))
            throw new IOException("Badge endpoint requires HTTPS");
        HttpURLConnection c=(HttpURLConnection)u.openConnection();
        c.setRequestMethod(method);c.setConnectTimeout(3500);c.setReadTimeout(4000);
        c.setInstanceFollowRedirects(false);c.setUseCaches(false);
        return c;
    }
    static Set<String> heartbeat(String room,String own) throws Exception {
        HttpURLConnection c=connect("POST");
        try {
            byte[] body=(room+"\n"+own+"\n").getBytes(StandardCharsets.US_ASCII);
            c.setDoOutput(true);c.setFixedLengthStreamingMode(body.length);
            c.setRequestProperty("Content-Type","text/plain; charset=us-ascii");
            try(OutputStream out=c.getOutputStream()){out.write(body);}
            if(c.getResponseCode()!=200 || !"1".equals(c.getHeaderField("X-Drex-Badges")))throw new IOException("No badge service");
            int max=4096*65;
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){
                byte[] buf=new byte[4096];int n;
                while((n=in.read(buf))!=-1){if(bytes.size()+n>max)throw new IOException("Roster too large");bytes.write(buf,0,n);}
            }
            Set<String> active=new HashSet<>();
            for(String value:bytes.toString("US-ASCII").split("\n")){
                if(!value.matches("[0-9a-f]{64}"))throw new IOException("Invalid badge roster");
                active.add(value);
            }
            return active;
        } finally {c.disconnect();}
    }
    private java.lang.reflect.Method lookup;
    private boolean checked;
    private final Map<Object,Object> tabIcons=new IdentityHashMap<>();
    private Object mark;
    Object texture(GameAccess a, UUID id) {
        try {
            boolean showDefault = false;
            Object player = a.get("mc", "player", a.mc);
            if (player != null && id.equals(a.call(player, "uuid"))) showDefault = true;
            if (!showDefault) {
                Session here = session;
                if (here != null && System.nanoTime() < here.expires) {
                    String tag = tags.get(id);
                    if (tag == null) {
                        if (tags.size() >= 4096) tags.clear();
                        tag = here.tag(id);
                        tags.put(id, tag);
                    }
                    showDefault = here.members.contains(tag);
                }
            }
            if (!checked) {
                checked = true;
                try {
                    lookup = Class.forName("space.drexclient.wardrobe.SharedWardrobe", false, a.loader)
                            .getMethod("badge", UUID.class);
                } catch (ClassNotFoundException ignored) {
                    // The Drex Mark also works without the optional Fabric companion.
                }
            }
            if (lookup != null) {
                Object chosen = lookup.invoke(null, id);
                if (chosen != null) return chosen;
            }
            if (showDefault && mark == null) {
                try (InputStream in = BadgePresence.class.getResourceAsStream("/drex-mark.png")) {
                    Object pixels = a.method(a.cls("image"), "read", InputStream.class).invoke(null, in);
                    mark = a.registerTexture(a.newTexture(pixels), "drex_mark");
                }
            }
            return showDefault ? mark : null;
        } catch (Exception | LinkageError ignored) {
            return null;
        }
    }
    void drawTab(GameAccess a,Object ctx,Object name,int x,int y){
        Object tex=tabIcons.get(name);
        if(tex!=null)try{a.blit(ctx,tex,x,y,8,8,0,0,32,32,32,32);}catch(Exception ignored){}
    }
    Object decorate(GameAccess a,Object original,Object entry){
        if(original==null)return null;
        try{
            Object profile=a.call(entry,"badgeProfile");UUID id=(UUID)a.call(profile,"badgeUuid");
            Object texture=texture(a,id);
            if(texture==null){
                Session here=session;
                if(here==null||System.nanoTime()>=here.expires)return original;
                String tag=tags.get(id);
                if(tag==null){if(tags.size()>=4096)tags.clear();tag=here.tag(id);tags.put(id,tag);}
                if(!here.members.contains(tag))return original;
            }
            Object prefix=a.method(a.cls("textClass"),"badgeLiteral",String.class).invoke(null,texture==null?"\ue781 ":"   ");
            Object name=a.method(prefix.getClass(),"badgeAppend",a.cls("textClass")).invoke(prefix,original);
            if(texture!=null){if(tabIcons.size()>1024)tabIcons.clear();tabIcons.put(name,texture);}
            return name;
        }catch(Exception|LinkageError ignored){return original;}
    }
}
