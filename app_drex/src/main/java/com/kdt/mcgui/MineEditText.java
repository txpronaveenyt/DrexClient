package com.kdt.mcgui;

import android.content.*;
import android.util.*;
import android.graphics.*;
import android.widget.EditText;

public class MineEditText extends androidx.appcompat.widget.AppCompatEditText {
	public MineEditText(Context ctx) {
		super(ctx);
		init();
	}

	public MineEditText(Context ctx, AttributeSet attrs) {
		super(ctx, attrs);
		init();
	}

	public void init() {
		setBackgroundResource(space.drexclient.launcher.R.drawable.drex_panel);
		int padding = Math.round(10 * getResources().getDisplayMetrics().density);
        setPadding(padding, padding / 2, padding, padding / 2);
	}
}
