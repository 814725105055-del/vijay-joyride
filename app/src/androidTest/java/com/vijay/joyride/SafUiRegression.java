package com.vijay.joyride;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.accessibilityservice.AccessibilityService;
import android.widget.TextView;
import java.io.File;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/** Actual system DocumentsUI picker + new-document flow with a test-only synthetic DocumentsProvider. */
final class SafUiRegression {
    static final String VIDEO="Trim & mute video (MP4 • beta)";
    static final String SOURCE="b25_source.mp4", ROOT="Buddy SAF Fixture";
    private final Instrumentation i;
    private final UiAutomation ui;
    private Activity activity;
    private int passed;
    private SafUiRegression(Instrumentation i){this.i=i;this.ui=i.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);}
    static void run(Instrumentation i){
        Bundle result=new Bundle();
        SafUiRegression test=null;
        try{
            test=new SafUiRegression(i);test.scenario();
            result.putString("stream","SAF UI PASSED: "+test.passed+" (actual DocumentsUI, synthetic fixture, not physical)\n");
            i.finish(-1,result);
        }catch(Throwable t){result.putString("stream","SAF UI FAILED: "+t+"\n"+(test==null?"":test.describeCurrentUi())+"\n");i.finish(0,result);}
    }
    private void check(String what,boolean value){
        if(!value)throw new AssertionError(what);passed++;
        Bundle b=new Bundle();b.putString("stream","PASS "+what+"\n");i.sendStatus(0,b);
    }
    private static String str(CharSequence s){return s==null?"":s.toString();}
    private AccessibilityNodeInfo find(AccessibilityNodeInfo node,Predicate<AccessibilityNodeInfo> predicate){
        if(node==null)return null;
        if(node.isVisibleToUser()&&predicate.test(node))return node;
        for(int n=0;n<node.getChildCount();n++){AccessibilityNodeInfo found=find(node.getChild(n),predicate);if(found!=null)return found;}
        return null;
    }
    private AccessibilityNodeInfo root(){return ui.getRootInActiveWindow();}
    private String describeCurrentUi(){
        StringBuilder out=new StringBuilder("Visible synthetic UI package="+packageName()+"\n");
        describe(root(),out);return out.substring(0,Math.min(out.length(),4000));
    }
    private void describe(AccessibilityNodeInfo n,StringBuilder out){
        if(n==null||out.length()>4000)return;
        if(n.isVisibleToUser()&&(!str(n.getText()).isEmpty()||!str(n.getContentDescription()).isEmpty()))
            out.append(str(n.getText())).append(" | ").append(str(n.getContentDescription())).append("\n");
        for(int k=0;k<n.getChildCount();k++)describe(n.getChild(k),out);
    }
    private boolean matches(AccessibilityNodeInfo n,String s){return s.equalsIgnoreCase(str(n.getText()))||s.equalsIgnoreCase(str(n.getContentDescription()));}
    private boolean click(AccessibilityNodeInfo node){
        for(AccessibilityNodeInfo n=node;n!=null;n=n.getParent())if(n.isEnabled()&&n.isClickable()&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true;
        return false;
    }
    private boolean scroll(boolean forward){
        AccessibilityNodeInfo n=find(root(),x->x.isScrollable()&&(str(x.getClassName()).contains("Scroll")||str(x.getClassName()).contains("Recycler")));
        return n!=null&&n.performAction(forward?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
    }
    private AccessibilityNodeInfo awaitNode(String description,Predicate<AccessibilityNodeInfo> p)throws Exception{
        long until=SystemClock.elapsedRealtime()+18000;boolean forward=true;int misses=0;
        while(SystemClock.elapsedRealtime()<until){
            AccessibilityNodeInfo node=find(root(),p);if(node!=null)return node;
            if(++misses%4==0&&!scroll(forward)){forward=!forward;scroll(forward);}
            Thread.sleep(180);
        }
        throw new AssertionError("Missing visible UI: "+description+" package="+packageName());
    }
    private void clickText(String text)throws Exception{
        long until=SystemClock.elapsedRealtime()+18000;
        while(SystemClock.elapsedRealtime()<until){
            AccessibilityNodeInfo n=awaitNode(text,x->matches(x,text));
            if(click(n))return;Thread.sleep(150);
        }
        throw new AssertionError("Unable to click "+text);
    }
    private String packageName(){AccessibilityNodeInfo r=root();return r==null?"":str(r.getPackageName());}
    private void picker()throws Exception{
        long until=SystemClock.elapsedRealtime()+20000;
        while(SystemClock.elapsedRealtime()<until){
            String pkg=packageName();
            if("com.android.documentsui".equals(pkg)||"com.google.android.documentsui".equals(pkg))return;
            Thread.sleep(150);
        }
        throw new AssertionError("System DocumentsUI never reached; active="+packageName());
    }
    private void selectRoot()throws Exception{
        picker();
        if(find(root(),n->matches(n,"Buddy SAF Folder")||matches(n,SOURCE))!=null)return;
        AccessibilityNodeInfo listed=find(root(),n->matches(n,ROOT));
        if(listed==null||!click(listed)){
            AccessibilityNodeInfo drawer=awaitNode("DocumentsUI navigation drawer",n->{
                String desc=str(n.getContentDescription()).toLowerCase(java.util.Locale.ROOT);
                return desc.equals("show roots")||desc.equals("open navigation drawer")||desc.equals("show navigation drawer")||desc.equals("open drawer");
            });
            if(!click(drawer))throw new AssertionError("Cannot open DocumentsUI roots");
            clickText(ROOT);
        }
        picker();
        // Provider's source, folder title or Save button confirms picker stayed on device.
        Thread.sleep(300);
    }
    private void openInput(String name)throws Exception{
        clickText(VIDEO);picker();selectRoot();clickText(name);
    }
    private void backToBuddy()throws Exception{
        if(!ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))throw new AssertionError("Back failed");
        awaitNode("Buddy video button after cancelled picker",n->matches(n,VIDEO));
    }
    private String status()throws Exception{
        AtomicReference<String> text=new AtomicReference<>("");
        // Read only the actual displayed TextView; never invoke a private action or inject a URI.
        i.runOnMainSync(()->{try{Field f=MainActivity.class.getDeclaredField("output");f.setAccessible(true);TextView v=(TextView)f.get(activity);text.set(str(v.getText()));}catch(Exception e){throw new AssertionError(e);}});
        return text.get();
    }
    private void awaitStatus(String text)throws Exception{
        long until=SystemClock.elapsedRealtime()+120000;
        while(SystemClock.elapsedRealtime()<until){if("com.vijay.joyride.beta".equals(packageName())&&status().contains(text))return;Thread.sleep(250);}
        throw new AssertionError("Expected displayed status "+text+"; got "+status());
    }
    private void field(String hint,String text)throws Exception{
        AccessibilityNodeInfo node=awaitNode(hint,n->"android.widget.EditText".contentEquals(str(n.getClassName()))
            &&(str(n.getHintText()).equals(hint)||str(n.getText()).equals(hint)));
        Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);
        if(!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b))throw new AssertionError("Cannot edit "+hint);
    }
    private void cropDialog(String name)throws Exception{
        awaitNode("trim review",n->matches(n,"Trim & mute video (beta)"));
        clickText("Original dimensions");clickText("9:16 centre crop (288×512)");
        clickText("Moody green grade / warm highlights");
        field("Optional caption (A-Z, digits, spaces; max 12)","V8 TEST");
        field("Suggested output filename (.mp4)",name);
        clickText("Export");
        // Staging may finish after the codec runs; wait for the *actual* picker.
        long deadline=SystemClock.elapsedRealtime()+120000;
        while(SystemClock.elapsedRealtime()<deadline){
            String pkg=packageName();
            if("com.android.documentsui".equals(pkg)||"com.google.android.documentsui".equals(pkg))return;
            if(status().contains("Video trim NOT completed"))throw new AssertionError(status());
            Thread.sleep(250);
        }
        throw new AssertionError("Create-document picker not reached: "+status());
    }
    private boolean stagingEmpty(){File d=new File(i.getTargetContext().getCacheDir(),"video-export");File[] f=d.listFiles();return f==null||f.length==0;}
    private void waitStagingEmpty()throws Exception{
        long deadline=SystemClock.elapsedRealtime()+10000;
        while(SystemClock.elapsedRealtime()<deadline){if(stagingEmpty())return;Thread.sleep(200);}
        throw new AssertionError("Private staging not removed");
    }
    private void save()throws Exception{selectRoot();clickText("Save");}
    private void scenario()throws Exception{
        activity=i.startActivitySync(new Intent(i.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        awaitNode("Buddy video export control",n->matches(n,VIDEO));
        // Cancel real input picker before any document is chosen.
        clickText(VIDEO);picker();backToBuddy();
        check("actual ACTION_OPEN_DOCUMENT cancelled; no private staged output",stagingEmpty());
        openInput("b25_denied.mp4");awaitStatus("Video could not be read");
        check("provider-denied document refused in UI; no stage",stagingEmpty());
        openInput("b25_corrupt.mp4");awaitStatus("Video could not be read");
        check("corrupt MP4 refused in UI; no stage",stagingEmpty());
        openInput(SOURCE);cropDialog("b25_cancelled.mp4");selectRoot();backToBuddy();
        awaitStatus("Video export cancelled. No output file saved.");waitStagingEmpty();
        check("actual ACTION_CREATE_DOCUMENT cancelled and private stage deleted",true);
        openInput(SOURCE);cropDialog("b25_saved_crop.mp4");save();
        awaitStatus("Saved & verified MP4");waitStagingEmpty();
        check("actual picker-selected separate MP4 saved and readback verified",status().contains("b25_saved_crop.mp4")&&status().contains("0 audio tracks")&&status().contains("Original SHA-256 unchanged"));
        openInput(SOURCE);cropDialog("b25_bad_output.mp4");save();
        awaitStatus("Video export NOT verified");waitStagingEmpty();
        check("provider corrupted readback did not report success; private stage removed",!status().contains("Saved & verified MP4"));
        // Built-in code sample only: exact UI dialog and system create-document flow.
        clickText("Export code file (review & verify)");
        field("Filename (e.g. app.py, Main.java, script.js)","b25_sample.py");
        clickText("Choose file & save");picker();save();awaitStatus("Saved & verified: b25_sample.py");
        check("built-in code sample saved through actual DocumentsUI and read-back status",status().contains("Python")&&status().contains("sha256:"));
    }
}
