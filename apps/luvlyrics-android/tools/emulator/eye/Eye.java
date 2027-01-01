package walk.eye;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.util.List;

/**
 * The walk's eye and finger. `uiautomator dump` starts a program each time and waits until nothing moves, which a player never does.
 * This stays running, says at once what is on screen, and touches at exact times. It is a test tool on an emulator, never part of the app.
 * One question per line: "nodes", "clock", or "touch x,y,ms x,y,ms ..." (the places of one finger, in ms after it lands). An answer ends with a line ".".
 */
public class Eye extends Instrumentation {
    private UiAutomation ui;
    @Override public void onCreate(Bundle b) { super.onCreate(b); start(); }
    @Override public void onStart() {
        ui = getUiAutomation(); AccessibilityServiceInfo info = ui.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS; ui.setServiceInfo(info);
        try (LocalServerSocket door = new LocalServerSocket("walk.eye")) { while (true) { try (LocalSocket s = door.accept()) { talk(s); } catch (Exception e) { android.util.Log.w("eye", e); } } }
        catch (Exception e) { android.util.Log.e("eye", "no door", e); finish(1, new Bundle()); }
    }
    private void talk(LocalSocket s) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream())); PrintWriter out = new PrintWriter(s.getOutputStream());
        for (String line; (line = in.readLine()) != null; ) {
            if (line.equals("nodes")) nodes(out); else if (line.startsWith("touch ")) out.println(touch(line.substring(6).trim().split(" "))); else out.println(SystemClock.elapsedRealtimeNanos());
            out.println("."); out.flush();
        }
    }
    private void nodes(PrintWriter out) {
        if (android.os.Build.VERSION.SDK_INT >= 34) ui.clearCache();
        List<AccessibilityWindowInfo> all = ui.getWindows();
        for (AccessibilityWindowInfo w : all) { AccessibilityNodeInfo root = w.getRoot(); if (root != null) walk(root, w.getType(), out, 0); }
        if (all.isEmpty()) { AccessibilityNodeInfo root = ui.getRootInActiveWindow(); if (root != null) walk(root, 1, out, 0); }
    }
    private static String flat(CharSequence t) { return t == null ? "" : t.toString().replace('\t', ' ').replace('\n', ' '); }
    /** What a screen reader says a double tap will do. */
    private static CharSequence does(AccessibilityNodeInfo n) { for (AccessibilityNodeInfo.AccessibilityAction a : n.getActionList()) if (a.getId() == AccessibilityNodeInfo.ACTION_CLICK) return a.getLabel(); return null; }
    private void walk(AccessibilityNodeInfo n, int window, PrintWriter out, int deep) {
        Rect r = new Rect(); n.getBoundsInScreen(r);
        String can = (n.isClickable() ? "c" : "") + (n.isLongClickable() ? "l" : "") + (n.isScrollable() ? "s" : "") + (n.isEditable() ? "e" : "") + (n.isEnabled() ? "" : "d") + (n.isHeading() ? "h" : "") + (n.isSelected() ? "S" : "") + (n.isChecked() ? "C" : "") + (n.isVisibleToUser() ? "" : "x");
        out.println(window + "\t" + n.getPackageName() + "\t" + can + "\t" + r.left + "," + r.top + "," + r.right + "," + r.bottom + "\t" + flat(n.getText()) + "\t" + flat(n.getContentDescription()) + "\t" + flat(n.getStateDescription()) + "\t" + n.getClassName() + "\t" + flat(does(n)));
        if (deep < 60) for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null) walk(c, window, out, deep + 1); }
    }
    /** Answers when the finger landed, in nanoseconds since the phone started: the clock the film uses too. */
    private long touch(String[] path) {
        float[][] p = new float[path.length][]; for (int i = 0; i < path.length; i++) { String[] v = path[i].split(","); p[i] = new float[] { Float.parseFloat(v[0]), Float.parseFloat(v[1]), Float.parseFloat(v[2]) }; }
        long down = SystemClock.uptimeMillis(); long at = SystemClock.elapsedRealtimeNanos(); send(down, down, MotionEvent.ACTION_DOWN, p[0][0], p[0][1]); float end = p[p.length - 1][2]; int i = 0;
        for (long now; (now = SystemClock.uptimeMillis() - down) < end; ) { while (i < p.length - 2 && p[i + 1][2] <= now) i++; if (p.length > 1) { float[] a = p[i], b = p[i + 1]; float t = b[2] <= a[2] ? 1 : Math.min(1, (now - a[2]) / (b[2] - a[2])); send(down, down + now, MotionEvent.ACTION_MOVE, a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t); } SystemClock.sleep(8); }
        send(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, p[p.length - 1][0], p[p.length - 1][1]); return at;
    }
    private void send(long down, long now, int action, float x, float y) { MotionEvent e = MotionEvent.obtain(down, now, action, x, y, 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN); ui.injectInputEvent(e, false); e.recycle(); }
}
