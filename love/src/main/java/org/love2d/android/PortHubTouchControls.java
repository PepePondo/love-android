package org.love2d.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import org.libsdl.app.SDLActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * PortHub: on-screen controls for LÖVE games on phones. Each button holds down a keyboard key in the game for as
 * long as it's touched, so games that support a keyboard work unchanged. PortHub passes the layout per game in
 * the "porthub_touch" extra, e.g.
 *
 *   dpad=arrows;A=Z:Jump;B=X:Attack;X=C:Hook;Y=SPACE:Special;R=CTRL_LEFT:Run;START=ENTER:Pause
 *
 * (keys are Android KeyEvent names without "KEYCODE_"; the text after ':' is the label). The controls hide as
 * soon as a real controller is used and come back on the next touch; they start hidden when a controller is
 * already connected (a handheld's built-in pad).
 */
public class PortHubTouchControls extends View {
    private static class Button {
        final String name, label;
        final int keycode;
        final RectF area = new RectF();
        boolean down;
        Button(String name, int keycode, String label) { this.name = name; this.keycode = keycode; this.label = label; }
    }

    private final List<Button> buttons = new ArrayList<>();
    private final int[] dpadKeys = {KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN};
    private final boolean[] dpadDown = new boolean[4];
    private final RectF dpad = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    /** Adds the controls over the game, or returns null when the game has no touch layout. */
    public static PortHubTouchControls attach(Context context, ViewGroup layout, String spec) {
        if (spec == null || spec.trim().isEmpty() || layout == null) return null;
        PortHubTouchControls controls = new PortHubTouchControls(context, spec);
        layout.addView(controls, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (controllerConnected()) controls.setVisibility(GONE);
        return controls;
    }

    PortHubTouchControls(Context context, String spec) {
        super(context);
        dp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1, context.getResources().getDisplayMetrics());
        for (String part : spec.split(";")) {
            String[] kv = part.split("=", 2);
            if (kv.length != 2) continue;
            String name = kv[0].trim().toUpperCase();
            String[] keyLabel = kv[1].split(":", 2);
            if (name.equals("DPAD")) {
                if (keyLabel[0].trim().equalsIgnoreCase("wasd")) {
                    dpadKeys[0] = KeyEvent.KEYCODE_A; dpadKeys[1] = KeyEvent.KEYCODE_D;
                    dpadKeys[2] = KeyEvent.KEYCODE_W; dpadKeys[3] = KeyEvent.KEYCODE_S;
                }
                continue;
            }
            int code = KeyEvent.keyCodeFromString("KEYCODE_" + keyLabel[0].trim().toUpperCase());
            if (code == KeyEvent.KEYCODE_UNKNOWN) continue;
            buttons.add(new Button(name, code, keyLabel.length > 1 ? keyLabel[1].trim() : name));
        }
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2 * dp);
        stroke.setColor(Color.argb(150, 255, 255, 255));
        text.setColor(Color.argb(220, 255, 255, 255));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(12 * dp);
        text.setFakeBoldText(true);
    }

    /** True for input from a real game controller (its buttons, d-pad or sticks). */
    public static boolean isController(InputDevice device, int source) {
        if (device != null && device.isVirtual()) return false;
        return (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
            || (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    private static boolean controllerConnected() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && isController(d, d.getSources())) return true;
        }
        return false;
    }

    /** A controller was used: hide, letting go of anything still held. */
    public void hideForController() {
        if (getVisibility() == GONE) return;
        releaseAll();
        setVisibility(GONE);
    }

    /** The screen was touched while hidden: show again. */
    public void showForTouch() {
        if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float unit = Math.min(w, h) / 9f;          // a button is about a ninth of the short side
        float pad = unit * 0.6f;
        float r = unit * 1.6f;
        dpad.set(pad, h - pad - 2 * r, pad + 2 * r, h - pad);
        // Face buttons in a diamond at the bottom right: A bottom, B right, X left, Y top.
        float cx = w - pad - r, cy = h - pad - r, b = unit * 0.62f, off = r * 0.62f;
        for (Button btn : buttons) {
            switch (btn.name) {
                case "A": btn.area.set(cx - b, cy + off - b, cx + b, cy + off + b); break;
                case "B": btn.area.set(cx + off - b, cy - b, cx + off + b, cy + b); break;
                case "X": btn.area.set(cx - off - b, cy - b, cx - off + b, cy + b); break;
                case "Y": btn.area.set(cx - b, cy - off - b, cx + b, cy - off + b); break;
                case "L": btn.area.set(pad, pad, pad + unit * 2, pad + unit * 0.9f); break;
                case "R": btn.area.set(w - pad - unit * 2, pad, w - pad, pad + unit * 0.9f); break;
                case "SELECT": btn.area.set(w / 2f - unit * 2.2f, pad, w / 2f - unit * 0.2f, pad + unit * 0.7f); break;
                case "START": btn.area.set(w / 2f + unit * 0.2f, pad, w / 2f + unit * 2.2f, pad + unit * 0.7f); break;
                default: btn.area.setEmpty();
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // D-pad: a translucent disc with the held directions lit.
        fill.setColor(Color.argb(60, 255, 255, 255));
        canvas.drawOval(dpad, fill);
        canvas.drawOval(dpad, stroke);
        float cx = dpad.centerX(), cy = dpad.centerY(), arm = dpad.width() / 3.2f, s = dpad.width() / 7f;
        float[][] arrows = {{cx - arm, cy}, {cx + arm, cy}, {cx, cy - arm}, {cx, cy + arm}};
        for (int i = 0; i < 4; i++) {
            fill.setColor(dpadDown[i] ? Color.argb(170, 255, 255, 255) : Color.argb(90, 255, 255, 255));
            canvas.drawCircle(arrows[i][0], arrows[i][1], s, fill);
        }
        for (Button btn : buttons) {
            if (btn.area.isEmpty()) continue;
            fill.setColor(btn.down ? Color.argb(170, 255, 255, 255) : Color.argb(70, 255, 255, 255));
            boolean round = btn.name.length() == 1;
            float rad = round ? btn.area.width() / 2 : btn.area.height() / 2;
            canvas.drawRoundRect(btn.area, rad, rad, fill);
            canvas.drawRoundRect(btn.area, rad, rad, stroke);
            canvas.drawText(btn.label, btn.area.centerX(), btn.area.centerY() - (text.descent() + text.ascent()) / 2, text);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        boolean[] dpadNow = new boolean[4];
        Set<Button> pressed = new HashSet<>();
        int action = e.getActionMasked();
        for (int i = 0; i < e.getPointerCount(); i++) {
            // The finger lifting in this event no longer counts.
            if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) ||
                (action == MotionEvent.ACTION_POINTER_UP && i == e.getActionIndex())) continue;
            float x = e.getX(i), y = e.getY(i);
            float grow = dpad.width() * 0.25f;
            if (x > dpad.left - grow && x < dpad.right + grow && y > dpad.top - grow && y < dpad.bottom + grow) {
                float dx = x - dpad.centerX(), dy = y - dpad.centerY();
                float dead = dpad.width() * 0.12f;
                // 8-way: a diagonal holds two directions.
                if (Math.abs(dx) > dead && Math.abs(dx) > Math.abs(dy) * 0.45f) dpadNow[dx < 0 ? 0 : 1] = true;
                if (Math.abs(dy) > dead && Math.abs(dy) > Math.abs(dx) * 0.45f) dpadNow[dy < 0 ? 2 : 3] = true;
                continue;
            }
            for (Button btn : buttons) {
                RectF a = btn.area;
                float g = a.width() * 0.2f;
                if (!a.isEmpty() && x > a.left - g && x < a.right + g && y > a.top - g && y < a.bottom + g) pressed.add(btn);
            }
        }
        boolean changed = false;
        for (int i = 0; i < 4; i++) {
            if (dpadNow[i] != dpadDown[i]) { send(dpadKeys[i], dpadNow[i]); dpadDown[i] = dpadNow[i]; changed = true; }
        }
        for (Button btn : buttons) {
            boolean now = pressed.contains(btn);
            if (now != btn.down) { send(btn.keycode, now); btn.down = now; changed = true; }
        }
        if (changed) invalidate();
        return true;
    }

    private void releaseAll() {
        for (int i = 0; i < 4; i++) if (dpadDown[i]) { send(dpadKeys[i], false); dpadDown[i] = false; }
        for (Button btn : buttons) if (btn.down) { send(btn.keycode, false); btn.down = false; }
        invalidate();
    }

    private static void send(int keycode, boolean down) {
        if (down) SDLActivity.onNativeKeyDown(keycode); else SDLActivity.onNativeKeyUp(keycode);
    }
}
