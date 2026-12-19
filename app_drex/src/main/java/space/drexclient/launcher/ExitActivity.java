package space.drexclient.launcher;

import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.*;
import android.util.Log;
import androidx.annotation.Keep;
import java.io.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@Keep public class ExitActivity extends Activity {
    private static android.app.PendingIntent retry;
    private static String version;
    private String excerpt="";
    private File log;
    private LinearLayout panel;
    public static void remember(Activity a,Intent launch,String id){
        version=id;
        retry=PendingIntent.getActivity(a,211,new Intent(launch).setClass(a,space.drexclient.launcher.game.GameActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private TextView label(String text,int sp){
        TextView v=new TextView(this);v.setTextColor(-1);v.setTextSize(sp);v.setText(text);panel.addView(v);return v;
    }
    private void action(String name,Runnable run){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setBackgroundResource(R.drawable.drex_glass);b.setTextColor(-1);
        panel.addView(b);b.setOnClickListener(v->{try{run.run();}catch(RuntimeException ex){Toast.makeText(this,"Could not open "+name,Toast.LENGTH_SHORT).show();}});
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);Tools.initStorageConstants(getApplicationContext());
        log=new File(Tools.DIR_GAME_HOME,"latestlog.txt");
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xff22151d);
        panel=new LinearLayout(this);panel.setOrientation(1);int pad=(int)(18*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);scroll.addView(panel);setContentView(scroll);
        label("Minecraft stopped",26);
        Intent i=getIntent();String id=i.getStringExtra("version");
        label("Profile  "+(id==null?"Unknown":id)+"    "+(i.getBooleanExtra("isSignal",false)?"Signal  ":"Exit code  ")+i.getIntExtra("code",-1),16);
        TextView reason=label("Reading the game log…",17);
        DrexApplication.sExecutorService.execute(()->{
            String tail="",cause="",loader="";
            try(RandomAccessFile f=new RandomAccessFile(log,"r")){
                int n=(int)Math.min(196608,f.length());byte[] data=new byte[n];f.seek(f.length()-n);f.readFully(data);tail=new String(data,java.nio.charset.StandardCharsets.UTF_8);
                for(String line:tail.split("\n")){
                    if(line.contains("Caused by:")||cause.isEmpty()&&(line.contains("Exception")||line.contains("Error:")))cause=line.trim();
                    if(line.contains("with Fabric Loader")||line.contains("Forge Mod Loader")||line.contains("NeoForge version"))loader=line.trim();
                }
            }catch(IOException ignored){}
            String text=(cause.isEmpty()?"No explicit cause found in the end of the game log.":cause)+(loader.isEmpty()?"":"\n"+loader);
            String logs=tail;runOnUiThread(()->{if(!isDestroyed()){excerpt=logs;reason.setText(text);}});
        });
        action("View full logs",()->Tools.openPath(this,log,false));
        action("Copy crash log excerpt",()->{if(excerpt.isEmpty())return;((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Minecraft log",excerpt));});
        action("Share crash logs",()->Tools.shareLog(this));
        PendingIntent relaunch=i.getParcelableExtra("retry");
        if(relaunch!=null)action("Relaunch game",()->{try{relaunch.send();finish();}catch(PendingIntent.CanceledException e){Toast.makeText(this,"Open the launcher to retry",0).show();}});
        action("Return to Home",()->{startActivity(new Intent(this,LauncherActivity.class));finish();});
    }
    public static void showExitMessage(Context ctx,int code,boolean signal){
        if(!signal&&code==0){if(ctx!=null)Tools.restartLauncherActivity(ctx);System.exit(0);return;}
        if(ctx==null)return;
        CountDownLatch launched=new CountDownLatch(1);
        Runnable open=()->{try{Intent i=new Intent(ctx,ExitActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK|Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra("code",code).putExtra("isSignal",signal).putExtra("version",version).putExtra("retry",retry);ctx.startActivity(i);
        }catch(RuntimeException e){Log.e("DrexCrash","Could not open report",e);}finally{launched.countDown();}};
        if(Looper.myLooper()==Looper.getMainLooper())open.run();else{Tools.runOnUiThread(open);try{launched.await(4,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
        System.exit(0);
    }
}
