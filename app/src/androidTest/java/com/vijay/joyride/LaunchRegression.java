package com.vijay.joyride;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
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
    private static final String NOTE="org.buddy.fixture.notebook", EXTRA="org.buddy.fixture.notebookextra", BANK="org.buddy.fixture.protectedwindow";
    private int passed;
    private UiAutomation ui;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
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
    private void openFixture(String pkg)throws Exception{
        shell("am start -W -n "+pkg+"/org.buddy.fixture.FixtureActivity");
        waitFor("foreground "+pkg,()->pkg.equals(foreground()));
    }
    private boolean visible()throws Exception{
        JoyControls c=JoyControls.instance;
        Field f=JoyControls.class.getDeclaredField("overlay");f.setAccessible(true);
        View v=(View)f.get(c);return v!=null&&v.isShown();
    }
    private void inject(String transcript)throws Exception{
        String cmd=WakeCommand.extract(transcript,false);
        if(cmd==null)throw new AssertionError("no wake");
        main(()->{JoyControls.instance.launchFromTranscript(cmd);return null;});
    }
    private void scenario()throws Exception{
        ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        Intent intent=new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivitySync(intent);
        waitFor("accessibility service connected",()->JoyControls.instance!=null);
        openFixture(EXTRA);
        waitFor("safe fixture and visible overlay",()->JoyControls.instance.voiceAllowed()&&visible());
        check("discovery exact preference",main(()->{
            List<AppLauncher.Entry> entries=AppLauncher.find(JoyControls.instance,"Sample Notebook");
            return entries.size()==1&&NOTE.equals(entries.get(0).packageName);
        }));
        check("shared partial label ambiguous",main(()->AppLauncher.find(JoyControls.instance,"Sample Note").size()==2));
        check("protected fixture cannot be resolved",main(()->AppLauncher.find(JoyControls.instance,"Sample Bank").isEmpty()));
        inject("Buddy Sample Notebook open பண்ணு");
        waitFor("injected launch observed",()->NOTE.equals(foreground()));
        check("injected transcript opened exact discovered package",true);
        Thread.sleep(2500);
        inject("Buddy open Sample Notebook Extra");
        waitFor("second injected launch observed",()->EXTRA.equals(foreground()));
        check("second exact app opened",true);
        Thread.sleep(2500);
        inject("Buddy open Sample Note");
        Thread.sleep(2500);
        check("ambiguous app did not change foreground",main(()->EXTRA.equals(foreground())));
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
        main(()->{
            JoyControls c=JoyControls.instance;
            Session.packageName=EXTRA;Session.capturedAt=SystemClock.elapsedRealtime();
            c.arm(new Session.Action("type","","NO REPLAY",EXTRA));
            return null;
        });
        openFixture(BANK);
        waitFor("protected cutoff",()->!JoyControls.instance.voiceAllowed()&&!visible()&&Session.pending==null&&!Session.fresh());
        check("externally switched protected fixture: overlay hidden, queued approval and context cleared",true);
        openFixture(EXTRA);
        waitFor("safe recovery",()->JoyControls.instance.voiceAllowed()&&visible());
        Thread.sleep(1000);
        check("no stale approval on safe exit",main(()->{
            AccessibilityNodeInfo r=JoyControls.instance.getRootInActiveWindow();
            AccessibilityNodeInfo field=r==null?null:r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            return Session.pending==null&&!Session.fresh()&&(field==null||!"NO REPLAY".equals(String.valueOf(field.getText())));
        }));
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{scenario();result.putString("stream","SYNTHETIC REGRESSIONS PASSED: "+passed+" (not ASR, not physical)\n");finish(-1,result);}
        catch(Throwable t){result.putString("stream","SYNTHETIC REGRESSION FAILED: "+t+"\n");finish(0,result);}
    }
}
