package space.drexclient.launcher.game;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import space.drexclient.launcher.DiscordPresence;
import space.drexclient.launcher.fragments.LocalCosmetics.Slot;
import space.drexclient.launcher.ui.Vault;
import java.util.*;

final class SocialHub {
    private static final String[] TABS={"Friends","Chat","Invites","Parties","Voice","Settings"};
    private final GameActivity game;
    private final DiscordSessionStore session;
    private DiscordSessionStore.Lease lease;
    private final Runnable resumeConnection = this::reconnect;
    private final SharedPreferences prefs;
    private long refreshFriendsAt;
    private String discordAccount = "";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Map<Long,String[]> friends=new LinkedHashMap<>(),members=new LinkedHashMap<>();
    private final Map<Long,String> threads=new LinkedHashMap<>(),invites=new LinkedHashMap<>();
    private final Map<Long,Integer> unread=new HashMap<>();
    private final List<String> history=new ArrayList<>();
    private boolean loaded,closed,started,ptt,noise;
    private long peer;
    private int tab,previous=-2;
    private String filter="",message="";
    private FrameLayout overlay;
    private LinearLayout actionBar;
    private EditText composer;
    private boolean actionsOpen;

    private LinearLayout body;
    private TextView status;
    private ScrollView scrollView;
    private final List<Button> tabButtons = new ArrayList<>();
    private int lastDrawTab = -1;
    private long lastDrawPeer;
    private static native int signals();
    SocialHub(GameActivity game) {
        this.game = game;
        prefs = game.getSharedPreferences("discord-hub", Context.MODE_PRIVATE);
        session = new DiscordSessionStore(game);
        main.post(resumeConnection);
        main.post(tick);
    }

    boolean isOpen() { return overlay != null; }

    private void tell(String text) {
        message = text;
        if (overlay == null) game.discordAlerts.show("Discord Hub", text, 0, 0, false);
    }

    private boolean claimSession() {
        if (lease != null) return true;
        try {
            lease = session.tryClaim();
            return lease != null;
        } catch (java.io.IOException failure) {
            tell("Discord session storage unavailable");
            return false;
        }
    }

    private void releaseSession() {
        if (lease == null) return;
        lease.close();
        lease = null;
    }

    private boolean prepareSdk() {
        if (!DiscordSocial.supported() || !claimSession()) return false;
        try {
            DiscordSocial.prepare(game);
            loaded = true;
            started = true;
            return true;
        } catch (LinkageError | RuntimeException failure) {
            releaseSession();
            tell("Discord SDK initialization failed");
            return false;
        }
    }

    private void reconnect() {
        if (closed || !DiscordSocial.supported() || !session.hasSavedSession()) return;
        if (DiscordSocial.authorizing(current()) || ready()) return;
        if (!claimSession()) {
            main.removeCallbacks(resumeConnection);
            main.postDelayed(resumeConnection, 1500);
            return;
        }
        DiscordSessionStore.Session saved = session.read();
        if (saved == null) {
            releaseSession();
            return;
        }
        if (prepareSdk()) {
            message = "";
            send(22, saved.full ? 1 : 0, saved.refresh);
        }
    }

    private void disconnect() {
        if (!claimSession()) return;
        session.clear();
        DiscordAuthorization.clear(game, false);
        send(99,0,"");
        releaseSession();
        game.discordAlerts.clearSystem();
        game.discordAlerts.clearCards();
        DiscordPresence.updateParty();
        clear();
        draw();
    }

    void notificationPermissionChanged() { draw(); }

    private void send(int op,long id,String value){
        if(!loaded)return;
        try{DiscordSocial.send(op,id,value);}catch(LinkageError|RuntimeException ex){tell("Discord SDK unavailable");}
    }
    private void connect(boolean communications) {
        if (Build.VERSION.SDK_INT < 24) { tell("Discord requires Android 7 or newer"); return; }
        if (prepareSdk()) {
            message = "";
            try {
                DiscordSocial.authorize(game, false, communications);
            } catch (java.io.IOException | RuntimeException failure) {
                tell("Could not start Discord authorization");
            }
        }
        draw();
    }

    private int current(){return loaded?DiscordSocial.state():-1;}
    private boolean ready(){int s=current();return DiscordSocial.ready(s);}
    private void refresh(){
        if(!ready())return;
        if(tab==0)refreshFriends();
        if((current()&128)==0)return;
        if(tab==1)send(peer==0?2:3,peer,"");
        if((tab==3||tab==4)&&(current()&16)!=0)send(18,0,"");
    }
    private void refreshFriends() {
        if (!ready()) return;
        send(1, 0, "");
        refreshFriendsAt = SystemClock.elapsedRealtime() + 12000;
    }

    private void openTab(int n) { openTarget(n, 0); }
    void open(int n) { openTarget(n, 0); }

    void openTarget(int n, long target) {
        if(game.isFinishing()||closed)return;
        if (n < 0 || n >= TABS.length) n = 0;
        if (peer != target || tab != n) {
            history.clear();
            if (actionBar!=null) actionBar.removeAllViews();
            composer=null;
            actionsOpen=false;
        }
        tab = n;
        peer = n == 1 ? target : 0;
        if (peer != 0) unread.remove(peer);
        if(overlay!=null){refresh();draw();return;}
        game.discordAlerts.clearCards();
        FrameLayout content = game.findViewById(space.drexclient.launcher.R.id.content_frame);
        overlay = new FrameLayout(game);
        overlay.setBackgroundColor(0x6509000b);
        overlay.setClickable(true);
        overlay.setElevation(dp(18));
        android.graphics.Rect cut = GameView.cutoutOverlap(content);
        overlay.setPadding(cut.left+dp(12),cut.top+dp(8),cut.right+dp(12),cut.bottom+dp(8));
        content.addView(overlay,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout shell=Vault.column(game);
        Vault.padding(shell,10,8,10,8);
        shell.setBackground(Vault.surface(game,0xff1c141b,0xff743448,16));
        int width=Math.min(dp(680),Math.max(dp(240),content.getWidth()-overlay.getPaddingLeft()-overlay.getPaddingRight()));
        overlay.addView(shell,new FrameLayout.LayoutParams(width,-1,Gravity.CENTER));

        LinearLayout heading=Vault.row(game);
        LinearLayout identity=Vault.column(game);
        TextView title=Vault.text(game,"Discord",22,Vault.WHITE,true);
        identity.addView(title);
        status=Vault.text(game,"",11,Vault.MUTED,false);
        identity.addView(status);
        heading.addView(identity,new LinearLayout.LayoutParams(0,-2,1));
        button(heading,"Close",this::dismiss);
        shell.addView(heading);
        LinearLayout workspace=Vault.row(game);
        workspace.setGravity(Gravity.TOP);
        shell.addView(workspace,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView railScroll=new ScrollView(game);
        railScroll.setVerticalScrollBarEnabled(false);
        LinearLayout tabs=Vault.column(game);
        Vault.padding(tabs,0,5,5,2);
        railScroll.addView(tabs);
        workspace.addView(railScroll,new LinearLayout.LayoutParams(dp(106),-1));
        tabButtons.clear();
        for(int i=0;i<TABS.length;i++){
            final int choice=i;
            Button item=button(tabs,TABS[i],()->openTab(choice));
            item.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            LinearLayout.LayoutParams params=(LinearLayout.LayoutParams)item.getLayoutParams();
            params.bottomMargin=dp(4);
            item.setLayoutParams(params);
            tabButtons.add(item);
        }
        LinearLayout conversation=Vault.column(game);
        Vault.padding(conversation,8,4,2,0);
        workspace.addView(conversation,new LinearLayout.LayoutParams(0,-1,1));
        scrollView=new ScrollView(game);
        scrollView.setFillViewport(true);
        body=Vault.column(game);
        scrollView.addView(body);
        conversation.addView(scrollView,new LinearLayout.LayoutParams(-1,0,1));
        actionBar=Vault.column(game);
        conversation.addView(actionBar,new LinearLayout.LayoutParams(-1,-2));
        composer=null;
        actionsOpen=false;
        game.launcherGLView.clearFocus();
        if (android.os.Build.VERSION.SDK_INT >= 26 && game.launcherGLView.hasPointerCapture())
            game.launcherGLView.releasePointerCapture();
        overlay.setFocusableInTouchMode(true);
        overlay.requestFocus();
        send(23,1,"");
        refresh();
        draw();
    }

    void dismiss() {
        if(overlay==null)return;
        hideKeyboard();
        ((ViewGroup)overlay.getParent()).removeView(overlay);
        overlay=null;
        body=null;
        scrollView=null;
        actionBar=null;
        composer=null;
        actionsOpen=false;
        tabButtons.clear();
        send(15,0,"");
        send(23,0,"");
        game.launcherGLView.requestFocus();
    }

    void keyboardInset(int bottom) {
        if (overlay != null) {
            int safe = GameView.cutoutOverlap(overlay).bottom+dp(8);
            overlay.setPadding(overlay.getPaddingLeft(),overlay.getPaddingTop(),overlay.getPaddingRight(),Math.max(safe,bottom));
        }
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager ime=(android.view.inputmethod.InputMethodManager)
                game.getSystemService(Context.INPUT_METHOD_SERVICE);
        if(ime!=null && overlay!=null)ime.hideSoftInputFromWindow(overlay.getWindowToken(),0);
    }

    private int dp(int n){return Math.round(game.getResources().getDisplayMetrics().density*n);}
    private Button button(LinearLayout parent,String label,Runnable action){
        Button b=Vault.button(game,label,label.equals("Authorize with Discord"),v->action.run());
        parent.addView(b);
        return b;
    }
    private void label(String s){TextView t=new TextView(game);t.setTextColor(0xfff1dce2);t.setText(s);t.setPadding(4,7,4,7);body.addView(t);}
    private interface Entry{void use(String text);}
    private EditText field(String hint) {
        EditText field=new EditText(game);
        field.setHint(hint);
        field.setSingleLine();
        field.setTextColor(Vault.WHITE);
        field.setHintTextColor(Vault.MUTED);
        field.setTextSize(14);
        field.setBackground(Vault.surface(game,0xff2a1b25,Vault.BORDER,10));
        Vault.padding(field,9,3,8,3);
        return field;
    }

    private void input(String title,String initial,Entry accept) {
        actionsOpen=true;
        actionBar.removeAllViews();
        LinearLayout row=Vault.row(game);
        EditText entry=field(title);
        entry.setText(initial);
        row.addView(entry,new LinearLayout.LayoutParams(0,dp(42),1));
        button(row,"Done",()->{
            String value=entry.getText().toString().trim();
            hideKeyboard();
            actionBar.removeAllViews();
            actionsOpen=false;
            accept.use(value);
            draw();
        });
        button(row,"Cancel",()->{hideKeyboard();actionBar.removeAllViews();actionsOpen=false;draw();});
        actionBar.addView(row);
        entry.requestFocus();
    }

    private void chatInput() {
        if(actionsOpen||composer!=null)return;
        actionBar.removeAllViews();
        LinearLayout row=Vault.row(game);
        composer=field("Message "+threads.getOrDefault(peer,"friend"));
        composer.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        row.addView(composer,new LinearLayout.LayoutParams(0,dp(42),1));
        Runnable submit=()->{
            String text=composer.getText().toString().trim();
            if(!text.isEmpty()) {
                send(4,peer,text);
                composer.setText("");
            }
        };
        composer.setOnEditorActionListener((view,id,event)->{
            if(id!=android.view.inputmethod.EditorInfo.IME_ACTION_SEND)return false;
            submit.run();
            return true;
        });
        row.addView(Vault.button(game,"Send",true,v->submit.run()));
        actionBar.addView(row);
    }

    private void chat(long id){openTarget(1,id);}
    private void audio(){
        if(Build.VERSION.SDK_INT>=23&&game.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            game.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},761);return;
        }
        send(10,0,"");
    }
    void permission(boolean granted){if(granted&&overlay!=null&&tab==4&&ready())audio();else if(!granted)tell("Microphone permission was declined");}
    private void draw(){
        if(body==null)return;
        ScrollView scroll=scrollView;
        int top=lastDrawTab==tab&&lastDrawPeer==peer?scroll.getScrollY():0;
        lastDrawTab=tab;
        lastDrawPeer=peer;
        scroll.post(() -> { if(scrollView==scroll)scroll.scrollTo(0,top); });
        for(int i=0;i<tabButtons.size();i++){
            Button button=tabButtons.get(i);
            button.setSelected(i==tab);
            button.setBackground(Vault.ripple(game,i==tab,false));
        }
        body.removeAllViews();
        int s=current();boolean online=ready(),party=online&&(s&16)!=0,voice=online&&(s&32)!=0;
        boolean waiting=s>=0&&(s&64)!=0;
        boolean full=online&&(s&128)!=0;
        status.setText(online?(full?"Connected":"Friends connected"):
                waiting?((s&256)!=0?"Reconnecting":"Waiting for approval"):s>=0&&(s&15)!=0?"Connecting":"Disconnected");
        if(!online){
            if(waiting){
                label((s&256)!=0?"Restoring your linked Discord session.":"Approve DrexClient in Discord, then return to the game.");
                if ((s&256)==0) button(body,"Cancel authorization",()->{
                    DiscordAuthorization.clear(game, false);
                    send(21,0,"");
                    draw();
                });
            }else if(s<0||(s&15)==0){
                label("Connect Discord to see friends, messages, parties and voice.");
                button(body,"Authorize with Discord",()->connect(true));
                button(body,"Connect friends only",()->connect(false));
                if (session.hasSavedSession()) button(body,"Reconnect linked account",this::reconnect);
            }
            if(!message.isEmpty())label(message);
            return;
        }
        if(!full&&tab>0&&tab<5){
            label("This feature requires the full Discord connection.");
            button(body,"Open Discord settings",()->openTab(5));
            return;
        }
        if (!message.isEmpty()) label(message);
        switch(tab){
        case 0:
            button(body,filter.isEmpty()?"Search friends":"Search · "+filter,()->input("Search friends",filter,q->{filter=q;draw();}));
            if (!discordAccount.isEmpty()) label("Linked as " + discordAccount);
            if (game.account != null) label("Minecraft account · " + game.account.username);
            for(Map.Entry<Long,String[]> e:friends.entrySet()){
                String[] f=e.getValue();
                if (!(f[2]+" "+f[5]).toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))) continue;
                String title=f[2]+" · "+DiscordSocial.statusName(f[3])+(f[4].isEmpty()?"":" · "+f[4]);
                LinearLayout friend=Vault.row(game);
                TextView name=Vault.text(game,title,13,Vault.WHITE,true);
                friend.addView(name,new LinearLayout.LayoutParams(0,-2,1));
                if(full){
                    button(friend,"Chat",()->chat(e.getKey()));
                    if(party)button(friend,"Invite",()->send(7,e.getKey(),""));
                }
                body.addView(friend);
            }break;
        case 1:
            if(peer!=0){
                button(body,"‹ Conversations",()->openTab(1));
                for(String line:history){
                    int marker=line.indexOf(" · ");
                    LinearLayout bubble=Vault.column(game);
                    bubble.setBackground(Vault.surface(game,0xff35202b,Vault.BORDER,9));
                    Vault.padding(bubble,9,5,9,5);
                    if(marker>0)bubble.addView(Vault.text(game,line.substring(0,marker),11,Vault.RED,true));
                    bubble.addView(Vault.text(game,marker>0?line.substring(marker+3):line,14,Vault.WHITE,false));
                    LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-1,-2);
                    gap.topMargin=dp(4);
                    body.addView(bubble,gap);
                }
                chatInput();
                if(lastDrawPeer!=peer||top==0)scroll.post(()->{if(scrollView==scroll)scroll.scrollTo(0,body.getHeight());});
            }
            else for(Map.Entry<Long,String> e:threads.entrySet()){int count=unread.getOrDefault(e.getKey(),0);button(body,e.getValue()+(count>0?"  ("+count+")":""),()->chat(e.getKey()));}
            break;
        case 2:if(invites.isEmpty())label("No incoming invitations");for(Map.Entry<Long,String> e:invites.entrySet()){
            label(e.getValue());button(body,"Accept",()->send(8,e.getKey(),""));button(body,"Dismiss",()->send(9,e.getKey(),""));}break;
        case 3:if(!party){button(body,"Create party",()->send(5,0,UUID.randomUUID().toString()));button(body,"Join by party code",()->input("Party code","",code->send(5,0,code)));}
            else{for(String[] m:members.values())label(m[2]);button(body,"Party voice",()->openTab(4));button(body,"Invite a friend",()->openTab(0));button(body,"Copy party code",()->send(19,0,""));
                if(!voice)button(body,"Leave party",()->send(6,0,""));else label("Leave voice before leaving this party.");}break;
        case 4:if(!party){button(body,"Create voice party",()->send(5,0,UUID.randomUUID().toString()));break;}
            if(!voice){button(body,"Join party voice",this::audio);break;}
            button(body,"Mute / unmute",()->send(12,0,""));button(body,"Deafen / undeafen",()->send(13,0,""));
            button(body,ptt?"Switch to voice activity":"Switch to push-to-talk",()->{ptt=!ptt;send(14,ptt?1:0,"");draw();});
            if(ptt){Button b=button(body,"Hold to talk",()->{});b.setOnTouchListener((v,e)->{int a=e.getActionMasked();if(a==0)send(15,1,"");if(a==1||a==3)send(15,0,"");return true;});}
            button(body,noise?"Disable noise cancellation":"Enable noise cancellation",()->{noise=!noise;send(17,noise?1:0,"");draw();});
            for(String[] m:members.values())button(body,m[2]+"  "+m[3],()->input("Participant volume (0–200)","100",v->{try{int volume=Integer.parseInt(v);if(volume>=0&&volume<=200)send(16,Long.parseLong(m[1]),v);}catch(NumberFormatException ignored){}}));
            button(body,"Leave voice",()->send(11,0,""));break;
        default:
            if (!discordAccount.isEmpty()) label("Linked as " + discordAccount);
            label("With Rich Presence enabled, Discord friends can see your Minecraft IGN when you launch the game.");
            setting("DrexClient launch alerts", "onlineAlerts", true);
            setting("Android notifications", "androidAlerts", false);
            if (!full) button(body,"Switch to full authorization",() -> {
                disconnect();
                tell("Choose Authorize with Discord for messages, invites and voice.");
                draw();
            });
            button(body,"Disconnect Discord",this::disconnect);

        }
    }
    private void setting(String title,String key,boolean defaultValue) {
        Switch toggle = new Switch(game);
        toggle.setText(title);
        toggle.setTextColor(Vault.WHITE);
        toggle.setChecked(prefs.getBoolean(key,defaultValue)
                && (!key.equals("androidAlerts") || game.discordAlerts.hasNotificationPermission()));
        Vault.padding(toggle, 9, 11, 9, 11);
        body.addView(toggle);
        toggle.setOnCheckedChangeListener((view, enabled) -> {
            prefs.edit().putBoolean(key,enabled).apply();
            if (key.equals("androidAlerts")) {
                if (enabled && Build.VERSION.SDK_INT >= 33 && !game.discordAlerts.hasNotificationPermission())
                    game.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},762);
                if (!enabled) game.discordAlerts.clearSystem();
            }
        });
    }

    private void clear() {
        threads.clear(); unread.clear(); history.clear(); friends.clear(); invites.clear(); members.clear();
        peer=0; message=""; discordAccount="";
    }

    private void alert(String title,String detail,int page,long target) {
        game.discordAlerts.show(title,detail,page,target,prefs.getBoolean("androidAlerts",false));
    }

    private static long eventId(String[] row) {
        if (row.length < 2) return 0;
        try { return Long.parseLong(row[1]); }
        catch (NumberFormatException invalid) { return 0; }
    }

    private void event(String[] r) {
        long id=eventId(r);
        switch(r[0]){
        case "saveSession":
            try { session.write(r[2],r[1].equals("full")); }
            catch (java.security.GeneralSecurityException|java.io.IOException|RuntimeException e) {
                tell("Discord connected for this game session");
            }
            break;
        case "forgetSession": session.clear(); break;
        case "account": discordAccount = r[1]+" ("+r[2]+")"; break;
        case "friendUpdate": refreshFriendsAt=Math.min(refreshFriendsAt,SystemClock.elapsedRealtime()+1100); break;
        case "online":
            if (prefs.getBoolean("onlineAlerts",true))
                alert(r[2]+" is online in Minecraft","IGN · "+r[3],0,id);
            break;
        case "code":((android.content.ClipboardManager)game.getSystemService("clipboard")).setPrimaryClip(android.content.ClipData.newPlainText("Party code",r[1]));break;
        case "clearFriends":friends.clear();break;case "friend":friends.put(id,r);break;
        case "clearThreads":threads.clear();break;case "thread":threads.put(id,r[2]);break;
        case "history":if(peer==id)history.clear();break;case "line":if(peer==id)history.add(r[2]+" · "+r[3]);break;
        case "incoming":
            threads.put(id,r[2]);
            if(tab==1 && peer==id && body!=null) {
                if(history.size()>=100)history.remove(0);
                history.add(r[2]+" · "+r[3]);
            }
            else {
                unread.put(id,unread.getOrDefault(id,0)+1);
                String preview=r[3].replaceAll("[\r\n]+"," ").trim();
                alert("Message from "+r[2],preview.length()>140?preview.substring(0,140)+"…":preview,1,id);
            }
            break;
        case "invite":
            if (invites.put(id,r[2])==null) alert("Invite from "+r[2],"DrexClient party · Tap to view",2,id);
            break;
        case "removeInvite":invites.remove(id);break;
        case "members":members.clear();break;case "member":members.put(id,r);break;
        case "party":DiscordPresence.updateParty();tell(r[1]);refresh();break;
        case "sent":refresh();break;
        case "notice":tell(r[1]);break;
        }
    }
    private final Runnable tick=new Runnable(){int frames;
        public void run(){if(closed)return;
            try{
                int bits=signals();
                for(int i=0;i<16;i++)if((bits&(1<<i))!=0){
                    if(i==0)open(1);else if(i<=3)send(i==1?12:i==2?13:15,i==3?1:0,"");else if(i==4)send(15,0,"");
                    else if(i<=9)open(i-5);else if(i<=11&&!invites.isEmpty())send(i==10?8:9,invites.keySet().iterator().next(),"");
                    else if(i>=12){
                        Slot slot=(i%2==0)?Slot.SKIN:Slot.CAPE;
                        if(i<14)game.pickCosmetic(slot);else game.removeCosmetic(slot);
                    }
                }
                if(started){DiscordSocial.pump();boolean changed=false;for(int n=0;n<256;n++){String[] row=DiscordSocial.poll();if(row==null)break;
                    event(row);changed|=!row[0].equals("friendUpdate");}
                    int s=current();
                    if(previous!=s){
                        if((s&15)==3 && (previous&15)!=3){
                            DiscordPresence.updateParty();
                            if(isOpen())send(23,1,"");
                        }
                        if (DiscordSocial.authorizing(previous) && !DiscordSocial.authorizing(s)) {
                            DiscordAuthorization.clear(game, false);
                        }
                        previous=s;refresh();changed=true;
                    }
                    if(ready()&&SystemClock.elapsedRealtime()>=refreshFriendsAt)refreshFriends();
                    if(changed)draw();
                    if(++frames%40==0&&body!=null&&(tab==3||tab==4))refresh();
                }
            }catch(RuntimeException|LinkageError e){android.util.Log.w("DrexSocial","Hub update failed",e);started=false;}
            main.postDelayed(this,started?120:200);
        }};
    void releaseMic(){send(15,0,"");}
    void close(){DiscordAuthorization.clear(game, false);closed=true;main.removeCallbacks(tick);main.removeCallbacks(resumeConnection);dismiss();if(started)send(99,0,"");releaseSession();clear();}
}
