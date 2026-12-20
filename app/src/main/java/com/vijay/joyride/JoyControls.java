package com.vijay.joyride;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

public final class JoyControls extends AccessibilityService {
    static JoyControls instance;
    private WindowManager wm;
    private Button overlay;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean capturing;
    private boolean paused;

    @Override public void onServiceConnected() {
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        showOverlay();
    }
    void showOverlay() {
        paused = false;
        if (overlay != null || wm == null) { updateOverlay(); return; }
        overlay = new Button(this);
        overlay.setTextSize(13);
        overlay.setAllCaps(false);
        overlay.setTextColor(0xffffffff);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xff176b61); bg.setCornerRadius(28 * getResources().getDisplayMetrics().density);
        overlay.setBackground(bg);
        overlay.setPadding(18,8,18,8);
        overlay.setOnClickListener(v -> {
            if (Session.pending != null) executeApproved(); else capture();
        });
        overlay.setOnLongClickListener(v -> {
            Session.clearAction(); Session.clearCapture(); paused = true; removeOverlay();
            toast("Joy paused. Open Vijay Joyride to show the button again.");
            return true;
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        lp.x = 8;
        try { wm.addView(overlay, lp); updateOverlay(); }
        catch (RuntimeException e) { overlay = null; toast("Cannot display Joy button."); }
    }
    void updateOverlay() {
        if (overlay == null) return;
        if (Session.pending != null && SystemClock.elapsedRealtime() > Session.expiresAt) Session.clearAction();
        overlay.setText(Session.pending == null ? "Joy • capture" : "Joy • run approved");
    }
    private void removeOverlay() {
        if (overlay != null) {
            try { wm.removeViewImmediate(overlay); } catch (RuntimeException ignored) {}
            overlay = null;
        }
    }
    private void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show(); }
    void arm(Session.Action action) {
        Session.pending = action; Session.expiresAt = SystemClock.elapsedRealtime()+45000;
        showOverlay(); updateOverlay();
        handler.postDelayed(this::updateOverlay,45500);
    }
    private String rootPackage() {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        return r == null || r.getPackageName()==null ? "" : r.getPackageName().toString();
    }
    private boolean blocked(String pkg) {
        android.app.KeyguardManager kg=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if(kg!=null && kg.isDeviceLocked())return true;
        return pkg.isEmpty() || pkg.equals(getPackageName()) || pkg.equals("android")
            || pkg.startsWith("com.android.settings") || pkg.contains("permissioncontroller")
            || pkg.contains("packageinstaller") || pkg.equals("com.android.systemui");
    }
    private List<AccessibilityNodeInfo> nodes(AccessibilityNodeInfo root) {
        ArrayList<AccessibilityNodeInfo> out = new ArrayList<>();
        if (root != null) out.add(root);
        for (int i=0; i<out.size() && out.size()<500; i++) {
            AccessibilityNodeInfo n = out.get(i);
            for (int j=0;j<n.getChildCount() && out.size()<500;j++) {
                AccessibilityNodeInfo child = n.getChild(j);
                if (child != null) out.add(child);
            }
        }
        return out;
    }
    private boolean passwordVisible() {
        for (AccessibilityNodeInfo n : nodes(getRootInActiveWindow())) if (n.isVisibleToUser() && n.isPassword()) return true;
        return false;
    }
    private void capture() {
        if (capturing) return;
        String pkg = rootPackage();
        if (blocked(pkg) || passwordVisible()) { toast("Open a non-sensitive app first."); return; }
        Session.clearCapture(); Session.clearAction();
        capturing = true;
        if (overlay != null) overlay.setVisibility(View.INVISIBLE);
        handler.postDelayed(() -> {
            if (!pkg.equals(rootPackage()) || passwordVisible()) { captureFailed("Screen changed."); return; }
            try {
                takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                    @Override public void onSuccess(ScreenshotResult result) {
                        HardwareBuffer buffer = result.getHardwareBuffer();
                        Bitmap software = null;
                        try {
                            Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                            if (hardware != null) {
                                software = hardware.copy(Bitmap.Config.ARGB_8888,false);
                                hardware.recycle();
                            }
                        } catch (RuntimeException ignored) {} finally { buffer.close(); }
                        if (software == null || !pkg.equals(rootPackage()) || passwordVisible() || instance != JoyControls.this || paused) {
                            captureFailed("Capture unavailable or screen changed."); return;
                        }
                        int w=software.getWidth(), h=software.getHeight();
                        float scale=Math.min(1f,1600f/Math.max(w,h));
                        Session.screenshot = Bitmap.createScaledBitmap(software,Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),true);
                        if (Session.screenshot != software) software.recycle();
                        Session.packageName = pkg; Session.capturedAt = SystemClock.elapsedRealtime();
                        final long stamp=Session.capturedAt;
                        handler.postDelayed(() -> { if (Session.capturedAt==stamp) Session.clearCapture(); },300000);
                        restoreOverlay();
                        try {
                            startActivity(new Intent(JoyControls.this,MainActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                .putExtra("capture",true));
                        } catch (RuntimeException e) { toast("Open Vijay Joyride to review capture."); }
                    }
                    @Override public void onFailure(int code) { captureFailed("Android prevented capture ("+code+")."); }
                });
            } catch (RuntimeException e) { captureFailed("Screen capture unavailable."); }
        }, 250);
    }
    private void restoreOverlay() { capturing=false; if (overlay!=null && !paused) overlay.setVisibility(View.VISIBLE); updateOverlay(); }
    private void captureFailed(String reason) { restoreOverlay(); toast(reason); }
    private void executeApproved() {
        Session.Action a = Session.pending;
        boolean expired = SystemClock.elapsedRealtime() > Session.expiresAt;
        Session.clearAction(); updateOverlay();
        if (a == null || expired || !Session.fresh() || !a.pkg.equals(rootPackage()) || blocked(a.pkg) || passwordVisible()) {
            toast("Action expired or app changed. Nothing done."); return;
        }
        boolean ok=false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        List<AccessibilityNodeInfo> all = nodes(root);
        switch (a.kind) {
            case "back": ok=performGlobalAction(GLOBAL_ACTION_BACK); break;
            case "home": ok=performGlobalAction(GLOBAL_ACTION_HOME); break;
            case "click":
                List<AccessibilityNodeInfo> matches = new ArrayList<>();
                for (AccessibilityNodeInfo n: all) {
                    if (!n.isVisibleToUser() || !n.isEnabled() || n.isPassword()) continue;
                    String t = n.getText()==null ? "" : n.getText().toString().trim();
                    String d = n.getContentDescription()==null ? "" : n.getContentDescription().toString().trim();
                    if (!a.target.equalsIgnoreCase(t) && !a.target.equalsIgnoreCase(d)) continue;
                    AccessibilityNodeInfo click=n;
                    for (int i=0;i<5 && click!=null && !click.isClickable();i++) click=click.getParent();
                    if (click!=null && click.isVisibleToUser() && click.isEnabled() && click.isClickable() && !click.isPassword()
                        && !matches.contains(click)) matches.add(click);
                }
                if (matches.size()==1) ok=matches.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
                break;
            case "type":
                if (root!=null) {
                    AccessibilityNodeInfo n=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                    if (n!=null && n.isVisibleToUser() && n.isEnabled() && n.isEditable() && !n.isPassword()) {
                        Bundle args=new Bundle();
                        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,a.value);
                        ok=n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);
                    }
                }
                break;
            case "scroll_up": case "scroll_down":
                List<AccessibilityNodeInfo> scrollables=new ArrayList<>();
                for (AccessibilityNodeInfo n:all) if (n.isVisibleToUser() && n.isEnabled() && n.isScrollable()) scrollables.add(n);
                if (scrollables.size()==1) ok=scrollables.get(0).performAction(a.kind.equals("scroll_down") ?
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
                break;
        }
        toast(ok ? "Approved action performed." : "No unique compatible control. Nothing else attempted.");
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { /* No event data collection. */ }
    @Override public void onInterrupt() { Session.clearAction(); Session.clearCapture(); updateOverlay(); }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null); removeOverlay(); Session.clearCapture(); Session.clearAction();
        if (instance==this) instance=null;
        super.onDestroy();
    }
}
