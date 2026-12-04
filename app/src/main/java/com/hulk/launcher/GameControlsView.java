package com.hulk.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Kontrol sentuh saat main: joystick kiri (gerak), area kanan (kamera),
 * dan tombol aksi (PUNCH dengan ikon tinju, JUMP, SMASH, GRAB).
 * Semua event dikirim ke InputSink. Selama lapisan display/X server belum ada,
 * sink hanya mencatat ke log.
 */
public class GameControlsView extends View {

    public interface InputSink {
        void onMove(float x, float y);       // -1..1 (y positif = bawah)
        void onLook(float dx, float dy);     // delta piksel
        void onButton(int id, boolean down);
    }

    public static final int BTN_PUNCH = 0, BTN_JUMP = 1, BTN_SMASH = 2, BTN_GRAB = 3;

    public static String name(int id) {
        switch (id) {
            case BTN_PUNCH: return "PUNCH";
            case BTN_JUMP: return "JUMP";
            case BTN_SMASH: return "SMASH";
            default: return "GRAB";
        }
    }

    private static class Btn {
        int id; String label; float cx, cy, r; int pointer = -1;
    }

    private final Btn[] btns = new Btn[4];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint detail = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private InputSink sink;
    private int alpha = 153; // 0..255

    private float jcx, jcy, jr, thumbX, thumbY;
    private int joyPointer = -1, lookPointer = -1;
    private float lastX, lastY;

    public GameControlsView(Context c) { super(c); init(); }
    public GameControlsView(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        String[] labels = {"PUNCH", "JUMP", "SMASH", "GRAB"};
        for (int i = 0; i < 4; i++) {
            btns[i] = new Btn();
            btns[i].id = i;
            btns[i].label = labels[i];
        }
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        detail.setStyle(Paint.Style.STROKE);
    }

    public void setSink(InputSink s) { sink = s; }

    /** percent 20..100 */
    public void setOpacity(int percent) {
        alpha = Math.max(20, Math.min(100, percent)) * 255 / 100;
        invalidate();
    }

    private int a(int base) { return base * alpha / 255; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float base = Math.min(w, h);
        jr = base * 0.20f;
        jcx = jr * 1.5f;
        jcy = h - jr * 1.5f;
        thumbX = jcx;
        thumbY = jcy;

        float R = base * 0.13f;
        float r = R * 0.72f;
        float px = w - R * 1.6f, py = h - R * 1.6f;
        set(BTN_PUNCH, px, py, R);
        set(BTN_JUMP, px - R * 2.1f, py + R * 0.35f, r);
        set(BTN_SMASH, px, py - R * 2.2f, r);
        set(BTN_GRAB, px - R * 2.0f, py - R * 1.75f, r);
    }

    private void set(int id, float cx, float cy, float r) {
        btns[id].cx = cx; btns[id].cy = cy; btns[id].r = r;
    }

    // ------------------------------------------------------------ touch
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int id = e.getPointerId(idx);
                float x = e.getX(idx), y = e.getY(idx);
                Btn hit = hitButton(x, y);
                if (hit != null && hit.pointer < 0) {
                    hit.pointer = id;
                    if (sink != null) sink.onButton(hit.id, true);
                } else if (joyPointer < 0 && Math.hypot(x - jcx, y - jcy) < jr * 1.6f) {
                    joyPointer = id;
                    updateJoy(x, y);
                } else if (lookPointer < 0 && x > getWidth() * 0.4f && hit == null) {
                    lookPointer = id;
                    lastX = x; lastY = y;
                }
                invalidate();
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) {
                    int id = e.getPointerId(i);
                    float x = e.getX(i), y = e.getY(i);
                    if (id == joyPointer) {
                        updateJoy(x, y);
                    } else if (id == lookPointer) {
                        if (sink != null) sink.onLook(x - lastX, y - lastY);
                        lastX = x; lastY = y;
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                release(e.getPointerId(idx));
                invalidate();
                break;
            case MotionEvent.ACTION_CANCEL:
                for (int i = 0; i < e.getPointerCount(); i++) release(e.getPointerId(i));
                invalidate();
                break;
        }
        // hanya "makan" sentuhan kalau ada kontrol yang aktif (sisanya lewat ke layar di bawah)
        return joyPointer >= 0 || lookPointer >= 0 || anyButtonDown();
    }

    private boolean anyButtonDown() {
        for (Btn b : btns) if (b.pointer >= 0) return true;
        return false;
    }

    private Btn hitButton(float x, float y) {
        for (Btn b : btns) if (Math.hypot(x - b.cx, y - b.cy) <= b.r * 1.15f) return b;
        return null;
    }

    private void updateJoy(float x, float y) {
        float dx = x - jcx, dy = y - jcy;
        float d = (float) Math.hypot(dx, dy);
        if (d > jr) { dx = dx / d * jr; dy = dy / d * jr; }
        thumbX = jcx + dx;
        thumbY = jcy + dy;
        if (sink != null) sink.onMove(dx / jr, dy / jr);
        invalidate();
    }

    private void release(int id) {
        for (Btn b : btns) {
            if (b.pointer == id) {
                b.pointer = -1;
                if (sink != null) sink.onButton(b.id, false);
            }
        }
        if (id == joyPointer) {
            joyPointer = -1;
            thumbX = jcx; thumbY = jcy;
            if (sink != null) sink.onMove(0, 0);
        }
        if (id == lookPointer) lookPointer = -1;
    }

    // ------------------------------------------------------------ draw
    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(3 * d);
        ring.setColor(Color.argb(a(255), 0x2F, 0xB3, 0x44));

        // joystick
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Color.argb(a(170), 0x10, 0x18, 0x12));
        c.drawCircle(jcx, jcy, jr, fill);
        c.drawCircle(jcx, jcy, jr, ring);
        fill.setColor(Color.argb(a(210), 0x2F, 0xB3, 0x44));
        c.drawCircle(thumbX, thumbY, jr * 0.42f, fill);

        // tombol aksi
        for (Btn b : btns) {
            boolean down = b.pointer >= 0;
            fill.setColor(down ? Color.argb(a(150), 0x2F, 0xB3, 0x44)
                               : Color.argb(a(190), 0x10, 0x18, 0x12));
            c.drawCircle(b.cx, b.cy, b.r, fill);
            c.drawCircle(b.cx, b.cy, b.r, ring);
            if (b.id == BTN_PUNCH) {
                drawFist(c, b.cx, b.cy, b.r * 1.15f, down);
            } else {
                text.setTextSize(b.r * 0.40f);
                text.setColor(down ? Color.WHITE : Color.argb(a(255), 0x2F, 0xB3, 0x44));
                float ty = b.cy - (text.ascent() + text.descent()) / 2f;
                c.drawText(b.label, b.cx, ty, text);
            }
        }
    }

    /** Ikon tinju (digambar sendiri, generik) berwarna hijau tombol. */
    private void drawFist(Canvas c, float cx, float cy, float s, boolean down) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(down ? Color.WHITE : Color.argb(a(255), 0x2F, 0xB3, 0x44));

        for (int i = 0; i < 4; i++) {                       // jari
            float l = cx - 0.42f * s + i * 0.21f * s;
            rect.set(l, cy - 0.40f * s, l + 0.19f * s, cy - 0.02f * s);
            c.drawRoundRect(rect, 0.08f * s, 0.08f * s, fill);
        }
        rect.set(cx - 0.42f * s, cy - 0.14f * s, cx + 0.42f * s, cy + 0.36f * s); // punggung tangan
        c.drawRoundRect(rect, 0.12f * s, 0.12f * s, fill);
        rect.set(cx - 0.28f * s, cy + 0.30f * s, cx + 0.28f * s, cy + 0.50f * s); // pergelangan
        c.drawRoundRect(rect, 0.05f * s, 0.05f * s, fill);

        detail.setStrokeWidth(0.05f * s);                   // celah jari + jempol
        detail.setColor(Color.argb(a(255), 0x10, 0x18, 0x12));
        for (int i = 1; i <= 3; i++) {
            float x = cx - 0.42f * s + i * 0.21f * s - 0.01f * s;
            c.drawLine(x, cy - 0.38f * s, x, cy - 0.10f * s, detail);
        }
        rect.set(cx - 0.34f * s, cy + 0.02f * s, cx + 0.30f * s, cy + 0.20f * s);
        c.drawRoundRect(rect, 0.09f * s, 0.09f * s, detail);
    }
}
