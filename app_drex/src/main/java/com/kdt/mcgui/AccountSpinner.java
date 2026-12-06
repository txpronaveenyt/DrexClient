package com.kdt.mcgui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

import space.drexclient.launcher.Tools;
import space.drexclient.launcher.authenticator.AuthType;
import space.drexclient.launcher.authenticator.BackgroundLogin;
import space.drexclient.launcher.authenticator.accounts.Accounts;
import space.drexclient.launcher.authenticator.accounts.Account;
import space.drexclient.launcher.authenticator.listener.LoginListener;
import space.drexclient.launcher.extra.ExtraConstants;
import space.drexclient.launcher.extra.ExtraCore;
import space.drexclient.launcher.extra.ExtraListener;
import space.drexclient.launcher.progresskeeper.ProgressKeeper;

import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.Window;
import android.widget.*;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.Fragment;
import space.drexclient.launcher.fragments.MicrosoftLoginFragment;
import space.drexclient.launcher.fragments.ElyByLoginFragment;
import java.io.IOException;

import space.drexclient.launcher.R;

public class AccountSpinner extends androidx.appcompat.widget.AppCompatTextView implements LoginListener, ValueAnimator.AnimatorUpdateListener {
    private Accounts loaded;
    private Dialog dialog;
    /* Login progress bar stuff */
    private int mMaxSteps = 5;
    private final ValueAnimator mLoginStepAnimator = ValueAnimator.ofFloat(mMaxSteps);
    private final Paint mLoginBarPaint = new Paint();
    private float mLoginStep;

    class LoginExtraListener implements ExtraListener<String> {
        private final AuthType mAuthType;

        LoginExtraListener(AuthType mAuthType) {
            this.mAuthType = mAuthType;
        }

        @Override
        public boolean onValueSet(String key, @NonNull String value) {
            mLoginBarPaint.setColor(getResources().getColor(R.color.minebutton_color));
            BackgroundLogin backgroundLogin = mAuthType.createAuth();
            backgroundLogin.createAccount(AccountSpinner.this, value);
            return false;
        }
    }

    /* Login listeners */
    private final ExtraListener<String> mMicrosoftLoginListener = new LoginExtraListener(AuthType.MICROSOFT);
    private final ExtraListener<String> mElyByLoginListener = new LoginExtraListener(AuthType.ELY_BY);
    private final ExtraListener<String[]> mMojangLoginListener = (key, value) -> {
        try {
            Account account = Accounts.create(acc-> acc.username = value[0]);
            onLoginDone(account);
        }catch (IOException e) {
            onLoginError(e);
        }
        return false;
    };

    /* Account main menu refresh listener */
    private final ExtraListener<Boolean> mRefreshAccountsListener = (k,v)->{
        reload();
        return false;
    };

    public AccountSpinner(Context context, AttributeSet attrs) {
        super(context, attrs);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        setSingleLine(true);
        setEllipsize(android.text.TextUtils.TruncateAt.END);
        setTextColor(Color.WHITE);
        setTextSize(14);
        setPadding(dp(10),0,dp(10),0);
        setCompoundDrawablePadding(dp(8));
        setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.drex_profile,0,R.drawable.drex_chev,0);
        setText(R.string.main_add_account);
        setOnClickListener(v -> showAccounts());
        mLoginBarPaint.setColor(getResources().getColor(R.color.minebutton_color));
        mLoginBarPaint.setStrokeWidth(dp(2));
        mLoginStepAnimator.addUpdateListener(this);
        mLoginStep = mMaxSteps;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ExtraCore.addExtraListener(ExtraConstants.MOJANG_LOGIN_TODO, mMojangLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.MICROSOFT_LOGIN_TODO, mMicrosoftLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.ELYBY_LOGIN_TODO, mElyByLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.REFRESH_ACCOUNT_SPINNER, mRefreshAccountsListener);
        reload();
    }

    @Override protected void onDetachedFromWindow() {
        if (dialog != null) dialog.dismiss();
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.MOJANG_LOGIN_TODO, mMojangLoginListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.MICROSOFT_LOGIN_TODO, mMicrosoftLoginListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.ELYBY_LOGIN_TODO, mElyByLoginListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, mRefreshAccountsListener);
        super.onDetachedFromWindow();
    }

    private void reload() {
        try {
            loaded = Accounts.load();
            if (loaded.accounts.isEmpty()) setText(R.string.main_add_account);
            else {
                Account active = loaded.accounts.get(loaded.selectionIndex);
                Accounts.setCurrent(active);
                setText(active.launcherName());
                refreshAccount(active);
            }
        } catch (IOException e) { Tools.showError(getContext(), e); }
    }

    private void refreshAccount(Account account) {
        // Wait until all tasks (including other possible login tasks) are done before
        // attempting to refresh the account.
        ProgressKeeper.waitUntilDone(()->{
            // Reload the account data before attempting to refresh (what if it was already refreshed in the background?)
            Account refreshAccount = account.reload();
            if(refreshAccount == null) return;
            AuthType authType = refreshAccount.authType;
            if(authType.requiresLogin() && System.currentTimeMillis() > refreshAccount.expiresAt) {
                authType.createAuth().refreshAccount(this, refreshAccount);
            }
        });
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float bottom = getHeight() - mLoginBarPaint.getStrokeWidth()/2;
        float lineFillPercent = (mLoginStep / mMaxSteps);
        if (mLoginStep < mMaxSteps) canvas.drawLine(0, bottom, lineFillPercent * getWidth(), bottom, mLoginBarPaint);
    }

    @Override
    public void onLoginDone(Account account) {
        mLoginStep = mMaxSteps;
        invalidate();

        Toast.makeText(getContext(), R.string.main_login_done, Toast.LENGTH_SHORT).show();
        Accounts.setCurrent(account);
        reload();
    }


    @Override
    public void onLoginError(Throwable errorMessage) {
        mLoginBarPaint.setColor(Color.RED);
        invalidate();

        Context context = getContext();
        if(!(context instanceof Activity)) return;
        if(context instanceof LifecycleOwner) {
            LifecycleOwner lifecycleOwner = (LifecycleOwner) context;
            Lifecycle.State state = lifecycleOwner.getLifecycle().getCurrentState();
            if(state != Lifecycle.State.RESUMED) return;
        }

        Tools.showErrorRemote(errorMessage);
    }

    @Override
    public void onLoginProgress(int step) {
        mLoginStepAnimator.cancel();
        mLoginStepAnimator.setFloatValues(mLoginStep, step);
        mLoginStepAnimator.start();
    }

    @Override
    public void setMaxLoginProgress(int max) {
        mMaxSteps = max;
    }

    @Override
    public void onAnimationUpdate(@NonNull ValueAnimator valueAnimator) {
        mLoginStep = (float)valueAnimator.getAnimatedValue();
        invalidate();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout sheet(String title) {
        if (dialog != null) dialog.dismiss();
        dialog = new Dialog(getContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll = new ScrollView(getContext());
        scroll.setBackgroundResource(R.drawable.drex_window);
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14),dp(8),dp(14),dp(14));
        scroll.addView(body);
        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(header);
        TextView heading = new TextView(getContext());
        heading.setText(title);
        heading.setTextSize(22);
        heading.setTextColor(Color.WHITE);
        heading.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.drex_mark,0,0,0);
        heading.setCompoundDrawablePadding(dp(10));
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        icon(header,R.drawable.drex_close,"Close",() -> dialog.dismiss());
        dialog.setContentView(scroll);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.CENTER);
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
        window.setLayout(Math.min(dp(440), getResources().getDisplayMetrics().widthPixels-dp(24)), -2);
        return body;
    }

    private void icon(LinearLayout row, int res, String description, Runnable click) {
        ImageButton button = new ImageButton(getContext());
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setImageResource(res);
        button.setContentDescription(description);
        button.setOnClickListener(v -> click.run());
        row.addView(button,dp(48),dp(48));
    }

    private TextView action(LinearLayout body, String label, int graphic, boolean primary, Runnable click) {
        TextView button = new TextView(getContext());
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setTextColor(Color.WHITE);
        button.setTextSize(16);
        button.setText(label);
        button.setBackgroundResource(primary ? R.drawable.drex_action : R.drawable.drex_panel);
        button.setPadding(dp(14),0,dp(12),0);
        button.setCompoundDrawablePadding(dp(10));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(graphic,0,0,0);
        button.setOnClickListener(v -> click.run());
        button.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,dp(48));
        params.topMargin = dp(5);
        body.addView(button,params);
        return button;
    }

    private void showAccounts() {
        if (loaded == null || loaded.accounts.isEmpty()) { showProviders(); return; }
        LinearLayout body = sheet("Accounts");
        for (Account account : loaded.accounts) {
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            body.addView(row);
            boolean current = account == loaded.accounts.get(loaded.selectionIndex);
            TextView name = action(row,account.launcherName(),current ? R.drawable.ic_px_verify_hash : R.drawable.drex_profile,false,() -> {
                Accounts.setCurrent(account);
                reload();
                dialog.dismiss();
            });
            AccountBadge.bind(name,account);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setLayoutParams(new LinearLayout.LayoutParams(0,dp(48),1));
            icon(row,R.drawable.ic_px_edit,"Rename "+account.launcherName(),() -> editName(account));
            icon(row,R.drawable.ic_px_trash,"Remove "+account.launcherName(),() -> {
                LinearLayout confirm = sheet("Remove account?");
                TextView label = new TextView(getContext());
                label.setText(account.launcherName());
                confirm.addView(label);
                action(confirm,getResources().getString(R.string.global_delete),R.drawable.ic_px_trash,true,() -> {
                    Accounts.delete(account);
                    reload();
                    dialog.dismiss();
                });
            });
        }
        action(body,getResources().getString(R.string.main_add_account),R.drawable.drex_plus,true,this::showProviders);
    }

    public void showProviders() {
        LinearLayout body = sheet(getResources().getString(R.string.main_add_account));
        action(body,getResources().getString(R.string.auth_select_local),R.drawable.drex_profile,true,() -> editName(null));
        action(body,getResources().getString(R.string.auth_select_microsoft),R.drawable.ic_auth_ms,false,
                () -> provider(MicrosoftLoginFragment.class, MicrosoftLoginFragment.TAG));
        action(body,"Ely.by",R.drawable.ic_auth_elyby,false,
                () -> provider(ElyByLoginFragment.class, ElyByLoginFragment.TAG));
    }

    private void provider(Class<? extends Fragment> screen, String tag) {
        if (!space.drexclient.launcher.fragments.OAuthFragment.ready(getContext(), screen)) return;
        if (!ProgressLayout.ensureNoOngoingTasks(getContext(), ProgressLayout.AUTHENTICATE)) return;
        dialog.dismiss();
        Context context = getContext();
        while (!(context instanceof FragmentActivity) && context instanceof android.content.ContextWrapper)
            context = ((android.content.ContextWrapper)context).getBaseContext();
        if (context instanceof FragmentActivity) Tools.swapFragment((FragmentActivity)context,screen,tag,null);
    }

    private void editName(Account account) {
        boolean local = account == null || account.authType == AuthType.LOCAL;
        LinearLayout body = sheet(account == null ? "Add local account" : "Rename account");
        EditText field = new EditText(getContext());
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHint(local ? "Minecraft username" : "Launcher display name");
        if (account != null) {
            field.setText(account.launcherName());
            field.setSelection(field.length());
        }
        body.addView(field);
        action(body,account == null ? "Add account" : "Save name",R.drawable.ic_px_verify_hash,true,() -> {
            String name = field.getText().toString().trim();
            if (local && !name.matches("[A-Za-z0-9_]{3,16}")) {
                field.setError("Use 3–16 letters, numbers or underscores");
                return;
            }
            if (!local && (name.isEmpty() || name.length() > 32)) {
                field.setError("Enter a display name of 1–32 characters");
                return;
            }
            try {
                if (account == null) Accounts.setCurrent(Accounts.create(a -> a.username = name));
                else if (local) {
                    Account updated = account.reload();
                    if (updated == null) throw new IOException("Account could not be loaded");
                    updated.username = name;
                    updated.save();
                } else account.setLauncherAlias(name);
                reload();
                dialog.dismiss();
            } catch (IOException e) { field.setError(e.getMessage()); }
        });
    }
}
