package com.kdt.mcgui;


import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.constraintlayout.widget.ConstraintLayout;

import space.drexclient.launcher.R;
import space.drexclient.launcher.ui.Vault;

import space.drexclient.launcher.progresskeeper.ProgressKeeper;
import space.drexclient.launcher.progresskeeper.ProgressListener;
import space.drexclient.launcher.progresskeeper.TaskCountListener;

import java.util.ArrayList;


/** Class staring at specific values and automatically show something if the progress is present
 * Since progress is posted in a specific way, The packing/unpacking is handheld by the class
 *
 * This class relies on ExtraCore for its behavior.
 */
public class ProgressLayout extends ConstraintLayout implements View.OnClickListener, TaskCountListener{
    public static final String UNPACK_RUNTIME = "unpack_runtime";
    public static final String DOWNLOAD_GAME = "download_minecraft";
    public static final String DOWNLOAD_VERSION_LIST = "download_verlist";
    public static final String AUTHENTICATE = "authenticate";
    public static final String INSTALL_MOD = "install_mod";
    public static final String INSTALL_MODPACK = "install_modpack";
    public static final String EXTRACT_COMPONENTS = "extract_components";
    public static final String EXTRACT_SINGLE_FILES = "extract_single_files";
    public static final String INSTANCE_INSTALL = "instance_install";
    public static final String DATA_MIGRATION = "data_migration";
    public static final String DRIVER_INSTALL = "driver_install";

    public ProgressLayout(@NonNull Context context) {
        super(context);
        init();
    }
    public ProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }
    public ProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }
    public ProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        init();
    }

    private final ArrayList<LayoutProgressListener> mMap = new ArrayList<>();
    private LinearLayout mLinearLayout;
    private TextView mTaskNumberDisplayer;
    private ImageView mFlipArrow;
    private View mDetails;
    private TextView mSummary;
    private ProgressBar mSummaryBar;
    private int mTaskCount;



    public void observe(String progressKey){
        mMap.add(new LayoutProgressListener(progressKey));
    }

    public void cleanUpObservers() {
        for(LayoutProgressListener progressListener : mMap) {
            ProgressKeeper.removeListener(progressListener.progressKey, progressListener);
        }
    }

    public boolean hasProcesses(){
        return ProgressKeeper.getTaskCount() > 0;
    }


    private void init(){
        inflate(getContext(), R.layout.view_progress, this);
        mLinearLayout = findViewById(R.id.progress_linear_layout);
        mTaskNumberDisplayer = findViewById(R.id.progress_textview);
        mFlipArrow = findViewById(R.id.progress_flip_arrow);
        mDetails = findViewById(R.id.progress_details);
        mSummary = findViewById(R.id.progress_summary_label);
        mSummaryBar = findViewById(R.id.progress_summary_bar);
        setBackground(Vault.surface(getContext(), Vault.SURFACE, Vault.BORDER, 11));
        findViewById(R.id.progress_header).setOnClickListener(this);
        mFlipArrow.setRotation(0);
    }


    /** Update the progress bar content */
    public static void setProgress(String progressKey, int progress){
        ProgressKeeper.submitProgress(progressKey, progress, -1, (Object)null);
    }

    /** Update the text and progress content */
    public static void setProgress(String progressKey, int progress, @StringRes int resource, Object... message){
        ProgressKeeper.submitProgress(progressKey, progress, resource, message);
    }

    /** Update the text and progress content */
    public static void setProgress(String progressKey, int progress, String message){
        setProgress(progressKey,progress, -1, message);
    }

    /** Update the text and progress content */
    public static void clearProgress(String progressKey){
        setProgress(progressKey, -1, -1);
    }

    public static boolean ensureNoOngoingTasks(Context context) {
        if(ProgressKeeper.hasOngoingTasks()) {
            Toast.makeText(context, R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    public static boolean ensureNoOngoingTasks(Context context, String key) {
        if(ProgressKeeper.hasProgressKey(key)) {
            Toast.makeText(context, R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    @Override
    public void onClick(View v) {
        boolean expand = mDetails.getVisibility() != VISIBLE;
        mDetails.setVisibility(expand ? VISIBLE : GONE);
        mFlipArrow.setRotation(expand ? 180 : 0);
    }

    @Override
    public boolean onUpdateTaskCount(int count) {
        post(() -> {
            mTaskCount = count;
            setVisibility(count > 0 ? VISIBLE : GONE);
            if (count == 0) {
                mDetails.setVisibility(GONE);
                mFlipArrow.setRotation(0);
            }
            refreshSummary();
        });
        return false;
    }

    private void refreshSummary() {
        LayoutProgressListener current = null;
        for (LayoutProgressListener task : mMap) {
            if (task.isAttached) {
                current = task;
                break;
            }
        }
        int progress = current == null ? -1 : current.progress;
        CharSequence title = current == null ? "" : current.label.getText();
        if (title.length() == 0) mSummary.setText(R.string.drex_progress_preparing);
        else mSummary.setText(title);
        mSummaryBar.setIndeterminate(progress < 0 || progress > 100);
        if (!mSummaryBar.isIndeterminate()) mSummaryBar.setProgress(progress);
        mTaskNumberDisplayer.setText(mTaskCount > 1
                ? getContext().getString(R.string.drex_task_queue, mTaskCount)
                : !mSummaryBar.isIndeterminate() ? progress + "%" : "");
        android.view.ViewGroup.LayoutParams bounds = mDetails.getLayoutParams();
        int height = mTaskCount > 2 ? Vault.dp(getContext(), 105) : -2;
        if (bounds.height != height) {
            bounds.height = height;
            mDetails.setLayoutParams(bounds);
        }
    }

    class LayoutProgressListener implements ProgressListener {
        final String progressKey;
        final LinearLayout row;
        final TextView label;
        final TextView percent;
        final android.widget.ProgressBar meter;
        final LinearLayout.LayoutParams params;
        boolean isAttached = false;
        int progress = -1;
        public LayoutProgressListener(String progressKey) {
            this.progressKey = progressKey;
            row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.VERTICAL);
            LinearLayout line = new LinearLayout(getContext());
            label = new TextView(getContext());
            label.setTextColor(0xffeee7ec);
            label.setSingleLine();
            label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            line.addView(label, new LinearLayout.LayoutParams(0,-2,1));
            percent = new TextView(getContext());
            percent.setTextColor(0xffff91ab);
            line.addView(percent);
            row.addView(line);
            meter = new android.widget.ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
            meter.setProgressTintList(android.content.res.ColorStateList.valueOf(0xfffa5479));
            row.addView(meter, -1, getResources().getDimensionPixelSize(R.dimen._4sdp));
            params = new LinearLayout.LayoutParams(-1,-2);
            params.bottomMargin = getResources().getDimensionPixelSize(R.dimen._6sdp);
            ProgressKeeper.addListener(progressKey, this);
        }
        @Override
        public void onProgressStarted() {
            post(()-> {
                if(!isAttached) mLinearLayout.addView(row, params);
                isAttached = true;
                refreshSummary();
            });
        }

        @Override
        public void onProgressUpdated(int progress, int resid, Object... va) {
            post(()-> {
                this.progress = progress;
                meter.setIndeterminate(progress < 0 || progress > 100);
                if (!meter.isIndeterminate()) meter.setProgress(progress);
                percent.setText(progress >= 0 && progress <= 100 ? progress + "%" : "");
                if(resid != -1) label.setText(getContext().getString(resid, va));
                else if(va.length > 0 && va[0] != null)label.setText(String.valueOf(va[0]));
                else label.setText(progressKey.replace('_', ' '));
                refreshSummary();
            });
        }

        @Override
        public void onProgressEnded() {
            post(()-> {
                mLinearLayout.removeView(row);
                isAttached = false;
                progress = -1;
                refreshSummary();
            });
        }
    }
}
