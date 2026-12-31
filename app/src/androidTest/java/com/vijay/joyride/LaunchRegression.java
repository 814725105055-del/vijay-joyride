package com.vijay.joyride;

import android.app.Instrumentation;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.EditText;
import android.app.UiAutomation;
import android.content.Intent;
import android.content.Context;
import android.speech.*;
import android.os.*;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Instrumentation only: injects final text, never recognizes speech or accesses a real account. */
public final class LaunchRegression extends Instrumentation {
    private static final String OLD="com.vijay.joyride.cleaninstall", NEW="com.vijay.joyride.beta";
    private static final String NOTE="org.buddy.fixture.notebook", EXTRA="org.buddy.fixture.notebookextra", BANK="org.buddy.fixture.protectedwindow";
    private int passed;
    private UiAutomation ui;
    // Test-only silent adapter, not an ASR model and never a microphone capture.
    private final FakeEngines fake=new FakeEngines();
    private static final class FakeEngines implements BuddyListenService.EngineFactory {
        boolean active; int starts,cancels,destroys;
        RecognitionListener listener;
        public boolean offlineAvailable(Context c){return true;}
        public boolean systemAvailable(Context c){return true;}
        public BuddyListenService.Engine create(Context c,boolean offline){
            if(offline)throw new AssertionError("Expected explicit online/system mode, not offline");
            return new BuddyListenService.Engine(){
                public void setRecognitionListener(RecognitionListener l){listener=l;}
                public void startListening(Intent request){starts++;active=true;listener.onReadyForSpeech(new Bundle());}
                public void cancel(){cancels++;active=false;}
                public void destroy(){destroys++;active=false;}
            };
        }
        void finalText(String text){
            if(!active||listener==null)throw new AssertionError("synthetic recognizer not ready");
            active=false;deliver(listener,text);
        }
        static void deliver(RecognitionListener target,String text){
            Bundle b=new Bundle();b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,new ArrayList<>(Collections.singletonList(text)));
            target.onResults(b);
        }
    }
    private boolean nativeMedia,compatibility,safUi,youtubeDemo,dictationUi,playbackDemo,localAudioUi;
    @Override public void onCreate(Bundle args){super.onCreate(args);nativeMedia=args!=null&&"true".equals(args.getString("nativeMedia"));compatibility=args!=null&&"true".equals(args.getString("compatibility"));safUi=args!=null&&"true".equals(args.getString("safUi"));youtubeDemo=args!=null&&"true".equals(args.getString("youtubeDemo"));dictationUi=args!=null&&"true".equals(args.getString("dictationUi"));playbackDemo=args!=null&&"true".equals(args.getString("playbackDemo"));localAudioUi=args!=null&&"true".equals(args.getString("localAudioUi"));start();}
    private <T> T main(Callable<T> f)throws Exception{
        AtomicReference<T> value=new AtomicReference<>();AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{try{value.set(f.call());}catch(Throwable t){error.set(t);}});
        if(error.get()!=null)throw new AssertionError(error.get());
        return value.get();
    }
    private void waitFor(String name,Callable<Boolean> f)throws Exception{
        long end=SystemClock.elapsedRealtime()+12000;
        while(SystemClock.elapsedRealtime()<end){if(main(f))return;Thread.sleep(100);}
        throw new AssertionError("Timed out: "+name);
    }
    private void check(String name,boolean ok){
        if(!ok)throw new AssertionError(name);
        passed++;
        Bundle b=new Bundle();b.putString("stream","PASS "+name+"\n");sendStatus(0,b);
    }
    private String foreground(){
        JoyControls c=JoyControls.instance;
        if(c==null)return "";
        AccessibilityNodeInfo r=c.getRootInActiveWindow();
        return r==null||r.getPackageName()==null?"":r.getPackageName().toString();
    }
    private void shell(String cmd)throws Exception{
        try(ParcelFileDescriptor p=ui.executeShellCommand(cmd);InputStream in=new FileInputStream(p.getFileDescriptor())){
            byte[] buf=new byte[4096];while(in.read(buf)!=-1){}
        }
    }
    private String shellText(String cmd)throws Exception{
        try(ParcelFileDescriptor p=ui.executeShellCommand(cmd);InputStream in=new FileInputStream(p.getFileDescriptor())){
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1)bytes.write(buffer,0,n);
            return new String(bytes.toByteArray(),java.nio.charset.StandardCharsets.UTF_8).trim();
        }
    }
    private void openFixture(String pkg)throws Exception{
        shell("am start -W -n "+pkg+"/org.buddy.fixture.FixtureActivity");
        waitFor("foreground "+pkg,()->pkg.equals(foreground()));
    }
    private boolean visible()throws Exception{
        JoyControls c=JoyControls.instance;
        Field f=JoyControls.class.getDeclaredField("overlay");f.setAccessible(true);
        View v=(View)f.get(c);return v!=null&&v.isShown();
    }
    private int[] overlayPosition()throws Exception{
        Field f=JoyControls.class.getDeclaredField("overlay");f.setAccessible(true);
        View v=(View)f.get(JoyControls.instance);
        if(v==null)throw new AssertionError("Overlay absent");
        int[] xy=new int[2];v.getLocationOnScreen(xy);return xy;
    }
    private int[] overlayLayout()throws Exception{
        Field f=JoyControls.class.getDeclaredField("overlayParams");f.setAccessible(true);
        android.view.WindowManager.LayoutParams p=(android.view.WindowManager.LayoutParams)f.get(JoyControls.instance);
        return new int[]{p.x,p.y};
    }
    private boolean moved(int[] anchor)throws Exception{
        int[] pos=overlayPosition();
        int min=Math.round(5*getTargetContext().getResources().getDisplayMetrics().density);
        return Math.abs(pos[0]-anchor[0])+Math.abs(pos[1]-anchor[1])>=min;
    }
    private boolean motionActive()throws Exception{
        Field f=JoyControls.class.getDeclaredField("voiceMotionActive");f.setAccessible(true);
        return f.getBoolean(JoyControls.instance);
    }
    private void inject(String transcript)throws Exception{
        waitFor("synthetic recognizer ready",()->fake.active);
        main(()->{fake.finalText(transcript);return null;});
    }
    private String faceDescription()throws Exception{
        Field f=JoyControls.class.getDeclaredField("overlay");f.setAccessible(true);
        View v=(View)f.get(JoyControls.instance);
        return v==null?"":String.valueOf(v.getContentDescription());
    }
    private void clickText(String exact)throws Exception{
        long end=SystemClock.elapsedRealtime()+12000;
        while(SystemClock.elapsedRealtime()<end){
            AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            if(root!=null)for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(exact)){
                if(!exact.equalsIgnoreCase(String.valueOf(node.getText())))continue;
                AccessibilityNodeInfo target=node;
                while(target!=null&&!target.isClickable())target=target.getParent();
                if(target!=null&&target.performAction(AccessibilityNodeInfo.ACTION_CLICK))return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Visible button not found: "+exact);
    }
    private void startListening(boolean first)throws Exception{
        shell("am start -W -n "+getTargetContext().getPackageName()+"/com.vijay.joyride.MainActivity");
        clickText("Start Buddy");
        if(first)clickText("Use online speech");
        waitFor("actual service and mock provider ready",()->BuddyListenService.instance!=null&&fake.active);
        waitFor("Buddy moved to background",()->!getTargetContext().getPackageName().equals(foreground())&&!foreground().isEmpty());
    }
    private boolean statusSpeaking()throws Exception{
        Field f=JoyControls.class.getDeclaredField("statusTts");f.setAccessible(true);
        android.speech.tts.TextToSpeech speech=(android.speech.tts.TextToSpeech)f.get(JoyControls.instance);
        return speech!=null&&speech.isSpeaking();
    }
    /** Exercises the actual prompt UI with synthetic text only, never a provider. */
    private void promptStudioUi(Activity activity)throws Exception{
        Field input=MainActivity.class.getDeclaredField("prompt");
        input.setAccessible(true);
        ClipboardManager clipboard=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
        final String task="Write a small C++ Ohm law calculator";
        waitFor("Prompt Studio activity focused",activity::hasWindowFocus);
        main(()->{
            ((EditText)input.get(activity)).setText(task);
            clipboard.setPrimaryClip(ClipData.newPlainText("Synthetic","initial"));
            return null;
        });
        clickText("Prompt Studio • coding & content");
        clickText("Coding / debugging");
        clickText("Cancel");
        waitFor("Prompt preview closed",activity::hasWindowFocus);
        check("Prompt Studio cancellation preserves clipboard",main(()->"initial".contentEquals(clipboard.getPrimaryClip().getItemAt(0).getText())));
        clickText("Prompt Studio • coding & content");
        clickText("Coding / debugging");
        clickText("Copy prompt");
        waitFor("Prompt copied and preview closed",activity::hasWindowFocus);
        check("Prompt Studio copied exact structured source brief",main(()->{
            CharSequence copied=clipboard.getPrimaryClip().getItemAt(0).getText();
            return copied!=null&&copied.toString().contains(task)&&copied.toString().contains("expected results")
                &&PrivacyPolicy.cloudTextAllowed(copied.toString());
        }));
        main(()->{clipboard.clearPrimaryClip();((EditText)input.get(activity)).setText("");return null;});
    }
    private void rebindAccessibility()throws Exception{
        // am instrument force-stops the target first; rebind only our existing service
        // on this disposable emulator after the target process has restarted.
        final String component=getTargetContext().getPackageName()+"/com.vijay.joyride.JoyControls";
        try{
            if(!main(()->JoyControls.instance!=null)){
                shell("settings --user current put secure enabled_accessibility_services ''");
                shell("settings --user current put secure accessibility_enabled 0");
                waitFor("existing target accessibility service disabled before rebind",()->{
                    android.view.accessibility.AccessibilityManager manager=(android.view.accessibility.AccessibilityManager)getTargetContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
                    if(JoyControls.instance!=null||manager==null)return false;
                    for(android.accessibilityservice.AccessibilityServiceInfo info:manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)){
                        android.content.pm.ServiceInfo service=info.getResolveInfo().serviceInfo;
                        if(getTargetContext().getPackageName().equals(service.packageName)&&JoyControls.class.getName().equals(service.name))return false;
                    }
                    return true;
                });
                if(shellText("settings --user current get secure enabled_accessibility_services").contains(component))throw new AssertionError("Target service setting not cleared");
                // Separate asynchronous framework settings observer turns on this disposable emulator.
                Thread.sleep(1000);
                shell("settings --user current put secure enabled_accessibility_services "+component);
                shell("settings --user current put secure accessibility_enabled 1");
                if(!component.equals(shellText("settings --user current get secure enabled_accessibility_services")))throw new AssertionError("Exact target service setting not written");
            }
            waitFor("accessibility service connected after explicit emulator rebind",()->JoyControls.instance!=null);
        }catch(AssertionError failure){
            Bundle diagnostic=new Bundle();
            try{
                diagnostic.putString("stream","Rebind settings enabled="+shellText("settings --user current get secure accessibility_enabled")+" services="+shellText("settings --user current get secure enabled_accessibility_services")+"\n"+shellText("dumpsys accessibility")+"\nCrash buffer:\n"+shellText("logcat -b crash -d -t 120")+"\n");
            }catch(Exception e){diagnostic.putString("stream","Rebind diagnostics unavailable: "+e.getClass().getSimpleName()+"\n");}
            sendStatus(0,diagnostic);
            throw failure;
        }
    }
    private void scenario()throws Exception{
        ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        Intent intent=new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity buddyActivity=startActivitySync(intent);
        promptStudioUi(buddyActivity);
        rebindAccessibility();
        main(()->{BuddyListenService.engines=fake;return null;});
        openFixture(EXTRA);
        waitFor("safe fixture and visible overlay",()->JoyControls.instance.voiceAllowed()&&visible());
        check("discovery exact preference",main(()->{
            List<AppLauncher.Entry> entries=AppLauncher.find(JoyControls.instance,"Sample Notebook");
            return entries.size()==1&&NOTE.equals(entries.get(0).packageName);
        }));
        check("shared partial label ambiguous",main(()->AppLauncher.find(JoyControls.instance,"Sample Note").size()==2));
        check("voice exact lookup refuses both shared and unique partial labels",main(()->AppLauncher.findForVoice(JoyControls.instance,"Sample Note").isEmpty()&&AppLauncher.findForVoice(JoyControls.instance,"Notebook Extra").isEmpty()));
        check("protected fixture cannot be resolved",main(()->AppLauncher.find(JoyControls.instance,"Sample Bank").isEmpty()));
        check("standalone identity refuses installed old Buddy or itself in voice resolver",main(()->{
            JoyControls c=JoyControls.instance;
            return NEW.equals(c.getPackageName())&&SafetyGate.blockedApp(c,OLD,"Buddy Test")&&SafetyGate.blockedApp(c,"com.vijay.joyride.standalone","Buddy Test")&&SafetyGate.blockedApp(c,"com.vijay.joyride","Buddy")
                &&AppLauncher.findForVoice(c,"Buddy").isEmpty()&&AppLauncher.findForVoice(c,"Buddy Test").isEmpty()&&AppLauncher.findForVoice(c,"Buddy Beta").isEmpty();
        }));
        // A real drag on the synthetic fixture moves the user's rest point.
        int[] beforeDrag=main(()->overlayPosition());
        int[] center=main(()->{
            Field field=JoyControls.class.getDeclaredField("overlay");field.setAccessible(true);
            View view=(View)field.get(JoyControls.instance);
            int[] xy=overlayPosition();return new int[]{xy[0]+view.getWidth()/2,xy[1]+view.getHeight()/2};
        });
        shell("input swipe "+center[0]+" "+center[1]+" "+(center[0]-65)+" "+(center[1]+40)+" 350");
        waitFor("user drag actually moved cursor",()->!Arrays.equals(beforeDrag,overlayPosition()));
        final int[] dragged=main(()->overlayPosition());
        Thread.sleep(350);
        check("user drag sets stable resting position",main(()->Arrays.equals(dragged,overlayPosition())));
        startListening(true);
        check("single visible Start with explicit online setup enabled real service and synthetic recognizer; app backgrounded",true);
        check("only the independent test is listening with old app installed",
            shellText("pm path "+OLD).startsWith("package:")&&shellText("pidof "+OLD+" || true").isEmpty()
            &&shellText("settings get secure enabled_accessibility_services").contains(NEW+"/com.vijay.joyride.JoyControls")
            &&!shellText("settings get secure enabled_accessibility_services").contains(OLD+"/")
            &&main(()->NEW.equals(BuddyListenService.instance.getPackageName())&&fake.active));

        // Explicit manual handoff must release the actual mock recognizer and
        // a stale lease must not restart it during a newer manual session.
        final RecognitionListener manualStale=main(()->fake.listener);
        final int manualCancels=main(()->fake.cancels),manualDestroys=main(()->fake.destroys);
        final long lease1=main(()->BuddyListenService.instance.pauseForManual());
        waitFor("manual speech handoff releases background recognizer",
            ()->lease1>=0&&!fake.active&&fake.cancels>manualCancels&&fake.destroys>manualDestroys);
        final long lease2=main(()->BuddyListenService.instance.pauseForManual());
        main(()->{BuddyListenService.instance.resumeAfterManual(lease1);FakeEngines.deliver(manualStale,"Buddy open Sample Notebook");return null;});
        Thread.sleep(500);
        if(!main(()->!fake.active&&EXTRA.equals(foreground())))throw new AssertionError("Stale manual lease or callback restarted background speech");
        main(()->{BuddyListenService.instance.resumeAfterManual(lease2);return null;});
        waitFor("fresh current manual lease resumes background speech",()->lease2>lease1&&fake.active&&fake.listener!=manualStale);

        // These callback events are synthetic, with no acoustic input. Check the
        // actual service's fixed-vocabulary diagnostic, not raw speech text.
        main(()->{fake.listener.onBeginningOfSpeech();return null;});
        check("synthetic speech beginning diagnostic reported",main(()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.CAPTURE_STARTED));
        main(()->{fake.listener.onEndOfSpeech();return null;});
        check("synthetic capture end diagnostic reported",main(()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.CAPTURE_ENDED));
        inject("open Sample Notebook");
        Thread.sleep(500);
        check("no-wake transcript cannot launch",main(()->EXTRA.equals(foreground())));
        check("no-wake final recognition diagnostic contains only fixed stage",main(()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.NO_WAKE));
        waitFor("mock ready before local calculation",()->fake.active);
        inject("Buddy calculate 12 * 3");
        waitFor("local calculation completed through final speech path",()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.LOCAL_COMPLETED);
        check("voice local skill completed with observed result, without opening another app",main(()->EXTRA.equals(foreground())
            &&BuddyTaskStatus.current().phase()==BuddyTaskStatus.Phase.LOCAL_DONE
            &&BuddyTaskStatus.current().localResult().equals("Result: 36")));
        waitFor("mock ready after local calculation",()->fake.active);
        inject("Buddy open Buddy");
        Thread.sleep(2500);
        check("voice request cannot open old Buddy or re-enter test app",main(()->EXTRA.equals(foreground())&&BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.REJECTED));
        waitFor("mock ready for wake",()->fake.active);
        final int[] anchor=main(()->overlayPosition());
        long wakeAt=SystemClock.elapsedRealtime();
        inject("Buddy");
        waitFor("visible listening state",()->"Buddy listening".equals(faceDescription())&&visible());
        Bundle latency=new Bundle();latency.putString("stream","FINAL TEXT to observed listening-state latency: "+(SystemClock.elapsedRealtime()-wakeAt)+" ms (synthetic, not acoustic)\n");sendStatus(0,latency);
        waitFor("actual overlay moved on listening",()->visible()&&moved(anchor));
        check("wake physically moved overlay window on emulator",true);
        final ArrayDeque<String> launchTrace=new ArrayDeque<>();
        final JoyControls.LaunchTrace[] lastTrace={null};
        final long traceStart=SystemClock.elapsedRealtime();
        main(()->{JoyControls.launchTraceObserver=e->{if(lastTrace[0]==e)return;lastTrace[0]=e;if(launchTrace.size()>=128)launchTrace.removeFirst();launchTrace.addLast((SystemClock.elapsedRealtime()-traceStart)+":"+e.name());};return null;});
        try {
        inject("Sample Notebook open பண்ணு");
        waitFor("working state",()->faceDescription().startsWith("Opening ")&&visible());
        check("launch accepted diagnostic before foreground request",main(()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.LAUNCH_ACCEPTED));
        waitFor("working overlay movement",()->moved(anchor)&&visible());
        check("working state visibly moved overlay before Android activity request",true);
        waitFor("injected launch observed",()->NOTE.equals(foreground()));
        check("wake plus armed mixed-script followup opened exact discovered package",true);
        try{
            waitFor("observed foreground success state",()->faceDescription().equals("Opened Sample Notebook.")&&visible());
        }catch(AssertionError error){
            Bundle details=new Bundle();
            details.putString("stream",main(()->"Synthetic result oracle: foreground="+foreground()+", face="+faceDescription()+", visible="+visible()+", allowed="+JoyControls.instance.voiceAllowed()+", speechAllowed="+JoyControls.instance.speechAllowed()+"\n"));
            sendStatus(0,details);throw error;
        }
        waitFor("result overlay movement",()->faceDescription().equals("Opened Sample Notebook.")&&moved(anchor)&&visible());
        check("verified foreground shown in moving result state",true);
        check("observed foreground diagnostic reported",main(()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.FOREGROUND_VERIFIED));
        waitFor("idle stable anchor",()->faceDescription().startsWith("Buddy •")&&Arrays.equals(anchor,overlayPosition()));
        Thread.sleep(250);
        check("result returned to idle without overlay drift",main(()->Arrays.equals(anchor,overlayPosition())&&!motionActive()));
        }finally{
            Bundle traceResult=new Bundle();
            traceResult.putString("stream",main(()->{JoyControls.launchTraceObserver=null;return "Synthetic launch trace: "+launchTrace+"; diagnostic="+(BuddyListenService.instance==null?"absent":BuddyListenService.instance.diagnostic())+"\n";}));
            sendStatus(0,traceResult);
        }
        Thread.sleep(2500);
        inject("Buddy open Sample Notebook Extra");
        waitFor("second injected launch observed",()->EXTRA.equals(foreground()));
        check("second exact app opened",true);
        Thread.sleep(2500);
        inject("Buddy open Sample Note");
        Thread.sleep(2500);
        check("ambiguous app did not change foreground",main(()->EXTRA.equals(foreground())));
        inject("Buddy Gemini");
        Thread.sleep(2500);
        check("bare assistant name is not an explicit launch",main(()->EXTRA.equals(foreground())));
        // Interrupt a real queued launch during WORK using an external safe test
        // fixture switch. Android may already have accepted the one launch request;
        // no additional activity request or result receipt may survive cutoff.
        inject("Buddy open Sample Notebook");
        waitFor("queued launch working before external protected switch",()->faceDescription().startsWith("Opening ")&&visible());
        openFixture(BANK);
        waitFor("protected launch interruption",()->!visible()&&!fake.active&&!motionActive());
        check("protected switch discarded launch receipt and pending launch",main(()->{
            Field receipt=JoyControls.class.getDeclaredField("launchReceipt");receipt.setAccessible(true);
            Field checking=JoyControls.class.getDeclaredField("checkingLaunch");checking.setAccessible(true);
            return receipt.get(JoyControls.instance)==null&&!checking.getBoolean(JoyControls.instance);
        }));
        openFixture(EXTRA);
        waitFor("safe extra after interrupted launch",()->visible()&&fake.active);
        Thread.sleep(650);
        check("interrupted launch never replayed on safe exit",main(()->EXTRA.equals(foreground())));
        // Exercise the actual wake route and externally enter a protected fixture
        // while the visual motion is live. No financial account or content.
        inject("Buddy");
        waitFor("live wake motion",()->motionActive()&&moved(anchor)&&visible());
        openFixture(BANK);
        waitFor("motion and overlay cut off",()->!motionActive()&&!visible()&&!fake.active);
        final int[] cut=main(()->overlayLayout());
        Thread.sleep(450);
        check("protected switch cut off live wake motion; no later layout movement",main(()->!visible()&&!motionActive()&&Arrays.equals(cut,overlayLayout())));
        check("protected cutoff diagnostic discards previous recognition stage",main(()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.PROTECTED));
        openFixture(EXTRA);
        waitFor("safe return at rest anchor",()->visible()&&Arrays.equals(anchor,overlayPosition())&&!motionActive()&&fake.active);
        inject("open Sample Notebook");
        Thread.sleep(500);
        check("protected exit did not rearm old wake or replay motion",main(()->EXTRA.equals(foreground())&&Arrays.equals(anchor,overlayPosition())&&!motionActive()));
        waitFor("safe extra fixture",()->JoyControls.instance.voiceScreenAllowed());
        // Same approved-action method as the overlay tap. Only the synthetic field is touched.
        main(()->{
            JoyControls c=JoyControls.instance;
            Session.packageName=EXTRA;Session.capturedAt=SystemClock.elapsedRealtime();
            c.arm(new Session.Action("type","","Hi",EXTRA));
            Method m=JoyControls.class.getDeclaredMethod("executeApproved");m.setAccessible(true);m.invoke(c);
            return null;
        });
        waitFor("exact approved text",()->{
            if(!EXTRA.equals(foreground()))return false;
            AccessibilityNodeInfo r=JoyControls.instance.getRootInActiveWindow();
            AccessibilityNodeInfo field=r==null?null:r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            return field!=null&&"Hi".equals(String.valueOf(field.getText()));
        });
        check("cooperating app actual field equals Hi",true);
        waitFor("mock recognition active before protected switch",()->fake.active);
        final int cancelBefore=main(()->fake.cancels),destroyBefore=main(()->fake.destroys);
        final RecognitionListener stale=main(()->fake.listener);
        // Try a benign offline status utterance. Record whether actual TTS playback was available.
        main(()->{
            Method say=JoyControls.class.getDeclaredMethod("speakStatus",String.class);say.setAccessible(true);
            say.invoke(JoyControls.instance,String.join("",Collections.nCopies(40,"Synthetic status. ")));
            return null;
        });
        long speechDeadline=SystemClock.elapsedRealtime()+3000;
        boolean wasSpeaking=false;
        while(SystemClock.elapsedRealtime()<speechDeadline){
            if(main(()->statusSpeaking())){wasSpeaking=true;break;}
            Thread.sleep(80);
        }
        Bundle ttsResult=new Bundle();ttsResult.putString("stream","Synthetic TTS active before cutoff: "+wasSpeaking+"\n");sendStatus(0,ttsResult);
        waitFor("own status TTS released mic before protected switch",
            ()->!fake.active&&fake.cancels>cancelBefore&&fake.destroys>destroyBefore);
        String staleToken=main(()->{
            JoyControls c=JoyControls.instance;
            Session.packageName=EXTRA;Session.capturedAt=SystemClock.elapsedRealtime();
            c.arm(new Session.Action("type","","NO REPLAY",EXTRA));
            Field pending=JoyControls.class.getDeclaredField("pendingSpeech");pending.setAccessible(true);pending.set(c,"Synthetic queued status");
            return Session.requestVoice();
        });
        openFixture(BANK);
        waitFor("protected cutoff",()->!JoyControls.instance.voiceAllowed()&&!visible()&&Session.pending==null&&!Session.fresh());
        check("externally switched protected fixture: overlay hidden, queued approval and context cleared",true);
        check("mock recognizer cancelled and destroyed, not listening",main(()->!fake.active&&fake.cancels>cancelBefore&&fake.destroys>destroyBefore));
        if(wasSpeaking){
            waitFor("active status TTS stopped",()->!statusSpeaking());
            check("observed active synthetic status TTS stopped",true);
        }
        check("stale wake token invalidated and queued status speech cleared",main(()->{
            Field pending=JoyControls.class.getDeclaredField("pendingSpeech");pending.setAccessible(true);
            return !Session.consumeVoice(staleToken)&&pending.get(JoyControls.instance)==null;
        }));
        main(()->{FakeEngines.deliver(stale,"Buddy open Sample Notebook");return null;});
        openFixture(EXTRA);
        waitFor("safe recovery",()->JoyControls.instance.voiceAllowed()&&visible());
        Thread.sleep(1000);
        waitFor("synthetic recognition resumes only on safe foreground",()->fake.active);
        check("no stale approval on safe exit",main(()->{
            AccessibilityNodeInfo r=JoyControls.instance.getRootInActiveWindow();
            AccessibilityNodeInfo field=r==null?null:r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            return Session.pending==null&&!Session.fresh()&&(field==null||!"NO REPLAY".equals(String.valueOf(field.getText())));
        }));
        check("stale recognition callback did not replay app launch",main(()->EXTRA.equals(foreground())));
        inject("Buddy");
        waitFor("wake motion before spoken stop",()->motionActive()&&visible()&&moved(anchor));
        waitFor("armed followup recognizer ready",()->fake.active);
        RecognitionListener afterStop=main(()->fake.listener);
        inject("Buddy வேண்டாம்");
        waitFor("spoken Tamil stop stops service",()->BuddyListenService.instance==null&&!fake.active);
        check("Tamil spoken stop ended service and synthetic recognition",true);
        waitFor("stop returned to rest anchor",()->!motionActive()&&Arrays.equals(anchor,overlayPosition()));
        Thread.sleep(450);
        check("spoken stop cancelled visual motion without replay",main(()->!motionActive()&&Arrays.equals(anchor,overlayPosition())));
        main(()->{FakeEngines.deliver(afterStop,"Buddy open Sample Notebook");return null;});
        Thread.sleep(500);
        check("stale callback after stop cannot launch",main(()->EXTRA.equals(foreground())));
        startListening(false);
        check("explicit restart reused online setup choice",true);
        inject("Hey Buddy stop listening");
        waitFor("English stop stops service",()->BuddyListenService.instance==null&&!fake.active);
        check("English spoken stop ended service",true);
        main(()->{BuddyListenService.engines=BuddyListenService.ANDROID_ENGINES;return null;});
    }
    /** API30/31-only focused synthetic acceptance, separate from the original 43. */
    private void sampleMemory(String phase)throws Exception{
        Debug.MemoryInfo app=new Debug.MemoryInfo();Debug.getMemoryInfo(app);
        android.app.ActivityManager manager=(android.app.ActivityManager)getTargetContext().getSystemService(Context.ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo system=new android.app.ActivityManager.MemoryInfo();manager.getMemoryInfo(system);
        String rss="unavailable";
        try(BufferedReader reader=new BufferedReader(new FileReader("/proc/self/status"))){
            String line;while((line=reader.readLine())!=null){if(line.startsWith("VmRSS:")){rss=line.substring(6).trim();break;}}
        }catch(IOException ignored){}
        if(app.getTotalPss()<=0||system.totalMem<=0)throw new AssertionError("Memory sample unavailable");
        Bundle report=new Bundle();report.putString("stream","COMPAT MEMORY api="+Build.VERSION.SDK_INT+" phase="+phase+" appPssKiB="+app.getTotalPss()+" processVmRSS="+rss+" deviceTotalBytes="+system.totalMem+" lowMemory="+system.lowMemory+" (emulator, synthetic recognizer)\n");sendStatus(0,report);
    }
    private void runCompatibility(){
        Bundle result=new Bundle();
        try{
            check("Android API 30 or 31",Build.VERSION.SDK_INT==30||Build.VERSION.SDK_INT==31);
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            check("clean onboarding starts without permissions",main(()->!WelcomeActivity.completed(getTargetContext())&&getTargetContext().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED));
            clickText("Start");clickText("Use typing instead");clickText("Continue without cursor");
            waitFor("explicit onboarding completed",()->WelcomeActivity.completed(getTargetContext()));
            check("explicit no-permission onboarding completed",true);
            sampleMemory("idle-after-onboarding");
            // Existing permission granted only on disposable emulator AFTER explicit onboarding.
            shell("pm grant "+NEW+" android.permission.RECORD_AUDIO");
            check("existing microphone permission available",main(()->getTargetContext().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED));
            // No POST_NOTIFICATIONS grant on API30/31; it did not exist yet.
            String component=NEW+"/com.vijay.joyride.JoyControls";
            shell("settings --user current put secure enabled_accessibility_services "+component);
            shell("settings --user current put secure accessibility_enabled 1");
            waitFor("compat accessibility service bound",()->JoyControls.instance!=null);
            check("exact accessibility service enabled",component.equals(shellText("settings --user current get secure enabled_accessibility_services")));
            main(()->{BuddyListenService.engines=fake;return null;});
            openFixture(EXTRA);
            waitFor("compat safe overlay",()->JoyControls.instance.voiceAllowed()&&visible());
            check("protected fixture cannot be resolved",main(()->AppLauncher.find(JoyControls.instance,"Sample Bank").isEmpty()));
            startListening(true);
            check("real foreground service accepted explicit online selection with silent synthetic recognizer",main(()->fake.active&&BuddyListenService.instance!=null));
            sampleMemory("active-synthetic-listener");
            // Negative utterances run before any accepted launch; require a fresh listener.
            final ArrayList<JoyControls.LaunchTrace> refusedTrace=new ArrayList<>();
            main(()->{JoyControls.launchTraceObserver=refusedTrace::add;return null;});
            try {
                RecognitionListener beforeNoWake=main(()->fake.listener);
                int startsBeforeNoWake=main(()->fake.starts);
                inject("open Sample Notebook");
                waitFor("compat no-wake refused and fresh listener ready",()->fake.active&&fake.listener!=beforeNoWake&&fake.starts>startsBeforeNoWake
                    &&BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.NO_WAKE);
                check("no-wake exact phrase refused, foreground unchanged, no launch accepted",main(()->EXTRA.equals(foreground())
                    &&!refusedTrace.contains(JoyControls.LaunchTrace.ACCEPT)&&!refusedTrace.contains(JoyControls.LaunchTrace.REQUEST)));
                RecognitionListener beforeNegation=main(()->fake.listener);
                int startsBeforeNegation=main(()->fake.starts);
                inject("Buddy do not open Sample Notebook");
                waitFor("compat negation refused",()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.REJECTED);
                waitFor("compat fresh listener after negation",()->fake.active&&fake.listener!=beforeNegation&&fake.starts>startsBeforeNegation);
                check("explicit wake negation refused, foreground unchanged, no launch accepted",main(()->EXTRA.equals(foreground())
                    &&BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.REJECTED
                    &&!refusedTrace.contains(JoyControls.LaunchTrace.ACCEPT)&&!refusedTrace.contains(JoyControls.LaunchTrace.REQUEST)));
            } finally { main(()->{JoyControls.launchTraceObserver=null;return null;}); }
            inject("Buddy calculate 12 * 3");
            waitFor("compat local calculation",()->BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.LOCAL_COMPLETED&&"Result: 36".equals(BuddyTaskStatus.current().localResult()));
            check("actual local calculation output",true);
            inject("Buddy open Sample Notebook");
            waitFor("compat exact foreground verified",()->NOTE.equals(foreground())&&BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.FOREGROUND_VERIFIED);
            check("actual exact safe fixture opened",true);
            waitFor("compat ready after status",()->fake.active);
            final RecognitionListener stale=main(()->fake.listener);
            int cancels=main(()->fake.cancels),destroys=main(()->fake.destroys);
            openFixture(BANK);
            waitFor("compat payment-window cutoff",()->!visible()&&!fake.active&&!JoyControls.instance.voiceAllowed()&&BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.PROTECTED);
            check("synthetic payment window stopped mic and hid overlay",main(()->fake.cancels>cancels&&fake.destroys>destroys&&!motionActive()&&Session.pending==null&&!Session.fresh()));
            main(()->{FakeEngines.deliver(stale,"Buddy open Sample Notebook");return null;});
            openFixture(EXTRA);
            waitFor("compat safe re-entry",()->visible()&&fake.active);
            Thread.sleep(750);
            check("stale protected callback never replayed",main(()->EXTRA.equals(foreground())));
            inject("Hey Buddy stop listening");
            waitFor("compat explicit stop",()->BuddyListenService.instance==null&&!fake.active);
            check("explicit stop ended service",true);
            sampleMemory("after-stop");
            main(()->{BuddyListenService.engines=BuddyListenService.ANDROID_ENGINES;return null;});
            result.putString("stream","COMPATIBILITY PASSED: "+passed+" (API"+Build.VERSION.SDK_INT+", synthetic, not physical)\n");finish(-1,result);
        }catch(Throwable t){result.putString("stream","COMPATIBILITY FAILED: "+t+"\n");finish(0,result);}
    }
    // Dedicated demonstration: real official Android app, injected transcript only.
    private void runYouTubeDemo(){
        Bundle result=new Bundle();
        final String yt="com.google.android.youtube";
        final ArrayList<String> events=new ArrayList<>();
        final long[] t0={0};
        try{
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            if(!("package:"+yt).equals(shellText("pm list packages -s "+yt)))throw new AssertionError("Official preinstalled YouTube package missing");
            if(!shellText("pm path "+yt).startsWith("package:"))throw new AssertionError("Official installed YouTube path absent");
            rebindAccessibility();
            main(()->{BuddyListenService.engines=fake;return null;});
            openFixture(EXTRA);
            waitFor("safe ready overlay",()->JoyControls.instance.voiceAllowed()&&visible());
            startListening(false);
            check("official exact YouTube resolver, no fallback",main(()->{
                List<AppLauncher.Entry> entries=AppLauncher.findForVoice(JoyControls.instance,"YouTube");
                return entries.size()==1&&yt.equals(entries.get(0).packageName)&&EXTRA.equals(foreground());
            }));
            Bundle preflight=new Bundle();
            preflight.putString("stream",main(()->"YOUTUBE target preflight: financialOrUnknown="+SafetyGate.blockedApp(JoyControls.instance,yt,"")+" arbitraryBrowser="+SafetyGate.browser(JoyControls.instance,yt)+"\n"));sendStatus(0,preflight);
            main(()->{t0[0]=SystemClock.elapsedRealtime();JoyControls.launchTraceObserver=e->{
                if(events.size()<48)events.add((SystemClock.elapsedRealtime()-t0[0])+"ms "+e+" root="+foreground()+" diagnostic="+(BuddyListenService.instance==null?"none":BuddyListenService.instance.diagnostic())+" active="+fake.active);
            };JoyControls.launchWindowPackageObserver=pkg->{if(events.size()<48)events.add((SystemClock.elapsedRealtime()-t0[0])+"ms WINDOW_EVENT package="+pkg+" root="+foreground());};return null;});
            inject("Buddy, go to YouTube");
            waitFor("actual YouTube verified foreground",()->yt.equals(foreground())&&BuddyListenService.instance!=null&&BuddyListenService.instance.diagnostic()==BuddyListenService.Diagnostic.FOREGROUND_VERIFIED);
            check("real official YouTube foreground observed from exact injected command",true);
            Thread.sleep(2000);
            inject("Hey Buddy stop listening");
            waitFor("explicit stop after demo",()->BuddyListenService.instance==null&&!fake.active);
            check("explicit stop ended listener and service",true);
            main(()->{BuddyListenService.engines=BuddyListenService.ANDROID_ENGINES;return null;});
            result.putString("stream","YOUTUBE DEMO PASSED: 3 (official installed app, injected transcript, not ASR or physical)\n");
            finish(-1,result);
        }catch(Throwable t){
            Bundle evidence=new Bundle();
            try{
                String state=main(()->"root="+foreground()+" diagnostic="+(BuddyListenService.instance==null?"none":BuddyListenService.instance.diagnostic())+" active="+fake.active+" events="+events);
                // Component metadata only from the disposable emulator; no screen content or intents.
                String activity=shellText("dumpsys activity activities | grep -E '(mResumedActivity|topResumedActivity|mTopResumedActivity)' | head -5");
                evidence.putString("stream","YOUTUBE failure diagnostic: "+state+"\nResumed activity metadata: "+activity+"\n");
            }catch(Throwable d){evidence.putString("stream","YOUTUBE diagnostic unavailable: "+d.getClass().getSimpleName()+"\n");}
            sendStatus(0,evidence);
            result.putString("stream","YOUTUBE DEMO FAILED: "+t+"\n");finish(0,result);
        }finally{try{main(()->{JoyControls.launchTraceObserver=null;JoyControls.launchWindowPackageObserver=null;return null;});}catch(Exception ignored){}}

    }
    private void runDictationUi(){
        Bundle result=new Bundle();
        try{
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            Activity activity=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("dictation UI focused",activity::hasWindowFocus);
            main(()->{MainActivity.manualEngines=fake;return null;});
            clickText("Dictate source (plain text only • no tool dispatch)");
            Field sourceField=MainActivity.class.getDeclaredField("sourceTranscriptBox");sourceField.setAccessible(true);
            EditText source=(EditText)sourceField.get(activity);
            Field englishField=MainActivity.class.getDeclaredField("englishOutputBox");englishField.setAccessible(true);
            EditText english=(EditText)englishField.get(activity);
            Field cancelField=MainActivity.class.getDeclaredField("cancelDictationButton");cancelField.setAccessible(true);
            android.widget.Button cancel=(android.widget.Button)cancelField.get(activity);
            check("raw editable nonpersistent UI, no English output",main(()->source.isShown()&&!source.isSaveEnabled()&&source.isEnabled()&&!english.isShown()));
            Field offlineField=MainActivity.class.getDeclaredField("offlineOnly");offlineField.setAccessible(true);
            main(()->{((android.widget.Switch)offlineField.get(activity)).setChecked(false);return null;});
            String[] samples={"  தமிழ் உரை  ","meetingக்கு 10 மணிக்கு வருவேன்","I am coming from Veppur.  ","Buddy, go to YouTube"};
            for(String sample:samples){
                clickText("🎙 Speak to Buddy");clickText("Listen");
                waitFor("manual synthetic recognizer and focused dictation UI",()->fake.active&&activity.hasWindowFocus());
                main(()->{Bundle b=new Bundle();b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,new ArrayList<>(Collections.singletonList("partial should not appear")));fake.listener.onPartialResults(b);return null;});
                check("partial does not replace source",main(()->!source.getText().toString().contains("partial should not appear")));
                inject(sample);
                waitFor("raw final exact",()->sample.equals(source.getText().toString())&&!fake.active);
                check("exact final displayed, no implicit translation",main(()->sample.equals(source.getText().toString())&&!english.isShown()&&activity.hasWindowFocus()&&BuddyListenService.instance==null));
            }
            main(()->{source.append(" edited");return null;});
            String accepted=main(()->source.getText().toString());
            check("source editable",accepted.endsWith(" edited"));
            clickText("🎙 Speak to Buddy");clickText("Listen");waitFor("manual ready to cancel",()->fake.active&&activity.hasWindowFocus());
            RecognitionListener stale=main(()->fake.listener);
            main(()->{cancel.performClick();FakeEngines.deliver(stale,"late result");return null;});
            check("cancel invalidates late callback without overwriting source",main(()->accepted.equals(source.getText().toString())&&!fake.active));
            clickText("🎙 Speak to Buddy");clickText("Listen");waitFor("manual ready for blocked fixture",()->fake.active&&activity.hasWindowFocus());
            inject("OTP 123456");
            check("credential fixture rejected, last accepted unchanged",main(()->accepted.equals(source.getText().toString())&&!fake.active));
            clickText("🎙 Speak to Buddy");clickText("Listen");waitFor("manual ready before background",()->fake.active&&activity.hasWindowFocus());
            RecognitionListener background=main(()->fake.listener);
            shell("input keyevent KEYCODE_HOME");
            waitFor("manual released on activity pause",()->!fake.active);
            main(()->{FakeEngines.deliver(background,"late background result");return null;});
            check("background callback stale, no private output",main(()->accepted.equals(source.getText().toString())&&!fake.active));
            shell("am start -W -n "+getTargetContext().getPackageName()+"/com.vijay.joyride.MainActivity");
            waitFor("returned original dictation activity",activity::hasWindowFocus);
            clickText("🎙 Speak to Buddy");clickText("Listen");waitFor("manual ready before recreation",()->fake.active&&activity.hasWindowFocus());
            RecognitionListener rotation=main(()->fake.listener);
            Instrumentation.ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            Activity recreated;
            try{
                main(()->{activity.recreate();return null;});
                recreated=waitForMonitorWithTimeout(monitor,12000);
            }finally{removeMonitor(monitor);}
            if(recreated==null||recreated==activity)throw new AssertionError("Recreated activity not observed");
            waitFor("old activity destroyed, new focused and recognizer released",()->activity.isDestroyed()&&recreated.hasWindowFocus()&&!fake.active);
            EditText recreatedSource=(EditText)sourceField.get(recreated);
            main(()->{FakeEngines.deliver(rotation,"late recreation result");return null;});
            check("recreation cancels and does not restore raw transcript",main(()->recreatedSource.getText().length()==0&&!fake.active));
            result.putString("stream","DICTATION UI PASSED: "+passed+" (actual editable UI, injected final text, not ASR)\n");finish(-1,result);
        }catch(Throwable t){result.putString("stream","DICTATION UI FAILED: "+t+"\n");finish(0,result);}
        finally{try{main(()->{MainActivity.manualEngines=BuddyListenService.ANDROID_ENGINES;return null;});}catch(Exception ignored){}}
    }
    private void clickVisibleReview(String label)throws Exception{
        for(int i=0;i<24;i++){
            AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            if(root!=null){
                for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(label)){
                    if(label.equals(String.valueOf(n.getText()))&&n.isVisibleToUser()&&n.isEnabled()&&n.isClickable()&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK))return;
                }
                android.graphics.Rect b=new android.graphics.Rect();root.getBoundsInScreen(b);
                if(!b.isEmpty()){
                    int x=b.left+b.width()/4;
                    int y1=b.top+b.height()*3/4,y2=b.top+b.height()/4;
                    if(i>=12){int t=y1;y1=y2;y2=t;}
                    shell("input swipe "+x+" "+y1+" "+x+" "+y2+" 250");
                }
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Visible review control missing: "+label);
    }
    private View overlayView()throws Exception{
        Field f=JoyControls.class.getDeclaredField("overlay");f.setAccessible(true);return (View)f.get(JoyControls.instance);
    }
    private int[] cursorCenter()throws Exception{
        int[] xy=overlayPosition();View v=overlayView();return new int[]{xy[0]+v.getWidth()/2,xy[1]+v.getHeight()/2};
    }
    private void tapCursor()throws Exception{
        int[] center=main(this::cursorCenter);shell("input tap "+center[0]+" "+center[1]);
    }
    private android.graphics.Rect fixtureBounds(String label){
        AccessibilityNodeInfo root=JoyControls.instance.getRootInActiveWindow();
        if(root==null)return null;
        for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(label)){
            if(label.equals(String.valueOf(n.getText()))&&n.isVisibleToUser()&&n.isEnabled()&&n.isClickable()){
                android.graphics.Rect b=new android.graphics.Rect();n.getBoundsInScreen(b);return b;
            }
        }
        return null;
    }
    private String engineStatus(){
        AccessibilityNodeInfo root=JoyControls.instance.getRootInActiveWindow();
        if(root!=null)for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText("Engine ")){
            String t=String.valueOf(n.getText());if(t.startsWith("Engine "))return t;
        }
        return "";
    }
    private long frameHead(){
        String s=engineStatus();int i=s.lastIndexOf(" | frames ");
        return i<0?-1:Long.parseLong(s.substring(i+10));
    }
    private String playbackInstance(){
        AccessibilityNodeInfo root=JoyControls.instance.getRootInActiveWindow();
        if(root==null)return "";
        for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText("Engine")){
            String desc=String.valueOf(node.getContentDescription());
            if(desc.startsWith("Synthetic playback instance "))return desc;
        }
        return "";
    }
    private android.widget.LinearLayout inPlacePanel()throws Exception{
        Field field=JoyControls.class.getDeclaredField("reviewPanel");field.setAccessible(true);
        return (android.widget.LinearLayout)field.get(JoyControls.instance);
    }
    private View inPlaceButton(String label)throws Exception{
        android.widget.LinearLayout panel=inPlacePanel();
        if(panel==null||!panel.isShown())return null;
        for(int i=0;i<panel.getChildCount();i++){
            View child=panel.getChildAt(i);
            if(child instanceof android.widget.Button button&&label.contentEquals(button.getText())&&button.isShown()&&button.isEnabled())return button;
        }
        return null;
    }
    private void tapInPlaceButton(String label)throws Exception{
        // Resolve only this attached visible review overlay. A disappearing panel
        // must fail by node identity, never forward a physical coordinate to the app below.
        final int panelId=main(()->{
            View panel=inPlacePanel(),button=inPlaceButton(label);
            if(panel==null||button==null||!panel.isAttachedToWindow()||!button.isAttachedToWindow())throw new AssertionError("Visible attached review button missing");
            AccessibilityNodeInfo local=panel.createAccessibilityNodeInfo();
            if(local==null)throw new AssertionError("Review panel node unavailable");
            try{return local.getWindowId();}finally{local.recycle();}
        });
        if(!ReviewReturnDraft.knownWindow(panelId))throw new AssertionError("Undefined review overlay window");
        AccessibilityNodeInfo exact=null;
        for(android.view.accessibility.AccessibilityWindowInfo window:ui.getWindows()){
            if(window.getId()!=panelId||window.getType()!=android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY)continue;
            AccessibilityNodeInfo root=window.getRoot();
            if(root==null||root.getWindowId()!=panelId||!NEW.contentEquals(root.getPackageName()==null?"":root.getPackageName()))continue;
            for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(label)){
                if(node.getWindowId()!=panelId||!NEW.contentEquals(node.getPackageName()==null?"":node.getPackageName())||
                    !label.contentEquals(node.getText()==null?"":node.getText())||!node.isVisibleToUser()||!node.isEnabled()||!node.isClickable()||
                    !node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK))continue;
                if(exact!=null)throw new AssertionError("Ambiguous review button in exact overlay");
                exact=node;
            }
        }
        if(exact==null||!exact.performAction(AccessibilityNodeInfo.ACTION_CLICK))throw new AssertionError("Exact review overlay ACTION_CLICK refused: "+label);
        Bundle evidence=new Bundle();evidence.putString("stream","PANEL NODE ACTION accepted: "+label+" overlayWindowId="+panelId+" (not coordinate touch)\n");sendStatus(0,evidence);
    }
    private void beginPlaybackReview(Activity activity,String label)throws Exception{
        tapCursor();clickText("Listen");
        waitFor("manual speech engine ready",()->fake.active&&activity.hasWindowFocus());
        inject("click: "+label);
        waitFor("actual one-action review",()->BuddyTaskStatus.current().phase()==BuddyTaskStatus.Phase.REVIEW);
    }
    private void returnPlaybackReview(String pkg)throws Exception{
        clickVisibleReview("Approve one action and return to app");
        clickText("Return for review");
        waitFor("actual review visible on original app; no grant",()->pkg.equals(foreground())&&inPlaceButton("Approve here (no action yet)")!=null&&Session.pending==null&&!Session.fresh());
    }
    private void runPlaybackDemo(){
        Bundle result=new Bundle();
        final String pkg="org.buddy.fixture.playback";
        final ArrayDeque<String> transitions=new ArrayDeque<>();
        final ArrayDeque<String> panelStateEvidence=new ArrayDeque<>();
        final java.util.function.Consumer<String> record=(value)->{
            if(transitions.size()>=80)transitions.removeFirst();
            transitions.addLast(SystemClock.elapsedRealtime()+" "+value);
        };
        try{
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            Activity activity=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("Buddy command activity focused",activity::hasWindowFocus);
            rebindAccessibility();
            main(()->{
                JoyControls.launchTraceObserver=t->record.accept("trace="+t+" pending="+(Session.pending!=null)+" capture="+Session.fresh());
                JoyControls.launchWindowPackageObserver=p->record.accept("event="+p+" pending="+(Session.pending!=null));
                JoyControls.reviewPanelEventObserver=info->{
                    record.accept(info);
                    if(info.contains("type=32 ")&&panelStateEvidence.size()<24)panelStateEvidence.addLast(info);
                };
                return null;
            });
            main(()->{MainActivity.manualEngines=fake;return null;});
            Field offlineField=MainActivity.class.getDeclaredField("offlineOnly");offlineField.setAccessible(true);
            main(()->{((android.widget.Switch)offlineField.get(activity)).setChecked(false);return null;});
            Field keyField=MainActivity.class.getDeclaredField("key");keyField.setAccessible(true);
            check("no external AI key configured",main(()->((EditText)keyField.get(activity)).getText().length()==0));
            shell("am start -W -n "+pkg+"/org.buddy.fixture.PlaybackActivity");
            waitFor("local test audio fixture foreground",()->pkg.equals(foreground())&&visible()&&engineStatus().startsWith("Engine EMPTY | accepted 0"));
            final String playbackInstance=main(this::playbackInstance);
            if(playbackInstance.isEmpty())throw new AssertionError("Fixture instance identity missing");
            // Negative-path reviews are real UI interactions. No fixture operation may execute.
            beginPlaybackReview(activity,"Prepare clip");returnPlaybackReview(pkg);
            tapInPlaceButton("Cancel review");
            waitFor("explicit cancel removed review",()->inPlacePanel()==null&&Session.pending==null&&!Session.fresh()&&BuddyTaskStatus.current().phase()==BuddyTaskStatus.Phase.IDLE);
            check("explicit cancel left engine unchanged",main(()->engineStatus().startsWith("Engine EMPTY | accepted 0")&&playbackInstance.equals(playbackInstance())));
            for(String interrupt:new String[]{BANK,EXTRA}){
                beginPlaybackReview(activity,"Prepare clip");returnPlaybackReview(pkg);
                final View staleApprove=main(()->inPlaceButton("Approve here (no action yet)"));
                openFixture(interrupt);
                waitFor("protected/unrelated transition removed review",()->inPlacePanel()==null&&Session.pending==null&&!Session.fresh());
                // A stale detached button callback must not re-create any permission.
                main(()->{staleApprove.performClick();return null;});
                shell("am start -W --activity-reorder-to-front -n "+pkg+"/org.buddy.fixture.PlaybackActivity");
                waitFor("original fixture safe again",()->pkg.equals(foreground())&&visible());
                check("interrupted review has no replay on original fixture "+interrupt,main(()->inPlacePanel()==null&&Session.pending==null&&!Session.fresh()&&engineStatus().startsWith("Engine EMPTY | accepted 0")&&playbackInstance.equals(playbackInstance())));
            }
            String[] labels={"Prepare clip","Play clip","Pause clip","Resume clip","Stop clip"};
            String[] states={"READY","PLAYING","PAUSED","RESUMED","STOPPED"};
            int[] androidStates={1,3,2,3,1};
            for(int step=0;step<labels.length;step++){
                final int ordinal=step+1;final String label=labels[step],state=states[step];
                final String prefix="Engine "+state+" | accepted "+ordinal+" | state "+androidStates[step]+" | frames ";
                android.graphics.Rect target=main(()->fixtureBounds(label));
                if(target==null||target.isEmpty())throw new AssertionError("Fixture control not visible: "+label);
                beginPlaybackReview(activity,label); // real UI capture and injected final, never direct action injection
                check(label+" proposal did not execute",main(()->!pkg.equals(foreground())&&Session.pending==null));
                main(()->{transitions.clear();record.accept("review start label="+label+" capture="+Session.fresh());return null;});
                returnPlaybackReview(pkg);
                check(label+" returned inert, actual in-place approval visible, engine unchanged",main(()->Session.pending==null&&!Session.fresh()&&engineStatus().contains(" | accepted "+(ordinal-1)+" | ")));
                tapInPlaceButton("Approve here (no action yet)");
                waitFor("fresh explicit approval in exact fixture with one pending action",()->pkg.equals(foreground())&&Session.pending!=null&&Session.pending.target.equals(label)&&Session.fresh()&&inPlacePanel()==null);
                check(label+" fixture count unchanged before final cursor tap",main(()->engineStatus().contains(" | accepted "+(ordinal-1)+" | ")));
                final int[] origin=main(this::cursorCenter);
                long tapAt=SystemClock.elapsedRealtime();
                tapCursor(); // exact actual approved action click
                int min=main(()->Math.round(6*getTargetContext().getResources().getDisplayMetrics().density));
                waitFor(label+" cursor actually moved",()->{int[] now=cursorCenter();return visible()&&Math.abs(now[0]-origin[0])+Math.abs(now[1]-origin[1])>=min;});
                int[] moved=main(this::cursorCenter);
                check(label+" visible overlay travel measured",Math.abs(moved[0]-origin[0])+Math.abs(moved[1]-origin[1])>=min);
                waitFor(label+" Android click accepted and independent engine state",()->pkg.equals(foreground())&&BuddyTaskStatus.current().phase()==BuddyTaskStatus.Phase.UI_ACTION_ACCEPTED&&engineStatus().startsWith(prefix));
                final int[] center=main(this::cursorCenter);
                int tolerance=main(()->Math.round(25*getTargetContext().getResources().getDisplayMetrics().density));
                check(label+" actual target proximity and visible acceptance status",main(()->Math.abs(center[0]-target.centerX())<=tolerance&&Math.abs(center[1]-target.centerY())<=tolerance&&faceDescription().equals("Control accepted by Android; check result.")&&visible()));
                Bundle metrics=new Bundle();metrics.putString("stream","PLAYBACK STEP "+ordinal+" "+label+" origin="+Arrays.toString(origin)+" moved="+Arrays.toString(moved)+" final="+Arrays.toString(center)+" target="+target.toShortString()+" engine="+main(this::engineStatus)+" tapToObservedMs="+(SystemClock.elapsedRealtime()-tapAt)+" buddyPssKiB="+android.os.Debug.getPss()+"\n");sendStatus(0,metrics);
                if(step==1||step==3){
                    long before=main(this::frameHead);Thread.sleep(400);long after=main(this::frameHead);
                    check(label+" actual playback head advanced",before>=0&&after>before);
                }else if(step==2||step==4){
                    Thread.sleep(350);long before=main(this::frameHead);Thread.sleep(400);long after=main(this::frameHead);
                    check(label+" actual playback head does not advance",before>=0&&after==before);
                }else check(label+" independent Android engine state",main(()->engineStatus().startsWith(prefix)));
                check(label+" exactly one accepted operation; no pending replay",main(()->engineStatus().startsWith(prefix)&&Session.pending==null));
                Thread.sleep(450);
            }
            Thread.sleep(1000);
            check("five independent accepted operations, audio stopped, no listener or replay",main(()->engineStatus().startsWith("Engine STOPPED | accepted 5 | state 1")&&playbackInstance.equals(playbackInstance())&&Session.pending==null&&!fake.active&&BuddyListenService.instance==null));
            Bundle evidence=new Bundle();
            evidence.putString("stream","PANEL WINDOW STATE EVIDENCE (synthetic fixture): "+String.join("\n",panelStateEvidence)+"\n");
            sendStatus(0,evidence);
            result.putString("stream","PLAYBACK DEMO PASSED: "+passed+" (five approved clicks, actual AudioTrack fixture and cursor, injected transcript; not ASR or third-party music)\n");finish(-1,result);
        }catch(Throwable t){
            try{
                String snapshot=main(()->"foreground="+foreground()+" pending="+(Session.pending!=null)+" capture="+Session.fresh()+" phase="+BuddyTaskStatus.current().phase()+" engine="+(pkg.equals(foreground())?engineStatus():"not fixture")+"\n"+String.join("\n",transitions));
                Bundle diagnostics=new Bundle();diagnostics.putString("stream","PLAYBACK FAILURE DIAGNOSTICS: "+snapshot+"\n");sendStatus(0,diagnostics);
            }catch(Throwable diagnosticFailure){Bundle diagnostic=new Bundle();diagnostic.putString("stream","PLAYBACK FAILURE DIAGNOSTIC ERROR: "+diagnosticFailure+"\n");sendStatus(0,diagnostic);}
            result.putString("stream","PLAYBACK DEMO FAILED: "+t+"\n");finish(0,result);
        }
        finally{try{main(()->{JoyControls.launchTraceObserver=null;JoyControls.launchWindowPackageObserver=null;JoyControls.reviewPanelEventObserver=null;MainActivity.manualEngines=BuddyListenService.ANDROID_ENGINES;return null;});}catch(Exception ignored){}}
    }
    private boolean documentsUi(){
        AccessibilityNodeInfo root=ui.getRootInActiveWindow();
        String pkg=root==null?"":String.valueOf(root.getPackageName());
        return pkg.equals("com.android.documentsui")||pkg.equals("com.google.android.documentsui");
    }
    private AccessibilityNodeInfo audioPickerNode(AccessibilityNodeInfo root,String label){
        if(root==null)return null;
        if(root.isVisibleToUser()&&(label.equals(String.valueOf(root.getText()))||label.equals(String.valueOf(root.getContentDescription()))))return root;
        for(int j=0;j<root.getChildCount();j++){AccessibilityNodeInfo hit=audioPickerNode(root.getChild(j),label);if(hit!=null)return hit;}
        return null;
    }
    private boolean pickerClick(String label){
        for(AccessibilityNodeInfo n=audioPickerNode(ui.getRootInActiveWindow(),label);n!=null;n=n.getParent()){
            // Actual API30 evidence: file holder advertises ACTION_CLICK from
            // RecyclerView accessibility delegate while isClickable() is false.
            // Honor the real advertised interaction instead of ignoring it.
            if(n.isEnabled()&&n.isVisibleToUser()&&n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)){
                Bundle diag=new Bundle();diag.putString("stream","PICKER advertised ACTION_CLICK for "+label+" on "+n.getClassName()+" clickable="+n.isClickable()+"\n");sendStatus(0,diag);
                if(n.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true;
            }
        }
        return false;
    }
    private void describeLocalAudioUi(AccessibilityNodeInfo node,StringBuilder out,int depth){
        if(node==null||depth>24||out.length()>16000)return;
        if(node.isVisibleToUser()){
            android.graphics.Rect b=new android.graphics.Rect();node.getBoundsInScreen(b);
            out.append("UI depth=").append(depth).append(" pkg=").append(node.getPackageName()).append(" type=").append(node.getClassName())
                .append(" text=").append(node.getText()).append(" desc=").append(node.getContentDescription()).append(" enabled=").append(node.isEnabled())
                .append(" clickable=").append(node.isClickable()).append(" bounds=").append(b).append('\n');
        }
        for(int j=0;j<node.getChildCount()&&out.length()<16000;j++)describeLocalAudioUi(node.getChild(j),out,depth+1);
    }
    private void chooseAudio(String filename)throws Exception{
        clickVisibleReview("Select local audio (SAF)");
        waitFor("actual audio DocumentsUI",this::documentsUi);
        if(audioPickerNode(ui.getRootInActiveWindow(),filename)==null){
            if(!pickerClick("Downloads")){
                boolean opened=false;
                for(String desc:new String[]{"Show roots","Open navigation drawer","Show navigation drawer","Open drawer"})if(pickerClick(desc)){opened=true;break;}
                if(!opened)throw new AssertionError("Downloads navigation unavailable");
                waitFor("Downloads root displayed",()->audioPickerNode(ui.getRootInActiveWindow(),"Downloads")!=null);
                if(!pickerClick("Downloads"))throw new AssertionError("Could not open Downloads");
            }
        }
        // Wait for actual loaded content before touching any toolbar control;
        // previous conditional skipped list toggle during initial async load.
        waitFor("real local audio document visible",()->audioPickerNode(ui.getRootInActiveWindow(),filename)!=null);
        // Start with the exact document holder's real advertised action in its
        // current layout; grid/list are both valid, no guessed coordinates.

        // Real picker result and MainActivity URI/name/MIME checks remain mandatory.
        AccessibilityNodeInfo exact=audioPickerNode(ui.getRootInActiveWindow(),filename);
        if(exact==null||!exact.isEnabled()||!documentsUi())throw new AssertionError("Exact audio document unavailable or disabled: "+filename);
        if(!pickerClick(filename))throw new AssertionError("Exact document holder advertised action did not accept: "+filename);
        waitFor("real picker returned after selecting "+filename,()->!documentsUi());
    }
    private LocalAudioController localController(Activity a)throws Exception{
        Field f=MainActivity.class.getDeclaredField("localAudio");f.setAccessible(true);return (LocalAudioController)f.get(a);
    }
    private android.media.MediaPlayer localEngine(Activity a)throws Exception{
        Field f=LocalAudioController.class.getDeclaredField("player");f.setAccessible(true);return (android.media.MediaPlayer)f.get(localController(a));
    }
    private boolean audioState(Activity a,LocalAudioController.State state)throws Exception{return localController(a).snapshot().state()==state;}
    private void typeLocalAudio(Activity activity,String command)throws Exception{
        Field f=MainActivity.class.getDeclaredField("prompt");f.setAccessible(true);EditText input=(EditText)f.get(activity);
        main(()->{input.requestRectangleOnScreen(new android.graphics.Rect(0,0,input.getWidth(),input.getHeight()),true);return null;});
        waitFor("actual visible command input",()->{android.graphics.Rect rect=new android.graphics.Rect();return input.isShown()&&input.getGlobalVisibleRect(rect)&&!rect.isEmpty();});
        boolean typed=main(()->{Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,command);return input.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)&&input.getText().toString().equals(command);});
        if(!typed)throw new AssertionError("Command field did not accept typed text");
        clickVisibleReview("Send");
    }
    private void requireIndependentNativeProgress(Activity a,String label)throws Exception{
        // MediaPlayer position is an asynchronous native readback. A single
        // 450ms sleep failed on loaded API30 despite production having sampled
        // true/3 -> true/461. Require a fresh, strictly advancing independent
        // position while continuously playing, with bounded real polling.
        long before=main(()->{android.media.MediaPlayer p=localEngine(a);if(p==null||!p.isPlaying())throw new AssertionError(label+" not playing at first read");return (long)p.getCurrentPosition();});
        long start=SystemClock.elapsedRealtime(),limit=start+3000;
        List<Long> observations=new ArrayList<>();observations.add(before);
        boolean advanced=false;
        do{
            Thread.sleep(450);
            long pos=main(()->{android.media.MediaPlayer p=localEngine(a);if(p==null||!p.isPlaying())throw new AssertionError(label+" native engine stopped");return (long)p.getCurrentPosition();});
            observations.add(pos);
            if(pos<before)throw new AssertionError(label+" playback position regressed: "+observations);
            if(pos>before){advanced=true;break;}
        }while(SystemClock.elapsedRealtime()<limit);
        Bundle evidence=new Bundle();evidence.putString("stream","NATIVE READBACK "+label+" positionsMs="+observations+" elapsedMs="+(SystemClock.elapsedRealtime()-start)+"\n");sendStatus(0,evidence);
        check(label,advanced&&before>=0);
    }
    private void selectAndConsent(Activity a)throws Exception{
        chooseAudio("b29_original_tone.wav");
        waitFor("picker selection and no autoplay",()->a.hasWindowFocus()&&audioState(a,LocalAudioController.State.SELECTED));
        clickVisibleReview("Allow this selected file for this foreground session (10 min max; no autoplay)");
        waitFor("native prepared and not playing",()->audioState(a,LocalAudioController.State.READY)&&localEngine(a)!=null&&!localEngine(a).isPlaying());
    }
    private void runLocalAudioUi(){
        Bundle result=new Bundle();
        try{
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            Activity a=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("actual Buddy activity focused",a::hasWindowFocus);
            Field keyField=MainActivity.class.getDeclaredField("key");keyField.setAccessible(true);
            check("no external AI key for local audio",main(()->((EditText)keyField.get(a)).getText().length()==0));
            // Separate test-only engine adapter; use the existing manual on-device path. Never actual ASR.
            main(()->{MainActivity.manualEngines=new BuddyListenService.EngineFactory(){
                public boolean offlineAvailable(Context c){return true;}
                public boolean systemAvailable(Context c){return false;}
                public BuddyListenService.Engine create(Context c,boolean offline){if(!offline)throw new AssertionError("Expected explicit offline manual mode");return fake.create(c,false);}
            };Field f=MainActivity.class.getDeclaredField("offlineOnly");f.setAccessible(true);((android.widget.Switch)f.get(a)).setChecked(true);return null;});
            clickVisibleReview("Select local audio (SAF)");waitFor("DocumentsUI audio picker",this::documentsUi);shell("input keyevent KEYCODE_BACK");
            waitFor("cancelled picker returns",a::hasWindowFocus);
            check("actual picker cancel retained no engine or consent",main(()->localEngine(a)==null&&!localController(a).snapshot().consent()));
            chooseAudio("b29_original_tone.wav");
            waitFor("selected file in UI",()->a.hasWindowFocus()&&audioState(a,LocalAudioController.State.SELECTED));
            check("actual local picker selection did not prepare or autoplay",main(()->localEngine(a)==null&&!localController(a).snapshot().consent()));
            check("exact provider-returned selected display name",main(()->"b29_original_tone.wav".equals(localController(a).snapshot().name())));
            clickVisibleReview("Play local audio");
            check("play denied before consent",main(()->localEngine(a)==null&&audioState(a,LocalAudioController.State.SELECTED)));
            clickVisibleReview("Allow this selected file for this foreground session (10 min max; no autoplay)");
            waitFor("real native prepared",()->audioState(a,LocalAudioController.State.READY)&&localEngine(a)!=null&&!localEngine(a).isPlaying());
            check("consent prepares only and engine not playing",true);
            typeLocalAudio(a,"பாட்டு போடு");
            waitFor("Tamil typed play observed",()->audioState(a,LocalAudioController.State.PLAYING)&&localEngine(a).isPlaying());
            requireIndependentNativeProgress(a,"Tamil typed play advanced native position");
            clickVisibleReview("Pause local audio");waitFor("pause button observed",()->audioState(a,LocalAudioController.State.PAUSED)&&!localEngine(a).isPlaying());
            long paused=main(()->(long)localEngine(a).getCurrentPosition());Thread.sleep(450);
            long pausedAfter=main(()->{if(localEngine(a).isPlaying())throw new AssertionError("Pause still playing");return (long)localEngine(a).getCurrentPosition();});
            Bundle pauseEvidence=new Bundle();pauseEvidence.putString("stream","NATIVE READBACK paused positionMs="+paused+" -> "+pausedAfter+"\n");sendStatus(0,pauseEvidence);
            check("pause actual position stable",paused>=0&&pausedAfter==paused);
            clickVisibleReview("🎙 Speak to Buddy");waitFor("manual injected recognizer active",()->fake.active&&a.hasWindowFocus());
            inject("தொடரு");
            waitFor("injected final resume observed",()->audioState(a,LocalAudioController.State.PLAYING)&&localEngine(a).isPlaying());
            requireIndependentNativeProgress(a,"injected Tamil final resume advanced actual engine");
            typeLocalAudio(a,"niruthu");
            waitFor("actual stop released player",()->audioState(a,LocalAudioController.State.RELEASED)&&localEngine(a)==null);
            check("stop real nonplaying unchanged readbacks before release",main(()->{LocalAudioController.Snapshot s=localController(a).snapshot();return !s.consent()&&!s.enginePresent()&&s.first()!=null&&s.last()!=null&&!s.first().playing()&&!s.last().playing()&&s.first().positionMs()==s.last().positionMs();}));
            clickVisibleReview("Play local audio");check("stop clears selection; no replay",main(()->localEngine(a)==null&&!localController(a).snapshot().consent()));
            selectAndConsent(a);clickVisibleReview("Allow this selected file for this foreground session (10 min max; no autoplay)");
            check("revoking prepared consent releases engine",main(()->localEngine(a)==null&&audioState(a,LocalAudioController.State.RELEASED)));
            selectAndConsent(a);clickVisibleReview("Play local audio");waitFor("playing before mode change",()->audioState(a,LocalAudioController.State.PLAYING));
            clickVisibleReview("Dictate source (plain text only • no tool dispatch)");
            check("real mode switch releases player and clears selection",main(()->localEngine(a)==null&&!localController(a).snapshot().consent()));
            clickVisibleReview("Command (local actions / wake)");
            selectAndConsent(a);clickVisibleReview("Play local audio");waitFor("playing before home",()->audioState(a,LocalAudioController.State.PLAYING));
            shell("input keyevent KEYCODE_HOME");waitFor("home releases native engine",()->localEngine(a)==null&&!a.hasWindowFocus());
            check("actual home transition releases and clears consent",main(()->audioState(a,LocalAudioController.State.RELEASED)&&!localController(a).snapshot().consent()));
            shell("am start -W -n "+NEW+"/com.vijay.joyride.MainActivity");waitFor("Buddy foreground returned",a::hasWindowFocus);
            check("home return does not restart or replay audio",main(()->localEngine(a)==null));
            chooseAudio("b29_bad.wav");waitFor("corrupt file selected",()->a.hasWindowFocus()&&audioState(a,LocalAudioController.State.SELECTED));
            clickVisibleReview("Allow this selected file for this foreground session (10 min max; no autoplay)");
            waitFor("corrupt native file refused",()->audioState(a,LocalAudioController.State.ERROR)&&localEngine(a)==null);
            check("corrupt selected file releases without fake success",main(()->!localController(a).snapshot().consent()));
            selectAndConsent(a);clickVisibleReview("Play local audio");waitFor("playing before screen off",()->audioState(a,LocalAudioController.State.PLAYING));
            shell("input keyevent 26");waitFor("screen off releases player",()->localEngine(a)==null);
            check("real screen-off cancellation releases engine",main(()->audioState(a,LocalAudioController.State.RELEASED)&&!localController(a).snapshot().consent()));
            shell("input keyevent 224");shell("input keyevent 82");
            result.putString("stream","LOCAL AUDIO UI PASSED: "+passed+" (real SAF Downloads, actual MediaPlayer, typed and injected final, not ASR)\n");finish(-1,result);
        }catch(Throwable t){
            StringBuilder uiReport=new StringBuilder();
            try{describeLocalAudioUi(ui.getRootInActiveWindow(),uiReport,0);
                if(documentsUi()){
                    android.graphics.Bitmap bitmap=ui.takeScreenshot();
                    if(bitmap!=null)try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(getTargetContext().getCacheDir(),"b29-picker-failure.png"))){
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
                    }finally{bitmap.recycle();}
                }
            }catch(Throwable diagnostic){uiReport.append("UI diagnostic error: ").append(diagnostic);}
            result.putString("stream","LOCAL AUDIO UI FAILED: "+t+"\n"+uiReport+"\n");finish(0,result);
        }
        finally{try{main(()->{MainActivity.manualEngines=BuddyListenService.ANDROID_ENGINES;return null;});}catch(Exception ignored){}}
    }
    @Override public void onStart(){
        if(localAudioUi){runLocalAudioUi();return;}
        if(playbackDemo){runPlaybackDemo();return;}
        if(dictationUi){runDictationUi();return;}
        if(youtubeDemo){runYouTubeDemo();return;}
        if(nativeMedia){NativeMediaRegression.run(this);return;}
        if(safUi){SafUiRegression.run(this);return;}
        if(compatibility){runCompatibility();return;}
        Bundle result=new Bundle();
        try{scenario();result.putString("stream","SYNTHETIC REGRESSIONS PASSED: "+passed+" (not ASR, not physical)\n");finish(-1,result);}
        catch(Throwable t){result.putString("stream","SYNTHETIC REGRESSION FAILED: "+t+"\n");finish(0,result);}
    }
}


