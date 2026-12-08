package space.drexclient.launcher.input.buttons;

import static space.drexclient.launcher.game.platform.Platform.PLATFORM;

import android.annotation.SuppressLint;
import android.view.KeyEvent;
import android.view.View;
import android.view.MotionEvent;

import space.drexclient.launcher.Tools;
import space.drexclient.launcher.input.ControlData;
import space.drexclient.launcher.input.ControlJoystickData;
import space.drexclient.launcher.input.ControlLayout;
import space.drexclient.launcher.input.handleview.EditControlSideDialog;

import space.drexclient.launcher.CallbackBridge;

import io.github.controlwear.virtual.joystick.android.JoystickView;

@SuppressLint("ViewConstructor")
public class ControlJoystick extends JoystickView implements ControlInterface {
    private static final int[] KEYS = {KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_S,
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_CTRL_LEFT};
    private static final int[] DIRECTIONS = {2, 3, 1, 9, 8, 12, 4, 6};
    private ControlJoystickData mControlData;
    private int movement, held;
    private boolean locked, accepting, touching;
    public ControlJoystick(ControlLayout parent, ControlJoystickData data) {
        super(parent.getContext());
        init(data, parent);
    }

    private void updateKeys() {
        int next = movement | (locked ? 17 : 0);
        for (int i = 0; i < KEYS.length; i++) {
            int bit = 1 << i;
            if (((held ^ next) & bit) != 0)
                PLATFORM.sendKeyEvent(KEYS[i], (next & bit) != 0, CallbackBridge.getCurrentMods());
        }
        held = next;
    }

    void releaseInput() {
        accepting = touching = false;
        locked = false;
        movement = 0;
        updateKeys();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) accepting = touching = true;
        boolean handled = super.onTouchEvent(event);
        if (action == MotionEvent.ACTION_CANCEL) releaseInput();
        else if (action == MotionEvent.ACTION_UP) {
            touching = false;
            movement = 0;
            updateKeys();
        }
        return handled;
    }

    @Override protected void onDetachedFromWindow() {
        releaseInput();
        super.onDetachedFromWindow();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) releaseInput();
    }

    @Override protected void onVisibilityChanged(View view, int visibility) {
        super.onVisibilityChanged(view, visibility);
        if (visibility != VISIBLE) releaseInput();
    }

    private void init(ControlJoystickData data, ControlLayout layout) {
        mControlData = data;
        setProperties(preProcessProperties(data, layout));
        setDeadzone(35);
        setFixedCenter(data.absolute);
        setAutoReCenterButton(true);

        injectBehaviors();

        setOnMoveListener(new OnMoveListener() {
            @Override
            public void onMove(int angle, int strength) {
                if (!accepting) return;
                movement = !touching || strength == 0 ? 0 : DIRECTIONS[(int)((angle + 22.5) / 45) % 8];
                updateKeys();
            }

            @Override
            public void onForwardLock(boolean isLocked) {
                if (!accepting) return;
                locked = isLocked && mControlData.forwardLock;
                updateKeys();
            }
        });
    }

    @Override
    public View getControlView() {
        return this;
    }

    @Override
    public ControlData getProperties() {
        return mControlData;
    }

    @Override
    public void setProperties(ControlData properties, boolean changePos) {
        mControlData = (ControlJoystickData) properties;
        mControlData.isHideable = true;
        ControlInterface.super.setProperties(properties, changePos);
        if (!mControlData.forwardLock && locked) releaseInput();
        setForwardLockDistance(mControlData.forwardLock ? (int) Tools.dpToPx(60) : 0);
        setFixedCenter(mControlData.absolute);
    }

    @Override
    public void removeButton() {
        getControlLayoutParent().getLayout().mJoystickDataList.remove(getProperties());
        getControlLayoutParent().removeView(this);
    }

    @Override
    public void cloneButton() {
        ControlJoystickData data = new ControlJoystickData(mControlData);
        getControlLayoutParent().addJoystickButton(data);
    }

    @Override
    public void handlePressed() {/*STUB since non swipeable*/}

    @Override
    public void handleReleased() {/*STUB since non swipeable*/}


    @Override
    public void setBackground() {
        setBorderWidth((int) Tools.dpToPx(getProperties().strokeWidth * (getControlLayoutParent().getLayoutScale()/100f)));
        setBorderColor(getProperties().strokeColor);
        setBackgroundColor(getProperties().bgColor);
    }

    @Override
    public void loadEditValues(EditControlSideDialog editControlPopup) {
        editControlPopup.loadJoystickValues(mControlData);
    }

}
