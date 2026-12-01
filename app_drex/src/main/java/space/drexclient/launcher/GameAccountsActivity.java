package space.drexclient.launcher;

import android.content.Intent;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import space.drexclient.launcher.authenticator.AuthType;
import space.drexclient.launcher.authenticator.accounts.*;
import space.drexclient.launcher.authenticator.listener.LoginListener;
import space.drexclient.launcher.fragments.*;

public class GameAccountsActivity extends BaseActivity implements LoginListener {
    private FrameLayout content;
    private LinearLayout panel;
    private TextView status;
    private boolean busy;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        content=new FrameLayout(this);content.setId(R.id.container_fragment);setContentView(content);
        if(state==null){
            if(!OAuthFragment.ready(this,MicrosoftLoginFragment.class)){finish();return;}
            getSupportFragmentManager().beginTransaction().add(content.getId(),new MicrosoftLoginFragment(),"ms").commit();
        }
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void card(String title){
        content.removeAllViews();
        ScrollView scroll=new ScrollView(this);
        content.addView(scroll,new FrameLayout.LayoutParams(Math.min(dp(420),getResources().getDisplayMetrics().widthPixels),-2,Gravity.CENTER));
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(12),dp(16),dp(12));
        panel.setBackgroundResource(R.drawable.drex_panel);scroll.addView(panel);
        TextView heading=new TextView(this);heading.setText(title);heading.setTextSize(24);heading.setTextColor(-1);
        heading.setCompoundDrawablesWithIntrinsicBounds(R.drawable.drex_mark,0,0,0);heading.setCompoundDrawablePadding(dp(10));panel.addView(heading);
        status=new TextView(this);status.setTextColor(0xffced6e0);panel.addView(status);
    }
    private void action(String name,boolean primary,Runnable click){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextColor(-1);
        b.setBackgroundResource(primary?R.drawable.drex_action:R.drawable.drex_glass);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(46));lp.topMargin=dp(4);panel.addView(b,lp);
        b.setEnabled(click!=null);if(click!=null)b.setOnClickListener(v->click.run());
    }
    private void removeMicrosoft(){
        androidx.fragment.app.Fragment fragment=getSupportFragmentManager().findFragmentByTag("ms");
        if(fragment!=null)getSupportFragmentManager().beginTransaction().remove(fragment).commitNowAllowingStateLoss();
    }
    public void authenticate(String code){
        if(busy)return;
        busy=true;removeMicrosoft();card("Microsoft account");status.setText("Verifying Minecraft profile…");
        AuthType.MICROSOFT.createAuth().createAccount(this,code);
    }
    public void onLoginDone(Account account){setResult(RESULT_OK,new Intent().putExtra("accountId",account.storageId()));finish();}
    public void onLoginError(Throwable e){if(isFinishing()||isDestroyed())return;busy=false;card("Microsoft sign-in");status.setText("Minecraft could not verify this account.");action("Back to game",true,this::finish);}
    public void onLoginProgress(int n){if(status!=null)status.setText("Verifying account…");}
    public void setMaxLoginProgress(int n){}
}
