package space.drexclient.launcher.game;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.io.*;
import space.drexclient.launcher.prefs.LauncherPreferences;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.ui.Vault;

final class VaultControls {
    private final GameActivity game;
    private final Dialog dialog;
    private final LinearLayout body;
    private final String[] modes={"stick","floating","pad"};
    private final String[] modeNames={"Fixed joystick","Floating joystick","Arrow pad"};
    private String active(){
        return game.instance==null||game.instance.controlLayout==null?"":game.instance.controlLayout;
    }
    private String preset(String mode,boolean left){return "Drex Hub "+mode+(left?"-left":"-right")+".json";}
    private boolean mirrored(){return active().startsWith("Drex Hub ")&&active().endsWith("-left.json");}
    private String currentMode(){for(String m:modes)if(active().equals(preset(m,mirrored())))return m;return null;}

    private static java.lang.ref.WeakReference<Dialog> visible=new java.lang.ref.WeakReference<>(null);
    static void open(GameActivity game) {
        Dialog current=visible.get();
        if(game.isFinishing()||game.isDestroyed()||(current!=null && current.isShowing() && current.getContext()==game))return;
        VaultControls hub=new VaultControls(game);
        hub.dialog.setOwnerActivity(game);
        if(current!=null && current.isShowing() && current.getOwnerActivity()==game)return;
        visible=new java.lang.ref.WeakReference<>(hub.dialog);
        hub.show();
    }
    private VaultControls(GameActivity game) {
        this.game=game; dialog=new Dialog(game);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        body=new LinearLayout(game);body.setOrientation(LinearLayout.VERTICAL);
    }
    private int dp(float value){return Math.round(value*game.getResources().getDisplayMetrics().density);}
    private TextView label(String title,int size){
        TextView t=new TextView(game);t.setText(title);t.setTextColor(Color.WHITE);t.setTextSize(size);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    private static final int ACCENT=Vault.RED, WHITE=Vault.WHITE, MUTED=Vault.MUTED;
    private final String[] sections={"Overview","Movement","Touch","Display","Tools"};
    private final TextView[] nav=new TextView[sections.length];
    private ScrollView pageScroll;
    private int page;
    private TextView text(String value,int size,int color,boolean strong){
        TextView t=label(value,size);t.setTextColor(color);
        if(strong)t.setTypeface(Typeface.create("sans-serif-medium",0));
        return t;
    }
    private void pad(View view,int l,int t,int r,int b){view.setPadding(dp(l),dp(t),dp(r),dp(b));}
    private LinearLayout column(){LinearLayout v=new LinearLayout(game);v.setOrientation(1);return v;}
    private LinearLayout.LayoutParams share(){return new LinearLayout.LayoutParams(0,-2,1);}
    private TextView chip(String value,boolean active,Runnable run){
        TextView b=text(value,13,active?WHITE:MUTED,true);b.setGravity(Gravity.CENTER);b.setFocusable(true);
        b.setBackground(Vault.ripple(game,active,false));
        b.setOnClickListener(v->run.run());return b;
    }
    private void show(){
        LinearLayout panel=column();
        panel.setBackground(Vault.surface(game,Vault.BACKGROUND,Vault.BORDER,14));
        pad(panel,12,8,12,10);
        LinearLayout header=Vault.row(game);
        LinearLayout title=Vault.header(game,"DREX VAULT",game.isInEditor?"Layout workshop":"Game controls");
        header.addView(title,share());
        header.addView(Vault.button(game,"Discord",false,v->{dialog.dismiss();game.socialHub.open(1);}));
        LinearLayout.LayoutParams done=new LinearLayout.LayoutParams(-2,-2);
        done.setMarginStart(dp(6));
        header.addView(Vault.button(game,game.isInEditor?"Finish":"Resume",true,v->{
            dialog.dismiss();
            if(game.isInEditor)game.getWindow().getDecorView().post(()->game.mControlLayout.openExitDialog(game));
        }),done);
        panel.addView(header,-1,-2);

        LinearLayout area=Vault.row(game);
        area.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams content=new LinearLayout.LayoutParams(-1,0,1);
        content.topMargin=dp(7);
        panel.addView(area,content);
        if(!game.isInEditor){
            LinearLayout rail=column();
            area.addView(rail,dp(99),-1);
            for(int i=0;i<sections.length;i++){
                final int index=i;
                TextView tab=text(sections[i],13,MUTED,true);
                tab.setGravity(Gravity.CENTER_VERTICAL);
                tab.setFocusable(true);
                pad(tab,9,0,6,0);
                nav[i]=tab;
                LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(-1,dp(34));
                slot.bottomMargin=dp(3);
                rail.addView(tab,slot);
                tab.setOnClickListener(v->select(index));
            }
        }
        pageScroll=new ScrollView(game);
        pageScroll.addView(body);
        pad(body,8,0,1,0);
        area.addView(pageScroll,new LinearLayout.LayoutParams(0,-1,1));
        select(0);

        View decor=game.getWindow().getDecorView();
        int width=decor.getWidth()>0?decor.getWidth():game.getResources().getDisplayMetrics().widthPixels;
        int height=decor.getHeight()>0?decor.getHeight():game.getResources().getDisplayMetrics().heightPixels;
        int w=Math.min(dp(660),width-dp(18)),h=Math.min(dp(395),height-dp(15));
        dialog.setContentView(panel);
        Window win=dialog.getWindow();
        if(win==null)return;
        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setDimAmount(.45f);
        win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        win.getDecorView().setSystemUiVisibility(decor.getSystemUiVisibility());
        dialog.show();
        win.setLayout(w,h);
    }
    private LinearLayout card(String title){
        LinearLayout box=column();pad(box,12,8,12,7);box.setBackground(Vault.surface(game,Vault.SURFACE,Vault.BORDER,9));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(7);body.addView(box,lp);
        if(title!=null)box.addView(text(title,15,WHITE,true));return box;
    }
    private interface Change{void set(int value);}
    private void slider(String name,String unit,int value,int min,int max,int[] presets,Change update){
        LinearLayout box=card(null),head=new LinearLayout(game);box.addView(head);
        head.addView(text(name,15,WHITE,true),share());TextView number=text(value+unit,14,ACCENT,true);head.addView(number);
        SeekBar bar=new SeekBar(game);bar.setMax(max-min);bar.setProgress(value-min);bar.setContentDescription(name);
        android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(ACCENT);bar.setProgressTintList(tint);bar.setThumbTintList(tint);box.addView(bar,-1,dp(34));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int p,boolean user){number.setText((min+p)+unit);}
            public void onStopTrackingTouch(SeekBar b){update.set(min+b.getProgress());}
        });
        if(presets!=null){LinearLayout row=new LinearLayout(game);box.addView(row);
            for(int n:presets){TextView b=chip(n+unit,false,()->{bar.setProgress(n-min);update.set(n);});
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(34),1);lp.rightMargin=dp(3);row.addView(b,lp);}
        }
    }
    private void toggle(String name,boolean current,android.widget.CompoundButton.OnCheckedChangeListener listener){
        LinearLayout box=card(null);Switch s=new Switch(game);s.setText(name);s.setTextSize(14);s.setTextColor(WHITE);s.setMinHeight(dp(37));int[][] states={{android.R.attr.state_checked},{}};
        s.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{ACCENT,0xffbbaeb3}));
        s.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{0xff9f2949,0xff54464c}));
        s.setChecked(current);s.setOnCheckedChangeListener(listener);box.addView(s);
    }
    private void item(String name,String hint,Runnable click,boolean selected){
        LinearLayout box=card(null);box.setFocusable(true);box.setOnClickListener(v->click.run());
        LinearLayout row=new LinearLayout(game);box.addView(row);row.addView(text(name,15,WHITE,true),share());
        row.addView(text(selected?"Active":"›",selected?12:18,ACCENT,true));
        if(hint!=null)box.addView(text(hint,12,MUTED,false));
    }
    private void integer(String key,int value){LauncherPreferences.DEFAULT_PREF.edit().putInt(key,value).apply();}
    private void select(int index){
        page=index;for(int i=0;i<nav.length;i++)if(nav[i]!=null){
            nav[i].setTextColor(i==index?WHITE:MUTED);nav[i].setBackground(i==index?Vault.ripple(game,true,false):null);
        }
        body.removeAllViews();pageScroll.scrollTo(0,0);
        if(game.isInEditor){
            String[] edits={"Add button","Add drawer","Add joystick","Load layout","Save layout","Set default","Finish editing"};
            for(int i=0;i<edits.length;i++)actionItem(edits[i],i,true);
            return;
        }
        if(index==0){
            String mode=currentMode(),layout="Current profile layout";
            for(int i=0;i<modes.length;i++)if(modes[i].equals(mode))layout=modeNames[i];
            item("Movement preset",layout,()->select(1),false);
            slider("Game resolution","%",Math.round(LauncherPreferences.PREF_SCALE_FACTOR*100),25,150,new int[]{50,75,100},n->{
                LauncherPreferences.PREF_SCALE_FACTOR=n/100f;integer("resolutionRatio",n);game.launcherGLView.refreshSize();game.mHotbarView.onResolutionChanged();});
            item("Touch tuning","Gestures, press duration and pointer speed",()->select(2),false);
        }else if(index==1){
            String[] info={"Movement stays anchored inside the pad","Stick centers at first contact inside the movement pad","Four separate directional keys"};
            for(int i=0;i<modes.length;i++){
                String mode=modes[i];item(modeNames[i],info[i],()->choose(mode,mirrored()),mode.equals(currentMode()));
            }
            if(currentMode()!=null)toggle("Right-hand movement",mirrored(),(v,on)->choose(currentMode(),on));
        }else if(index==2){
            toggle("Hold gestures",!LauncherPreferences.PREF_DISABLE_GESTURES,(v,on)->{LauncherPreferences.PREF_DISABLE_GESTURES=!on;LauncherPreferences.DEFAULT_PREF.edit().putBoolean("disableGestures",!on).apply();select(2);});
            if(!LauncherPreferences.PREF_DISABLE_GESTURES)slider("Hold delay"," ms",LauncherPreferences.PREF_LONGPRESS_TRIGGER,100,1000,new int[]{200,350,500},n->{LauncherPreferences.PREF_LONGPRESS_TRIGGER=n;integer("timeLongPressTrigger",n);});
            slider("Cursor speed","%",Math.round(LauncherPreferences.PREF_MOUSESPEED*100),25,250,null,n->{LauncherPreferences.PREF_MOUSESPEED=n/100f;integer("mousespeed",n);});
        }else if(index==3){
            slider("Control transparency","%",LauncherPreferences.PREF_BUTTON_TRANSPARENCY,10,100,new int[]{35,65,100},n->{LauncherPreferences.PREF_BUTTON_TRANSPARENCY=(short)n;integer("buttonTransparency",n);game.mControlLayout.updateButtonOpacity();});
            toggle("Start with cursor visible",LauncherPreferences.PREF_VIRTUAL_MOUSE_START,(v,on)->{LauncherPreferences.PREF_VIRTUAL_MOUSE_START=on;LauncherPreferences.DEFAULT_PREF.edit().putBoolean("mouse_start",on).apply();});
        }else{
            item("Apply Drex Touch",null,()->applyLayout("Drex Touch.json","drex-touch.layout"),"Drex Touch.json".equals(active()));
            item("Restore profile layout",null,()->applyLayout(null,null),active().isEmpty());
            actionItem("Layout workshop",4,false);
            actionItem("Game preferences",3,false);
            actionItem("Session log",1,false);
            actionItem("Send key",2,false);
            actionItem("End game session…",0,false);
        }
    }
    private void actionItem(String title,int index,boolean editor){
        item(title,null,()->{
            AdapterView.OnItemClickListener handler=editor?game.ingameControlsEditorListener:game.gameActionClickListener;
            if(handler!=null){dialog.dismiss();game.getWindow().getDecorView().post(()->{if(!game.isFinishing()&&!game.isDestroyed())handler.onItemClick(null,null,index,index);});}
        },false);
    }
    private void choose(String mode,boolean left){
        applyLayout(preset(mode,left),"touch-hub/"+mode+(left?"-left":"-right")+".layout");
    }
    private void applyLayout(String preset,String asset){
        if(game.instance==null)return;
        String previous=game.instance.controlLayout;
        try{
            if(asset!=null){
                File dest=new File(Tools.CTRLMAP_PATH,preset);
                if(!dest.isFile()){
                    android.util.AtomicFile target=new android.util.AtomicFile(dest);
                    try(InputStream in=game.getAssets().open(asset)){
                        FileOutputStream out=target.startWrite();
                        try{byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);target.finishWrite(out);}
                        catch(IOException ex){target.failWrite(out);throw ex;}
                    }
                }
            }
            game.instance.controlLayout=preset;
            game.mControlLayout.loadLayout(game.instance.getLaunchControls());game.instance.write();select(page);
            game.mDrawerPullButton.setVisibility(game.mControlLayout.hasMenuButton()?View.GONE:View.VISIBLE);
        }catch(Exception ex){
            game.instance.controlLayout=previous;
            try{game.mControlLayout.loadLayout(game.instance.getLaunchControls());}catch(Exception ignored){}
            select(page);Toast.makeText(game,"Could not apply control layout",Toast.LENGTH_LONG).show();
        }
    }
}
