package space.drexclient.menu;

import java.io.*;
import java.util.*;

public final class GameMenu {
    private enum Page { GUIDE, QUIT_GAME, PRISM, EMOTES, STORE, CLOSET, ONLINE_CLOSET, STYLE, CAMERA, MANAGER, MODS, BASE, EDIT, MODULES, NOTICE, ACCOUNT, REMOVE_ACCOUNT, ADD_ACCOUNT, LOCAL_ACCOUNT, MAP, PLACES, PLACE, ICONS, NAV }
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
    private ProfileMods manager;
    private String browseKind="mod";
    private boolean cameraLoaded,managerBusy,browse;
    private int rowOffset;
    private String searchText="",managerStatus="";
    private List<ProfileMods.Mod> diskMods=Collections.emptyList();
    private List<ProfileMods.Result> results=Collections.emptyList();
    private ProfileMods.Mod selected;
    private String confirm="";
    private int inputField,iconPage;
    private final String[] coordinates={"","",""};
    private String placeIcon="",iconSearch="";
    private String editText(){
        if(page==Page.STORE)return redeemInput;
        if(page==Page.MANAGER)return searchText;
        if(page==Page.LOCAL_ACCOUNT)return localName;
        if(page==Page.ICONS)return iconSearch;
        return inputField==0?placeName:coordinates[inputField-1];
    }
    private void editText(String value){
        if(page==Page.STORE){redeemInput=value.toUpperCase(Locale.ROOT);return;}
        if(page==Page.MANAGER){searchText=value;return;}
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
    private long retryAtlasAt;
    private final WaypointSight sight=new WaypointSight();
    public static float brightness(float vanilla){return ui!=null && ui.hud.enabled("Fullbright",false)?1f:vanilla;}
    public static boolean character(int cp){
        if(ui==null || !ui.naming || (ui.page!=Page.STORE && ui.page!=Page.PLACE && ui.page!=Page.ICONS && ui.page!=Page.LOCAL_ACCOUNT && ui.page!=Page.MANAGER) || !Character.isValidCodePoint(cp))return false;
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
        final int x,y,w,h;final Action action; Action secondary;
        Hit(int x,int y,int w,int h,Action action){this.x=x;this.y=y;this.w=w;this.h=h;this.action=action;}
        boolean at(int x,int y){return x>=this.x&&x<this.x+w&&y>=this.y&&y<this.y+h;}
    }
    private final PlayerVitals vitals;
    private boolean healthError,effectsError;
    private GameMenu(GameAccess access) throws Exception {
        a=access;vitals=new PlayerVitals(access);installBedrockPreset();cameraLoaded=a.loaded("drex_camera");
        hud=new HudModules(new File(System.getProperty("drex.menu.dir",new File(a.directory,"config/drexclient/menu").getPath())));
        readUsedKeys();
        atlas=new WorldAtlas(a);mini=atlas.new Surface(56,56);chart=atlas.new Surface(144,80);
        try { account=(String)a.call(a.call(a.mc,"session"),"user"); }
        catch (ReflectiveOperationException e) { account="Account"; }
        editorBinding(hud.number("key",344));
    }
    private static native int mobileCommands();
    private static native void socialAction(int n);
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

    public static void tabIcon(Object ctx,Object name,int x,int y){
        if(ui!=null)ui.badges.drawTab(ui.a,ctx,name,x,y);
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
        ui.badges.tick(ui.a,true);
        try{
            DrexCamera.check(ui.a.get("mc","world",ui.a.mc));
            if(ui.a.current()!=null)DrexCamera.reset();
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
        DrexCamera.reset();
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
        if(isTitle && page!=Page.BASE){
            if(!panoramaFailed)try{
                if(titlePanorama==null)titlePanorama=new TitlePanorama(a);
                titlePanorama.draw(ctx,width,height);
            }catch(Exception|LinkageError e){e.printStackTrace();panoramaFailed=true;}
            if(panoramaFailed)a.panorama(sc,ctx);
            rect(0,0,width,height,0x9b070707);
        }else if(!isTitle)rect(0,0,width,height,0x9206090b);
        switch(page){
            case BASE: if(isTitle)home();else {pause();toolbar();}break;
            case CAMERA: cameraMenu();break;
            case MANAGER: managerMenu();break;
            case EDIT: editor();break;
            case GUIDE: guide();break;
            case STYLE: style();break;
            case PRISM: prism();break;
            case QUIT_GAME: menuCard("Close Minecraft?","Back to menu",()->page(Page.BASE),"Exit game",()->press(nativeButtons.get("menu.quit")));break;
            case EMOTES: emoteMenu();break;
            case STORE: storeMenu();break;
            case CLOSET: closetMenu();break;
            case ONLINE_CLOSET: onlineClosetMenu();break;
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
    private static final int STUDIO_IMAGE_WIDTH=1536, STUDIO_IMAGE_HEIGHT=1024, STUDIO_PLINTH=669;
    private static final int STUDIO_PANEL=0xf2241b21, STUDIO_BORDER=0xff60434c;
    private static final String[] STUDIO_COSMETICS={"Skin","Cape","Wings","Emotes"};
    private static final int[] STUDIO_COSMETICS_ICONS={1,8,9,7};
    private Object studioTexture;

    private int studioBackdrop() throws Exception {
        if(studioTexture==null)try(InputStream in=GameMenu.class.getResourceAsStream("/player-studio.png")){
            Object image=a.method(a.cls("image"),"read",InputStream.class).invoke(null,in);
            studioTexture=a.registerTexture(a.newTexture(image),"player_studio");
        }
        int sourceWidth=Math.min(STUDIO_IMAGE_WIDTH,STUDIO_IMAGE_HEIGHT*width/Math.max(1,height));
        int sourceHeight=Math.min(STUDIO_IMAGE_HEIGHT,STUDIO_IMAGE_WIDTH*height/Math.max(1,width));
        int top=Math.max(0,Math.min(STUDIO_IMAGE_HEIGHT-sourceHeight,STUDIO_PLINTH-sourceHeight*73/100));
        a.blit(g,studioTexture,0,0,width,height,(STUDIO_IMAGE_WIDTH-sourceWidth)/2f,top,
                sourceWidth,sourceHeight,STUDIO_IMAGE_WIDTH,STUDIO_IMAGE_HEIGHT);
        return (STUDIO_PLINTH-top)*height/Math.max(1,sourceHeight);
    }

    private void wardrobeSlot(int n){slot=n;styleIndex=0;page(n<=2?Page.CLOSET:Page.ONLINE_CLOSET);}

    private void playFromStudio(String key)throws Exception{
        Object b=nativeButtons.get(key);
        if(b!=null && (boolean)a.get("widget","active",b))press(b);
        else notice("Minecraft","This profile does not have access to this game mode.");
    }

    private void studioPlayer(int stageY) throws Exception {
        if(preview==null)preview=new PlayerPreview(a);
        int modelHeight=Math.min(height*53/100,width*36/100);
        int ovalWidth=Math.min(width*22/100,height*33/100), ovalHeight=Math.max(3,height/32);
        for(int row=0;row<ovalHeight;row++){
            double y=(row+.5)*2/ovalHeight-1;
            int radius=(int)Math.round(ovalWidth*.5*Math.sqrt(1-y*y));
            int color=Math.abs(y)>.76?0xff9e3145:Math.abs(y)>.48?0xff4e2630:0xff2d252a;
            rect(width/2-radius,stageY-ovalHeight/2+row,radius*2,1,color);
        }
        int modelTop=stageY-ovalHeight/4-modelHeight*95/100;
        preview.draw(g,account,width/2,modelTop,modelHeight,true);
        hits.add(new Hit(width/2-modelHeight/3,modelTop,modelHeight*2/3,modelHeight,this::openAccounts));
    }

    private void home() throws Exception {
        studioPlayer(studioBackdrop());
        int margin=Math.max(5,width/53), gap=Math.max(2,margin/4);
        long safe=hudInsets();
        int left=margin+hudEdge(safe,width),right=width-margin-hudEdge(safe>>>32,width);
        int topMargin=margin+hudEdge(safe>>>16,height);
        int scale=Math.max(1,Math.min(height/212,width/360));
        int toolSize=Math.max(10,Math.min(height/15,width/20));
        int brandIcon=Math.min(toolSize+3,24*scale);
        icon(0,left,topMargin,brandIcon);
        String brand="§lDREXCLIENT";
        a.scaledText(g,brand,left+brandIcon+5+a.width(brand)*scale/2,
                topMargin+(brandIcon-8*scale)/2,WHITE,scale);
        studioTools(right,topMargin,toolSize,gap);

        int cosmeticsWidth=Math.min(width/4,Math.max(92,width*19/100));
        int rowHeight=Math.max(13,height/15);
        int cosmeticsTop=Math.max(topMargin+toolSize+gap,height/4);
        int headingHeight=rowHeight+gap;
        studioFrame(left,cosmeticsTop,cosmeticsWidth,headingHeight+rowHeight*4+gap,
                STUDIO_BORDER,STUDIO_PANEL);
        a.scaledText(g,"§lCosmetics",left+cosmeticsWidth/2,
                cosmeticsTop+(headingHeight-8*scale)/2,WHITE,scale);
        for(int i=0;i<STUDIO_COSMETICS.length;i++){
            final int choice=i;
            int top=cosmeticsTop+headingHeight+i*rowHeight;
            int rowX=left+gap, rowWidth=cosmeticsWidth-gap*2;
            if(studioHit(rowX,top,rowWidth,rowHeight,()->{
                if(choice==3)page(Page.EMOTES);else wardrobeSlot(choice+1);
            }))rect(rowX,top,rowWidth,rowHeight-1,0x555a3140);
            rect(rowX,top+rowHeight-1,rowWidth,1,0x555f414c);
            studioLabel(rowX,top,rowWidth,rowHeight,STUDIO_COSMETICS[i],STUDIO_COSMETICS_ICONS[i],scale);
        }

        int playHeight=Math.max(18,height/10);
        int bottom=height-Math.max(5,height/34)-hudEdge(safe>>>48,height);
        int availableWidth=right-left-gap*3;
        String singleplayer=nativeButtons.containsKey("menu.singleplayer")?"menu.singleplayer":"menu.playdemo";
        String[] names={labels.getOrDefault(singleplayer,"Singleplayer"),
                labels.getOrDefault("menu.multiplayer","Multiplayer"),"Browse","Store"};
        int[] icons={1,7,2,9};
        Action[] actions={()->playFromStudio(singleplayer),()->playFromStudio("menu.multiplayer"),
                ()->openManager(true),()->page(Page.STORE)};
        for(int i=0;i<names.length;i++){
            int x=left+gap*i+availableWidth*i/names.length;
            int w=availableWidth*(i+1)/names.length-availableWidth*i/names.length;
            studioButton(x,bottom-playHeight,w,playHeight,names[i],icons[i],scale,i<2,actions[i]);
        }
    }

    private void studioTools(int right,int y,int size,int gap) throws Exception {
        int step=size+gap, x=right-(a.replay?10:9)*step+gap;
        studioButton(x,y,size,size,"",0,1,true,()->page(Page.EDIT));x+=step;
        studioButton(x,y,size,size,"",2,1,false,()->page(Page.MODULES));x+=step;
        studioButton(x,y,size,size,"",5,1,false,
                ()->playFromStudio(nativeButtons.containsKey("menu.options")?"menu.options":"options.title"));x+=step;
        studioButton(x,y,size,size,"",1,1,false,this::openAccounts);x+=step;
        studioButton(x,y,size,size,"",8,1,false,()->wardrobeSlot(0));x+=step;
        studioButton(x,y,size,size,"",3,1,false,()->socialAction(0));x+=step;
        studioButton(x,y,size,size,"",6,1,false,()->new ProcessBuilder("xdg-open",a.directory.toURI().toString()).start());x+=step;
        studioButton(x,y,size,size,"",3,1,false,
                ()->a.screen(a.cls("chat").getConstructor(a.cls("screen"),a.cls("optsClass"))
                        .newInstance(screen,a.get("mc","opts",a.mc))));x+=step;
        if(a.replay){studioButton(x,y,size,size,"",4,1,false,()->a.replayViewer());x+=step;}
        studioButton(x,y,size,size,"",10,1,false,()->page(Page.QUIT_GAME));
    }

    private boolean studioHit(int x,int y,int w,int h,Action action){
        Hit hit=new Hit(x,y,w,h,action);
        boolean highlight=hit.at(mx,my)||focus==hits.size();
        hits.add(hit);
        return highlight;
    }

    private void studioFrame(int x,int y,int w,int h,int border,int fill) throws Exception {
        rect(x+2,y,w-4,h,border);
        rect(x,y+2,w,h-4,border);
        rect(x+1,y+1,w-2,h-2,border);
        rect(x+2,y+2,w-4,h-4,fill);
    }

    private void studioButton(int x,int y,int w,int h,String name,int icon,int scale,
                              boolean accent,Action action) throws Exception {
        boolean highlight=studioHit(x,y,w,h,action);
        int edge=highlight?0xffff8194:accent?0xffb95061:0xff645a60;
        int surface=accent?(highlight?0xfaa13549:0xf8752736):(highlight?0xf33a2933:0xf0231e23);
        studioFrame(x,y,w,h,edge,surface);
        rect(x+3,y+2,w-6,1,accent?0xffa74759:0xff474047);
        rect(x+3,y+h-3,w-6,1,accent?0xff521a2a:0xff141115);
        studioLabel(x,y,w,h,name,icon,scale);
    }

    private void studioLabel(int x,int y,int w,int h,String name,int icon,int scale) throws Exception {
        int size=Math.min(Math.max(6,h-4),name.isEmpty()?Math.max(6,h*3/5):Math.max(8,h/3));
        if(name.isEmpty()){
            icon(icon,x+(w-size)/2,y+(h-size)/2,size);
            return;
        }
        int inset=Math.max(5,h/5), left=x+inset+size+3, right=x+w-inset;
        icon(icon,x+inset,y+(h-size)/2,size);
        int room=Math.max(1,right-left);
        int textScale=Math.max(1,Math.min(scale,room/Math.max(1,a.width(name))));
        a.scaledText(g,fit(name,room/textScale),left+room/2,y+(h-8*textScale)/2,WHITE,textScale);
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
        long safe=hudInsets();
        int s=Math.min(24,Math.max(17,height/11)),x=width-5-s-hudEdge(safe>>>32,width),
                y=5+hudEdge(safe>>>16,height);
        button(x,y,s,s,"",0,true,()->page(Page.EDIT));x-=s+3;
        button(x,y,s,s,"",6,false,()->new ProcessBuilder("xdg-open",a.directory.toURI().toString()).start());x-=s+3;
        Object options=nativeButtons.get("menu.options");
        if(options==null)options=nativeButtons.get("options.title");
        final Object opt=options;
        button(x,y,s,s,"",5,false,opt==null?null:()->press(opt));x-=s+3;
        if(a.replay){button(x,y,s,s,"",4,false,()->a.replayViewer());x-=s+3;}
        button(x,y,s,s,"",3,false,()->a.screen(a.cls("chat").getConstructor(a.cls("screen"),a.cls("optsClass")).newInstance(screen,a.get("mc","opts",a.mc))));x-=s+3;
        button(x,y,s,s,"",2,false,()->page(Page.MODULES));x-=s+3;
        if(a.mods){button(x-s,y,s*2,s,"Browse",-1,false,this::openManager);x-=s*2+3;}
        if(!title){
            button(x,y,s,s,"",8,false,()->wardrobeSlot(0));x-=s+3;
            int hub=Math.max(68,s*3);
            button(x+s-hub,y,hub,s,"Discord Hub",-1,false,()->socialAction(0));
        }

    }
    private List<String[]> installed;
    private int modPage;
    private String gameVersion()throws Exception{
        Class<?> api=Class.forName("net.fabricmc.loader.api.FabricLoader",false,a.loader);
        Object loader=api.getMethod("getInstance").invoke(null);
        Object container=((Optional<?>)api.getMethod("getModContainer",String.class).invoke(loader,"minecraft")).get();
        Object metadata=Class.forName("net.fabricmc.loader.api.ModContainer",false,a.loader).getMethod("getMetadata").invoke(container);
        Object version=Class.forName("net.fabricmc.loader.api.metadata.ModMetadata",false,a.loader).getMethod("getVersion").invoke(metadata);
        return (String)Class.forName("net.fabricmc.loader.api.Version",false,a.loader).getMethod("getFriendlyString").invoke(version);
    }
    private void cameraMenu()throws Exception{
        int w=Math.min(260,width-16),x=(width-w)/2,y=Math.max(3,height/2-61);
        rect(x,y,w,121,INK);rect(x,y,w,2,RED);text("Drex Camera",width/2,y+8,WHITE);
        if(!cameraLoaded){
            boolean compatible=a.mods && Arrays.asList("1.20.1","1.21.1","1.21.11").contains(gameVersion());
            text(compatible?"Install once, then restart this profile":"Fabric 1.20.1 / 1.21.1 / 1.21.11",width/2,y+32,GRAY);
            button(x+8,y+52,w-16,20,"Install camera controls",-1,true,compatible?this::installCamera:null);
        }else{
            button(x+8,y+24,w-16,20,"Hold Z · smooth zoom "+(hud.enabled("cameraZoom",true)?"ON":"OFF"),-1,false,()->toggle("cameraZoom",true));
            button(x+8,y+47,w-16,20,"Toggle C · freecam "+(hud.enabled("cameraFree",true)?"ON":"OFF"),-1,false,()->toggle("cameraFree",true));
            text("Wheel: zoom   WASD / Space / Shift: fly",width/2,y+76,GRAY);
        }
        button(x+8,y+96,w-16,18,"Back",-1,false,()->page(Page.MODULES));
    }
    private void installCamera()throws Exception{
        java.nio.file.Path dir=new File(a.directory,"mods").toPath();java.nio.file.Files.createDirectories(dir);
        java.nio.file.Path dest=dir.resolve("drex-camera.jar"),off=dir.resolve("drex-camera.jar.disabled");
        if(java.nio.file.Files.exists(off) && !java.nio.file.Files.exists(dest))java.nio.file.Files.move(off,dest);
        else if(!java.nio.file.Files.exists(dest)){
            java.nio.file.Path tmp=java.nio.file.Files.createTempFile(dir,".drex-camera-",".tmp");
            try(InputStream in=GameMenu.class.getResourceAsStream("/camera/drex-camera.jar")){
                if(in==null)throw new IOException("Camera component missing");
                java.nio.file.Files.copy(in,tmp,java.nio.file.StandardCopyOption.REPLACE_EXISTING);java.nio.file.Files.move(tmp,dest);
            }finally{java.nio.file.Files.deleteIfExists(tmp);}
        }
        notice("Drex Camera","Installed. Restart this game profile.");
    }
    private CosmeticLink closet;
    private int slot,styleIndex;
    private boolean closetBusy;
    private String closetStatus="";
    private void wardrobeAction(String action)throws Exception{
        if(closetBusy)return;
        if(closet==null)closet=new CosmeticLink(a);
        String kind=CosmeticLink.slots[slot],item=action.equals("emote")?emote:action.equals("redeem")?redeemInput.trim():CosmeticLink.catalog[slot][styleIndex];
        final boolean playing=action.equals("emote");
        final Object initialWorld=playing?a.get("mc","world",a.mc):null;
        if(playing && !hasPosePlayer())return;
        closetBusy=true;closetStatus="Connecting…";
        Thread worker=new Thread(()->{String result;
            try{result=closet.run(action,kind,item);}catch(Exception e){result=e.getMessage()==null?"Connection failed":e.getMessage();}
            final String message=result;((java.util.concurrent.Executor)a.mc).execute(()->{closetBusy=false;closetStatus=message;if(playing && message.startsWith("Playing "))try{
                if(initialWorld==a.get("mc","world",a.mc))playPose(item);
            }catch(Exception failure){error(failure);}
            if(message.equals("Premium unlocked"))redeemInput="";});
        },"Drex wardrobe");worker.setDaemon(true);worker.start();
    }
    private boolean hasPosePlayer(){
        try{
            Class.forName("space.drexclient.wardrobe.SharedWardrobe",false,a.loader).getMethod("playLocal",String.class);
            return true;
        }catch(ClassNotFoundException missing){
            closetStatus="Enable Drex Cosmetics in Fabric 1.21.1 or 1.21.11.";
        }catch(NoSuchMethodException old){
            closetStatus="Update Drex Cosmetics and relaunch this profile.";
        }catch(LinkageError incompatible){
            closetStatus="Drex Cosmetics is incompatible with this profile.";
        }
        return false;
    }
    private void playPose(String item)throws Exception{
        Class.forName("space.drexclient.wardrobe.SharedWardrobe",true,a.loader).getMethod("playLocal",String.class).invoke(null,item);
        if(page==Page.EMOTES && a.current()==screen)closeEditor();
    }
    private String redeemInput="";
    private final java.util.Map<String,Object> previews=new java.util.HashMap<>();
    private static final String[][] STORE={
        {"phoenix","Crimson Drake","Wings","Premium","3","0"},{"frost","Ion Blades","Wings","Premium","3","1"},
        {"drex","Drex Mark","Badge","Default","0","0"},{"crown","Solstice Crown","Badge","Premium","0","2"},
        {"comet","Nova Trail","Badge","Premium","0","3"},{"ranger","Ranger","Skin","Premium","1","0"},
        {"ember","Ember","Cape","Premium","2","0"},{"wisp","Wisp","Pet","Premium","4","0"},
        {"flare","Flare","Fist animation","Premium","5","0"},{"spark","Spark","Fist animation","Premium","5","1"},
        {"fox","Ember Fox","Pet","Premium","4","1"},{"bee","Honey Bee","Pet","Premium","4","3"},{"panda","Panda","Pet","Premium","4","2"},
        {"astral","Astral Scout","Skin","Premium","1","1"},{"cinder","Cinder Guard","Skin","Premium","1","2"},
        {"eclipse","Eclipse","Cape","Premium","2","2"},{"tide","Tide","Cape","Premium","2","1"},
        {"aurora","Aurora","Wings","Premium","3","2"},{"onyx","Onyx","Wings","Premium","3","3"},{"starfall","Starfall","Wings","Premium","3","4"}};
    private static final String[] POSE_NAMES={"Wave","Bow","Cheer","Boxing","Dance"};
    private static final String[] EMOJI={"smile","heart","star","flame","rainbow"};
    private void emoteMenu()throws Exception{
        int w=Math.min(292,width-8),h=100,x=(width-w)/2,y=(height-h)/2;
        glass(x,y,w,h,211);text("Emotes",width/2,y+8,WHITE);
        int cell=(w-12)/5;
        for(int i=0;i<EMOJI.length;i++){
            final String id=EMOJI[i];int bx=x+6+i*cell;
            button(bx,y+23,cell-2,43,"",-1,false,closetBusy?null:()->{emote=id;wardrobeAction("emote");});
            Object tex=previews.get(id);
            if(tex==null)try(InputStream in=GameMenu.class.getResourceAsStream("/store/"+id+".png")){
                Object img=a.method(a.cls("image"),"read",InputStream.class).invoke(null,in);
                tex=a.registerTexture(a.newTexture(img),"emoji_"+id);previews.put(id,tex);
            }
            a.blit(g,tex,bx+cell/2-12,y+24,24,24,48,32,32,32,128,96);
            text(POSE_NAMES[i],bx+cell/2,y+49,WHITE);text("Premium",bx+cell/2,y+69,RED);
        }
        text(fit(closetStatus,w-16),width/2,y+84,GRAY);
    }
    private String emote="";
    private void storeMenu()throws Exception{
        int w=Math.min(320,width-10),h=139,x=(width-w)/2,y=(height-h)/2;
        glass(x,y,w,h,225);rect(x,y,w,2,RED);
        text("Drex Premium",width/2,y+10,WHITE);
        text("Redeem an account key",width/2,y+26,GRAY);
        int field=w-70;
        button(x+8,y+44,field,21,redeemInput.isEmpty()?"Enter premium key":fit(redeemInput,field-12),-1,naming,()->focusField(0));
        button(x+w-58,y+44,50,21,"Paste",-1,false,()->{
            Class<?> glfw=Class.forName("org.lwjgl.glfw.GLFW",true,a.loader);
            long window=(Long)glfw.getMethod("glfwGetCurrentContext").invoke(null);
            String value=(String)glfw.getMethod("glfwGetClipboardString",long.class).invoke(null,window);
            if(value!=null && value.trim().length()<=64)editText(value.trim());
        });
        button(x+8,y+72,w-16,21,closetBusy?"Checking…":"Redeem key",-1,true,closetBusy?null:()->{
            naming=false;
            if(!redeemInput.matches("DREX-[0-9A-F]{32}")){closetStatus="Enter the full DREX key";return;}
            wardrobeAction("redeem");
        });
        text(fit(closetStatus,w-12),width/2,y+99,GRAY);
        button(x+8,y+115,w/2-10,16,"Link account",-1,false,()->{slot=0;styleIndex=0;page(Page.ONLINE_CLOSET);});
        button(x+w/2+2,y+115,w/2-10,16,"Back",-1,false,()->page(Page.BASE));
    }
    private void closetMenu()throws Exception{
        if(slot>2)slot=0;
        int w=Math.min(width-10,364), h=147, x=(width-w)/2, y=(height-h)/2;
        int left=Math.max(78,w*33/100), right=x+left+13, available=x+w-right-7;
        glass(x,y,w,h,238);
        rect(x+1,y+1,3,h-2,RED);
        a.scaledText(g,"§lWardrobe",x+w/2,y+9,WHITE,1);
        String[] categories={"Badge","Skin","Cape"};
        int cell=(w-15)/3;
        for(int i=0;i<categories.length;i++){
            final int tab=i;
            button(x+7+cell*i,y+25,cell-2,17,categories[i],-1,slot==i,()->slot=tab);
        }
        rect(x+7,y+47,left-2,65,0xff512533);
        rect(x+8,y+48,left-4,63,0xff261823);
        boolean badge=slot==0;
        boolean skin=slot==1;
        String kind=skin?"skin":"cape";
        boolean saved=!badge&&new File(a.directory,"config/drexclient/"+kind+".png").isFile();
        icon(badge?0:skin?1:8,x+7+(left-2-24)/2,y+55,24);
        text(badge?"Drex Mark":saved?"Custom "+kind:"Game default",x+7+(left-2)/2,y+94,WHITE);
        text(badge?"Always active":skin?"Player skin":"Player cape",right+available/2,y+49,WHITE);
        if(badge){
            text("Built into DrexClient",right+available/2,y+67,GRAY);
            text("No account link required",right+available/2,y+83,GRAY);
        }else{
            text(skin?"64 × 64 PNG":"64 × 32 PNG",right+available/2,y+64,GRAY);
            boolean compatible=a.mods && Arrays.asList("1.21.1","1.21.11").contains(gameVersion());
            int importSignal=skin?12:13;
            int resetSignal=skin?14:15;
            int first=saved?available/2-2:available;
            button(right,y+80,first,19,saved?"Replace PNG":"Import PNG",-1,true,()->socialAction(importSignal));
            if(saved)button(right+first+3,y+80,available-first-3,19,"Reset",-1,false,()->socialAction(resetSignal));
            if(!compatible)text(fit("In-game: Fabric 1.21.1 / 1.21.11",available),right+available/2,y+103,GRAY);
        }
        button(x+7,y+118,(w-16)/2,20,"Online collection",-1,false,()->{styleIndex=0;page(Page.ONLINE_CLOSET);});
        button(x+9+(w-16)/2,y+118,(w-16)/2,20,"Back",-1,false,()->page(Page.BASE));
    }

    private void onlineClosetMenu()throws Exception{
        int w=Math.min(width-8,332),h=154,x=(width-w)/2,y=(height-h)/2;
        glass(x,y,w,h,202);rect(x,y,w,2,RED);text("Online Collection",width/2,y+8,WHITE);
        int n=(w-12)/6;String[] groups={"Badge","Skin","Cape","Wings","Pet","Fist"};
        for(int i=0;i<6;i++){final int k=i;button(x+6+i*n,y+22,n-1,16,groups[i],-1,i==slot,()->{slot=k;styleIndex=0;});}
        String[] options=CosmeticLink.catalog[slot];String selected=options[styleIndex],caption=selected,tier="";
        for(String[] item:STORE)if(item[0].equals(selected)){caption=item[1];tier=item[3];break;}
        int left=w/2-8,right=x+w/2;
        glass(x+6,y+43,left,62,145);
        if(!tier.isEmpty()){
            Object tex=previews.get(selected);
            if(tex==null)try(InputStream in=GameMenu.class.getResourceAsStream("/store/"+selected+".png")){
                Object img=a.method(a.cls("image"),"read",InputStream.class).invoke(null,in);
                tex=a.registerTexture(a.newTexture(img),"wardrobe_"+selected);previews.put(selected,tex);
            }
            int size=Math.min(78,left-4);
            a.blit(g,tex,x+6+(left-size)/2,y+45,size,size*3/4,0,0,128,96,128,96);
        }else if(slot==0 && selected.equals("drex"))icon(0,x+6+(left-24)/2,y+57,24);
        else text(selected.equals("custom")?"Custom PNG":"Unequipped",x+6+left/2,y+68,GRAY);
        button(right,y+43,w/2-6,18,caption+"  ›",-1,false,()->styleIndex=(styleIndex+1)%options.length);
        text(selected.equals("custom")?(slot==0?"Premium":"Free"):tier,right+(w/2-6)/2,y+66,GRAY);
        int span=w/2-6;
        button(right,y+82,slot<=2?span/2-1:span,20,"Equip",-1,true,closetBusy?null:()->wardrobeAction("equip"));
        if(slot<=2)button(right+span/2+1,y+82,span/2-1,20,"Upload",-1,false,closetBusy?null:()->wardrobeAction("upload"));
        button(x+6,y+111,w/3-5,18,"Link",-1,false,closetBusy?null:()->wardrobeAction("link"));
        button(x+w/3+2,y+111,w/3-4,18,"Check link",-1,false,closetBusy?null:()->wardrobeAction("claim"));
        button(x+2*w/3,y+111,w/3-6,18,"Back",-1,false,()->wardrobeSlot(0));
        text(fit(closetStatus,w-12),width/2,y+136,GRAY);
    }
    private void openManager()throws Exception{openManager(false);}
    private void openManager(boolean showBrowse)throws Exception{
        if(!a.mods){notice("Mods","A Fabric profile is required.");return;}
        if(liveMods==null)liveMods=new LiveMods(a.loader);
        if(manager==null)manager=new ProfileMods(a.directory,gameVersion(),a.loader);
        page(Page.MANAGER);confirm="";selected=null;rowOffset=0;browse=showBrowse;
        if(showBrowse){if(results.isEmpty())lookup();}
        else if(!managerBusy)job(()->"",false);
    }
    private LiveMods liveMods;
    private String installingTitle="";
    private interface Task{String run()throws Exception;}
    private void job(Task task){job(task,true);}
    private void job(Task task,boolean mutation){
        if(managerBusy)return;
        manager.progress="";managerBusy=true;confirm="";managerStatus="Working…";
        Thread worker=new Thread(()->{
            String message;List<ProfileMods.Mod> files=null;
            List<ProfileMods.Mod> prior=null;
            boolean completed=false;
            try{if(mutation)prior=manager.installed();message=task.run();completed=true;}catch(Exception | LinkageError ex){ex.printStackTrace();message=ex.getMessage()==null?ex.toString():ex.getMessage();}
            try{files=manager.installed();}catch(Exception | LinkageError ex){ex.printStackTrace();message="Read failed: "+ex.getMessage();}
            final List<ProfileMods.Mod> baseline=prior;
            final boolean success=completed;final String status=message;final List<ProfileMods.Mod> snapshot=files;
            ((java.util.concurrent.Executor)a.mc).execute(()->{
                if(snapshot!=null){diskMods=snapshot;refreshCatalog(snapshot);}managerBusy=false;selected=null;managerStatus=(success && baseline!=null && snapshot!=null)?liveMods.reconcile(manager,baseline,snapshot,status):status;confirm="";
                if(!installingTitle.isEmpty()){
                    if(page==Page.MANAGER){
                        if(success){browse=false;rowOffset=0;}
                        notice(success?"Installation complete":"Install failed",managerStatus);
                    }
                    installingTitle="";
                }
            });
        },"Drex mod manager");worker.setDaemon(true);worker.start();
    }
    private void confirm(String action,Task task){
        if(action.equals(confirm)){job(task);return;}
        confirm=action;managerStatus="Tap "+action+" again to confirm";
    }
    private static void installBedrockPreset(){
        java.nio.file.Path dir=new File(System.getProperty("user.home"),"controlmap").toPath();
        if(!java.nio.file.Files.isDirectory(dir))return;
        java.nio.file.Path dest=dir.resolve("Drex Bedrock Crosshair.json");
        if(java.nio.file.Files.exists(dest))return;
        try(InputStream in=GameMenu.class.getResourceAsStream("/bedrock-crosshair.json")){
            if(in!=null)java.nio.file.Files.copy(in,dest);
        }catch(IOException e){System.err.println("Drex touch preset: "+e);}
    }
    private Map<String,String> projects=Collections.emptyMap();
    private Set<String> updates=Collections.emptySet();
    private int catalogGeneration;
    private static java.util.concurrent.ExecutorService background(String name){
        return java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,name);t.setDaemon(true);return t;});
    }
    private final java.util.concurrent.ExecutorService catalogWorker=background("Drex catalog"), iconWorker=background("Drex icons");
    private volatile int iconGeneration;
    private void refreshCatalog(List<ProfileMods.Mod> mods){
        int gen=++catalogGeneration;
        catalogWorker.execute(()->{
            Map<String,String> ids=new HashMap<>();Set<String> newer=new HashSet<>();
            try{manager.catalog(mods,ids,newer);}catch(Exception ex){
                ex.printStackTrace();
                ((java.util.concurrent.Executor)a.mc).execute(()->{if(gen==catalogGeneration && managerStatus.isEmpty())managerStatus="Update check: "+ex.getMessage();});
                return;
            }
            ((java.util.concurrent.Executor)a.mc).execute(()->{if(gen==catalogGeneration){projects=ids;updates=newer;}});
        });
    }
    private void lookup(){
        if(managerBusy)return;
        final String term=searchText.trim();
        naming=false;managerBusy=true;manager.progress="";managerStatus="Searching Modrinth…";
        results=Collections.emptyList();rowOffset=0;int gen=++iconGeneration;
        Thread worker=new Thread(()->{
            try{
                List<ProfileMods.Result> found=manager.search(term,browseKind);
                ((java.util.concurrent.Executor)a.mc).execute(()->{
                    managerBusy=false;results=found;managerStatus=found.isEmpty()?"No compatible releases found":"";
                    iconWorker.execute(()->{for(ProfileMods.Result r:found){if(gen!=iconGeneration)return;manager.fetchIcon(r);}});
                });
            }catch(Exception | LinkageError error){
                error.printStackTrace();
                ((java.util.concurrent.Executor)a.mc).execute(()->{managerBusy=false;managerStatus="Search failed: "+error;});
            }
        },"Drex mod search");worker.setDaemon(true);worker.start();
    }
    private void install(ProfileMods.Result result){
        if(managerBusy)return;
        installingTitle=result.title;
        if(!browseKind.equals("mod")){job(()->manager.installPack(result,browseKind),false);return;}
        job(()->{
            int count=manager.installOrUpdate(result.project,Collections.emptyList());
            return count==0?result.title+" already installed":result.title+" installed · restart game";
        });
    }
    private static final class Tile{
        Object id,texture;java.nio.ByteBuffer bytes;int[] previous;
    }
    private final List<Tile> tiles=new ArrayList<>();
    private void logo(int slot,int[] pixels,String title,int x,int y)throws Exception{
        rect(x,y,22,22,0xb63b354a);
        if(pixels!=null)try{
            while(tiles.size()<=slot)tiles.add(new Tile());Tile t=tiles.get(slot);
            if(t.texture==null){
                Object img=a.cls("image").getConstructor(int.class,int.class,boolean.class).newInstance(32,32,true);
                t.bytes=(java.nio.ByteBuffer)Class.forName("org.lwjgl.system.MemoryUtil",false,a.loader).getMethod("memByteBuffer",long.class,int.class).invoke(null,a.field("image","pixels").getLong(img),4096);
                t.texture=a.newTexture(img);t.id=a.registerTexture(t.texture,"mod_icon");
            }
            if(t.previous!=pixels){for(int i=0;i<1024;i++){int c=pixels[i],n=i*4;
                t.bytes.put(n,(byte)(c>>16));t.bytes.put(n+1,(byte)(c>>8));t.bytes.put(n+2,(byte)c);t.bytes.put(n+3,(byte)(c>>>24));}
                a.call(t.texture,"refreshTex");t.previous=pixels;}
            a.blit(g,t.id,x,y,22,22,0,0,32,32,32,32);return;
        }catch(Exception ignored){}
        text(title.isEmpty()?"?":title.substring(0,1).toUpperCase(Locale.ROOT),x+11,y+7,WHITE);
    }
    private void leftLabel(String value,int x,int y,int room,int color)throws Exception{
        String label=fit(value,Math.max(2,room));text(label,x+a.width(label)/2,y,color);
    }
    private void managerMenu()throws Exception{
        int w=Math.min(width-6,462),h=Math.min(height-4,233),x=(width-w)/2,y=(height-h)/2;
        rect(x,y,w,h,0x886b7487);rect(x+1,y+1,w-2,h-2,0xce101423);rect(x+1,y+1,w-2,18,0x68475068);
        leftLabel("Browse content",x+8,y+6,w/2,WHITE);text("Fabric "+manager.version,x+w*2/3,y+6,GRAY);
        button(x+w-23,y+2,20,16,"×",-1,false,this::closeEditor);
        if(managerBusy&&!installingTitle.isEmpty()){
            text("Installing",width/2,y+h/2-21,WHITE);
            text(fit(installingTitle,w-18),width/2,y+h/2-6,WHITE);
            text(fit(manager.progress.isEmpty()?"Finding a compatible download…":manager.progress,w-18),width/2,y+h/2+10,GRAY);
            return;
        }
        int third=(w-12)/3;
        button(x+4,y+21,third,16,"Installed",-1,!browse,()->{browse=false;rowOffset=0;confirm="";naming=false;});
        button(x+5+third,y+21,third,16,"Browse",-1,browse,managerBusy?null:()->{browse=true;rowOffset=0;confirm="";if(results.isEmpty()){searchText="";lookup();}});
        button(x+6+third*2,y+21,third,16,"Mod Menu",-1,false,a.modMenuInstalled?()->a.modMenu(screen):null);
        int top=y+40,foot=y+h-(browse?33:51);
        if(browse){
            String[] kinds={"mod","shader","resourcepack"}, captions={"Mods","Shaders","Resource packs"};
            for(int k=0;k<3;k++){final String kind=kinds[k];button(x+4+k*third,top,third-1,15,captions[k],-1,browseKind.equals(kind),managerBusy?null:()->{browseKind=kind;lookup();});}
            top+=17;
            button(x+4,top,w-65,16,searchText.isEmpty()?"Search Modrinth":searchText,-1,naming,()->focusField(0));
            button(x+w-58,top,54,16,"Search",-1,true,managerBusy?null:this::lookup);top+=19;
        }
        int rows=Math.max(1,(foot-top)/26),count=browse?results.size():diskMods.size();
        rowOffset=Math.min(rowOffset,Math.max(0,count-1)/rows*rows);
        for(int i=0;i<rows && rowOffset+i<count;i++){
            int j=rowOffset+i,py=top+i*26,end=x+w-6;
            ProfileMods.Result r=browse?results.get(j):null;
            ProfileMods.Mod local=browse?null:diskMods.get(j);
            if(r!=null&&browseKind.equals("mod"))for(ProfileMods.Mod m:diskMods)if(m.id.equals(projects.get(r.project))){local=m;break;}
            final ProfileMods.Mod m=local;
            rect(x+4,py,w-8,24,0x96505669);rect(x+5,py+1,w-10,22,0xbc202536);
            String title=browse?r.title:m.title;
            logo(i,browse?r.logo:m.logo,title,x+6,py+1);
            if(m!=null){
                if(updates.contains(m.id)){
                    end-=43;button(end,py+4,42,16,"Update",-1,true,managerBusy?null:()->job(()->manager.installOrUpdate(null,Collections.singletonList(m))+" updated"));
                }
                end-=42;button(end,py+4,41,16,"Delete",-1,false,managerBusy?null:()->confirm("Delete "+m.title,()->{manager.remove(m);return "Removed · restart game";}));
                end-=47;button(end,py+4,46,16,m.enabled?"Disable":"Enable",-1,false,managerBusy?null:()->job(()->manager.toggle(Collections.singletonList(m),!m.enabled)+" changed · restart game"));
            }else{
                final Action action=managerBusy?null:()->install(r);
                hits.add(new Hit(x+4,py,w-8,24,action));
                end-=58;button(end,py+1,57,22,managerBusy?"Wait…":"Install",-1,!managerBusy,action);
            }
            leftLabel(title,x+32,py+3,end-x-36,WHITE);
            leftLabel(m==null?r.description:m.version+" · "+liveMods.label(m),x+32,py+14,end-x-36,GRAY);
        }
        button(x+4,foot,26,15,"‹",-1,false,rowOffset>0?()->rowOffset-=rows:null);
        button(x+w-30,foot,26,15,"›",-1,false,rowOffset+rows<count?()->rowOffset+=rows:null);
        text((count==0?0:rowOffset/rows+1)+" / "+((count+rows-1)/rows),width/2,foot+4,GRAY);
        if(!browse){
            button(x+4,foot+17,third,15,"Enable all",-1,false,managerBusy?null:()->confirm("Enable all",()->manager.toggle(diskMods,true)+" changed"));
            button(x+5+third,foot+17,third,15,"Disable all",-1,false,managerBusy?null:()->confirm("Disable all",()->manager.toggle(diskMods,false)+" changed"));
            button(x+6+third*2,foot+17,third,15,"Update all",-1,false,managerBusy?null:()->confirm("Update all",()->manager.installOrUpdate(null,diskMods)+" updated"));
        }
        text(fit(managerBusy&&!manager.progress.isEmpty()?manager.progress:managerStatus.isEmpty()?"H · Browse content":managerStatus,w-10),width/2,y+h-12,GRAY);
    }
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
        button(x+27,y,w/2-30,20,"Manage",-1,false,this::openManager);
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
                                session.apply();System.setProperty("drex.cosmetic.realm",online?"microsoft":"local");account=name;System.setProperty("drex.account.mode",online?"Online":"Offline");page(Page.BASE);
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
    private static final int VAULT_SURFACE=0xf5231923, VAULT_EDGE=0xff583341;
    private void editor() throws Exception {
        boolean guides=hud.enabled("guides",false),snap=hud.enabled("snap",true);
        if(guides){rect(width/2,0,1,height,0x60ffffff);rect(0,height/2,width,1,0x60ffffff);}
        drawHud(true);
        int w=Math.min(width-14,283),x=(width-w)/2,y=Math.max(5,height-52);
        studioFrame(x,y,w,44,VAULT_EDGE,VAULT_SURFACE);
        icon(0,x+7,y+7,14);
        int controlsW=Math.max(48,w/4);
        text(fit("HUD layout",w-controlsW-41),x+25+(w-controlsW-41)/2,y+10,WHITE);
        button(x+w-controlsW-5,y+5,controlsW,15,"Done", -1,false,this::closeEditor);
        int cell=(w-17)/5;
        button(x+5,y+23,cell,16,"Modules",5,true,()->page(Page.MODULES));
        button(x+7+cell,y+23,cell,16,snap?"Snap on":"Snap off",-1,snap,()->toggle("snap",true));
        button(x+9+cell*2,y+23,cell,16,guides?"Guides on":"Guides",-1,guides,()->toggle("guides",false));
        button(x+11+cell*3,y+23,cell,16,"Guide",-1,false,()->page(Page.GUIDE));
        button(x+13+cell*4,y+23,cell,16,"Discord",-1,false,()->socialAction(0));
    }
    private void toggle(String key,boolean def)throws IOException{
        hud.set(key,!hud.enabled(key,def));hud.save();
    }
    private int editing;
    private String pref(int i,String key){return "style."+i+"."+key;}
    private boolean option(int i,String key){return hud.enabled(pref(i,key),true);}
    private void glass(int x,int y,int w,int h,int opacity)throws Exception{
        if(w<3||h<3)return;
        rect(x+1,y,w-2,h,opacity<<24|0x211923);
        rect(x+1,y+1,w-2,(h-2)/2,0x255e414c);
        rect(x+2,y,w-4,1,0x91cd7486);
        rect(x,y+1,1,h-2,0x77794b59);rect(x+w-1,y+1,1,h-2,0x66452e38);
        rect(x+1,y+h-1,w-2,1,0x74442130);
    }
    private void styleFlag(int x,int y,int w,String key,String caption)throws Exception{
        boolean on=option(editing,key);
        button(x,y,w,17,caption+"   "+(on?"On":"Off"),-1,on,()->toggle(pref(editing,key),true));
    }
    private void style()throws Exception{
        int w=Math.min(width-12,218),x=(width-w)/2;
        int rows=editing==13?8:2,h=44+rows*19,y=(height-h)/2;
        glass(x,y,w,h,232);
        text(HudModules.NAMES[editing],width/2,y+8,WHITE);
        int yy=y+24;
        if(editing==12){
            styleFlag(x+7,yy,w-14,"gold","Golden hearts");
            int scale=hud.number(pref(editing,"scale"),100);
            button(x+7,yy+19,w-14,17,"Heart size   "+scale+"%",-1,false,()->{hud.set(pref(editing,"scale"),scale==100?125:scale==125?75:100);hud.save();});
        }else{
            int opacity=hud.number(pref(editing,"opacity"),190);
            button(x+7,yy,w-14,17,"Glass opacity   "+Math.round(opacity*100f/255)+"%",-1,false,()->{hud.set(pref(editing,"opacity"),opacity==190?230:opacity==230?125:190);hud.save();});
            styleFlag(x+7,yy+19,w-14,"icon","Show icon");
            if(editing==13){
                styleFlag(x+7,yy+38,w-14,"level","Effect level");styleFlag(x+7,yy+57,w-14,"timer","Countdown");
                styleFlag(x+7,yy+76,w-14,"bar","Duration bar");styleFlag(x+7,yy+95,w-14,"color","Use effect colour");
                int anchor=Math.floorMod(hud.number("potion.anchor",0),6);
                String[] anchors={"Bottom left","Bottom centre","Bottom right","Top left","Top centre","Top right"};
                button(x+7,yy+114,w-14,17,"Position   "+(hud.enabled("potion.custom",false)?"Custom":anchors[anchor]),-1,false,()->{hud.set("potion.custom",false);hud.set("potion.anchor",(anchor+1)%6);hud.save();});
                button(x+7,yy+133,w-14,17,"Move potion timers",-1,false,()->page(Page.EDIT));
            }
        }
        button(x+7,y+h-19,w-14,16,"Back",-1,false,()->page(Page.MODULES));
    }
    private String prismStatus="";
    private String prismRenderer;
    private boolean prismDetails;
    private void shaderChoice(int x,int y,int w,String name,String key,int defaultValue,String[] labels)throws Exception{
        int i=Math.floorMod(hud.number("fusion."+key,defaultValue),labels.length);
        button(x,y,w,16,name+"  "+labels[i],-1,false,()->{
            hud.set("fusion."+key,(i+1)%labels.length);hud.save();prismStatus="Tap Apply";
        });
    }
    private void prism()throws Exception{
        int w=Math.min(300,width-12),h=Math.min(164,height-8),x=(width-w)/2,y=(height-h)/2;
        glass(x,y,w,h,225);text("DrexShaders",width/2,y+7,WHITE);
        int half=(w-18)/2;
        if(prismDetails){
            String[] levels={"Off","Soft","Normal","Strong"};
            shaderChoice(x+7,y+23,half,"Moon","MOON",2,levels);
            shaderChoice(x+11+half,y+23,half,"Water","WATER",2,levels);
            shaderChoice(x+7,y+42,half,"End","END",2,levels);
            shaderChoice(x+11+half,y+42,half,"Nether","NETHER",2,levels);
            shaderChoice(x+7,y+61,half,"Clouds","clouds",0,new String[]{"Preset","Vanilla","Static","Dynamic"});
            shaderChoice(x+11+half,y+61,half,"Reflections","reflections",0,new String[]{"Preset","Off","Fast","Traced"});
            shaderChoice(x+7,y+80,half,"Bloom","bloom",0,new String[]{"Preset","Off","On"});
            button(x+11+half,y+80,half,16,"Presets",-1,false,()->{prismDetails=false;});
        }else{
        button(x+7,y+24,w-14,17, "DrexShaders   "+(hud.enabled("prism.enabled",false)?"On":"Off"),-1,hud.enabled("prism.enabled",false),()->{toggle("prism.enabled",false);prismStatus="Tap Apply to render changes";});
        boolean low=hud.enabled("fusion.low",false);
        button(x+7,y+46,half,18,"Lowest Mobile",-1,low,()->{hud.set("fusion.low",true);hud.save();prismStatus="Tap Apply";});
        button(x+11+half,y+46,half,18,"Ultra Mobile",-1,!low,()->{hud.set("fusion.low",false);hud.save();prismStatus="Tap Apply";});
        String raysKey="fusion.rays."+(low?"Lowest_Mobile":"Ultra_Mobile");
        boolean rays=hud.enabled(raysKey,!low);
        button(x+7,y+71,w-14,18,"Sun shafts   "+(rays?(low?"Depth-based":"Volumetric"):"Off"),-1,rays,()->{toggle(raysKey,!low);prismStatus="Tap Apply";});
        button(x+7,y+93,w-14,17,"Lighting and effects",-1,false,()->{prismDetails=true;});

        }
        text(fit(prismStatus,w-14),width/2,y+h-38,WHITE);
        button(x+7,y+h-24,half,17,"Back",-1,false,()->page(Page.MODULES));
        button(x+11+half,y+h-24,half,17,"Apply",-1,true,()->{
            try{prismStatus=PrismShaders.apply(a.loader,a.directory,hud);}
            catch(Exception|LinkageError error){error.printStackTrace();prismStatus="Could not apply. See game log.";}
        });
    }
    private void modules()throws Exception{
        int w=Math.min(width-12,454),h=Math.min(height-10,236),x=(width-w)/2,y=(height-h)/2;
        studioFrame(x,y,w,h,VAULT_EDGE,VAULT_SURFACE);
        int rail=Math.max(44,Math.min(78,w/5));
        icon(0,x+6,y+5,14);
        text(fit("Drex Vault",rail-22),x+(rail+16)/2,y+8,WHITE);
        int start=x+rail+10,available=x+w-start-6;
        rect(x+rail+4,y+22,1,h-28,VAULT_EDGE);
        int bindW=Math.max(40,Math.min(82,available/3));
        String bind=binding?"Press a key…":keyName();
        text("HUD modules",start+Math.max(28,(available-bindW-24)/2),y+9,WHITE);
        button(start+available-bindW-23,y+5,bindW,16,bind,-1,false,()->{bindTarget="key";binding=true;});
        button(start+available-21,y+5,21,16,"×",-1,false,()->page(Page.EDIT));
        int navHeight=Math.min(20,Math.max(12,(h-34)/7));
        for(int i=0;i<GROUPS.length;i++){
            final int index=i;
            button(x+5,y+26+i*(navHeight+1),rail-2,navHeight,GROUPS[i],-1,group==i,()->{group=index;focus=-1;});
        }
        int toolsY=y+26+GROUPS.length*(navHeight+1);
        button(x+5,toolsY,rail-2,navHeight,"Map & light",-1,false,()->{navBack=Page.MODULES;page(Page.NAV);});
        button(x+5,toolsY+navHeight+1,rail-2,navHeight,"Camera",-1,false,()->page(Page.CAMERA));
        if(prismRenderer==null)prismRenderer=PrismShaders.renderer(a.loader);
        if(!prismRenderer.isEmpty())button(x+5,toolsY+2*(navHeight+1),rail-2,navHeight,"Shaders",-1,false,()->{
            hud.set("prism.enabled",PrismShaders.selected(a.loader,prismRenderer,hud.enabled("prism.enabled",false)));
            prismStatus="";
            page(Page.PRISM);
        });
        button(start,y+25,available,16,query.isEmpty()?(searching?"Type a module name…":"Search modules"):query,
                -1,searching,()->searching=!searching);
        List<Integer> matches=new ArrayList<>();
        for(int m=0;m<HudModules.NAMES.length;m++){
            if((group==0||GROUPS[group].equals(HudModules.GROUP[m]))&&HudModules.NAMES[m].toLowerCase(Locale.ROOT).contains(query))
                matches.add(m);
        }
        if(matches.isEmpty()){text("No matching modules",start+available/2,y+61,GRAY);return;}
        int columns=available>=220?4:3;
        int rows=(matches.size()+columns-1)/columns;
        int colW=(available-(columns-1)*3)/columns;
        int cardH=Math.min(46,(h-48-(rows-1)*3)/rows);
        for(int i=0;i<matches.size();i++){
            int index=matches.get(i);
            String name=HudModules.NAMES[index];
            int bx=start+i%columns*(colW+3),by=y+44+i/columns*(cardH+3);
            boolean on=hud.enabled(name,index==0);
            Action details=()->{editing=index;page(Page.STYLE);};
            Hit hit=new Hit(bx,by,colW,cardH,()->toggle(name,index==0));
            boolean hover=hit.at(mx,my)||focus==hits.size();
            hit.secondary=details;hits.add(hit);
            studioFrame(bx,by,colW,cardH,hover?0xffff7a91:on?0xffae4058:VAULT_EDGE,on?0xff40222f:0xff211923);
            text(fit(name,colW-7),bx+colW/2,by+4,WHITE);
            int footer=by+cardH-10;
            rect(bx+5,footer+2,3,3,on?RED:GRAY);
            text(on?"On":"Off",bx+18,footer,GRAY);
            Hit gear=new Hit(bx+colW-19,footer-2,18,12,details);
            gear.secondary=details;hits.add(gear);
            text("•••",bx+colW-10,footer,WHITE);
        }
    }
    private void drawHud(boolean editor)throws Exception{
        int mobile=mobileCommands();
        if((mobile&1)!=0)toggle("Waypoint labels",true);
        if((mobile&6)!=0 && a.current()==null){
            atlas.update(false);
            Object carrier=a.cls("pause").getConstructor(boolean.class).newInstance(true);
            a.screen(carrier);screen=carrier;firstChild=null;fromWorld=true;page((mobile&4)!=0?Page.GUIDE:Page.PLACES);
        }
        try { hud.update(a); }
        catch (ReflectiveOperationException | LinkageError e) {
            if (!hudError) { e.printStackTrace(); hudError=true; }
        }
        if(System.nanoTime()>=retryAtlasAt)try{
            atlas.update(false);
            if(editor||atlas.world!=null)drawNavigationHud(editor);
            if(!editor && atlas.world!=null && hud.enabled("Minimap",true))atlas.update(true);
        }catch(Exception e){e.printStackTrace();retryAtlasAt=System.nanoTime()+2000000000L;}
        long insets = hudInsets();
        int left = hudEdge(insets, width), right = hudEdge(insets >>> 32, width);
        int top = hudEdge(insets >>> 16, height), bottom = hudEdge(insets >>> 48, height);
        int maxWidth = width - left - right, h = 14, ly = height - top - bottom - h;
        if (ly < 0 || maxWidth < 12 + a.width("…")) return;
        if(vitals.supported && !editor)try{
            vitals.drawPlayers(g,width,height,hud.enabled("Player Health",false),badges,option(12,"gold"),hud.number(pref(12,"scale"),100));
        }catch(Exception|LinkageError e){if(!healthError){e.printStackTrace();healthError=true;}}
        if(vitals.supported && (editor||hud.enabled("Potion Timers",false)))try{
            List<PlayerVitals.Effect> effects=vitals.effects();
            int anchor=Math.floorMod(hud.number("potion.anchor",0),6);
            if(editor&&effects.isEmpty()){
                PlayerVitals.Effect sample=new PlayerVitals.Effect();
                sample.name="Potion Timers";sample.level="";sample.time="0:30";sample.color=0xffef4068;sample.ticks=sample.peak=600;
                effects=Collections.singletonList(sample);
            }
            int available=height-bottom-top;
            int count=Math.min(effects.size(),(available+2)/24);
            int stackH=Math.max(0,count*24-2),stackW=Math.min(maxWidth,94);
            for(int n=0;n<count;n++){
                PlayerVitals.Effect e=effects.get(n);
                int inset=option(13,"icon")&&e.icon!=null?23:6;
                String title=e.name+(option(13,"level")?" "+e.level:"");
                int timerW=option(13,"timer")?a.width(e.time):0;
                stackW=Math.max(stackW,Math.min(maxWidth,a.width(title)+inset+timerW+16));
            }
            int spanX=maxWidth-stackW,spanY=Math.max(0,available-stackH);
            if(editor&&drag==13){
                hud.set("potion.custom",true);
                hud.set("potion.x",Math.round(1000f*Math.max(0,Math.min(spanX,mx-offsetX-left))/Math.max(1,spanX)));
                hud.set("potion.y",Math.round(1000f*Math.max(0,Math.min(spanY,my-offsetY-top))/Math.max(1,spanY)));
            }
            boolean custom=hud.enabled("potion.custom",false);
            final int rowX=left+(custom?Math.round(spanX*Math.max(0,Math.min(1000,hud.number("potion.x",0)))/1000f):spanX*(anchor%3)/2);
            final int firstY=top+(custom?Math.round(spanY*Math.max(0,Math.min(1000,hud.number("potion.y",0)))/1000f):anchor>=3?0:Math.max(0,spanY-18));
            if(editor&&count>0)hits.add(new Hit(rowX,firstY,stackW,stackH,()->{drag=13;offsetX=mx-rowX;offsetY=my-firstY;}));
            for(int j=0;j<count;j++){
                int y=firstY+j*24;
                PlayerVitals.Effect row=effects.get(j);
                boolean showIcon=option(13,"icon")&&row.icon!=null;
                int inset=showIcon?23:6;
                String caption=row.name+(option(13,"level")?" "+row.level:"");
                String timer=option(13,"timer")?row.time:"";
                int tw=a.width(timer),w=stackW;
                glass(rowX,y,w,22,hud.number(pref(13,"opacity"),190));
                if(showIcon)a.blit(g,row.icon,rowX+4,y+3,15,15,0,0,18,18,18,18);
                caption=fit(caption,Math.max(1,w-inset-tw-10));
                text(caption,rowX+inset+a.width(caption)/2,y+5,WHITE);
                text(timer,rowX+w-5-tw/2,y+5,0xffffdbe1);
                if(option(13,"bar")){
                    int span=w-inset-5;
                    rect(rowX+inset,y+16,span,2,0x80635159);
                    int fill=(int)Math.ceil(span*row.fraction());
                    if(fill>0)rect(rowX+inset,y+16,fill,2,option(13,"color")?row.color:hud.accent);
                }
            }
        }catch(Exception|LinkageError e){if(!effectsError){e.printStackTrace();effectsError=true;}}
        for(int i=0;i<12;i++){
            if(!hud.enabled(HudModules.NAMES[i],i==0))continue;
            String value=hud.values[i];
            if(value==null){if(!editor)continue;value=HudModules.NAMES[i];}
            boolean glyph=option(i,"icon");int pad=glyph?20:10;
            int w = a.width(value) + pad;
            if (w > maxWidth) {
                value = fit(value, maxWidth - pad);
                w = a.width(value) + pad;
            }
            int lx = maxWidth - w;
            if(editor&&drag==i){
                int x=mx-offsetX-left, y=my-offsetY-top;
                if(hud.enabled("snap",true)){x=Math.round(x/4f)*4;y=Math.round(y/4f)*4;}
                x=Math.max(0,Math.min(lx,x)); y=Math.max(0,Math.min(ly,y));
                hud.set("x"+i,Math.round(100f*x/Math.max(1,lx)));hud.set("y"+i,Math.round(100f*y/Math.max(1,ly)));
            }
            int x=left+hud.pos(i,"x",lx),y=top+hud.pos(i,"y",ly);
            glass(x,y,w,h,hud.number(pref(i,"opacity"),190));if(glyph)icon(11+i,x+3,y+2,10);text(value,x+w/2+(glyph?6:0),y+3,WHITE);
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
        int cols=Math.max(1,(width+7)/8),rows=Math.max(1,(height+7)/8);
        BitSet occupied=new BitSet(cols*rows);
        sight.nextFrame();
        boolean through=hud.enabled("waypointThrough",true);
        Object player=a.get("mc","player",a.mc);
        double px=(double)a.call(player,"px"),py=(double)a.call(player,"py"),pz=(double)a.call(player,"pz");
        for(WorldAtlas.Place p:atlas.places){
            double dx=p.x+.5-cx,dz=p.z+.5-cz,dy=p.y==Integer.MIN_VALUE?0:p.y+1.0-cy;
            double ahead=dz*Math.cos(yaw)-dx*Math.sin(yaw),depth=ahead*Math.cos(pitch)-dy*Math.sin(pitch);
            if(depth<.15)continue;
            double x=width*.5-scale*(dx*Math.cos(yaw)+dz*Math.sin(yaw))/depth;
            double y=height*.5-scale*(dy*Math.cos(pitch)+ahead*Math.sin(pitch))/depth;
            if(x<0||x>=width||y<0||y>=height)continue;
            if(!through&&!sight.visible(a,atlas.world,player,pos,p,cx,cy,cz,dx,dy,dz))continue;
            double ax=p.x-px,ay=p.y==Integer.MIN_VALUE?0:p.y-py,az=p.z-pz;
            String name=fit(p.name,width/3),meters=Math.round(Math.sqrt(ax*ax+ay*ay+az*az))+" m";
            int extra=p.icon.isEmpty()?0:18,w=Math.max(a.width(name),a.width(meters))+extra+8;
            int l=Math.max(0,Math.min(width-w,(int)x-w/2)),t=Math.max(0,Math.min(height-25,(int)y-26));
            int row=t/8, col=l/8, span=Math.min(cols-col,(w+14)/8);
            int rowCount=Math.min(4,rows);
            boolean fits=false;
            for(int trial=0;trial<rows;trial++){
                int candidate=row+(trial%2==0?trial/2:-(trial+1)/2);
                if(candidate<0||candidate+rowCount>rows||candidate*8+24>height)continue;
                fits=true;
                for(int k=0;k<rowCount;k++){
                    int start=(candidate+k)*cols+col,used=occupied.nextSetBit(start);
                    if(used>=start&&used<start+span){fits=false;break;}
                }
                if(fits){
                    for(int k=0;k<rowCount;k++){int start=(candidate+k)*cols+col;occupied.set(start,start+span);}
                    t=candidate*8;break;
                }
            }
            if(!fits)continue;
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
        button(x+w/2,y+165,w/2-6,20,"Through blocks: "+(hud.enabled("waypointThrough",true)?"On":"Off"),-1,false,()->toggle("waypointThrough",true));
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

    private final Set<Integer> usedKeys=new HashSet<>();
    private void readUsedKeys(){
        File options=new File(a.directory,"options.txt");
        if(!options.isFile())return;
        try(BufferedReader r=new BufferedReader(new FileReader(options))){
            for(String line;(line=r.readLine())!=null;){
                int i=line.indexOf(":key.keyboard.");
                if(!line.startsWith("key_")||i<0)continue;
                String key=line.substring(i+14).toUpperCase(Locale.ROOT);
                if(key.length()==1)usedKeys.add((int)key.charAt(0));
                else if(key.matches("F[0-9]{1,2}"))usedKeys.add(289+Integer.parseInt(key.substring(1)));
            }
        }catch(IOException ignored){}
    }
    private int bound(DrexBinding b){
        int def=b.initial;
        if(b.ordinal()>=DrexBinding.HUB.ordinal() && usedKeys.contains(def))def=0;
        return hud.number(b.key,def);
    }
    private int talkHeld=-1,chapter,guideOffset,bindOffset;
    private long turned;
    private boolean guideSearching;
    private String guideFilter="";
    private static final String[] chapters={"Getting Started","DrexClient Features","Complete Keybind Guide","Mobile Controls","Waypoints","Discord Integration","Voice Chat","Gaming Parties","Cosmetics","Shaders","Mod Manager","Performance Settings","Troubleshooting"};
    private static final String[][] pages={
        {"Select your player in Player Studio.","Use Singleplayer or Multiplayer to play."},
        {"Open Drex Settings for HUD modules.","Right-click a module to configure it."},
        {},
        {"Open DrexClient Configurations in game.","Edit your layout to add a keyboard button.","Select the same key shown in this guide."},
        {"Add a place while inside the world.","The map and markers use this dimension.","Map & light controls label visibility."},
        {"Open Discord Hub and authorize Discord.","Rich Presence lives in Drex Settings."},
        {"Join a party, then open Voice chat.","Allow microphone access to join a call.","Choose voice activity or hold-to-talk."},
        {"Create a party or enter a party code.","Invite a friend from their Friends entry."},
        {"Open Cosmetics in Player Studio.","Select an owned item to equip it."},
        {"Open Shaders in Drex Settings.","Choose a supported renderer and preset."},
        {"Open Browse to find content.","Installed shows your current profile."},
        {"Enable FPS and Memory in Drex Settings.","Reduce render distance in video settings."},
        {"Use View full logs after a game crash.","Share the log and affected profile."}
    };
    private void turn(int c){chapter=c;turned=System.nanoTime();bindOffset=0;}
    private static String keyLabel(int n){
        if(n==0)return "Unassigned";if(n==344)return "Right Shift";
        if(n>=290&&n<=314)return "F"+(n-289);if(n>=32&&n<=126)return ""+(char)n;return "Key "+n;
    }
    private void guide()throws Exception{
        int w=Math.min(width-8,430),h=Math.min(height-8,219),l=(width-w)/2,t=(height-h)/2,rail=w/3;
        glass(l,t,w,h,231);text("DrexGuide",l+rail/2,t+8,WHITE);
        button(l+5,t+23,rail-9,18,guideSearching?"Type…":guideFilter.isEmpty()?"Search chapters":guideFilter,-1,false,()->{guideSearching=true;guideFilter="";guideOffset=0;});
        List<Integer> list=new ArrayList<>();for(int i=0;i<chapters.length;i++)if(chapters[i].toLowerCase(Locale.ROOT).contains(guideFilter))list.add(i);
        int rows=Math.max(1,(h-73)/20);guideOffset=Math.max(0,Math.min(guideOffset,list.size()-rows));
        for(int i=0;i<rows&&guideOffset+i<list.size();i++){int c=list.get(guideOffset+i);button(l+4,t+45+i*20,rail-7,18,chapters[c],-1,c==chapter,()->turn(c));}
        button(l+4,t+h-22,rail/2-5,17,"↑",-1,false,guideOffset>0?()->guideOffset-=rows:null);
        button(l+rail/2,t+h-22,rail/2-4,17,"↓",-1,false,guideOffset+rows<list.size()?()->guideOffset+=rows:null);
        int x=l+rail+4,cw=w-rail-9,shift=(int)Math.max(0,6-(System.nanoTime()-turned)/22000000L);x+=shift;cw-=shift;
        rect(x,t+4,cw,h-8,0xff30282a);text(fit(chapters[chapter],cw-27),x+cw/2,t+12,WHITE);
        button(l+w-20,t+4,16,16,"×",-1,false,()->page(Page.EDIT));
        if(chapter==2){
            DrexBinding b=DrexBinding.all[bindOffset];int code=bound(b);
            text(fit(b.title,cw-8),x+cw/2,t+40,WHITE);
            text(fit(b.help,cw-8),x+cw/2,t+57,GRAY);
            String state=b==DrexBinding.MODS&&!a.mods?"Unavailable in profile":code==0?"Shortcut unassigned":"Shortcut enabled";
            text(state,x+cw/2,t+74,GRAY);
            button(x+5,t+91,cw-10,20,binding?"Press a key…":keyLabel(code),-1,true,()->{bindTarget=b.key;binding=true;});
            text(fit("Tap to rebind · Backspace clears",cw-6),x+cw/2,t+119,GRAY);
            button(x+4,t+h-28,cw/2-6,20,"Previous",-1,false,bindOffset>0?()->bindOffset--:null);
            button(x+cw/2,t+h-28,cw/2-4,20,"Next",-1,false,bindOffset+1<DrexBinding.all.length?()->bindOffset++:null);
        }else{
            int y=t+45;
            for(String sentence:pages[chapter]){
                String line="";
                for(String word:sentence.split(" ")){String next=line.isEmpty()?word:line+" "+word;if(a.width(next)>cw-12&&!line.isEmpty()){text(line,x+cw/2,y,WHITE);y+=12;line=word;}else line=next;}
                text(line,x+cw/2,y,WHITE);y+=17;
            }
            button(x+5,t+h-27,cw-10,19,"Open settings",-1,false,()->{
                if(chapter==4){navBack=Page.GUIDE;page(Page.NAV);}
                else if(chapter>=5&&chapter<=7)socialAction(chapter==5?0:chapter==6?9:8);
                else if(chapter==8)page(Page.CLOSET);else if(chapter==10)openManager();else page(Page.MODULES);
            });
        }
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
        if(action==0 && talkHeld==code){talkHeld=-1;socialAction(4);return true;}
        if(action==0 && openingPlaceKey==code)openingPlaceKey=-1;
        if(action==0 && consumedCode==code){consumedCode=-1;return true;}
        Object active=a.current();
        boolean here=active!=null && active==screen;
        if(active==null && cameraLoaded && DrexCamera.input(a,hud,code,action))return true;
        if(action==2)return consumedCode==code;
        if(action!=1)return false;
        if(here && page==Page.GUIDE && guideSearching){
            if(code==256||code==257)guideSearching=false;
            else if(code==259 && !guideFilter.isEmpty())guideFilter=guideFilter.substring(0,guideFilter.length()-1);
            else if(code>=65&&code<=90 && guideFilter.length()<40)guideFilter+=(char)(code+32);
            else if(code==32)guideFilter+=" ";
            consumedCode=code;return true;
        }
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
                boolean used=false;
                for(DrexBinding b:DrexBinding.all)if(!b.key.equals(bindTarget)&&code==bound(b))used=true;
                if(code==259){hud.set(bindTarget,0);hud.save();}
                else if(!used && !usedKeys.contains(code) && code!=90 && code!=67){hud.set(bindTarget,code);hud.save();}
                editorBinding(bound(DrexBinding.SETTINGS));
            }
            binding=false;return true;
        }
        if(active==null && code>0){
            for(DrexBinding b:DrexBinding.all){
                if(b.ordinal()<DrexBinding.HUB.ordinal()||code!=bound(b))continue;
                if(b==DrexBinding.GUIDE){
                    Object carrier=a.cls("pause").getConstructor(boolean.class).newInstance(true);
                    a.screen(carrier);screen=carrier;firstChild=null;fromWorld=true;page(Page.GUIDE);
                }else if(b==DrexBinding.VISIBLE)toggle("Waypoint labels",true);
                else{
                    int signal=b.ordinal()-DrexBinding.HUB.ordinal();
                    if(b==DrexBinding.TALK)talkHeld=code;
                    if(signal>3)signal++;
                    socialAction(signal);
                }
                consumedCode=code;return true;
            }
        }
        if(code==bound(DrexBinding.EMOTE) && ((active==null && a.get("mc","world",a.mc)!=null)||here && page==Page.EMOTES)){
            if(here)closeEditor();
            else {Object carrier=a.cls("pause").getConstructor(boolean.class).newInstance(true);a.screen(carrier);
                screen=carrier;firstChild=null;fromWorld=true;closetStatus="";page(Page.EMOTES);}
            consumedCode=code;return true;
        }
        if(a.mods && code==bound(DrexBinding.MODS) && (active==null || here && (page==Page.BASE || page==Page.MANAGER))){
            if(here && page==Page.MANAGER)closeEditor();
            else{
                if(active==null){
                    if(a.get("mc","world",a.mc)==null)return false;
                    Object carrier=a.cls("pause").getConstructor(boolean.class).newInstance(true);
                    a.screen(carrier);screen=carrier;firstChild=null;fromWorld=true;
                }
                openManager();
            }
            consumedCode=code;return true;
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
            if(page==Page.GUIDE)page(Page.EDIT);
            else if(page==Page.ICONS)page(Page.PLACE);
            else if(page==Page.PLACE)page(placeBack);
            else if(page==Page.NAV)page(navBack);
            else if(page==Page.ONLINE_CLOSET)wardrobeSlot(0);
            else if((title&&page==Page.EMOTES)||page==Page.CLOSET||page==Page.STORE)page(Page.BASE);
            else if(page==Page.PRISM||page==Page.CAMERA||page==Page.STYLE)page(Page.MODULES);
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
        if(DrexCamera.detached() && a.current()==null)return true;
        if(screen==null || a.current()!=screen)return false;
        if(action==0){if(drag!=-1){drag=-1;hud.save();}return true;}
        if(action!=1||(button!=0 && button!=1))return true;
        Object win=a.call(a.mc,"window");
        if(a.modern){
            Class<?> windowType=a.cls("win");
            mx=(int)(double)a.method(mouse.getClass(),"scaledMouseX",windowType).invoke(mouse,win);
            my=(int)(double)a.method(mouse.getClass(),"scaledMouseY",windowType).invoke(mouse,win);
        }else{
        mx=(int)((double)a.call(mouse,"mouseX")*width/(int)a.call(win,"winW"));
        my=(int)((double)a.call(mouse,"mouseY")*height/(int)a.call(win,"winH"));
        }
        for(int i=hits.size()-1;i>=0;i--){
            Hit hit=hits.get(i);if(hit.at(mx,my)){focus=i;Action chosen=button==1?hit.secondary:hit.action;if(chosen!=null)chosen.run();break;}
        }
        return true;
    }
}
