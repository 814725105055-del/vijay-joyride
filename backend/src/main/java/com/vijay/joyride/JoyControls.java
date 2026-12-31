package com.vijay.joyride;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

public final class JoyControls extends AccessibilityService {
    static JoyControls instance;
    // Instrumentation-only observer. Null in normal app; no production log/state retention.
    enum LaunchTrace { ACCEPT, REQUEST, NEUTRAL, TARGET_SEEN, VERIFY_OK, VERIFY_FAIL, RESULT_VISUAL, RESULT_EXPIRE, RESET_IDLE, NULL_EVENT_CUTOFF, PROTECTED_EVENT_CUTOFF, ACTIVE_ROOT_CUTOFF, CONTENT_CUTOFF, MOTION_CUTOFF, RECEIPT_CUTOFF, PROTECTED_ENTRY, TTS_SUBMIT, TTS_START, TTS_FINISH, TARGET_BLOCKED, REQUEST_REJECTED, RECEIPT_TIMEOUT, CREDENTIAL_MATCH, CREDENTIAL_SCAN_LIMIT, CREDENTIAL_NO_ROOT, REVIEW_BEGIN, REVIEW_INERT_CUTOFF, REVIEW_TIMEOUT_OR_UNSAFE, REVIEW_PANEL_VISIBLE, REVIEW_PANEL_EVENT_CUTOFF, REVIEW_RETURN_EVENT_CUTOFF, REVIEW_TARGET_REFUSED, REVIEW_APPROVAL_REFUSED, REVIEW_FRESH_ARMED, REVIEW_CANCEL }
    static java.util.function.Consumer<LaunchTrace> launchTraceObserver;
    static java.util.function.Consumer<String> launchWindowPackageObserver;
    // Synthetic instrumentation only; no production logging or content fields.
    static java.util.function.Consumer<String> reviewPanelEventObserver;
    private static void trace(LaunchTrace e){if(launchTraceObserver!=null)launchTraceObserver.accept(e);}
    private WindowManager wm;
    private BuddyFaceView overlay;
    private WindowManager.LayoutParams overlayParams;
    private android.animation.ValueAnimator travel;
    private boolean executing;
    private int workCount;
    private long workWindow;
    private long moodStamp;
    // A finite visual-only pulse around the user's chosen rest position.
    private int anchorX,anchorY;
    private boolean pointerDown,voiceMotionActive;
    private long motionStamp;
    private Runnable motionFrame;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean paused;
    private android.speech.tts.TextToSpeech statusTts;
    private boolean statusReady;
    private String pendingSpeech;
    private final WhatsAppFlow whatsapp=new WhatsAppFlow(this);
    private final InstagramFlow instagram=new InstagramFlow(this);
    private long voiceQuietUntil;
    private boolean checkingLaunch;
    private long launchSequence;
    // Observation-only receipt: created AFTER Android accepted a launch.
    // It cannot launch anything, read children, type, or invoke any UI action.
    private AppLauncher.Entry launchReceipt;
    private long receiptDeadline;
    private String receiptSource;
    // This latch is set from window events before touching any child nodes.
    private boolean protectedWindow=true;
    private long windowSequence;
    // Separate expiry handler survives neutral cutoff of all executable work.
    private final Handler reviewHandler=new Handler(Looper.getMainLooper());
    private ReviewReturnDraft reviewDraft;
    private LinearLayout reviewPanel;
    private long reviewPanelDeadline;
    private int reviewTargetWindowId=-1;
    private final android.content.BroadcastReceiver reviewScreenOff=new android.content.BroadcastReceiver(){
        @Override public void onReceive(android.content.Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){++windowSequence;enterProtectedWindow();}
        }
    };
    private boolean reviewReceiverRegistered;
    private static final int MAX_PASSWORD_SCAN_NODES=500;
    private final OverlayStateTracker overlayTracker=new OverlayStateTracker();
    private boolean authorizedTaskCompleted;
    private BuddyToolRouter.ToolCall activeToolCall;
    private static OverlayStateTracker.VisualMood toVisualMood(BuddyFaceView.Mood m){
        return switch(m){
            case LISTEN -> OverlayStateTracker.VisualMood.LISTEN;
            case WORK -> OverlayStateTracker.VisualMood.WORK;
            case HAPPY -> OverlayStateTracker.VisualMood.HAPPY;
            case SAD -> OverlayStateTracker.VisualMood.SAD;
            case TIRED -> OverlayStateTracker.VisualMood.TIRED;
            case READY -> OverlayStateTracker.VisualMood.READY;
            default -> OverlayStateTracker.VisualMood.IDLE;
        };
    }
    private static BuddyToolRouter.AssistantState toAssistantState(BuddyFaceView.Mood m){
        return switch(m){
            case LISTEN -> BuddyToolRouter.AssistantState.LISTENING;
            case WORK -> BuddyToolRouter.AssistantState.THINKING;
            case HAPPY -> BuddyToolRouter.AssistantState.OBSERVED_SUCCESS;
            case SAD, TIRED -> BuddyToolRouter.AssistantState.ERROR_TIMEOUT;
            case READY -> BuddyToolRouter.AssistantState.ACTION_REQUESTED;
            default -> BuddyToolRouter.AssistantState.IDLE;
        };
    }
    void updateVoiceAmplitude(float rmsDb){
        if(overlay==null||paused||!speechAllowed()){clearVoiceAmplitude();return;}
        overlay.setAudioLevel(BuddyToolRouter.normalizeRmsLevel(rmsDb));
    }
    void clearVoiceAmplitude(){
        if(overlay!=null)overlay.setAudioLevel(0f);
    }
    private void hideOverlayImmediate(){
        if(overlay!=null)overlay.hideImmediately();
    }
    private boolean protectedPackage(String pkg){
        return pkg==null||pkg.isEmpty()||pkg.contains("permissioncontroller")||pkg.contains("packageinstaller")||SafetyGate.blockedApp(this,pkg,"")||SafetyGate.browser(this,pkg);
    }
    boolean voiceAllowed(){
        android.app.KeyguardManager kg=getSystemService(android.app.KeyguardManager.class);
        return !protectedWindow&&(kg==null||!kg.isDeviceLocked())&&!protectedPackage(rootPackage());
    }
    boolean speechAllowed(){return voiceAllowed()&&!passwordVisible();}
    boolean localAudioWindowAllowed(String expected){return expected!=null&&expected.equals(rootPackage())&&speechAllowed();}
    boolean voiceScreenAllowed(){return voiceAllowed()&&!blocked(rootPackage())&&!passwordVisible();}
    boolean voiceBusy(){return paused||executing||reviewDraft!=null||checkingLaunch||(whatsapp.active()||instagram.active())||SystemClock.elapsedRealtime()<voiceQuietUntil||!voiceAllowed()||(statusTts!=null&&statusTts.isSpeaking());}
    void voiceStatus(boolean ok,String message){
        voiceQuietUntil=SystemClock.elapsedRealtime()+350;
        authorizedTaskCompleted=ok;
        react(ok?BuddyFaceView.Mood.HAPPY:BuddyFaceView.Mood.SAD,message,2000);
        if(BuddyListenService.instance!=null)BuddyListenService.instance.status("Task "+(ok?"completed or submitted":"needs attention")+". Open Buddy for help.");
        if(voiceAllowed())toast(message);
        speakStatus("Mapla, "+message);
    }
    private void verifyLaunch(String pkg,String label,boolean login){
        checkingLaunch=true;long seq=++launchSequence;
        verifyLaunchPoll(seq,pkg,label,login,SystemClock.elapsedRealtime()+3500);
    }
    private void verifyLaunchPoll(long seq,String pkg,String label,boolean login,long deadline){
        if(seq!=launchSequence)return;
        if(!voiceAllowed()||paused){checkingLaunch=false;voiceStatus(false,"App launch interrupted or protected.");return;}
        if(pkg.equals(rootPackage())){checkingLaunch=false;voiceStatus(true,login?"Opened "+label+". If sign-in is needed, use the app or password manager yourself; tell me when you are ready.":"Opened "+label+".");return;}
        if(SystemClock.elapsedRealtime()>deadline){checkingLaunch=false;voiceStatus(false,"Launch requested but "+label+" is not verified on screen. Please check.");return;}
        handler.postDelayed(()->verifyLaunchPoll(seq,pkg,label,login,deadline),150);
    }
    boolean runScheduled(String name,String body){
        if(voiceBusy()||!voiceAllowed()||AppSafety.sensitiveText(name)||AppSafety.sensitiveText(body))return false;
        whatsapp.start(name,body);return true;
    }
    /** Final speech: narrow structured local skills or exact app launch, never arbitrary router. */
    void launchFromTranscript(String cmd){
        if(!speechAllowed()||paused||reviewDraft!=null||checkingLaunch)return;
        long seqPreview=launchSequence+1;
        BuddyToolRouter.ToolCall call=BuddyToolRouter.classifyCommand(
            cmd,"voice_"+seqPreview,seqPreview,authorizedTaskCompleted);
        if(call.tool==BuddyToolRouter.ToolName.REJECTED_PROTECTED){
            voiceLaunchStatus(false,"Banking and payments are excluded.");
            return;
        }
        if(call.tool==BuddyToolRouter.ToolName.RETURN_HOME){
            authorizedTaskCompleted=false;
            boolean ok=performGlobalAction(GLOBAL_ACTION_HOME);
            voiceLaunchStatus(ok,ok?"Returned home after completed task.":"Home navigation unavailable.");
            return;
        }
        if(call.tool==BuddyToolRouter.ToolName.ADD_NOTE||call.tool==BuddyToolRouter.ToolName.REQUIRES_CONFIRMATION){
            voiceLaunchStatus(false,call.reason);
            return;
        }
        BuddyLocalWork.Result local=BuddyLocalWork.run(cmd,new java.util.Date());
        if(local!=null){
            BuddyTaskStatus.local(local);
            if(BuddyListenService.instance!=null)BuddyListenService.instance.markDiagnostic(
                local.ok()?BuddyListenService.Diagnostic.LOCAL_COMPLETED:BuddyListenService.Diagnostic.REJECTED);
            voiceStatus(local.ok(),local.text());
            return;
        }
        String targetName=WakeCommand.explicitApp(cmd);
        if(targetName==null){
            voiceLaunchStatus(false,"Voice heard. Try open an exact app name, time, date, calculate 12 * 3, or Python help. Other tasks need review in Buddy.");
            return;
        }
        List<AppLauncher.Entry> matches=AppLauncher.findForVoice(this,targetName);
        if(matches.size()!=1){
            voiceLaunchStatus(false,"No unique exact app found. Say its full installed name. Nothing opened.");
            return;
        }
        AppLauncher.Entry target=matches.get(0);
        if(SafetyGate.screenBlocked(this,target.packageName)||PrivacyPolicy.credentials(target.label)||AppSafety.sensitiveText(target.label)){
            trace(LaunchTrace.TARGET_BLOCKED);
            voiceLaunchStatus(false,"Protected app excluded. Nothing opened.");
            return;
        }
        checkingLaunch=true;
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.WORKING,0,1);
        long seq=++launchSequence;
        trace(LaunchTrace.ACCEPT);
        activeToolCall=new BuddyToolRouter.ToolCall("launch_"+seq,seq,BuddyToolRouter.ToolName.OPEN_APP,target.packageName,false,"Explicit launch");
        reactVoice(BuddyFaceView.Mood.WORK,"Opening "+target.label,0);
        if(BuddyListenService.instance!=null){
            BuddyListenService.instance.markDiagnostic(BuddyListenService.Diagnostic.LAUNCH_ACCEPTED);
            BuddyListenService.instance.voiceStage("Opening "+target.label,false);
        }
        // Leave a visible WORK frame before launching. Recheck safety and the
        // cancellation generation before the actual Android activity request.
        handler.postDelayed(()->{
            if(seq!=launchSequence)return;
            if(!speechAllowed()||paused){
                hideOverlayImmediate();
                cancelVoiceWork();
                if(BuddyListenService.instance!=null)BuddyListenService.instance.cutoffForProtectedWindow();
                return;
            }
            final String source=rootPackage();
            if(source.isEmpty()||protectedPackage(source)||receiptDeviceUnsafe()){enterProtectedWindow();return;}
            if(!AppLauncher.open(this,target)){
                trace(LaunchTrace.REQUEST_REJECTED);
                activeToolCall=null;checkingLaunch=false;voiceLaunchStatus(false,"Android did not accept the app launch.");return;
            }
            if(BuddyListenService.instance!=null){
                BuddyListenService.instance.markDiagnostic(BuddyListenService.Diagnostic.LAUNCH_REQUESTED);
                BuddyListenService.instance.voiceStage("Launch requested • verifying foreground",false);
            }
            trace(LaunchTrace.REQUEST);
            launchReceipt=target;receiptSource=source;
            receiptDeadline=SystemClock.elapsedRealtime()+LaunchTransitionPolicy.PASSIVE_RECEIPT_MS;
            observeVoiceLaunch(target);
        },320);
    }
    /**
     * When Android is switching windows the accessibility root may temporarily
     * be absent. Close active mic/overlay capabilities immediately, but keep a
     * neutral in-flight launch from overwriting LAUNCH_REQUESTED or cancelling
     * unrelated user-scheduled reminders. Any protected/unknown event, timeout,
     * payment, credential, or Stop still executes full protected cutoff.
     */
    private void suspendLaunchObservation(){
        trace(LaunchTrace.NEUTRAL);
        AppLauncher.Entry receipt=launchReceipt;
        if(receipt==null){enterProtectedWindow();return;}
        long deadline=receiptDeadline;String source=receiptSource;
        BuddyToolRouter.ToolCall savedCall=activeToolCall;
        long savedSeq=launchSequence;
        LaunchTransitionPolicy.Outcome outcome=LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION;
        if(!protectedWindow){
            protectedWindow=true;
            hideOverlayImmediate();
            cancelActiveVoiceWork(LaunchTransitionPolicy.shouldCancelScheduledAlarm(outcome));
            launchSequence=savedSeq;
            activeToolCall=savedCall;
            launchReceipt=receipt;receiptDeadline=deadline;receiptSource=source;
            checkingLaunch=true;
            if(BuddyListenService.instance!=null)BuddyListenService.instance.suspendForLaunchTransition();
        }
        handler.postDelayed(()->observeVoiceLaunch(receipt),100);
    }
    private boolean receiptDeviceUnsafe(){
        android.app.KeyguardManager kg=getSystemService(android.app.KeyguardManager.class);
        android.os.PowerManager pm=getSystemService(android.os.PowerManager.class);
        return paused||(kg!=null&&kg.isDeviceLocked())||(pm!=null&&!pm.isInteractive());
    }
    private LaunchTransitionPolicy.Outcome checkReceiptSnapshot(AppLauncher.Entry receipt,String first){
        final LaunchTransitionPolicy.Outcome cutoff=LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF;
        if(launchReceipt!=receipt||receiptDeviceUnsafe()||LaunchTransitionPolicy.receiptExpired(SystemClock.elapsedRealtime(),receiptDeadline))return cutoff;
        if(!first.isEmpty()&&protectedPackage(first))return cutoff;
        AccessibilityNodeInfo root=getRootInActiveWindow();
        String now=root==null||root.getPackageName()==null?"":root.getPackageName().toString();
        LaunchTransitionPolicy.Outcome stage=LaunchTransitionPolicy.receiptSnapshot(receiptSource,receipt.packageName,first,now,(!now.isEmpty()&&protectedPackage(now))||receiptDeviceUnsafe());
        if(stage!=LaunchTransitionPolicy.Outcome.SAFE_SAME)return stage;
        // Only scan a known, equal, safe source/target root. Credential or scan-limit
        // cutoff overrides any later absence: do not retain the receipt in that case.
        if(passwordVisible(root))return cutoff;
        String finalPkg=rootPackage();
        return LaunchTransitionPolicy.receiptSnapshot(receiptSource,receipt.packageName,now,finalPkg,(!finalPkg.isEmpty()&&protectedPackage(finalPkg))||receiptDeviceUnsafe());
    }
    private void observeVoiceLaunch(AppLauncher.Entry receipt){
        if(launchReceipt!=receipt)return;
        if(receiptDeviceUnsafe()){enterProtectedWindow();return;}
        if(LaunchTransitionPolicy.receiptExpired(SystemClock.elapsedRealtime(),receiptDeadline)){
            trace(LaunchTrace.RECEIPT_TIMEOUT);
            activeToolCall=null;launchReceipt=null;receiptSource=null;checkingLaunch=false;
            if(speechAllowed()&&!paused)voiceLaunchStatus(false,"Launch requested, but target foreground not verified.");
            return;
        }
        String active=rootPackage();
        if(active.isEmpty()){suspendLaunchObservation();return;}
        if(protectedPackage(active)){trace(LaunchTrace.RECEIPT_CUTOFF);enterProtectedWindow();return;}
        if(protectedWindow){
            // Wait for the matching safe window event. No screen reads or
            // animation while the safety latch is closed.
            handler.postDelayed(()->observeVoiceLaunch(receipt),100);
            return;
        }
        LaunchTransitionPolicy.Outcome checked=checkReceiptSnapshot(receipt,active);
        if(checked==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION){suspendLaunchObservation();return;}
        if(checked!=LaunchTransitionPolicy.Outcome.SAFE_SAME){trace(LaunchTrace.RECEIPT_CUTOFF);enterProtectedWindow();return;}
        if(receipt.packageName.equals(active)){
            trace(LaunchTrace.TARGET_SEEN);
            BuddyToolRouter.ToolCall call=activeToolCall;
            activeToolCall=null;launchReceipt=null;receiptSource=null;checkingLaunch=false;
            BuddyToolRouter.ToolResult result=call==null
                ?new BuddyToolRouter.ToolResult("",launchSequence,true,BuddyToolRouter.AssistantState.OBSERVED_SUCCESS,"Opened "+receipt.label+".")
                :BuddyToolRouter.matchResult(call,call.callId,launchSequence,true,"Opened "+receipt.label+".");
            if(result.observedOk){
                trace(LaunchTrace.VERIFY_OK);
                authorizedTaskCompleted=true;
                voiceLaunchStatus(true,result.message);
            }else{
                trace(LaunchTrace.VERIFY_FAIL);
                voiceLaunchStatus(false,result.message);
            }
            return;
        }
        handler.postDelayed(()->observeVoiceLaunch(receipt),100);
    }
    private void voiceLaunchStatus(boolean ok,String message){
        if(!speechAllowed()||paused)return;
        BuddyTaskStatus.set(ok?BuddyTaskStatus.Phase.APP_VERIFIED:BuddyTaskStatus.Phase.FAILED,ok?1:0,1);
        voiceQuietUntil=SystemClock.elapsedRealtime()+800;
        reactVoice(ok?BuddyFaceView.Mood.HAPPY:BuddyFaceView.Mood.SAD,message,2000);
        if(ok)trace(LaunchTrace.RESULT_VISUAL);
        if(BuddyListenService.instance!=null){
            BuddyListenService.instance.markDiagnostic(ok?BuddyListenService.Diagnostic.FOREGROUND_VERIFIED:BuddyListenService.Diagnostic.REJECTED);
            BuddyListenService.instance.voiceStage(message,true);
        }
        speakStatus(message);
    }
    void voiceCommand(String raw){
        if(!voiceAllowed()||passwordVisible()||paused||checkingLaunch||(whatsapp.active()||instagram.active()))return;
        raw=GeneralVoice.clean(raw);
        if(AppSafety.sensitiveText(raw)||PaymentDraft.looksLikePayment(raw)){voiceStatus(false,"Banking and payments excluded.");return;}
        java.util.regex.Matcher dial=java.util.regex.Pattern.compile("^(?:call|dial|phone)\\s+(.{1,80})$",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw);
        if(dial.matches()){
            String target=dial.group(1).trim();
            if(AppSafety.financial("",target)){voiceStatus(false,"Banking excluded.");return;}
            if(target.matches("\\+?[0-9]{7,15}")){
                try{startActivity(new Intent(Intent.ACTION_DIAL,android.net.Uri.fromParts("tel",target,null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));voiceStatus(true,"Dialer requested. Check number and press Call.");}
                catch(RuntimeException e){voiceStatus(false,"Dialer unavailable.");}
            }else ContactDial.open(this,target);
            return;
        }
        if(AppSafety.sensitiveText(raw)||PaymentDraft.looksLikePayment(raw)){voiceStatus(false,"Banking and payments are excluded.");return;}
        if(raw.equalsIgnoreCase("cancel scheduled message")){ScheduledMessageReceiver.cancel(this);voiceStatus(true,"Scheduled message cancelled.");return;}
        if(raw.toLowerCase(java.util.Locale.ROOT).startsWith("schedule ")){
            ScheduledCommand scheduled=ScheduledCommand.parse(raw,java.time.ZonedDateTime.now());
            if(scheduled==null){voiceStatus(false,"Say schedule WhatsApp message to NAME saying TEXT at 18:30 tomorrow. Use a future time.");return;}
            boolean ok=ScheduledMessageReceiver.schedule(this,scheduled);
            voiceStatus(ok,ok?"Scheduled one message for "+java.time.Instant.ofEpochMilli(scheduled.when).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()+". Timing may be delayed. This replaces the previous schedule.":"Notification permission or scheduling unavailable.");return;
        }
        String[] link=GeneralVoice.link(raw);
        if(link!=null){if(link[0].equals("instagram"))instagram.start(link[1],link[2]);else whatsapp.start(link[1],link[2]);return;}
        String igSearch=GeneralVoice.instagramSearch(raw);
        if(igSearch!=null){instagram.openProfile(igSearch);return;}
        String login=GeneralVoice.login(raw);
        if(login!=null){
            if(AppSafety.financial("",login)){voiceStatus(false,"Banking apps excluded.");return;}
            List<AppLauncher.Entry> apps=AppLauncher.find(this,login);
            if(apps.size()==1&&AppLauncher.open(this,apps.get(0))){verifyLaunch(apps.get(0).packageName,apps.get(0).label,true);return;}
            voiceStatus(false,"Could not find one exact login app.");return;
        }
        RequestedRead read=RequestedRead.parse(raw);
        if(read!=null){
            if(BuddyNotifications.instance==null){voiceStatus(false,"Vijay, enable Notification access in Buddy Settings.");return;}
            String msg=BuddyNotifications.instance.answer(read);
            if(msg==null)voiceStatus(false,"No matching active message notification. Open the chat manually.");else {react(BuddyFaceView.Mood.HAPPY,"Reading requested message",1500);speakStatus(msg);}return;
        }
        java.util.regex.Matcher follow=java.util.regex.Pattern.compile("^(?:follow instagram|instagram follow)\\s+@?([a-zA-Z0-9._]{1,30})$",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw);
        if(follow.matches()){instagram.follow(follow.group(1));return;}
        java.util.regex.Matcher ig=java.util.regex.Pattern.compile("^(?:send instagram message to|instagram message)\\s+@?([a-zA-Z0-9._]{1,30})\\s+(?:saying|:)\\s+(.{1,500})$",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw);
        if(ig.matches()){instagram.start(ig.group(1),Tanglish.convert(ig.group(2)));return;}
        String[] named=VoiceMessage.send(raw);
        if(named!=null){whatsapp.start(named[0],Tanglish.convert(named[1]));return;}
        BuddyCommand cmd=BuddyCommand.parse(raw);
        if(cmd.kind==BuddyCommand.Kind.GOOGLE_SEARCH||cmd.kind==BuddyCommand.Kind.YOUTUBE_SEARCH){
            boolean yt=cmd.kind==BuddyCommand.Kind.YOUTUBE_SEARCH;
            String pkg=yt?"com.google.android.youtube":"com.google.android.googlequicksearchbox";
            if(SafetyGate.blockedApp(this,pkg,yt?"YouTube":"Google")){voiceStatus(false,"Search app unavailable.");return;}
            Intent search=yt?new Intent(Intent.ACTION_VIEW,new android.net.Uri.Builder().scheme("https").authority("www.youtube.com").path("/results").appendQueryParameter("search_query",cmd.value).build()):
                new Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY,cmd.value);
            try{startActivity(search.setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));verifyLaunch(pkg,yt?"YouTube search app":"Google search app",false);}
            catch(RuntimeException e){voiceStatus(false,"Search unavailable on this phone.");}
            return;
        }
        if(cmd.kind==BuddyCommand.Kind.OPEN_WHATSAPP||cmd.kind==BuddyCommand.Kind.OPEN_APP){
            String app=cmd.kind==BuddyCommand.Kind.OPEN_WHATSAPP?"WhatsApp":cmd.value;
            if(AppSafety.financial("",app)){voiceStatus(false,"Banking apps are excluded.");return;}
            List<AppLauncher.Entry> matches=AppLauncher.find(this,app);
            if(matches.size()!=1){voiceStatus(false,"App unavailable or ambiguous: "+app);return;}
            AppLauncher.Entry target=matches.get(0);
            if(!voiceAllowed()){return;}
            react(BuddyFaceView.Mood.WORK,"Opening "+target.label,0);
            if(AppLauncher.open(this,target)){verifyLaunch(target.packageName,target.label,false);return;}
            voiceStatus(false,"App launch not accepted: "+app);return;
        }
        String kind=switch(cmd.kind){case UI_TYPE->"type";case UI_CLICK->"click";case UI_SCROLL_DOWN->"scroll_down";case UI_SCROLL_UP->"scroll_up";case UI_HOME->"home";case UI_BACK->"back";default->"";};
        if(!kind.isEmpty()){
            if(!voiceScreenAllowed()){voiceStatus(false,"Protected screen or unavailable controls. If password, OTP or fingerprint is requested, complete it manually and tell me to continue.");return;}
            if(kind.equals("click")&&PrivacyPolicy.genericShareControl(cmd.value)){voiceStatus(false,"Use an explicit recipient and message command; generic sending is blocked.");return;}
            if(kind.equals("home")||kind.equals("back")){boolean ok=performGlobalAction(kind.equals("home")?GLOBAL_ACTION_HOME:GLOBAL_ACTION_BACK);voiceStatus(ok,ok?"Done.":"Navigation unavailable.");return;}
            Session.Action action=new Session.Action(kind,kind.equals("click")?cmd.value:"",kind.equals("type")?cmd.value:"",rootPackage());
            AccessibilityNodeInfo n=findTarget(action);
            if(n==null||!voiceScreenAllowed()||!action.pkg.equals(rootPackage())){voiceStatus(false,"No unique visible control. Try a more specific command.");return;}
            boolean ok;
            if(kind.equals("type")){Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,Tanglish.convert(cmd.value));ok=n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);}
            else ok=n.performAction(kind.equals("click")?AccessibilityNodeInfo.ACTION_CLICK:kind.equals("scroll_up")?AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD:AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            voiceStatus(ok,ok?"Done.":"Control did not accept action.");return;
        }
        if(cmd.kind==BuddyCommand.Kind.GREET){voiceStatus(true,BuddyLanguage.greeting(getSharedPreferences("buddy_setup",MODE_PRIVATE).getInt("language",0)));return;}
        voiceStatus(false,"Command not recognized. Try open app, type, click, scroll, or message NAME saying TEXT.");
    }


    @Override public void onServiceConnected() {
        instance = this;
        if(!reviewReceiverRegistered){
            android.content.IntentFilter off=new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(reviewScreenOff,off,android.content.Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(reviewScreenOff,off);
            reviewReceiverRegistered=true;
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        protectedWindow=protectedPackage(rootPackage());
        showOverlay();
        // Service connection can race the initial HOME window; rely on fresh package metadata.
        probeInitialWindow(windowSequence,50);
    }
    private void probeInitialWindow(long sequence,int retries){
        if(sequence!=windowSequence)return;
        String active=rootPackage();
        if(!protectedPackage(active)){
            confirmSafeWindow(active,sequence,0);
        }else if(retries>0){
            handler.postDelayed(()->probeInitialWindow(sequence,retries-1),100);
        }
    }
    /** Stop all work and invalidate asynchronous callbacks before any safe-window recovery. */
    void cancelVoiceWork(){
        cancelReviewReturn();
        cancelActiveVoiceWork(true);
    }
    private void cancelActiveVoiceWork(boolean cancelScheduled){
        ++launchSequence;activeToolCall=null;authorizedTaskCompleted=false;checkingLaunch=false;launchReceipt=null;receiptSource=null;++moodStamp;voiceQuietUntil=0;
        overlayTracker.onStopOrProtected();
        handler.removeCallbacksAndMessages(null);
        whatsapp.cancel();instagram.cancel();cancelTravel();stopStatusSpeech();
        cancelVoiceMotion(true);clearVoiceAmplitude();if(overlay!=null)overlay.setTtsSpeaking(false,0f);pointerDown=false;
        Session.clearVoiceToken();Session.clearAction();Session.clearCapture();
        if(cancelScheduled)ScheduledMessageReceiver.cancel(this);
        updateOverlay();
    }
    private void enterProtectedWindow(){
        trace(LaunchTrace.PROTECTED_ENTRY);
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.PAUSED,0,0);
        protectedWindow=true;
        hideOverlayImmediate();
        cancelVoiceWork();
        if(BuddyListenService.instance!=null)BuddyListenService.instance.cutoffForProtectedWindow();
    }
    private void confirmSafeWindow(String eventPackage,long sequence,int retries){
        if(sequence!=windowSequence)return;
        String active=rootPackage();
        if(!protectedPackage(active)&&active.equals(eventPackage)){
            // A pending receipt may survive only exact source/target transitions.
            // Never clear the latch while the safe root is unconfirmed.
            AppLauncher.Entry receipt=launchReceipt;
            if(receipt!=null){
                LaunchTransitionPolicy.Outcome checked=checkReceiptSnapshot(receipt,active);
                if(checked==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION){
                    suspendLaunchObservation();
                    if(retries>0)handler.postDelayed(()->confirmSafeWindow(eventPackage,sequence,retries-1),100);
                    return;
                }
                if(checked!=LaunchTransitionPolicy.Outcome.SAFE_SAME){enterProtectedWindow();return;}
            }
            protectedWindow=false;
            boolean safe=speechAllowed();
            if(!safe){
                enterProtectedWindow();return;
            }else if(overlay!=null&&!paused){
                if(overlay.getVisibility()!=View.VISIBLE){moveTo(anchorX,anchorY);overlay.setVisibility(View.VISIBLE);}
            }
            if(BuddyListenService.instance!=null)BuddyListenService.instance.onWindowChanged();
            if(safe&&launchReceipt!=null)observeVoiceLaunch(launchReceipt);
            if(safe&&reviewDraft!=null&&reviewPanel==null&&reviewDraft.pkg.equals(active))showInPlaceReview(reviewDraft);
        }else if(retries>0){
            // A state event can precede the root switch. Stay closed while waiting.
            handler.postDelayed(()->confirmSafeWindow(eventPackage,sequence,retries-1),100);
        }
    }
    void suspendForPayment(){
        cancelReviewReturn();paused=true;stopStatusSpeech();whatsapp.cancel();instagram.cancel();cancelTravel();Session.clearAction();Session.clearCapture();removeOverlay();
        // Android requires an explicit user re-enable after a payment handoff.
        disableSelf();
    }
    void showOverlay() {
        paused = false;
        if (overlay != null || wm == null) { if(overlay!=null)overlay.setVisibility(speechAllowed()?View.VISIBLE:View.INVISIBLE);updateOverlay(); return; }
        overlay = new BuddyFaceView(this);
        overlay.setFloating(true);
        overlay.setClickable(true);
        overlay.setOnClickListener(v -> {
            if(executing||!voiceAllowed()||reviewDraft!=null)return;
            if (Session.pending != null) executeApproved(); else {
                String pkg=rootPackage();
                if(pkg.equals(getPackageName())) { openBuddyVoice(); }
                else capture();
            }
        });
        overlay.setOnLongClickListener(v -> {
            cancelReviewReturn();Session.clearAction(); Session.clearCapture(); whatsapp.cancel();instagram.cancel(); paused = true; stopStatusSpeech(); stopService(new Intent(this,BuddyListenService.class)); cancelTravel(); removeOverlay();
            toast("Buddy paused. Open Buddy to show the icon again.");
            return true;
        });
        int size=dp(cursorSize());
        overlayParams = new WindowManager.LayoutParams(size,size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        overlayParams.setTitle("BuddyTestCursor");
        overlayParams.gravity = Gravity.TOP | Gravity.LEFT;
        android.graphics.Rect screen=wm.getCurrentWindowMetrics().getBounds();
        overlayParams.x = Math.max(0,screen.width()-size-dp(7));
        overlayParams.y = Math.max(0,screen.height()/2-size/2);
        anchorX=overlayParams.x;anchorY=overlayParams.y;
        final int slop=ViewConfiguration.get(this).getScaledTouchSlop();
        overlay.setOnTouchListener(new View.OnTouchListener(){
            float x,y; int sx,sy; boolean dragging,held,active;
            final Runnable hold=()->{
                if(active&&!dragging&&overlay!=null){held=true;overlay.performLongClick();}
            };
            @Override public boolean onTouch(View v,MotionEvent e){
                if((whatsapp.active()||instagram.active())){whatsapp.cancel();instagram.cancel();toast("Message action cancelled. Check chat if Send was already pressed.");return true;}
                if(executing){handler.removeCallbacks(hold);active=false;cancelTravel();Session.clearAction();updateOverlay();toast("Action cancelled.");return true;}
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        if(!speechAllowed())return true;
                        cancelVoiceMotion(false);pointerDown=true;
                        x=e.getRawX();y=e.getRawY();sx=overlayParams.x;sy=overlayParams.y;
                        dragging=false;held=false;active=true;handler.postDelayed(hold,ViewConfiguration.getLongPressTimeout());return true;
                    case MotionEvent.ACTION_MOVE:
                        if(!active||held||!pointerDown||!speechAllowed())return true;
                        float dx=e.getRawX()-x,dy=e.getRawY()-y;
                        if(!dragging&&Math.hypot(dx,dy)>slop){dragging=true;handler.removeCallbacks(hold);}
                        if(dragging)moveTo(sx+Math.round(dx),sy+Math.round(dy));return true;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(hold);
                        if(active&&pointerDown&&speechAllowed()){
                            if(dragging){anchorX=overlayParams.x;anchorY=overlayParams.y;}
                            else if(!held){moveTo(anchorX,anchorY);v.performClick();}
                        }
                        pointerDown=false;active=false;return true;
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(hold);pointerDown=false;active=false;
                        if(speechAllowed())moveTo(anchorX,anchorY);
                        return true;
                    default:return true;
                }
            }
        });
        try { overlay.setVisibility(speechAllowed()?View.VISIBLE:View.INVISIBLE);wm.addView(overlay, overlayParams); updateOverlay(); }
        catch (RuntimeException e) { overlay = null; overlayParams=null; toast("Cannot display Buddy icon."); }
    }
    private int cursorSize(){return Math.max(44,Math.min(100,getSharedPreferences("buddy_setup",MODE_PRIVATE).getInt("cursor_size",60)));}
    void applyCursorSize(){
        if(overlay==null||overlayParams==null)return;
        if(!speechAllowed())return;
        cancelVoiceMotion(true);
        int size=dp(cursorSize());overlayParams.width=size;overlayParams.height=size;moveTo(anchorX,anchorY);
        anchorX=overlayParams.x;anchorY=overlayParams.y;
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void moveTo(int x,int y){
        if(overlay==null || overlayParams==null)return;
        android.graphics.Rect b=wm.getCurrentWindowMetrics().getBounds();
        overlayParams.x=Math.max(0,Math.min(x,Math.max(0,b.width()-overlayParams.width)));
        overlayParams.y=Math.max(0,Math.min(y,Math.max(0,b.height()-overlayParams.height-dp(28))));
        try{wm.updateViewLayout(overlay,overlayParams);}catch(RuntimeException ignored){}
    }
    private void cancelVoiceMotion(boolean restore){
        ++motionStamp;
        if(motionFrame!=null){handler.removeCallbacks(motionFrame);motionFrame=null;}
        if(restore&&voiceMotionActive&&!pointerDown&&overlay!=null&&overlay.isShown()&&speechAllowed())
            moveTo(anchorX,anchorY);
        voiceMotionActive=false;
    }
    private void animateVoiceMotion(BuddyFaceView.Mood mood){
        if(pointerDown||executing||overlay==null||!overlay.isShown()||!speechAllowed())return;
        boolean animEnabled=true;
        try{animEnabled=android.animation.ValueAnimator.areAnimatorsEnabled();}catch(RuntimeException ignored){}
        boolean powerSave=false;
        try{
            android.os.PowerManager pm=getSystemService(android.os.PowerManager.class);
            powerSave=pm!=null&&pm.isPowerSaveMode();
        }catch(RuntimeException ignored){}
        if(!BuddyToolRouter.shouldAnimate(animEnabled,powerSave))return;
        cancelVoiceMotion(false);
        long stamp=++motionStamp;
        voiceMotionActive=true;
        // Move inward from the nearest edge (no tap, gesture, or UI navigation).
        int direction=anchorX>wm.getCurrentWindowMetrics().getBounds().width()/2?-1:1;
        int amplitude=dp(mood==BuddyFaceView.Mood.WORK?30:20);
        long duration=mood==BuddyFaceView.Mood.WORK?650:500;
        long start=SystemClock.uptimeMillis();
        motionFrame=new Runnable(){
            @Override public void run(){
                if(stamp!=motionStamp)return;
                AppLauncher.Entry pending=launchReceipt;
                if(pending!=null){
                    if(protectedWindow){
                        if(receiptDeviceUnsafe()){trace(LaunchTrace.MOTION_CUTOFF);enterProtectedWindow();}
                        else cancelVoiceMotion(false);
                        return;
                    }
                    LaunchTransitionPolicy.Outcome checked=checkReceiptSnapshot(pending,rootPackage());
                    if(checked==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION){suspendLaunchObservation();return;}
                    if(checked!=LaunchTransitionPolicy.Outcome.SAFE_SAME){trace(LaunchTrace.MOTION_CUTOFF);enterProtectedWindow();return;}
                }else if(!speechAllowed()){
                    trace(LaunchTrace.MOTION_CUTOFF);
                    if(overlay!=null)overlay.setVisibility(View.INVISIBLE);
                    cancelVoiceWork();
                    if(BuddyListenService.instance!=null)BuddyListenService.instance.cutoffForProtectedWindow();
                    return;
                }
                if(pointerDown||executing||overlay==null||!overlay.isShown()){
                    cancelVoiceMotion(false);return;
                }
                double t=Math.min(1,(SystemClock.uptimeMillis()-start)/(double)duration);
                double pulse=Math.sin(Math.PI*t);
                moveTo(anchorX+direction*(int)Math.round(amplitude*pulse),anchorY-(int)Math.round(dp(10)*pulse));
                if(t<1)handler.postDelayed(this,65);
                else{motionFrame=null;voiceMotionActive=false;}
            }
        };
        handler.post(motionFrame);
    }
    void reactVoice(BuddyFaceView.Mood mood,String status,long millis){
        if(!speechAllowed()||paused)return;
        if(mood==BuddyFaceView.Mood.LISTEN){
            // New accepted wake immediately invalidates any pending old speech.
            stopStatusSpeech();
            overlayTracker.onWakeAccepted(status);
        }
        react(mood,status,millis);
        animateVoiceMotion(mood);
    }
    private void cancelTravel(){
        if(travel!=null){travel.removeAllListeners();travel.removeAllUpdateListeners();travel.cancel();travel=null;}
        executing=false;
    }
    private void travelTo(Session.Action action,android.graphics.Rect bounds,Runnable finished){
        if(overlay==null||overlayParams==null){executing=false;toast("Buddy icon unavailable. Nothing done.");return;}
        cancelVoiceMotion(false);
        final int sx=overlayParams.x,sy=overlayParams.y;
        // Align the visible cursor's center with the real accessibility node.
        final int dx=bounds.centerX()-overlayParams.width/2,dy=bounds.centerY()-overlayParams.height/2;
        travel=android.animation.ValueAnimator.ofFloat(0f,1f);
        travel.setDuration(550);travel.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        final long[] lastGuard={0L};
        travel.addUpdateListener(a->{
            if(!executing||paused){cancelTravel();return;}
            float t=(float)a.getAnimatedValue();long now=SystemClock.elapsedRealtime();
            // Fresh safety on bounded intervals; existing window/content callbacks
            // cut off immediately; the exact node is independently revalidated at end.
            if(now-lastGuard[0]>=65L||t>=1f){
                lastGuard[0]=now;
                if(receiptDeviceUnsafe()||!action.pkg.equals(rootPackage())||!speechAllowed()){enterProtectedWindow();return;}
            }
            moveTo(Math.round(sx+(dx-sx)*t),Math.round(sy+(dy-sy)*t));
        });
        travel.addListener(new android.animation.AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(android.animation.Animator animation){travel=null;finished.run();}
        });
        travel.start();
    }
    void react(BuddyFaceView.Mood mood,String status,long millis){
        if(overlay==null)return;
        long stamp=++moodStamp;
        final long trackerStamp=overlayTracker.showState(
            toVisualMood(mood),toAssistantState(mood),status,
            mood==BuddyFaceView.Mood.WORK||mood==BuddyFaceView.Mood.HAPPY||mood==BuddyFaceView.Mood.LISTEN,
            mood==BuddyFaceView.Mood.HAPPY);
        overlay.setMood(mood,status);
        if(millis>0)handler.postDelayed(()->{
            if(stamp==moodStamp&&!executing){
                trace(LaunchTrace.RESULT_EXPIRE);
                overlayTracker.onResultExpired(trackerStamp,
                    Session.pending==null?"Buddy • tap to talk • drag to move • hold to pause":"Buddy • tap to run approved action",
                    Session.pending!=null);
                updateOverlay();
            }
        },millis);
    }
    void updateOverlay() {
        if (overlay == null || executing) return;
        cancelVoiceMotion(true);
        if (Session.pending != null && SystemClock.elapsedRealtime() > Session.expiresAt) Session.clearAction();
        ++moodStamp;
        String desc=Session.pending==null?"Buddy • tap to talk • drag to move • hold to pause":"Buddy • tap to run approved action";
        BuddyFaceView.Mood m=Session.pending==null?BuddyFaceView.Mood.IDLE:BuddyFaceView.Mood.READY;
        trace(LaunchTrace.RESET_IDLE);
        overlayTracker.showState(toVisualMood(m),toAssistantState(m),desc,false,false);
        overlay.setMood(m,desc);
    }
    private void removeOverlay() {
        cancelVoiceMotion(false);pointerDown=false;
        if (overlay != null) {
            try { wm.removeViewImmediate(overlay); } catch (RuntimeException ignored) {}
            overlay = null; overlayParams=null;
        }
    }
    private void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show(); }
    /** First review confirms only the text to carry back, never arms a grant. */
    boolean beginReviewReturn(Session.Action action,long captureStamp){
        if(action==null||receiptDeviceUnsafe()||!getPackageName().equals(rootPackage())||
            !speechAllowed()||!Session.fresh()||Session.capturedAt!=captureStamp||
            !action.pkg.equals(Session.packageName)||blocked(action.pkg)||
            AppSafety.financial("",action.target)||AppSafety.sensitiveText(action.target)||
            AppSafety.sensitiveText(action.value)||PrivacyPolicy.credentials(action.target)||PrivacyPolicy.credentials(action.value)||
            action.target.length()>150||action.value.length()>500||
            !java.util.Set.of("click","type","scroll_up","scroll_down","home","back").contains(action.kind)||
            (action.kind.equals("click")&&PrivacyPolicy.genericShareControl(action.target)))return false;
        cancelVoiceWork();
        ReviewReturnDraft draft=new ReviewReturnDraft(getPackageName(),action.pkg,action.kind,action.target,action.value,SystemClock.elapsedRealtime());
        reviewDraft=draft;trace(LaunchTrace.REVIEW_BEGIN);
        if(BuddyListenService.instance!=null)BuddyListenService.instance.cutoffForProtectedWindow();
        reviewHandler.post(()->watchReview(draft));
        return true;
    }
    void cancelReviewReturn(){
        if(reviewDraft!=null)trace(LaunchTrace.REVIEW_CANCEL);
        reviewDraft=null;reviewHandler.removeCallbacksAndMessages(null);reviewPanelDeadline=0;reviewTargetWindowId=-1;
        LinearLayout old=reviewPanel;reviewPanel=null;
        if(old!=null&&wm!=null)try{wm.removeViewImmediate(old);}catch(RuntimeException ignored){}
    }
    /** Strict cutoff of all executable work; only inert text may remain during an expected handoff. */
    private void suspendReviewReturn(ReviewReturnDraft draft){
        if(reviewDraft!=draft||reviewPanel!=null){enterProtectedWindow();return;}
        if(!protectedWindow){
            trace(LaunchTrace.REVIEW_INERT_CUTOFF);
            protectedWindow=true;hideOverlayImmediate();
            cancelActiveVoiceWork(true);
            if(BuddyListenService.instance!=null)BuddyListenService.instance.cutoffForProtectedWindow();
        }
    }
    private void watchReview(ReviewReturnDraft draft){
        if(reviewDraft!=draft)return;
        long now=SystemClock.elapsedRealtime();
        String active=rootPackage();
        if(receiptDeviceUnsafe()||now>=(reviewPanel==null?draft.deadline:reviewPanelDeadline)||
            (!active.isEmpty()&&(!active.equals(draft.pkg)&&!active.equals(draft.source)||protectedPackage(active)))||
            (reviewPanel!=null&&!draft.pkg.equals(active))){trace(LaunchTrace.REVIEW_TIMEOUT_OR_UNSAFE);enterProtectedWindow();return;}
        if(active.isEmpty()){suspendReviewReturn(draft);}
        else{
            AccessibilityNodeInfo root=getRootInActiveWindow();
            if(root==null||root.getPackageName()==null){if(reviewPanel==null)suspendReviewReturn(draft);else enterProtectedWindow();}
            else if(!active.contentEquals(root.getPackageName())||(reviewPanel!=null&&root.getWindowId()!=reviewTargetWindowId)||passwordVisible(root)){enterProtectedWindow();return;}
            else if(reviewPanel==null&&draft.canShow(active,false,now))confirmSafeWindow(active,windowSequence,0);
        }
        if(reviewDraft==draft)reviewHandler.postDelayed(()->watchReview(draft),100);
    }
    private int exactReviewRootId(ReviewReturnDraft draft){
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null||root.getPackageName()==null||!draft.pkg.contentEquals(root.getPackageName()))return -1;
        int id=root.getWindowId();return ReviewReturnDraft.knownWindow(id)?id:-1;
    }
    private boolean safeReviewTarget(ReviewReturnDraft draft){
        if(reviewDraft!=draft||receiptDeviceUnsafe())return false;
        int before=exactReviewRootId(draft);
        if(!ReviewReturnDraft.knownWindow(before)||(reviewPanel!=null&&before!=reviewTargetWindowId)||!voiceScreenAllowed())return false;
        return before==exactReviewRootId(draft);
    }
    private int attachedReviewPanelId(){
        LinearLayout panel=reviewPanel;
        if(panel==null||!panel.isAttachedToWindow()||!panel.isShown()||panel.getWindowToken()==null)return -1;
        // Own local View metadata, not broad getWindows or external event node contents.
        AccessibilityNodeInfo local=panel.createAccessibilityNodeInfo();
        if(local==null)return -1;
        try{
            int id=local.getWindowId();
            return panel==reviewPanel&&getPackageName().contentEquals(local.getPackageName()==null?"":local.getPackageName())&&ReviewReturnDraft.knownWindow(id)?id:-1;
        }finally{local.recycle();}
    }
    private Session.Action reviewAction(ReviewReturnDraft draft){
        return new Session.Action(draft.kind,draft.target,draft.value,draft.pkg);
    }
    private boolean uniqueReviewTarget(ReviewReturnDraft draft){
        if(!safeReviewTarget(draft))return false;
        if(draft.kind.equals("home")||draft.kind.equals("back"))return true;
        AccessibilityNodeInfo target=findTarget(reviewAction(draft));
        if(target==null||target.getPackageName()==null||!draft.pkg.contentEquals(target.getPackageName()))return false;
        android.graphics.Rect bounds=new android.graphics.Rect();target.getBoundsInScreen(bounds);
        return !bounds.isEmpty()&&safeReviewTarget(draft);
    }
    private void showInPlaceReview(ReviewReturnDraft draft){
        if(reviewDraft!=draft||reviewPanel!=null||!draft.canShow(rootPackage(),receiptDeviceUnsafe(),SystemClock.elapsedRealtime()))return;
        if(!uniqueReviewTarget(draft)){trace(LaunchTrace.REVIEW_TARGET_REFUSED);enterProtectedWindow();return;}
        int rootId=exactReviewRootId(draft);
        if(!ReviewReturnDraft.knownWindow(rootId)||!safeReviewTarget(draft)||rootId!=exactReviewRootId(draft)){enterProtectedWindow();return;}
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(8),dp(12),dp(8));
        panel.setBackgroundColor(android.graphics.Color.rgb(24,44,55));
        TextView title=new TextView(this);title.setTextColor(android.graphics.Color.WHITE);title.setTextSize(16);
        title.setText("Buddy • Review on original app\n"+reviewAction(draft).description());
        panel.addView(title);
        Button approveHere=new Button(this);approveHere.setAllCaps(false);approveHere.setText("Approve here (no action yet)");
        panel.addView(approveHere);
        Button cancelHere=new Button(this);cancelHere.setAllCaps(false);cancelHere.setText("Cancel review");
        panel.addView(cancelHere);
        approveHere.setOnClickListener(v->approveInPlace(draft));
        cancelHere.setOnClickListener(v->{if(reviewDraft==draft){cancelReviewReturn();BuddyTaskStatus.set(BuddyTaskStatus.Phase.IDLE,0,0);updateOverlay();}});
        WindowManager.LayoutParams params=new WindowManager.LayoutParams(
            Math.min(dp(320),wm.getCurrentWindowMetrics().getBounds().width()),WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;params.y=dp(24);params.setTitle("Buddy in-place review");
        reviewTargetWindowId=rootId;reviewPanel=panel;reviewPanelDeadline=SystemClock.elapsedRealtime()+ReviewReturnDraft.REVIEW_MS;
        try{wm.addView(panel,params);}catch(RuntimeException e){enterProtectedWindow();return;}
        trace(LaunchTrace.REVIEW_PANEL_VISIBLE);BuddyTaskStatus.set(BuddyTaskStatus.Phase.REVIEW,0,1);
    }
    private void approveInPlace(ReviewReturnDraft draft){
        if(reviewDraft!=draft)return;
        if(reviewPanel==null||SystemClock.elapsedRealtime()>=reviewPanelDeadline||!uniqueReviewTarget(draft)){
            trace(LaunchTrace.REVIEW_APPROVAL_REFUSED);enterProtectedWindow();return;
        }
        Session.Action action=reviewAction(draft);
        int originalWindow=reviewTargetWindowId;
        // Consume identity before removing panel. No callback can recreate draft or grant.
        cancelReviewReturn();
        if(receiptDeviceUnsafe()||originalWindow!=exactReviewRootId(draft)||!voiceScreenAllowed()||originalWindow!=exactReviewRootId(draft)||overlay==null||!overlay.isShown()){trace(LaunchTrace.REVIEW_APPROVAL_REFUSED);enterProtectedWindow();return;}
        // Fresh capture and grant exist only after a real approval in the original app.
        Session.clearCapture();Session.clearAction();Session.packageName=action.pkg;Session.capturedAt=SystemClock.elapsedRealtime();
        Session.pending=action;Session.expiresAt=Session.capturedAt+45000;trace(LaunchTrace.REVIEW_FRESH_ARMED);
        final long stamp=Session.capturedAt;
        updateOverlay();
        handler.postDelayed(()->{if(Session.capturedAt==stamp&&Session.pending==action){Session.clearAction();Session.clearCapture();updateOverlay();}},45000);
    }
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
            || pkg.contains("packageinstaller") || pkg.equals("com.android.systemui") || SafetyGate.screenBlocked(this,pkg);
    }
    List<AccessibilityNodeInfo> nodes(AccessibilityNodeInfo root) {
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
        // Never enumerate child nodes of unidentified or protected windows.
        // Never cache or reuse a negative safety verdict across content changes.
        if(!voiceAllowed())return true;
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null){trace(LaunchTrace.CREDENTIAL_NO_ROOT);return true;}
        if(root.getPackageName()==null||protectedPackage(root.getPackageName().toString()))return true;
        return passwordVisible(root);
    }
    private boolean passwordVisible(AccessibilityNodeInfo root) {
        ArrayList<AccessibilityNodeInfo> queue=new ArrayList<>();
        queue.add(root);
        for(int i=0;i<queue.size();i++){
            AccessibilityNodeInfo n=queue.get(i);
            if(n.isVisibleToUser()){
                CharSequence t=n.getText(), d=n.getContentDescription();
                String ts=t==null?"":t.toString(), ds=d==null?"":d.toString();
                if(n.isPassword()||PrivacyPolicy.credentials(ts)||PrivacyPolicy.credentials(ds)
                    ||AppSafety.sensitiveText(ts)||AppSafety.sensitiveText(ds)){trace(LaunchTrace.CREDENTIAL_MATCH);return true;}
            }
            int childCount=n.getChildCount();
            for(int j=0;j<childCount;j++){
                AccessibilityNodeInfo child=n.getChild(j);
                if(child==null)continue;
                if(queue.size()>=MAX_PASSWORD_SCAN_NODES){trace(LaunchTrace.CREDENTIAL_SCAN_LIMIT);return true;} // fail closed on truncated scan
                queue.add(child);
            }
        }
        return false;
    }
    private void openBuddyVoice(){
        android.app.KeyguardManager kg=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if(kg!=null&&kg.isDeviceLocked()){toast("Unlock your phone first.");return;}
        try{startActivity(new Intent(this,MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("voiceToken",Session.requestVoice()));}
        catch(RuntimeException ex){toast("Open Buddy to speak.");}
    }
    /** Retain only the exact app identity for a short local action; never capture pixels. */
    private void capture() {
        Session.clearCapture(); Session.clearAction();
        String pkg=rootPackage();
        if(!voiceScreenAllowed()){toast("Protected screen. Local screen actions unavailable.");openBuddyVoice();return;}
        Session.packageName=pkg;Session.capturedAt=SystemClock.elapsedRealtime();
        long stamp=Session.capturedAt;
        handler.postDelayed(()->{if(Session.capturedAt==stamp)Session.clearCapture();},60000);
        openBuddyVoice();
    }
    private AccessibilityNodeInfo findTarget(Session.Action a){
        if(!voiceScreenAllowed()||!a.pkg.equals(rootPackage()))return null;
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null||root.getPackageName()==null||!a.pkg.contentEquals(root.getPackageName())||
            protectedPackage(a.pkg)||passwordVisible(root)||!a.pkg.equals(rootPackage()))return null;
        List<AccessibilityNodeInfo> all=nodes(root);
        if(a.kind.equals("type")){
            AccessibilityNodeInfo n=root==null?null:root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if(n!=null&&n.isVisibleToUser()&&n.isEnabled()&&n.isEditable()&&!n.isPassword())return n;
            // No guessing: fall back only if there is exactly one visible editable field.
            AccessibilityNodeInfo candidate=null;
            for(AccessibilityNodeInfo field:all)if(field.isVisibleToUser()&&field.isEnabled()&&field.isEditable()&&!field.isPassword()){
                if(candidate!=null)return null;candidate=field;
            }
            return candidate;
        }
        ArrayList<AccessibilityNodeInfo> matches=new ArrayList<>();
        if(a.kind.equals("click")){
            for(AccessibilityNodeInfo n:all){
                if(!n.isVisibleToUser()||!n.isEnabled()||n.isPassword())continue;
                String t=n.getText()==null?"":n.getText().toString().trim();
                String d=n.getContentDescription()==null?"":n.getContentDescription().toString().trim();
                if(!a.target.equalsIgnoreCase(t)&&!a.target.equalsIgnoreCase(d))continue;
                AccessibilityNodeInfo click=n;
                for(int i=0;i<5&&click!=null&&!click.isClickable();i++)click=click.getParent();
                if(click!=null&&click.isVisibleToUser()&&click.isEnabled()&&click.isClickable()&&!click.isPassword()&&!matches.contains(click))matches.add(click);
            }
        }else if(a.kind.equals("scroll_up")||a.kind.equals("scroll_down")){
            for(AccessibilityNodeInfo n:all)if(n.isVisibleToUser()&&n.isEnabled()&&n.isScrollable())matches.add(n);
        }
        return matches.size()==1?matches.get(0):null;
    }
    private boolean stillAllowed(Session.Action a,long deadline){
        return a!=null&&!(a.kind.equals("click")&&PrivacyPolicy.genericShareControl(a.target))&&!AppSafety.financial("",a.target)&&!AppSafety.sensitiveText(a.target)&&!AppSafety.sensitiveText(a.value)&&SystemClock.elapsedRealtime()<=deadline&&Session.fresh()&&a.pkg.equals(Session.packageName)&&a.pkg.equals(rootPackage())&&!blocked(a.pkg)&&!passwordVisible();
    }
    private void finishAction(boolean ok,String message){
        BuddyTaskStatus.set(ok?BuddyTaskStatus.Phase.UI_ACTION_ACCEPTED:BuddyTaskStatus.Phase.FAILED,ok?1:0,1);
        executing=false;
        speakStatus(message);
        react(ok?BuddyFaceView.Mood.READY:BuddyFaceView.Mood.SAD,message,2200);
        toast(message);
    }
    private long activeListenTtsToken=-1L;
    void stopStatusSpeech(){
        overlayTracker.invalidateTtsOnly();
        pendingSpeech=null;
        long token=activeListenTtsToken;
        activeListenTtsToken=-1L;
        if(overlay!=null)overlay.setTtsSpeaking(false,0f);
        if(statusTts!=null)statusTts.stop();
        if(token>=0&&BuddyListenService.instance!=null)BuddyListenService.instance.onTtsFinished(token);
    }
    private void speakStatus(String message){
        android.content.SharedPreferences prefs=getSharedPreferences("buddy_setup",MODE_PRIVATE);
        if(!prefs.getBoolean("sound",true)||!speechAllowed())return;
        pendingSpeech=message;
        if(statusTts==null){
            statusTts=new android.speech.tts.TextToSpeech(this,result->{
                statusReady=result==android.speech.tts.TextToSpeech.SUCCESS;
                if(statusReady&&statusTts!=null){
                    statusTts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){
                        private boolean isActiveUtterance(String utteranceId){
                            return overlayTracker.isActiveUtterance(utteranceId)&&!paused&&speechAllowed()&&overlay!=null;
                        }
                        @Override public void onStart(String utteranceId){
                            handler.post(()->{
                                if(!isActiveUtterance(utteranceId))return;
                                if(activeListenTtsToken<0&&BuddyListenService.instance!=null){
                                    activeListenTtsToken=BuddyListenService.instance.onTtsStarted();
                                }
                                if(overlayTracker.onTtsStart(utteranceId,true)){
                                    trace(LaunchTrace.TTS_START);
                                    overlay.setTtsSpeaking(true,0.6f);
                                }
                            });
                        }
                        private void finishTts(String utteranceId){
                            handler.post(()->{
                                if(!overlayTracker.isActiveUtterance(utteranceId))return;
                                long tok=activeListenTtsToken;
                                activeListenTtsToken=-1L;
                                trace(LaunchTrace.TTS_FINISH);
                                overlayTracker.onTtsFinish(utteranceId);
                                if(overlay!=null)overlay.setTtsSpeaking(false,0f);
                                if(tok>=0&&BuddyListenService.instance!=null){
                                    BuddyListenService.instance.onTtsFinished(tok);
                                }
                            });
                        }
                        @Override public void onDone(String utteranceId){finishTts(utteranceId);}
                        @Override public void onError(String utteranceId){finishTts(utteranceId);}
                        @Override public void onStop(String utteranceId,boolean interrupted){finishTts(utteranceId);}
                    });
                }
                if(statusReady&&instance==this&&pendingSpeech!=null&&prefs.getBoolean("sound",true))speakStatus(pendingSpeech);else pendingSpeech=null;
            });
            return;
        }
        if(statusReady&&VoiceFeedback.prepare(this,statusTts,prefs.getInt("language",0),true)){
            pendingSpeech=null;
            trace(LaunchTrace.TTS_SUBMIT);
            String uttId=overlayTracker.beginTtsUtterance();
            if(BuddyListenService.instance!=null){
                activeListenTtsToken=BuddyListenService.instance.onTtsStarted();
            }
            int rc=statusTts.speak(message,android.speech.tts.TextToSpeech.QUEUE_FLUSH,null,uttId);
            if(rc!=android.speech.tts.TextToSpeech.SUCCESS){
                overlayTracker.onTtsFinish(uttId);
                if(overlay!=null)overlay.setTtsSpeaking(false,0f);
                if(activeListenTtsToken>=0&&BuddyListenService.instance!=null){
                    long tok=activeListenTtsToken;activeListenTtsToken=-1L;
                    BuddyListenService.instance.onTtsFinished(tok);
                }
            }
        }else if(statusReady)pendingSpeech=null;
    }
    private void executeApproved() {
        if(executing)return;
        Session.Action a=Session.pending;long deadline=Session.expiresAt;
        Session.clearAction();
        if(!stillAllowed(a,deadline)){finishAction(false,"Action expired or app changed. Nothing done.");return;}
        executing=true;
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.WORKING,0,1);
        long now=SystemClock.elapsedRealtime();
        if(now-workWindow>60000){workWindow=now;workCount=0;}
        workCount++;
        react(workCount>=4?BuddyFaceView.Mood.TIRED:BuddyFaceView.Mood.WORK,"Buddy working: "+a.kind,0);
        if(a.kind.equals("home")||a.kind.equals("back")){
            // These are OS navigation commands, not taps on an app element.
            handler.postDelayed(()->{
                if(!executing||paused)return;
                boolean ok=stillAllowed(a,deadline)&&performGlobalAction(a.kind.equals("home")?GLOBAL_ACTION_HOME:GLOBAL_ACTION_BACK);
                finishAction(ok,ok?"Navigation accepted by Android; check screen.":"Navigation cancelled.");
            },450);
            return;
        }
        AccessibilityNodeInfo node=findTarget(a);
        if(node==null){finishAction(false,"No unique compatible control. Nothing done.");return;}
        android.graphics.Rect expected=new android.graphics.Rect();node.getBoundsInScreen(expected);
        if(expected.isEmpty()){finishAction(false,"Target not visible.");return;}
        final int window=node.getWindowId();
        travelTo(a,expected,()->{
            if(!executing||paused)return;
            if(!stillAllowed(a,deadline)){finishAction(false,"Screen changed. Nothing done.");return;}
            AccessibilityNodeInfo current=findTarget(a);
            android.graphics.Rect actual=new android.graphics.Rect();
            if(current!=null)current.getBoundsInScreen(actual);
            if(current==null||current.getWindowId()!=window||!actual.equals(expected)){finishAction(false,"Target moved. Nothing done.");return;}
            boolean ok=false;
            switch(a.kind){
                case "click": ok=current.performAction(AccessibilityNodeInfo.ACTION_CLICK);break;
                case "type":
                    Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,a.value);
                    ok=current.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);break;
                case "scroll_up":case "scroll_down":
                    ok=current.performAction(a.kind.equals("scroll_down")?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);break;
            }
            finishAction(ok,ok?"Control accepted by Android; check result.":"Action could not be performed.");
        });
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        int type=e.getEventType();
        ReviewReturnDraft draft=reviewDraft;
        if(draft!=null&&(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)){
            String event=e.getPackageName()==null?null:e.getPackageName().toString();
            String active=rootPackage();
            boolean unsafe=receiptDeviceUnsafe()||event==null||protectedPackage(event)||
                (!active.isEmpty()&&protectedPackage(active));
            if(reviewPanel!=null){
                int eventId=e.getWindowId(),activeId=exactReviewRootId(draft),panelId=attachedReviewPanelId();
                boolean allowed=draft.allowPanelEvent(event,eventId,active,activeId,reviewTargetWindowId,panelId,unsafe)&&safeReviewTarget(draft);
                // State/own/failure metadata only, attached by synthetic instrumentation.
                if(reviewPanelEventObserver!=null&&(!allowed||type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||draft.source.equals(event))){
                    String category=active.isEmpty()?"UNKNOWN":draft.pkg.equals(active)?"TARGET":draft.source.equals(active)?"OWN":protectedPackage(active)?"PROTECTED":"OTHER";
                    reviewPanelEventObserver.accept("panelEvent type="+type+" eventPkg="+event+" eventId="+eventId+
                        " root="+category+" rootId="+activeId+" expectedRootId="+reviewTargetWindowId+" panelId="+panelId+" unsafe="+unsafe+" allowed="+allowed);
                }
                if(!allowed){trace(LaunchTrace.REVIEW_PANEL_EVENT_CUTOFF);++windowSequence;enterProtectedWindow();return;}
                // This exact own nonfocusable panel event is not a foreground transition.
                // Never use this exception to restore mic, action, or capture.
                if(draft.source.equals(event))return;
            }else if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){
                ReviewReturnDraft.Decision decision=draft.onState(event,active,unsafe,SystemClock.elapsedRealtime());
                if(decision==ReviewReturnDraft.Decision.CANCEL){trace(LaunchTrace.REVIEW_RETURN_EVENT_CUTOFF);++windowSequence;enterProtectedWindow();return;}
                if(active.isEmpty()){long seq=++windowSequence;suspendReviewReturn(draft);confirmSafeWindow(event,seq,50);return;}
                // Continue through the original state/credential checks below.
            }else if(unsafe||(!draft.source.equals(event)&&!draft.pkg.equals(event))||
                (!active.isEmpty()&&!draft.source.equals(active)&&!draft.pkg.equals(active))){
                ++windowSequence;enterProtectedWindow();return;
            }else if(active.isEmpty()){
                suspendReviewReturn(draft);return;
            }
        }
        // Once armed, a real changed foreground must invalidate the authorization.
        if(Session.pending!=null&&type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){
            String active=rootPackage();
            if(!active.equals(Session.pending.pkg)){
                Session.clearAction();Session.clearCapture();updateOverlay();
            }
        }
        if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED){
            AppLauncher.Entry pending=launchReceipt;
            if(pending!=null){
                String eventPkg=e.getPackageName()==null?"":e.getPackageName().toString();
                if(protectedPackage(eventPkg)){trace(LaunchTrace.CONTENT_CUTOFF);enterProtectedWindow();return;}
                if(protectedWindow){
                    String active=rootPackage();
                    if(receiptDeviceUnsafe()||(!active.isEmpty()&&(protectedPackage(active)||!LaunchTransitionPolicy.expectedReceiptPackage(active,receiptSource,pending.packageName)))){trace(LaunchTrace.CONTENT_CUTOFF);enterProtectedWindow();}
                    // Only a confirmed matching state event can reopen the latch.
                    return;
                }
                LaunchTransitionPolicy.Outcome checked=checkReceiptSnapshot(pending,rootPackage());
                if(checked==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION){
                    // Unrelated events cannot authorize a neutral receipt.
                    if(!LaunchTransitionPolicy.expectedReceiptPackage(eventPkg,receiptSource,pending.packageName)){trace(LaunchTrace.CONTENT_CUTOFF);enterProtectedWindow();return;}
                    suspendLaunchObservation();return;
                }
                if(checked!=LaunchTransitionPolicy.Outcome.SAFE_SAME){trace(LaunchTrace.CONTENT_CUTOFF);enterProtectedWindow();}
            }else if(!protectedWindow&&!speechAllowed()){trace(LaunchTrace.CONTENT_CUTOFF);enterProtectedWindow();}
            return;
        }
        if(type!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return;
        if(e.getPackageName()==null){trace(LaunchTrace.NULL_EVENT_CUTOFF);++windowSequence;enterProtectedWindow();return;}
        String pkg=e.getPackageName().toString();
        if(launchWindowPackageObserver!=null)launchWindowPackageObserver.accept(pkg);
        long sequence=++windowSequence;
        if(protectedPackage(pkg)){
            trace(LaunchTrace.PROTECTED_EVENT_CUTOFF);
            enterProtectedWindow();
            return;
        }
        String active=rootPackage();
        boolean matchesReceipt=launchReceipt!=null&&(pkg.equals(launchReceipt.packageName)||pkg.equals(receiptSource));
        if(launchReceipt!=null&&(receiptDeviceUnsafe()||(!active.isEmpty()&&!LaunchTransitionPolicy.expectedReceiptPackage(active,receiptSource,launchReceipt.packageName)))){
            trace(LaunchTrace.ACTIVE_ROOT_CUTOFF);enterProtectedWindow();return;
        }
        LaunchTransitionPolicy.Outcome outcome=LaunchTransitionPolicy.classify(
            launchReceipt!=null,
            active.isEmpty(),
            false,
            protectedPackage(active),
            matchesReceipt
        );
        if(outcome==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION){
            suspendLaunchObservation();
        }else if(outcome==LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF){
            trace(LaunchTrace.ACTIVE_ROOT_CUTOFF);
            enterProtectedWindow();
        }
        // A previously blocked event must not be cleared on stale root or unknown app.
        if(protectedWindow||matchesReceipt||pkg.equals(rootPackage()))confirmSafeWindow(pkg,sequence,50);
        else if(BuddyListenService.instance!=null)BuddyListenService.instance.onWindowChanged();
    }
    private String packageLabel(String pkg){
        try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}
        catch(RuntimeException|android.content.pm.PackageManager.NameNotFoundException ex){return "";}
    }
    @Override public void onInterrupt() { ++windowSequence;enterProtectedWindow(); }
    @Override public void onDestroy() {
        cancelReviewReturn();if(reviewReceiverRegistered){unregisterReceiver(reviewScreenOff);reviewReceiverRegistered=false;}whatsapp.cancel();instagram.cancel();handler.removeCallbacksAndMessages(null); cancelTravel(); removeOverlay(); Session.clearCapture(); Session.clearAction();
        if(statusTts!=null){statusTts.stop();statusTts.shutdown();statusTts=null;}
        if (instance==this) {instance=null;stopService(new Intent(this,BuddyListenService.class));}
        super.onDestroy();
    }
}



