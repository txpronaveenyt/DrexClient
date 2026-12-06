package space.drexclient.launcher.game;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.io.*;
import space.drexclient.launcher.prefs.LauncherPreferences;
import space.drexclient.launcher.Tools;

public final class DrexDeck {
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
    public static void menuPress(space.drexclient.launcher.input.ControlLayout controls,boolean down){
        if(down)controls.notifyAppMenu();
    }
    static void open(GameActivity game) {
        Dialog current=visible.get();
        if(game.isFinishing()||game.isDestroyed()||(current!=null && current.isShowing() && current.getContext()==game))return;
        DrexDeck hub=new DrexDeck(game);
        hub.dialog.setOwnerActivity(game);
        if(current!=null && current.isShowing() && current.getOwnerActivity()==game)return;
        visible=new java.lang.ref.WeakReference<>(hub.dialog);
        hub.show();
    }
    private DrexDeck(GameActivity game) {
        this.game=game; dialog=new Dialog(game);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        body=new LinearLayout(game);body.setOrientation(LinearLayout.VERTICAL);
    }
    private int dp(float value){return Math.round(value*game.getResources().getDisplayMetrics().density);}
    private GradientDrawable glass(int a,int b,int stroke,int radius){
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});
        bg.setCornerRadius(dp(radius));bg.setStroke(dp(1),stroke);return bg;
    }
    private TextView label(String title,int size){
        TextView t=new TextView(game);t.setText(title);t.setTextColor(Color.WHITE);t.setTextSize(size);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    private static final int ACCENT=0xffff4566, WHITE=0xfff5f0f5, MUTED=0xffc4bdce;
    private final String[] sections={"Play","Stick","Input","Display","Tools"};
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
        b.setBackground(glass(active?0xdaad294b:0xa3333546,active?0xd9752138:0x89292737,active?0xaff3637f:0x545f596b,9));
        b.setOnClickListener(v->run.run());return b;
    }
    private void show(){
        LinearLayout panel=column();
        panel.setBackground(glass(0xe5431928,0xee100f16,0xa5d8647b,22));
        pad(panel,14,10,14,10);
        LinearLayout header=new LinearLayout(game);header.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(header,-1,dp(42));
        TextView title=text("DrexClient Configurations",19,WHITE,true);
        header.addView(title,share());
        header.addView(chip(game.isInEditor?"Finish":"Resume",false,()->{
            dialog.dismiss();
            if(game.isInEditor)game.getWindow().getDecorView().post(()->game.mControlLayout.openExitDialog(game));
        }),dp(77),dp(35));
        int width=game.getWindow().getDecorView().getWidth(),height=game.getWindow().getDecorView().getHeight();
        int w=Math.min(dp(540),width-dp(18)),h=Math.min(dp(380),height-dp(12));
        pageScroll=new ScrollView(game);pageScroll.setFillViewport(false);pageScroll.addView(body);
        pad(body,2,5,2,3);panel.addView(pageScroll,new LinearLayout.LayoutParams(-1,0,1));
        if(!game.isInEditor){
            LinearLayout dock=new LinearLayout(game);
            dock.setBackground(glass(0xd52e1824,0xd21f1218,0x706f3e50,14));
            pad(dock,3,3,3,3);panel.addView(dock,-1,dp(43));
            for(int i=0;i<sections.length;i++){
                final int index=i;
                TextView tab=text(sections[i],13,MUTED,true);tab.setGravity(Gravity.CENTER);
                tab.setFocusable(true);nav[i]=tab;
                dock.addView(tab,new LinearLayout.LayoutParams(0,-1,1));tab.setOnClickListener(v->select(index));
            }
        }
        select(0);
        dialog.setContentView(panel);Window win=dialog.getWindow();win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setDimAmount(.32f);win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);win.getDecorView().setSystemUiVisibility(game.getWindow().getDecorView().getSystemUiVisibility());
        dialog.show();win.setLayout(w,h);
    }
    private LinearLayout card(String title){
        LinearLayout box=column();pad(box,12,8,12,7);box.setBackground(glass(0xce492632,0xbc2b1d25,0x575e5969,11));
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
            nav[i].setTextColor(i==index?WHITE:MUTED);nav[i].setBackground(i==index?glass(0xe0a52849,0xd5692037,0xa7e55474,9):null);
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
