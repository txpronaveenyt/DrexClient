package space.drexclient.menu;

import java.io.*;
import java.util.*;

public final class GameMenu {
    private enum Page { MODS, BASE, EDIT, MODULES, NOTICE, ACCOUNT, REMOVE_ACCOUNT, ADD_ACCOUNT, LOCAL_ACCOUNT, MAP, PLACES, PLACE, ICONS, NAV }
    private static final int WHITE=0xfff5f4f5,GRAY=0xffc4c0c2,RED=0xffec3657,INK=0xed161416;
    private static GameMenu ui;
    private static Object failedScreen;
    private final GameAccess a;
    private final HudModules hud;
    private final WorldAtlas atlas;
    private final WorldAtlas.Surface mini, chart;
    private int mapX,mapZ,zoom=2,placeX,placeZ,placeColor,listOffset;
    private String placeName="", bindTarget="key";
    private Page placeBack=Page.MAP, navBack=Page.EDIT;
    private boolean naming,replaceText;
    private int inputField,iconPage;
    private final String[] coordinates={"","",""};
    private String placeIcon="",iconSearch="";
    private String editText(){
        if(page==Page.LOCAL_ACCOUNT)return localName;
        if(page==Page.ICONS)return iconSearch;
        return inputField==0?placeName:coordinates[inputField-1];
    }
    private void editText(String value){
        if(page==Page.LOCAL_ACCOUNT){localName=value;return;}
        if(page==Page.ICONS){iconSearch=value;iconPage=0;}
        else if(inputField==0)placeName=value;else coordinates[inputField-1]=value;
    }
    private void focusField(int field){inputField=field;naming=true;replaceText=true;}
    private Integer coordinate(int i){
        try{return Integer.valueOf(coordinates[i]);}catch(NumberFormatException ignored){return null;}
    }
    private int openingPlaceKey=-1;
    private WorldAtlas.Place selectedPlace;
    private boolean atlasError;
    public static float brightness(float vanilla){return ui!=null && ui.hud.enabled("Fullbright",false)?1f:vanilla;}
    public static boolean character(int cp){
        if(ui==null || !ui.naming || (ui.page!=Page.PLACE && ui.page!=Page.ICONS && ui.page!=Page.LOCAL_ACCOUNT) || !Character.isValidCodePoint(cp))return false;
        if(ui.openingPlaceKey>=0 && Character.toUpperCase(cp)==ui.openingPlaceKey){
            ui.openingPlaceKey=-1;return true;
        }
        if(Character.isISOControl(cp))return true;
        String prev=ui.replaceText?"":ui.editText();
        if(ui.page==Page.PLACE&&ui.inputField>0 && !(cp>='0'&&cp<='9'||cp=='-'&&prev.isEmpty()))return true;
        if(prev.length()<64){ui.editText(prev+new String(Character.toChars(cp)));ui.replaceText=false;}
        return true;
    }
    private final List<Hit> hits=new ArrayList<>();
    private final Map<String,Object> nativeButtons=new LinkedHashMap<>();
    private final Map<String,String> labels=new HashMap<>();
    private Object screen,g,firstChild;
    private int width,height,mx,my,focus=-1,drag=-1,offsetX,offsetY,group;
    private TitlePanorama titlePanorama;
    private boolean title,fromWorld,binding,panoramaFailed,searching;
    private int consumedCode=-1;
    private long opened=System.nanoTime();
    private Page page=Page.BASE,back=Page.BASE;
    private String notice="",noticeTitle="",query="",account;
    private static final String[] GROUPS={"All","HUD","World","Network"};
    private interface Action {void run() throws Exception;}
    private static final class Hit {
        final int x,y,w,h;final Action action;
        Hit(int x,int y,int w,int h,Action action){this.x=x;this.y=y;this.w=w;this.h=h;this.action=action;}
        boolean at(int x,int y){return x>=this.x&&x<this.x+w&&y>=this.y&&y<this.y+h;}
    }
    private GameMenu(GameAccess access) throws Exception {
        a=access;
        hud=new HudModules(new File(System.getProperty("drex.menu.dir",new File(a.directory,"config/drexclient/menu").getPath())));
        atlas=new WorldAtlas(a);mini=atlas.new Surface(56,56);chart=atlas.new Surface(144,80);
        try { account=(String)a.call(a.call(a.mc,"session"),"user"); }
        catch (ReflectiveOperationException e) { account="Account"; }
        editorBinding(hud.number("key",344));
    }
    private static native long hudInsets();
    private static native void pauseFrameDrawn();
    private static native void editorBinding(int key);
    private static native void hudAvailable(boolean available);

    private static long retryScreenAt;
    public static boolean render(Object sc,Object ctx,int x,int y,float dt,boolean title){
        if(sc==failedScreen && System.nanoTime()<retryScreenAt)return false;
        failedScreen=null;
        try{
            if(ui==null)ui=new GameMenu(new GameAccess(sc));
            ui.draw(sc,ctx,x,y,title);
            if (!title) {
                if (ui.page == Page.BASE && !ui.nativeButtons.containsKey("menu.returnToGame")) {
                    retryScreenAt = System.nanoTime()+1000000000L; failedScreen = sc;
                    return false;
                }
                pauseFrameDrawn();
            }
            return true;
        }catch(Exception|LinkageError e){e.printStackTrace();retryScreenAt=System.nanoTime()+1000000000L;failedScreen=sc;return false;}
    }
    private static Class<?> unsupportedKeyboard;
    public static boolean key(Object handler,int code,int action){
        // Some launch paths skip the title screen and go straight into a world.
        if (ui == null) {
            if (action != 1 || unsupportedKeyboard == handler.getClass()) return false;
            try { ui = new GameMenu(new GameAccess(handler, true)); }
            catch (Exception | LinkageError e) { unsupportedKeyboard = handler.getClass(); return false; }
        }
        try{if(failedScreen!=null && ui.a.current()==failedScreen)return false;return ui.keyboard(code,action);}catch(Exception e){ui.error(e);return false;}
    }
    public static boolean click(Object mouse,int button,int action){
        if(ui==null)return false;
        try{if(failedScreen!=null && ui.a.current()==failedScreen)return false;return ui.pointer(mouse,button,action);}catch(Exception e){ui.error(e);return true;}
    }
    private final BadgePresence badges=new BadgePresence();
    public static Object badgeName(Object original,Object entry) {
        if(ui==null)return original;
        return ui.badges.decorate(ui.a,original,entry);
    }

    private static Class<?> unsupportedHud;
    private static Object frameContext;
    public static void beginHud(Object ctx){frameContext=ctx;}
    public static void endHud(){
        Object ctx=frameContext;
        frameContext=null;
        if(ui==null) {
            if(ctx==null || ctx.getClass()==unsupportedHud)return;
            try { ui=new GameMenu(new GameAccess(ctx,true)); }
            catch(Exception | LinkageError e){unsupportedHud=ctx.getClass();return;}
        }
        ui.badges.tick(ui.a,ui.hud.enabled("Drex badges",true));
        try{
            if(ui.a.current()==null){
                ui.g=ctx;ui.size(ctx);ui.drawHud(false);hudAvailable(true);
            }
        }catch(Exception | LinkageError e){hudAvailable(false);if(!ui.hudError){e.printStackTrace();ui.hudError=true;}}
    }
    private boolean hudError;
    private void size(Object ctx)throws Exception{
        width=(int)a.call(ctx,"width");height=(int)a.call(ctx,"height");
    }
    private void draw(Object sc,Object ctx,int x,int y,boolean isTitle)throws Exception{
        if(sc!=screen){
            if(isTitle){page(Page.BASE);fromWorld=false;panoramaFailed=false;}
            nativeButtons.clear();labels.clear();
            opened=System.nanoTime();screen=sc;firstChild=null;focus=-1;drag=-1;}
        if(isTitle)badges.clear();
        title=isTitle;g=ctx;mx=x;my=y;size(ctx);
        List<?> list=(List<?>)a.get("screen","items",sc);
        if(!list.isEmpty()&&list.get(0)!=firstChild){
            firstChild=list.get(0);nativeButtons.clear();labels.clear();
            for(Object b:list){
                if(!a.cls("widget").isInstance(b))continue;
                try { String key=a.translation(b);
                if(!key.isEmpty()){nativeButtons.put(key,b);labels.put(key,a.caption(b));}
                } catch (ReflectiveOperationException ignored) { /* Ignore unsupported mod widgets. */ }
            }
        }
        hits.clear();
        if(isTitle){
            if(!panoramaFailed)try{
                if(titlePanorama==null)titlePanorama=new TitlePanorama(a);
                titlePanorama.draw(ctx,width,height);
            }catch(Exception|LinkageError e){e.printStackTrace();panoramaFailed=true;}
            if(panoramaFailed)a.panorama(sc,ctx);
            rect(0,0,width,height,0x9b070707);
        }else rect(0,0,width,height,0x9206090b);
        switch(page){
            case BASE: if(isTitle)home();else pause();toolbar();break;
            case EDIT: editor();break;
            case MODULES: modules();break;
            case MAP: worldMap();break;
            case PLACES: places();break;
            case ICONS: iconPicker();break;
            case PLACE: placeForm();break;
            case NAV: navigation();break;
            case MODS:
                modCatalog();break;
            case ACCOUNT:
                accountList();break;
            case REMOVE_ACCOUNT:
                String[] target=selectedProfile();
                if(target==null){page(Page.ACCOUNT);break;}
                menuCard("Remove "+target[1]+"?","Remove from device",()->{page(Page.ACCOUNT);requestAccount("remove",target[0]);},"Keep account",()->page(Page.ACCOUNT));break;
            case ADD_ACCOUNT:
                menuCard("Add account","Local profile",()->{localName="";page(Page.LOCAL_ACCOUNT);focusField(0);},"Microsoft",()->{page(Page.ACCOUNT);waitingForMicrosoft=true;new ProcessBuilder("xdg-open","drexclient:accounts/add").start();});break;
            case LOCAL_ACCOUNT:
                menuCard("New local profile",localName.isEmpty()?"Enter player name":localName,()->focusField(0),"Use this profile",()->{
                    if(localName.matches("[a-zA-Z0-9_]{3,16}")){naming=false;requestAccount("local",localName);}
                    else notice("Player name","Use 3–16 letters, digits or underscores.");
                });break;
            case NOTICE: dialog(noticeTitle,notice);break;
        }
        int veil=48-(int)Math.min(48,(System.nanoTime()-opened)/3000000);
        if(veil>0)rect(0,0,width,height,veil<<24);
    }
    private void rect(int x,int y,int w,int h,int c)throws Exception{a.rect(g,x,y,w,h,c);}
    private void text(String s,int x,int y,int c)throws Exception{a.text(g,s,x,y,c);}
    private String fit(String s,int width)throws Exception{
        if(a.width(s)<=width)return s;
        int n=s.length();while(n>0&&a.width(s.substring(0,n)+"…")>width)n--;
        return s.substring(0,n)+"…";
    }
    private void page(Page next){opened=System.nanoTime();page=next;naming=false;focus=-1;drag=-1;binding=false;searching=false;hits.clear();}
    private void notice(String name,String message){back=page;noticeTitle=name;notice=message;page(Page.NOTICE);}
    private void error(Exception e){e.printStackTrace();notice("Could not open","This action is unavailable in this profile.");}
    private void button(int x,int y,int w,int h,String caption,int icon,boolean accent,Action action)throws Exception{
        Hit hit=new Hit(x,y,w,h,action);boolean hover=hit.at(mx,my)||focus==hits.size();hits.add(hit);
        int border=hover?0xfffa6b86:accent?0xffa93950:0xff514b4d;
        rect(x,y,w,h,border);rect(x+1,y+1,w-2,h-2,accent?0xff8b1d38:hover?0xf7363034:INK);
        if(accent)for(int row=1;row<h-1;row++){
            int light=(h-row)*42/h+(hover?14:0);
            rect(x+1,y+row,w-2,1,0xff000000|((134+light)<<16)|((22+light/3)<<8)|(51+light/2));
        }
        int size=Math.min(h-5,icon==0?18:12);
        String label=fit(caption,Math.max(1,w-(icon<0?5:size+6)));
        int mid=x+w/2;
        if(icon>=0){int start=caption.isEmpty()?mid-size/2:mid-(size+3+a.width(label))/2;
            icon(icon,start,y+(h-size)/2,size);if(!label.isEmpty())mid=start+size+3+a.width(label)/2;}
        if(!label.isEmpty())text(label,mid,y+(h-8)/2,action==null?0xff938e90:WHITE);
    }
    private boolean iconFailure;
    private void icon(int index,int x,int y,int size) throws Exception {
        if (!iconFailure) try {
            a.icon(g,index,x,y,size);
            return;
        } catch (ReflectiveOperationException | IOException | RuntimeException | LinkageError e) {
            iconFailure=true;
            e.printStackTrace();
        }
        drawIconMask(index,x,y,size);
    }

    private int[][] iconMasks;
    private void drawIconMask(int index,int x,int y,int size) throws Exception {
        if(iconMasks==null){
            int[][] masks=new int[32][25];
            try(java.io.DataInputStream in=new java.io.DataInputStream(
                    GameMenu.class.getResourceAsStream("/control-masks.bin"))){
                for(int[] mask:masks)for(int row=0;row<mask.length;row++)mask[row]=in.readInt();
            }
            iconMasks=masks;
        }
        if(index<0||index>=iconMasks.length)return;
        int[] mask=iconMasks[index];
        for(int dy=0;dy<size;dy++){
            int bits=mask[1+(2*dy+1)*24/(2*size)];
            int start=-1;
            for(int dx=0;dx<=size;dx++){
                boolean filled=dx<size && (bits & (1<<((2*dx+1)*24/(2*size))))!=0;
                if(filled && start<0)start=dx;
                if(!filled && start>=0){rect(x+start,y+dy,dx-start,1,mask[0]);start=-1;}
            }
        }
    }
    private void logo(int cx,int y,int size)throws Exception{
        int tw=a.width("§lDREXCLIENT"),left=cx-(tw+size+6)/2;
        icon(0,left,y,size);text("§lDREXCLIENT",left+size+6+tw/2,y+(size-8)/2,WHITE);
    }
    private void nativeButton(String key,int x,int y,int w,int h,int icon,boolean accent)throws Exception{
        Object b=nativeButtons.get(key);if(b==null)return;
        boolean enabled=(boolean)a.get("widget","active",b);
        button(x,y,w,h,labels.get(key),icon,accent,enabled?()->press(b):null);
    }
    private void press(Object b)throws Exception{
        if(a.modern){
            Object input=a.cls("keyInput").getConstructor(int.class,int.class,int.class).newInstance(257,0,0);
            a.method(b.getClass(),"press",a.cls("input")).invoke(b,input);
        }else a.method(b.getClass(),"press").invoke(b);
        focus=-1;
    }
    private void home()throws Exception{
        int count=5,bh=Math.min(23,Math.max(13,(height-71)/(count+2))), gap=3,bw=Math.min(146,width/2-14);
        int x=(width-bw)/2, top=Math.max(30,(height-(count+1)*(bh+gap)-32)/2);
        logo(x+bw/2,top,Math.min(27,bh+4));int y=top+bh+9;
        String single=nativeButtons.containsKey("menu.singleplayer")?"menu.singleplayer":"menu.playdemo";
        nativeButton(single,x,y,bw,bh,1,false);y+=bh+gap;
        if(nativeButtons.containsKey("menu.multiplayer"))nativeButton("menu.multiplayer",x,y,bw,bh,7,false);
        else button(x,y,bw,bh,"Multiplayer",7,false,()->notice("Multiplayer","Unavailable in the Minecraft demo."));
        y+=bh+gap;
        button(x,y,bw,bh,"Cosmetics",8,false,()->notice("Cosmetics","Coming soon"));y+=bh+gap;
        button(x,y,bw,bh,"Mods",2,false,()->{if(a.mods)page(Page.MODS);else notice("Mods","The mod list is available in Fabric profiles.");});y+=bh+gap;
        button(x,y,bw,bh,"Store",9,false,()->notice("Store","Coming soon"));y+=bh+Math.max(6,bh/2);
        nativeButton("menu.quit",x+12,y,bw-24,bh,10,true);
        int left=x+bw+6, right=width-5;
        int labelWidth=Math.min(right-left,Math.max(64,a.width(account)+24));
        int size=Math.min(98,Math.min(height/3,(right-left)*164/112));
        int cx=Math.max(left+labelWidth/2,Math.min(right-(labelWidth+1)/2,width*7/8));
        int topY=(height-size-20)/2;
        avatar(account,cx,topY,size);
        int modelWidth=size*112/164;
        hits.add(new Hit(cx-modelWidth/2,topY,modelWidth,size,this::openAccounts));
        button(cx-labelWidth/2,topY+size,labelWidth,20,account,1,false,this::openAccounts);
    }
    private void pause()throws Exception{
        String[] keys={"menu.returnToGame","options.title","menu.shareToLan","gui.stats","gui.advancements","menu.disconnect","menu.returnToMenu"};
        List<String> buttons=new ArrayList<>();for(String k:keys)if(nativeButtons.containsKey(k))buttons.add(k);
        for(String k:nativeButtons.keySet())if((k.equals("menu.options")||k.equals("menu.openToLan")||k.equals("menu.advancements"))&&!buttons.contains(k))buttons.add(Math.min(1,buttons.size()),k);
        int h=Math.min(21,Math.max(12,(height-65)/(buttons.size()+1))),w=Math.min(154,width-24);
        int top=Math.max(30,(height-buttons.size()*(h+2)-28)/2);
        logo(width/2,top,h+2);int y=top+h+7;
        for(String k:buttons){nativeButton(k,(width-w)/2,y,w,h,-1,false);y+=h+2;}
    }
    private void toolbar()throws Exception{
        int s=Math.min(24,Math.max(17,height/11)),x=width-5-s,y=5;
        button(x,y,s,s,"",0,true,()->page(Page.EDIT));x-=s+3;
        button(x,y,s,s,"",6,false,()->new ProcessBuilder("xdg-open",a.directory.toURI().toString()).start());x-=s+3;
        Object options=nativeButtons.get("menu.options");
        if(options==null)options=nativeButtons.get("options.title");
        final Object opt=options;
        button(x,y,s,s,"",5,false,opt==null?null:()->press(opt));x-=s+3;
        if(a.replay){button(x,y,s,s,"",4,false,()->a.replayViewer());x-=s+3;}
        button(x,y,s,s,"",3,false,()->a.screen(a.cls("chat").getConstructor(a.cls("screen"),a.cls("optsClass")).newInstance(screen,a.get("mc","opts",a.mc))));x-=s+3;
        button(x,y,s,s,"",2,false,()->page(Page.MODULES));x-=s+3;

    }
    private List<String[]> installed;
    private int modPage;
    private void modCatalog()throws Exception {
        if(installed==null)installed=a.installedMods();
        int w=Math.min(300,width-16),x=(width-w)/2,rows=Math.max(1,Math.min(8,(height-65)/22));
        int last=Math.max(0,(installed.size()-1)/rows),top=(height-rows*22-55)/2;
        modPage=Math.min(last,modPage);
        rect(x-3,top,w+6,rows*22+54,INK);rect(x-3,top,w+6,2,RED);
        text("Installed mods · "+installed.size(),width/2,top+9,WHITE);
        for(int i=0;i<rows && modPage*rows+i<installed.size();i++){
            String[] entry=installed.get(modPage*rows+i);
            button(x,top+22+i*22,w,20,fit(entry[0],w-22),2,false,()->notice(entry[0],entry[1]));
        }
        int y=top+24+rows*22;
        button(x,y,24,20,"‹",-1,false,modPage>0?()->modPage--:null);
        button(x+27,y,w/2-30,20,"Manage",-1,false,a.modMenuInstalled?()->a.modMenu(screen):null);
        button(x+w/2,y,w/2-27,20,"Back",-1,false,()->page(Page.BASE));
        button(x+w-24,y,24,20,"›",-1,false,modPage<last?()->modPage++:null);
    }
    private final List<String[]> profiles=new ArrayList<>();
    private PlayerPreview preview;
    private String selectedId="";
    private String localName="",accountStatus="";
    private int accountPage;
    private boolean accountBusy,waitingForMicrosoft;
    private long nextAccountCheck;
    private void pollMicrosoftResult()throws IOException{
        if(!waitingForMicrosoft || accountBusy || System.nanoTime()<nextAccountCheck)return;
        nextAccountCheck=System.nanoTime()+400000000L;
        File result=new File(System.getProperty("drex.account.channel")+".result");
        if(!result.isFile())return;
        String id;
        try(DataInputStream in=new DataInputStream(new FileInputStream(result))){id=in.readUTF();}
        result.delete();waitingForMicrosoft=false;
        if(id.isEmpty())requestAccount("list","");else requestAccount("use",id);
    }
    private void openAccounts()throws Exception{
        if(!title || a.get("mc","world",a.mc)!=null){notice("Accounts","Leave the world before switching.");return;}
        page(Page.ACCOUNT);requestAccount("list","");
    }
    private String[] selectedProfile(){
        for(String[] p:profiles)if(p[0].equals(selectedId))return p;
        return null;
    }
    private void avatar(String username,int cx,int y,int h)throws Exception{
        if(preview==null)preview=new PlayerPreview(a);
        preview.draw(g,username,cx,y,h);
    }
    private void accountList()throws Exception{
        pollMicrosoftResult();
        int w=Math.min(360,width-16),left=(width-w)/2;
        int rows=Math.max(1,Math.min(5,(height-80)/22)),h=rows*22+67,top=(height-h)/2;
        int lw=w*55/100,x=left+5,right=left+lw+12,rw=w-lw-17;
        int last=Math.max(0,(profiles.size()-1)/rows);accountPage=Math.min(last,accountPage);
        rect(left,top,w,h,INK);rect(left,top,w,2,RED);
        text(accountStatus.isEmpty()?"Accounts":accountStatus,left+lw/2,top+8,WHITE);
        for(int i=0;i<rows&&accountPage*rows+i<profiles.size();i++){
            String[] p=profiles.get(accountPage*rows+i);
            button(x,top+22+i*22,lw-5,20,p[1]+" · "+p[2],1,p[0].equals(selectedId),accountBusy?null:()->selectedId=p[0]);
        }
        int y=top+rows*22+22;
        button(x,y,20,18,"‹",-1,false,accountPage>0?()->accountPage--:null);
        button(x+22,y,lw-49,18,"Add account",1,true,accountBusy?null:()->page(Page.ADD_ACCOUNT));
        button(x+lw-25,y,20,18,"›",-1,false,accountPage<last?()->accountPage++:null);
        button(x,y+21,lw-5,18,"Done",-1,false,()->page(Page.BASE));
        String[] p=selectedProfile();
        avatar(p==null?account:p[3],right+rw/2,top+6,Math.min(h-66,rw*164/112));
        text(fit(p==null?account:p[1],rw),right+rw/2,y-12,WHITE);
        button(right,y,rw,18,"Use account",-1,true,p==null||accountBusy?null:()->requestAccount("use",p[0]));
        button(right,y+21,rw,18,"Remove",-1,false,p==null||accountBusy?null:()->page(Page.REMOVE_ACCOUNT));
    }
    private void requestAccount(String operation,String id){
        if(accountBusy)return;
        String address=System.getProperty("drex.account.channel","");
        if(address.isEmpty()){notice("Accounts","Open this game from DrexClient to manage profiles.");return;}
        Object origin=screen;
        accountBusy=true;accountStatus="Loading…";
        Thread worker=new Thread(()->{
            try{
                String[] parts;
                try(DataInputStream channel=new DataInputStream(new FileInputStream(address))){parts=channel.readUTF().split("/",2);}
                try(java.net.Socket socket=new java.net.Socket("127.0.0.1",Integer.parseInt(parts[0]))){
                    socket.setSoTimeout(70000);
                    DataOutputStream out=new DataOutputStream(socket.getOutputStream());
                    DataInputStream in=new DataInputStream(socket.getInputStream());
                    out.writeUTF(parts[1]);out.writeUTF(operation);if(!operation.equals("list"))out.writeUTF(id);
                    out.flush();if(!in.readUTF().isEmpty())throw new IOException();
                    if(operation.equals("list")||operation.equals("remove")){
                        List<String[]> result=new ArrayList<>();
                        int count=in.readInt();
                        for(int i=0;i<count;i++)result.add(new String[]{in.readUTF(),in.readUTF(),in.readBoolean()?"Microsoft":"Local",in.readUTF()});
                        ((java.util.concurrent.Executor)a.mc).execute(()->{profiles.clear();profiles.addAll(result);
                            if(selectedProfile()==null && !profiles.isEmpty()){
                                selectedId=profiles.get(0)[0];
                                for(String[] item:profiles)if(account.equalsIgnoreCase(item[3]))selectedId=item[0];
                            }
                            accountStatus="";accountBusy=false;});
                    }else{
                        String name=in.readUTF();boolean online=in.readBoolean();
                        LiveSession session=new LiveSession(a);
                        session.prepare(name,online,in.readUTF(),in.readUTF());
                        ((java.util.concurrent.Executor)a.mc).execute(()->{
                            accountBusy=false;accountStatus="";
                            try{
                                if(a.current()!=origin || (page!=Page.ACCOUNT && page!=Page.LOCAL_ACCOUNT))return;
                                session.apply();account=name;System.setProperty("drex.account.mode",online?"Online":"Offline");page(Page.BASE);
                            }catch(Exception e){notice("Accounts","Could not apply the profile on this version.");}
                        });
                    }
                }
            }catch(Exception e){
                System.err.println("Drex account switch: "+e.getClass().getSimpleName());
                ((java.util.concurrent.Executor)a.mc).execute(()->{accountStatus="";accountBusy=false;notice("Accounts","Could not load the profile. Check the account or game version.");});
            }
        },"Drex session");
        worker.setDaemon(true);worker.start();
    }
    private void menuCard(String heading,String first,Action open,String second,Action other)throws Exception{
        int w=Math.min(210,width-24),x=(width-w)/2,y=height/2-48;
        rect(x-5,y,w+10,99,INK);rect(x-5,y,w+10,2,RED);text(fit(heading,w),width/2,y+9,WHITE);
        button(x,y+25,w,20,first,-1,true,open);button(x,y+48,w,20,second,-1,false,other);
        button(x,y+71,w,20,"Back",-1,false,()->page(Page.BASE));
    }
    private void dialog(String title,String message)throws Exception{
        int w=Math.min(216,width-20),h=79,x=(width-w)/2,y=(height-h)/2;
        rect(x,y,w,h,0xfb1d191c);rect(x,y,w,2,RED);
        text(title,width/2,y+13,WHITE);text(fit(message,w-10),width/2,y+32,GRAY);
        button(width/2-38,y+50,76,19,"Done",-1,true,()->page(page==Page.ACCOUNT?Page.BASE:back));
    }
    private void editor() throws Exception {
        boolean guides=hud.enabled("guides",false),snap=hud.enabled("snap",true);
        if(guides){rect(width/2,0,1,height,0x60ffffff);rect(0,height/2,width,1,0x60ffffff);}
        drawHud(true);
        int cx=width/2,cy=height/2;
        icon(0,cx-18,cy-42,36);
        button(cx-66,cy+2,132,23,"Drex Settings",5,true,()->page(Page.MODULES));
        button(cx-66,cy+29,65,17,"Snap "+(snap?"ON":"OFF"),-1,false,()->toggle("snap",true));
        button(cx+2,cy+29,64,17,"Guides "+(guides?"ON":"OFF"),-1,false,()->toggle("guides",false));
        button(width-31,6,25,18,"×",-1,false,this::closeEditor);
        text("Drag a module to position it",cx,height-12,GRAY);
    }
    private void toggle(String key,boolean def)throws IOException{
        hud.set(key,!hud.enabled(key,def));hud.save();
    }
    private void modules()throws Exception{
        int w=Math.min(width-14,412),h=Math.min(height-10,223),x=(width-w)/2,y=(height-h)/2;
        rect(x,y,w,h,0xfa171518);rect(x,y,w,2,RED);
        text("Drex Settings",x+43,y+10,WHITE);
        int bindW=Math.min(105,w/3);
        String bind=binding?"Press a key…":keyName();
        button(x+w-bindW-30,y+5,bindW,18,bind,-1,false,()->{bindTarget="key";binding=true;});
        button(x+Math.min(100,w/4),y+5,Math.min(85,w/4),18,"Map & light",-1,false,()->{navBack=Page.MODULES;page(Page.NAV);});
        button(x+w-25,y+5,20,18,"×",-1,false,()->page(Page.EDIT));
        int tabW=Math.min(48,(w-72)/5);
        for(int i=0;i<GROUPS.length;i++){
            final int index=i;
            button(x+6+i*(tabW+1),y+29,tabW,17,GROUPS[i],-1,group==i,()->{group=index;focus=-1;});
        }
        int afterTabs=x+7+4*(tabW+1);
        button(afterTabs,y+29,x+w-6-afterTabs,17,query.isEmpty()?(searching?"Type a name…":"Search"):query,-1,searching,()->searching=!searching);
        int colW=(w-15)/4,cardH=Math.min(54,(h-58)/3),i=0;
        for(int m=0;m<HudModules.NAMES.length;m++){
            String name=HudModules.NAMES[m];
            if(group!=0&&!GROUPS[group].equals(HudModules.GROUP[m]))continue;
            if(!name.toLowerCase(Locale.ROOT).contains(query))continue;
            int bx=x+6+i%4*(colW+1),by=y+51+i/4*(cardH+3);
            boolean on=hud.enabled(name,m==0);final int index=m;
            Hit hit=new Hit(bx,by,colW,cardH,()->toggle(name,index==0));boolean hover=hit.at(mx,my)||focus==hits.size();hits.add(hit);
            rect(bx,by,colW,cardH,hover?0xff45353e:0xff2a272b);rect(bx,by,colW,1,on?hud.accent:0xff555055);
            text(fit(name,colW-4),bx+colW/2,by+6,WHITE);
            if(cardH>=40)icon(11+m,bx+colW/2-6,by+cardH/2-6,12);
            rect(bx+4,by+cardH-16,colW-8,12,on?0xff67243a:0xff38363a);
            text(on?"Enabled":"Disabled",bx+colW/2,by+cardH-14,on?0xffffc6d3:GRAY);i++;
        }
    }
    private void drawHud(boolean editor)throws Exception{
        try { hud.update(a); }
        catch (ReflectiveOperationException | LinkageError e) {
            if (!hudError) { e.printStackTrace(); hudError=true; }
        }
        if(!atlasError)try{
            atlas.update(!editor);
            if(editor||atlas.world!=null)drawNavigationHud(editor);
        }catch(Exception e){e.printStackTrace();atlasError=true;}
        long insets = hudInsets();
        int left = hudEdge(insets, width), right = hudEdge(insets >>> 32, width);
        int top = hudEdge(insets >>> 16, height), bottom = hudEdge(insets >>> 48, height);
        int maxWidth = width - left - right, h = 14, ly = height - top - bottom - h;
        if (ly < 0 || maxWidth < 12 + a.width("…")) return;
        for(int i=0;i<HudModules.NAMES.length;i++){
            if(!hud.enabled(HudModules.NAMES[i],i==0))continue;
            String value=hud.values[i];
            if(value==null){if(!editor)continue;value=HudModules.NAMES[i];}
            int w = a.width(value) + 12;
            if (w > maxWidth) {
                value = fit(value, maxWidth - 12);
                w = a.width(value) + 12;
            }
            int lx = maxWidth - w;
            if(editor&&drag==i){
                int x=mx-offsetX-left, y=my-offsetY-top;
                if(hud.enabled("snap",true)){x=Math.round(x/4f)*4;y=Math.round(y/4f)*4;}
                x=Math.max(0,Math.min(lx,x)); y=Math.max(0,Math.min(ly,y));
                hud.set("x"+i,Math.round(100f*x/Math.max(1,lx)));hud.set("y"+i,Math.round(100f*y/Math.max(1,ly)));
            }
            int x=left+hud.pos(i,"x",lx),y=top+hud.pos(i,"y",ly);
            rect(x,y,w,h,0xc5181719);rect(x,y,2,h,hud.accent);text(value,x+w/2+1,y+3,WHITE);
            if(editor){final int index=i;hits.add(new Hit(x,y,w,h,()->{drag=index;offsetX=mx-x;offsetY=my-y;}));}
        }
    }
    private static int hudEdge(long inset, int side) {
        return 4 + (int)(((inset & 65535L) * side + 65534) / 65535);
    }

    private void drawNavigationHud(boolean editor)throws Exception{
        double angle=Math.toRadians(atlas.yaw+180);
        if(hud.enabled("Minimap",true)){
            int side=Math.min(hud.number("mapSize",58),Math.min(width/2,height/2));
            int wx=Math.max(1,width-side-10),wy=Math.max(1,height-side-10);
            if(editor&&drag==-2){
                hud.set("mapLeft",Math.max(0,Math.min(100,Math.round((mx-offsetX-5)*100f/wx))));
                hud.set("mapTop",Math.max(0,Math.min(100,Math.round((my-offsetY-5)*100f/wy))));
            }
            int l=5+wx*hud.number("mapLeft",100)/100,t=5+wy*hud.number("mapTop",0)/100;
            if(editor)hits.add(new Hit(l,t,side,side,()->{drag=-2;offsetX=mx-l;offsetY=my-t;}));
            boolean round=hud.enabled("mapCircle",false);
            if(round!=mini.round){mini.round=round;mini.refresh=0;}
            if(round){
                int diameter=side+4;
                for(int row=0;row<diameter;row++){
                    double dy=row+.5-diameter*.5;
                    int inset=(int)Math.ceil(diameter*.5-Math.sqrt(diameter*diameter*.25-dy*dy)-.5);
                    rect(l-2+inset,t-2+row,diameter-2*inset,1,0xdd27242b);
                }
            }else rect(l-2,t-2,side+4,side+4,0xdd27242b);
            mini.draw(g,l,t,side,side,atlas.x,atlas.z,2,angle);
            double cos=Math.cos(angle),sin=Math.sin(angle);
            for(WorldAtlas.Place p:atlas.places){
                double dx=(p.x-atlas.x)*side/112.0,dz=(p.z-atlas.z)*side/112.0;
                int u=(int)(dx*cos+dz*sin),v=(int)(-dx*sin+dz*cos);
                if(Math.abs(u)<side/2-4&&Math.abs(v)<side/2-4 && (!round || Math.hypot(u,v)<=side*.5-6)){
                    rect(l+side/2+u-1,t+side/2+v-1,3,3,WorldAtlas.COLORS[p.color]);
                    a.smallItem(g,p.icon,l+side/2+u-4,t+side/2+v-4);
                }
            }
            rect(l+side/2,t+side/2-2,1,2,WHITE);rect(l+side/2-1,t+side/2,3,2,WHITE);
            text("N",l+side/2-(int)(Math.sin(angle)*(side/2-5)),t+side/2-(int)(Math.cos(angle)*(side/2-5))-4,WHITE);
        }
        if(!editor&&hud.enabled("Waypoint labels",true)&&!atlas.places.isEmpty())worldLabels();
    }
    private void worldLabels()throws Exception{
        Object cam=a.call(a.get("mc","renderer",a.mc),"camera"),pos=a.call(cam,"cameraPos");
        double cx=(double)a.get("vec3","vx",pos),cy=(double)a.get("vec3","vy",pos),cz=(double)a.get("vec3","vz",pos);
        double yaw=Math.toRadians((float)a.call(cam,"cameraYaw")),pitch=Math.toRadians((float)a.call(cam,"cameraPitch"));
        int fov=(Integer)a.call(a.call(a.get("mc","opts",a.mc),"fovOpt"),"optValue");
        double scale=height*.5/Math.tan(Math.toRadians(fov*.5));
        for(WorldAtlas.Place p:atlas.places){
            double dx=p.x+.5-cx,dz=p.z+.5-cz,dy=p.y==Integer.MIN_VALUE?0:p.y+1.0-cy;
            double ahead=dz*Math.cos(yaw)-dx*Math.sin(yaw),depth=ahead*Math.cos(pitch)-dy*Math.sin(pitch);
            if(depth<.15)continue;
            double x=width*.5-scale*(dx*Math.cos(yaw)+dz*Math.sin(yaw))/depth;
            double y=height*.5-scale*(dy*Math.cos(pitch)+ahead*Math.sin(pitch))/depth;
            if(x<0||x>=width||y<0||y>=height)continue;
            String name=fit(p.name,width/3),meters=Math.round(Math.sqrt(dx*dx+dy*dy+dz*dz))+" m";
            int extra=p.icon.isEmpty()?0:18,w=Math.max(a.width(name),a.width(meters))+extra+8;
            int l=Math.max(0,Math.min(width-w,(int)x-w/2)),t=Math.max(0,Math.min(height-25,(int)y-26));
            rect(l,t,w,24,0xc716161a);rect(l,t,2,24,WorldAtlas.COLORS[p.color]);
            a.itemIcon(g,p.icon,l+3,t+4);int mid=l+(w+extra)/2;
            text(name,mid,t+3,WHITE);text(meters,mid,t+14,WorldAtlas.COLORS[p.color]);
        }
    }
    private void navigation()throws Exception{
        int w=Math.min(width-12,284),x=(width-w)/2,h=192,y=(height-h)/2;
        rect(x,y,w,h,0xfb201c23);rect(x,y,w,2,RED);text("Navigation & lighting",width/2,y+9,WHITE);
        button(x+w-25,y+4,21,17,"×",-1,false,()->page(navBack));
        String[] names={"Minimap","Waypoint labels","Fullbright"};
        for(int i=0;i<3;i++){String n=names[i];boolean def=i!=2,on=hud.enabled(n,def);
            button(x+6+i*(w-12)/3,y+29,(w-15)/3,24,n+(on?" ✓":""),-1,on,()->toggle(n,def));}
        boolean round=hud.enabled("mapCircle",false);
        button(x+6,y+165,w/2-9,20,round?"Shape: Circle":"Shape: Square",-1,false,()->toggle("mapCircle",false));
        boolean badge=hud.enabled("Drex badges",true);
        button(x+w/2,y+165,w/2-6,20,badge?"Drex badges: ON":"Drex badges: OFF",-1,badge,()->toggle("Drex badges",true));
        int sz=hud.number("mapSize",58);
        button(x+6,y+141,27,20,"−",-1,false,sz>36?()->{hud.set("mapSize",Math.max(36,sz-10));hud.save();}:null);
        text("Minimap "+sz,x+76,y+147,WHITE);
        button(x+120,y+141,27,20,"+",-1,false,sz<108?()->{hud.set("mapSize",Math.min(108,sz+10));hud.save();}:null);
        button(x+152,y+141,w-158,20,"Move on HUD",-1,false,()->page(Page.EDIT));
        String[] keys={"mapKey","placesKey","placeKey"},titles={"World map","Waypoint menu","Add place"};int[] defs={77,88,66};
        for(int i=0;i<3;i++){String k=keys[i];int code=hud.number(k,defs[i]);
            text(titles[i],x+w/4,y+66+i*25,WHITE);
            String label=code>=32&&code<127?Character.toString((char)code):"Key "+code;
            button(x+w/2,y+61+i*25,w/2-8,20,binding&&bindTarget.equals(k)?"Press a key…":label,-1,false,()->{bindTarget=k;binding=true;});}
    }
    private void form(int x,int z,Page back){
        coordinates[0]=""+x;coordinates[1]=""+atlas.y;coordinates[2]=""+z;placeIcon="";inputField=0;replaceText=false;
        selectedPlace=null;placeX=x;placeZ=z;placeBack=back;placeName="";placeColor=0;page(Page.PLACE);naming=true;
    }
    private void worldMap()throws Exception{
        int w=Math.min(420,width-12),h=Math.min(235,height-8),l=(width-w)/2,t=(height-h)/2;
        rect(l,t,w,h,0xff201e25);rect(l,t,w,2,RED);
        text("World map",l+38,t+9,WHITE);
        button(l+w-85,t+4,55,17,"Places",-1,false,()->page(Page.PLACES));
        button(l+w-26,t+4,21,17,"×",-1,false,this::closeEditor);
        int left=l+5,top=t+25,mw=w-10,mh=h-51;
        chart.draw(g,left,top,mw,mh,mapX,mapZ,zoom,0);
        hits.add(new Hit(left,top,mw,mh,()->form(mapX+(int)Math.floor(((mx-left)*144.0/mw-72)*zoom),
                mapZ+(int)Math.floor(((my-top)*80.0/mh-40)*zoom),Page.MAP)));
        for(WorldAtlas.Place p:atlas.places){
            int px=left+mw/2+(int)((p.x-(double)mapX)*mw/(144*zoom)),pz=top+mh/2+(int)((p.z-(double)mapZ)*mh/(80*zoom));
            if(px<left+3||px>=left+mw-3||pz<top+3||pz>=top+mh-10)continue;
            hits.add(new Hit(px-5,pz-5,11,12,()->{
                form(p.x,p.z,Page.MAP);selectPlace(p);
            }));
            rect(px-2,pz-2,5,5,WorldAtlas.COLORS[p.color]);a.itemIcon(g,p.icon,px-8,pz-14);text(fit(p.name,Math.min(68,mw/4)),Math.max(left+30,Math.min(left+mw-30,px)),pz+4,WHITE);
        }
        int px=left+mw/2+(int)((atlas.x-(double)mapX)*mw/(144*zoom)),pz=top+mh/2+(int)((atlas.z-(double)mapZ)*mh/(80*zoom));
        if(px>left&&px<left+mw-3&&pz>top&&pz<top+mh-3)rect(px-1,pz-1,3,3,WHITE);
        String[] labels={"←","→","↑","↓","−","+","Center"};int y=t+h-22,unit=(w-12)/7;
        for(int i=0;i<7;i++){final int n=i;button(l+6+i*unit,y,unit-2,18,labels[i],-1,false,()->{
            if(n==0)mapX-=zoom*40;if(n==1)mapX+=zoom*40;if(n==2)mapZ-=zoom*24;if(n==3)mapZ+=zoom*24;
            if(n==4)zoom=Math.min(64,zoom*2);if(n==5)zoom=Math.max(1,zoom/2);if(n==6){mapX=atlas.x;mapZ=atlas.z;}
            chart.refresh=0;
        });}
    }
    private void selectPlace(WorldAtlas.Place p){
        selectedPlace=p;placeName=p.name;placeColor=p.color;placeIcon=p.icon;
        coordinates[1]=p.y==Integer.MIN_VALUE?"":Integer.toString(p.y);naming=false;
    }
    private void placeForm()throws Exception{
        int w=Math.min(284,width-10),h=166,l=(width-w)/2,t=(height-h)/2;
        rect(l,t,w,h,0xfc211e25);rect(l,t,w,2,RED);
        text(selectedPlace==null?"Add place":"Edit place",width/2,t+8,WHITE);
        button(l+8,t+24,w-61,22,placeName.isEmpty()?"Enter name…":placeName,-1,naming&&inputField==0,()->focusField(0));
        int ix=l+w-48;
        button(ix,t+24,40,22,placeIcon.isEmpty()?"Icon":"",-1,false,()->{iconSearch="";iconPage=0;page(Page.ICONS);});
        a.itemIcon(g,placeIcon,ix+12,t+27);
        int cell=(w-16)/3;
        for(int i=0;i<3;i++){final int n=i;int left=l+8+i*cell;
            text(new String[]{"X","Y","Z"}[i],left+cell/2,t+52,GRAY);
            button(left,t+64,cell-3,20,coordinates[i].isEmpty()?"—":coordinates[i],-1,naming&&inputField==i+1,()->focusField(n+1));
        }
        cell=(w-16)/6;
        for(int i=0;i<6;i++){int x=l+8+i*cell;final int n=i;
            rect(x,t+92,cell-3,15,i==placeColor?WHITE:INK);rect(x+2,t+94,cell-7,11,WorldAtlas.COLORS[i]);
            hits.add(new Hit(x,t+92,cell-3,15,()->{placeColor=n;naming=false;}));}
        Integer x=coordinate(0),y=coordinate(1),z=coordinate(2);
        boolean unknownY=selectedPlace!=null&&selectedPlace.y==Integer.MIN_VALUE&&coordinates[1].isEmpty();
        boolean valid=x!=null&&z!=null&&(unknownY||y!=null&&y!=Integer.MIN_VALUE);
        text(valid?WorldAtlas.COLOR_NAMES[placeColor]:"Enter whole-number coordinates",width/2,t+112,valid?GRAY:RED);
        button(l+8,t+133,w/2-10,23,"Cancel",-1,false,()->page(placeBack));
        button(l+w/2+2,t+133,w/2-10,23,"Save place",-1,true,placeName.trim().isEmpty()||!valid?null:()->{
            atlas.change(new WorldAtlas.Place(placeName.trim(),x,unknownY?Integer.MIN_VALUE:y,z,placeColor,placeIcon),selectedPlace);
            listOffset=0;page(placeBack);});
    }
    private void iconPicker()throws Exception{
        int w=Math.min(348,width-10),h=Math.min(200,height-8),l=(width-w)/2,t=(height-h)/2;
        rect(l,t,w,h,0xff211e25);rect(l,t,w,2,RED);text("Waypoint icon",l+48,t+10,WHITE);
        button(l+w-31,t+4,25,19,"×",-1,false,()->page(Page.PLACE));
        button(l+7,t+28,w-70,20,iconSearch.isEmpty()?"Search items…":iconSearch,-1,naming,()->focusField(0));
        button(l+w-60,t+28,53,20,"None",-1,false,()->{placeIcon="";page(Page.PLACE);});
        List<String> ids=new ArrayList<>();
        String filter=iconSearch.toLowerCase(Locale.ROOT).replace(' ','_');
        for(String id:a.items().keySet())if(id.contains(filter))ids.add(id);
        int cols=Math.max(1,(w-14)/25),rows=Math.max(1,(h-82)/25),count=cols*rows;
        int pages=Math.max(1,(ids.size()+count-1)/count);
        iconPage=Math.max(0,Math.min(pages-1,iconPage));
        String hovered="";
        for(int i=0;i<count&&iconPage*count+i<ids.size();i++){
            String id=ids.get(iconPage*count+i);int x=l+7+i%cols*25,y=t+53+i/cols*25;
            Hit hit=new Hit(x,y,23,23,()->{placeIcon=id;page(Page.PLACE);});boolean over=hit.at(mx,my)||focus==hits.size();hits.add(hit);
            rect(x,y,23,23,over||id.equals(placeIcon)?0xffa93856:0xff34303a);
            a.itemIcon(g,id,x+4,y+4);if(over)hovered=id;
        }
        if(ids.isEmpty())text("No matching items",width/2,t+h/2,GRAY);
        button(l+7,t+h-24,30,18,"←",-1,false,iconPage>0?()->iconPage--:null);
        button(l+w-37,t+h-24,30,18,"→",-1,false,iconPage+1<pages?()->iconPage++:null);
        text(hovered.isEmpty()?(iconPage+1)+" / "+pages:fit(hovered,w-84),width/2,t+h-18,GRAY);
    }
    private void places()throws Exception{
        int w=Math.min(332,width-12),h=Math.min(211,height-8),l=(width-w)/2,t=(height-h)/2;
        rect(l,t,w,h,0xfb201c23);rect(l,t,w,2,RED);text("Waypoints",l+37,t+10,WHITE);
        button(l+w-118,t+4,85,20,"+ Add place",-1,true,()->form(atlas.x,atlas.z,Page.PLACES));
        button(l+w-27,t+4,22,20,"×",-1,false,this::closeEditor);
        int rows=Math.max(1,(h-62)/27);listOffset=Math.min(listOffset,Math.max(0,atlas.places.size()-rows));
        if(atlas.places.isEmpty())text("No places saved in this dimension",width/2,t+h/2,GRAY);
        for(int i=0;i<rows&&i+listOffset<atlas.places.size();i++){
            WorldAtlas.Place p=atlas.places.get(i+listOffset);int y=t+30+i*27;
            button(l+8,y,w-69,24,p.name+"   "+p.x+", "+p.z,-1,false,()->{form(p.x,p.z,Page.PLACES);selectPlace(p);});
            rect(l+9,y+2,3,20,WorldAtlas.COLORS[p.color]);a.itemIcon(g,p.icon,l+14,y+4);
            button(l+w-57,y,49,24,"Clear",-1,false,()->atlas.change(null,p));
        }
        button(l+8,t+h-24,35,18,"←",-1,false,listOffset>0?()->listOffset-=Math.min(rows,listOffset):null);
        button(l+47,t+h-24,35,18,"→",-1,false,listOffset+rows<atlas.places.size()?()->listOffset+=rows:null);
        button(l+w-82,t+h-24,74,18,"World map",-1,false,()->{mapX=atlas.x;mapZ=atlas.z;page(Page.MAP);});
    }

    private String keyName(){
        int code=hud.number("key",344);
        if(code>=65&&code<=90||code>=48&&code<=57)return "Key: "+(char)code;
        if(code>=290&&code<=314)return "F"+(code-289);
        return code==344?"Right Shift":"Key "+code;
    }
    private void closeEditor()throws Exception{
        page(Page.BASE);
        if(fromWorld){fromWorld=false;a.screen(null);}
    }
    private boolean keyboard(int code,int action)throws Exception{
        if(action==0 && openingPlaceKey==code)openingPlaceKey=-1;
        if(action==0 && consumedCode==code){consumedCode=-1;return true;}
        Object active=a.current();
        boolean here=active!=null && active==screen;
        if(action==2)return consumedCode==code;
        if(action!=1)return false;
        if(searching && here && code!=hud.number("key",344)){
            if(code==256 || code==257){searching=false;if(code==256)query="";}
            else if(code==259){if(!query.isEmpty())query=query.substring(0,query.length()-1);}
            else if(code>=65 && code<=90 && query.length()<22)query+=(char)(code+32);
            else if(code==32 && query.length()<22)query+=" ";
            consumedCode=code;return true;
        }
        if(naming&&here){
            if(code==256||code==257)naming=false;
            else if(code==259&&!editText().isEmpty()){String v=editText();editText(replaceText?"":v.substring(0,v.offsetByCodePoints(v.length(),-1)));replaceText=false;}
            consumedCode=code;return true;
        }
        if(binding&&here){
            consumedCode=code;
            if(code!=256 && code>0){
                String[] binds={"key","mapKey","placesKey","placeKey"};int[] defaults={344,77,88,66};
                boolean used=false;
                for(int i=0;i<binds.length;i++)if(!binds[i].equals(bindTarget)&&code==hud.number(binds[i],defaults[i]))used=true;
                if(!used){hud.set(bindTarget,code);hud.save();editorBinding(hud.number("key",344));}
            }
            binding=false;return true;
        }
        if(active==null || (here && (page==Page.MAP||page==Page.PLACES||page==Page.PLACE))){
            boolean map=code==hud.number("mapKey",77),places=code==hud.number("placesKey",88),add=code==hud.number("placeKey",66);
            if((map||places||add)&&a.get("mc","world",a.mc)!=null){
                atlas.update(false);
                if(atlas.world==null)return false;
                if(active==null){
                    Object carrier=a.cls("pause").getConstructor(boolean.class).newInstance(true);
                    a.screen(carrier);screen=carrier;firstChild=null;fromWorld=true;
                }else if((map&&page==Page.MAP)||(places&&page==Page.PLACES)){closeEditor();consumedCode=code;return true;}
                if(map){mapX=atlas.x;mapZ=atlas.z;page(Page.MAP);}
                if(places){listOffset=0;page(Page.PLACES);}
                if(add){form(atlas.x,atlas.z,Page.PLACES);openingPlaceKey=code;}
                consumedCode=code;return true;
            }
        }
        if(code==hud.number("key",344)&&(active==null||here)){
            consumedCode=code;
            if(active==null){
                if(a.get("mc","world",a.mc)==null)return false;
                Object carrier=a.cls("pause").getConstructor(boolean.class).newInstance(true);
                a.screen(carrier);screen=carrier;firstChild=null;fromWorld=true;page(Page.EDIT);
            }else if(page==Page.EDIT||page==Page.MODULES)closeEditor();
            else page(Page.EDIT);
            return true;
        }
        if(!here)return false;
        if(code==256){
            if(page==Page.BASE)return false;
            if(page==Page.ICONS)page(Page.PLACE);
            else if(page==Page.PLACE)page(placeBack);
            else if(page==Page.NAV)page(navBack);
            else if(page==Page.MODULES)page(Page.EDIT);
            else if(page==Page.NOTICE)page(back);
            else if(page==Page.ACCOUNT)page(Page.BASE);
            else closeEditor();
        }else if(code==258||code==262||code==263||code==264||code==265){
            if(!hits.isEmpty())focus=Math.floorMod(focus+(code==263||code==265?-1:1),hits.size());
        }else if(code==257||code==335||code==32){
            if(focus>=0&&focus<hits.size()&&hits.get(focus).action!=null)hits.get(focus).action.run();
        }else return page!=Page.BASE;
        consumedCode=code;return true;
    }
    private boolean pointer(Object mouse,int button,int action)throws Exception{
        if(screen==null || a.current()!=screen)return false;
        if(action==0){if(drag!=-1){drag=-1;hud.save();}return true;}
        if(action!=1||button!=0)return true;
        Object win=a.call(a.mc,"window");
        mx=(int)((double)a.call(mouse,"mouseX")*width/(int)a.call(win,"winW"));
        my=(int)((double)a.call(mouse,"mouseY")*height/(int)a.call(win,"winH"));
        for(int i=hits.size()-1;i>=0;i--){
            Hit hit=hits.get(i);if(hit.at(mx,my)){focus=i;if(hit.action!=null)hit.action.run();break;}
        }
        return true;
    }
}
