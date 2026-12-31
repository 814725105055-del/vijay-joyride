package com.vijay.joyride;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.speech.*;
import android.widget.Toast;
import java.util.ArrayList;

/** Visible foreground microphone, online speech after explicit opt-in; offline optional. */
public final class BuddyListenService extends Service {
    static BuddyListenService instance;
    private final Handler h=new Handler(Looper.getMainLooper());
    // Process-local adapter: instrumentation can supply a silent synthetic recognizer.
    // Production always starts with Android's actual on-device/system implementation.
    interface Engine {
        void setRecognitionListener(RecognitionListener listener);
        void startListening(Intent request);
        void cancel();
        void destroy();
    }
    interface EngineFactory {
        boolean offlineAvailable(Context context);
        boolean systemAvailable(Context context);
        Engine create(Context context,boolean offline);
    }
    static final EngineFactory ANDROID_ENGINES=new EngineFactory(){
        public boolean offlineAvailable(Context c){return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(c);}
        public boolean systemAvailable(Context c){return SpeechRecognizer.isRecognitionAvailable(c);}
        public Engine create(Context c,boolean offline){
            final SpeechRecognizer actual;
            if(offline){
                if(Build.VERSION.SDK_INT<31)throw new IllegalStateException("On-device speech needs Android 12 or newer");
                actual=SpeechRecognizer.createOnDeviceSpeechRecognizer(c);
            }else actual=SpeechRecognizer.createSpeechRecognizer(c);
            return new Engine(){
                public void setRecognitionListener(RecognitionListener listener){actual.setRecognitionListener(listener);}
                public void startListening(Intent request){actual.startListening(request);}
                public void cancel(){actual.cancel();}
                public void destroy(){actual.destroy();}
            };
        }
    };
    static EngineFactory engines=ANDROID_ENGINES;
    private Engine recognizer;
    private boolean listening, manual, stopped;
    private long armedUntil;
    private int failures, generation;
    private SpeechFallback fallback;
    private boolean networkAllowed;
    private String requestedLanguage;
    private boolean receiverRegistered;
    private Toast launchFeedback;
    private long protectedBackoffMs=LaunchTransitionPolicy.BASE_PROTECTED_DELAY_MS;
    private final VoiceSessionController session=new VoiceSessionController();
    private long activeTurnToken=-1L;
    private long activeTtsPauseToken=-1L;
    private long manualLeaseGeneration;
    // Process-local, fixed vocabulary only. No transcript, audio, app contents,
    // persistent history or upload. The ongoing notification shows the latest stage.
    enum Diagnostic {
        READY("No speech yet"), CAPTURE_STARTED("Speech began"), CAPTURE_ENDED("Capture ended"),
        FINAL_RECOGNIZED("Final result received"), NO_WAKE("Final result: no wake"),
        NO_MATCH("No speech match"), ENGINE_ERROR("Recognizer error"),
        WAKE_ACCEPTED("Wake accepted"), LAUNCH_ACCEPTED("Launch accepted"),
        LAUNCH_REQUESTED("Android launch requested"), FOREGROUND_VERIFIED("Target foreground verified"),
        LOCAL_COMPLETED("Local task completed"), REJECTED("Command refused or not verified"), PROTECTED("Protected: paused");
        final String label;
        Diagnostic(String label){this.label=label;}
    }
    private Diagnostic diagnostic=Diagnostic.READY;
    Diagnostic diagnostic(){return diagnostic;}
    void markDiagnostic(Diagnostic stage){if(!stopped)diagnostic=stage;}
    private void captureDiagnostic(Diagnostic stage){
        markDiagnostic(stage);
        if(!stopped)getSystemService(NotificationManager.class).notify(ID,notice(stage.label));
    }
    private final BroadcastReceiver screenReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){
                session.pauseForProtectedWindow();
                armedUntil=0;release();clearAmplitude();clearLaunchFeedback();markDiagnostic(Diagnostic.PROTECTED);
                protectedBackoffMs=LaunchTransitionPolicy.BASE_PROTECTED_DELAY_MS;
                if(h!=null)h.removeCallbacksAndMessages(null);
                if(JoyControls.instance!=null)JoyControls.instance.cancelVoiceWork();
                getSystemService(NotificationManager.class).notify(ID,notice("Paused while screen is off"));
            }else if(Intent.ACTION_SCREEN_ON.equals(i.getAction())||Intent.ACTION_USER_PRESENT.equals(i.getAction())){
                JoyControls j=JoyControls.instance;
                session.resumeFromSafeWindow(j!=null&&j.speechAllowed(),!locked());
                protectedBackoffMs=LaunchTransitionPolicy.BASE_PROTECTED_DELAY_MS;
                h.removeCallbacksAndMessages(null);h.post(BuddyListenService.this::listen);
            }
        }
    };
    private long dispatchToken;
    private void clearAmplitude(){if(JoyControls.instance!=null)JoyControls.instance.clearVoiceAmplitude();}
    /** Pause mic while Buddy's own TTS speaks so Buddy cannot activate itself. */
    long onTtsStarted(){
        ++dispatchToken;
        long token=session.onTtsStarted();
        activeTtsPauseToken=token;
        armedUntil=0;release();clearAmplitude();h.removeCallbacksAndMessages(null);
        return token;
    }
    /** Resume mic after own TTS terminal callback only on a fresh safe awake window. */
    void onTtsFinished(long ttsToken){
        if(stopped)return;
        JoyControls c=JoyControls.instance;
        boolean safe=c!=null&&c.speechAllowed();
        boolean resumed=session.onTtsFinished(ttsToken,safe,!locked());
        if(ttsToken==activeTtsPauseToken)activeTtsPauseToken=-1L;
        if(resumed&&!manual&&!listening){
            h.removeCallbacksAndMessages(null);
            h.postDelayed(this::listen,250);
        }
    }
    void suspendForLaunchTransition(){
        ++dispatchToken;
        session.pauseForProtectedWindow();
        armedUntil=0;release();clearAmplitude();clearLaunchFeedback();h.removeCallbacksAndMessages(null);
        if(stopped)return;
        protectedBackoffMs=LaunchTransitionPolicy.BASE_PROTECTED_DELAY_MS;
        getSystemService(NotificationManager.class).notify(ID,notice("Launching app • paused during transition"));
        h.postDelayed(this::listen,LaunchTransitionPolicy.BASE_PROTECTED_DELAY_MS);
    }
    void cutoffForProtectedWindow(){
        ++dispatchToken;
        session.pauseForProtectedWindow();
        armedUntil=0;release();clearAmplitude();clearLaunchFeedback();h.removeCallbacksAndMessages(null);
        if(stopped)return;
        markDiagnostic(Diagnostic.PROTECTED);
        long delay=protectedBackoffMs;
        protectedBackoffMs=LaunchTransitionPolicy.nextProtectedDelayMs(delay);
        getSystemService(NotificationManager.class).notify(ID,notice("Paused on protected screen"));
        h.postDelayed(this::listen,delay);
    }
    void onWindowChanged(){
        JoyControls c=JoyControls.instance;
        if(c==null||!c.speechAllowed()){cutoffForProtectedWindow();return;}
        session.resumeFromSafeWindow(true,!locked());
        protectedBackoffMs=LaunchTransitionPolicy.BASE_PROTECTED_DELAY_MS;
        if(!stopped&&!manual&&!listening&&!session.ttsActive()){h.removeCallbacksAndMessages(null);h.post(this::listen);}
    }
    private void stopNow(){
        ++dispatchToken;++manualLeaseGeneration;
        session.stop();
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.PAUSED,0,0);
        stopped=true;armedUntil=0;release();clearAmplitude();clearLaunchFeedback();h.removeCallbacksAndMessages(null);
        if(JoyControls.instance!=null)JoyControls.instance.cancelVoiceWork();
        stopSelf();
    }
    /** No actions from partial transcripts. An explicit stop invalidates queued callbacks. */
    void routeCompletedTranscript(String transcript){
        JoyControls c=JoyControls.instance;
        if(stopped||locked()||c==null||!c.speechAllowed()){cutoffForProtectedWindow();return;}
        markDiagnostic(Diagnostic.FINAL_RECOGNIZED);
        String cmd=WakeCommand.extract(transcript,SystemClock.elapsedRealtime()<armedUntil);
        armedUntil=0;
        clearAmplitude();
        if(WakeCommand.stop(cmd)){stopNow();return;}
        if(cmd==null){captureDiagnostic(Diagnostic.NO_WAKE);h.postDelayed(this::listen,100);return;}
        markDiagnostic(Diagnostic.WAKE_ACCEPTED);
        final long runToken=++dispatchToken;
        c.reactVoice(BuddyFaceView.Mood.LISTEN,"Buddy listening",cmd.isEmpty()?7000:0);
        voiceStage("Wake detected • listening",false);
        if(cmd.isEmpty()){
            armedUntil=SystemClock.elapsedRealtime()+7000;
            h.postDelayed(this::listen,100);
            return;
        }
        // Give the face one frame to show listening before the working/launch state.
        h.postDelayed(()->{
            if(stopped||BuddyToolRouter.isStale(runToken,dispatchToken)||locked()||JoyControls.instance!=c||!c.speechAllowed()){
                if(!stopped&&!BuddyToolRouter.isStale(runToken,dispatchToken))cutoffForProtectedWindow();
                return;
            }
            session.markExecuting();
            c.launchFromTranscript(cmd);
            h.postDelayed(this::listen,100);
        },260);
    }

    private static final int ID=1601;
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(i!=null&&"stop".equals(i.getAction())){stopNow();return START_NOT_STICKY;}
        if(instance==this){h.removeCallbacksAndMessages(null);release();manual=false;stopped=false;armedUntil=0;failures=0;++manualLeaseGeneration;}
        session.startSession();
        diagnostic=Diagnostic.READY;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("buddy_mic","Buddy Beta microphone",NotificationManager.IMPORTANCE_LOW));
        networkAllowed=i!=null&&i.getBooleanExtra("allowNetworkSpeech",false);
        try{startForeground(ID,notice("Starting Hey Buddy speech…"),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);}
        catch(RuntimeException ex){stopSelf();return START_NOT_STICKY;}
        instance=this;
        if(!receiverRegistered){
            IntentFilter screen=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            screen.addAction(Intent.ACTION_SCREEN_ON);screen.addAction(Intent.ACTION_USER_PRESENT);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(screenReceiver,screen,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenReceiver,screen);
            receiverRegistered=true;
        }
        boolean offline=!networkAllowed&&engines.offlineAvailable(this);
        requestedLanguage=BuddyLanguage.recognize(getSharedPreferences("buddy_setup",MODE_PRIVATE).getInt("language",0));
        fallback=new SpeechFallback(requestedLanguage,offline,networkAllowed,engines.systemAvailable(this));
        if(fallback.current()==null){terminal("No speech provider available. Open Buddy and choose online speech, or install an optional offline language pack.");return START_NOT_STICKY;}
        h.post(this::listen);
        return START_NOT_STICKY;
    }
    private Notification notice(String message){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,BuddyListenService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,"buddy_mic").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Buddy Beta").setContentText(message+" • last: "+diagnostic.label)
            .setStyle(new Notification.BigTextStyle().bigText(message+"\nLast stage: "+diagnostic.label))
            .setContentIntent(open).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(new Notification.Action.Builder(null,"Stop listening",stop).build()).build();
    }
    private void clearLaunchFeedback(){
        if(launchFeedback!=null){launchFeedback.cancel();launchFeedback=null;}
    }
    void voiceStage(String message,boolean showText){
        clearLaunchFeedback();
        getSystemService(NotificationManager.class).notify(ID,notice(message));
        if(showText){launchFeedback=Toast.makeText(this,message,Toast.LENGTH_SHORT);launchFeedback.show();}
    }
    void status(String message){
        getSystemService(NotificationManager.class).notify(ID,notice(message));
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
    }
    private void terminal(String message){
        status(message);
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("buddy_speech_help","Buddy Beta speech help",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open=PendingIntent.getActivity(this,19,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        try{nm.notify(1901,new Notification.Builder(this,"buddy_speech_help").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Buddy Beta voice needs attention").setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setContentIntent(open).setAutoCancel(true).build());}catch(SecurityException ignored){}
        stopSelf();
    }
    private void advance(String reason){
        release();armedUntil=0;failures=0;
        if(fallback==null||!fallback.next()){terminal(reason+" Open Buddy to select another speech mode.");return;}
        SpeechFallback.Mode next=fallback.current();
        status("Trying "+next.language()+" • "+(next.offline()?"offline":"system speech (network may be used)"));
        h.postDelayed(this::listen,250);
    }
    long pauseForManual(){
        if(stopped)return -1L;
        long lease=++manualLeaseGeneration;
        manual=true;++dispatchToken;armedUntil=0;
        session.cancelTurnForManual();activeTurnToken=-1L;
        h.removeCallbacksAndMessages(null);release();clearAmplitude();
        return lease;
    }
    void resumeAfterManual(long lease){
        if(stopped||!manual||lease<0||lease!=manualLeaseGeneration)return;
        manual=false;long fresh=++manualLeaseGeneration;
        JoyControls c=JoyControls.instance;
        session.resumeFromSafeWindow(c!=null&&c.speechAllowed(),!locked());
        h.postDelayed(()->{if(!manual&&!stopped&&fresh==manualLeaseGeneration)listen();},350);
    }
    void abandonManual(long lease){
        if(!stopped&&manual&&lease>=0&&lease==manualLeaseGeneration)stopNow();
    }
    void stopForPlainTextMode(){stopNow();}
    private void release(){
        generation++;listening=false;
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();recognizer=null;}
    }
    private boolean locked(){KeyguardManager k=getSystemService(KeyguardManager.class);PowerManager p=getSystemService(PowerManager.class);return (k!=null&&k.isDeviceLocked())||(p!=null&&!p.isInteractive());}
    private VoiceSessionController.ErrorKind classifySpeechError(int e){
        if(e==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)return VoiceSessionController.ErrorKind.PERMISSION_OR_SERVICE_ABSENT;
        if(e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED||e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)return VoiceSessionController.ErrorKind.LANGUAGE_UNAVAILABLE;
        if(e==SpeechRecognizer.ERROR_NO_MATCH||e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT)return VoiceSessionController.ErrorKind.NO_MATCH_OR_TIMEOUT;
        if(e==SpeechRecognizer.ERROR_RECOGNIZER_BUSY)return VoiceSessionController.ErrorKind.BUSY;
        if(e==SpeechRecognizer.ERROR_NETWORK||e==SpeechRecognizer.ERROR_NETWORK_TIMEOUT
            ||(Build.VERSION.SDK_INT>=31&&e==SpeechRecognizer.ERROR_SERVER_DISCONNECTED))return VoiceSessionController.ErrorKind.NETWORK;
        return VoiceSessionController.ErrorKind.OTHER;
    }
    private void listen(){
        if(stopped||manual||listening||session.ttsActive())return;
        if(!getSystemService(PowerManager.class).isInteractive())return;
        if(fallback==null||fallback.current()==null){terminal("Speech provider unavailable. Open Buddy to configure speech or type manually.");return;}
        if(locked()||JoyControls.instance==null||!JoyControls.instance.speechAllowed()||JoyControls.instance.voiceBusy()){
            long delay=protectedBackoffMs;
            protectedBackoffMs=LaunchTransitionPolicy.nextProtectedDelayMs(delay);
            armedUntil=0;h.postDelayed(this::listen,delay);return;
        }
        protectedBackoffMs=LaunchTransitionPolicy.BASE_PROTECTED_DELAY_MS;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            terminal("Microphone permission needed. Allow Microphone in Settings or type commands manually.");return;
        }
        final long turnTok=session.beginTurn(true,!locked(),manual);
        if(turnTok<0)return;
        activeTurnToken=turnTok;
        final int token=++generation;
        try{
            SpeechFallback.Mode mode=fallback.current();
            if(recognizer==null){
                if(mode.offline()&&Build.VERSION.SDK_INT>=31)recognizer=engines.create(this,true);
                else if(!mode.offline()&&networkAllowed)recognizer=engines.create(this,false);
                else {session.onError(turnTok,VoiceSessionController.ErrorKind.LANGUAGE_UNAVAILABLE);advance("Offline speech unavailable.");return;}
            }
            recognizer.setRecognitionListener(new RecognitionListener(){
                private boolean active(){return !stopped&&listening&&token==generation&&turnTok==activeTurnToken;}
                public void onReadyForSpeech(Bundle b){
                    if(active())getSystemService(NotificationManager.class).notify(ID,notice("Hey Buddy ready • "+mode.language()+" • "+(mode.offline()?"offline":"system speech")+(mode.language().equals(requestedLanguage)?"":" • fallback from "+requestedLanguage)));
                }
                public void onBeginningOfSpeech(){if(active())captureDiagnostic(Diagnostic.CAPTURE_STARTED);}
                public void onRmsChanged(float r){
                    if(active()&&JoyControls.instance!=null&&JoyControls.instance.speechAllowed())
                        JoyControls.instance.updateVoiceAmplitude(r);
                }
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){if(active()){clearAmplitude();captureDiagnostic(Diagnostic.CAPTURE_ENDED);}}
                public void onPartialResults(Bundle b){}
                public void onEvent(int e,Bundle b){}
                public void onError(int e){
                    if(!active())return;
                    listening=false;
                    activeTurnToken=-1L;
                    clearAmplitude();
                    VoiceSessionController.ErrorKind kind=classifySpeechError(e);
                    VoiceSessionController.Decision d=session.onError(turnTok,kind);
                    if(!d.accept)return;
                    if(d.stopService){terminal(d.userMessage);return;}
                    if(d.advanceFallback){advance(d.userMessage);return;}
                    boolean normal=kind==VoiceSessionController.ErrorKind.NO_MATCH_OR_TIMEOUT;
                    markDiagnostic(normal?Diagnostic.NO_MATCH:Diagnostic.ENGINE_ERROR);
                    if(d.destroyRecognizer)release();
                    if(!normal)getSystemService(NotificationManager.class).notify(ID,notice(d.userMessage));
                    h.postDelayed(BuddyListenService.this::listen,d.retryDelayMs);
                }
                public void onResults(Bundle b){
                    if(!active())return;
                    listening=false;failures=0;
                    if(!session.onFinalResult(turnTok)){activeTurnToken=-1L;return;}
                    activeTurnToken=-1L;
                    ArrayList<String> words=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(words!=null&&!words.isEmpty())routeCompletedTranscript(words.get(0));
                    else {armedUntil=0;markDiagnostic(Diagnostic.NO_MATCH);h.postDelayed(BuddyListenService.this::listen,VoiceSessionController.NO_MATCH_DELAY_MS);}
                }
            });
            Intent request=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,mode.language())
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,mode.offline()).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            listening=true;recognizer.startListening(request);
            h.postDelayed(()->{
                if(listening&&generation==token&&turnTok==activeTurnToken){
                    activeTurnToken=-1L;
                    session.onError(turnTok,VoiceSessionController.ErrorKind.NO_MATCH_OR_TIMEOUT);
                    release();
                    h.postDelayed(this::listen,300);
                }
            },20000);
        }catch(RuntimeException ex){
            activeTurnToken=-1L;
            VoiceSessionController.Decision d=session.onError(turnTok,VoiceSessionController.ErrorKind.OTHER);
            release();
            if(d.advanceFallback){advance("Speech provider could not start.");}
            else h.postDelayed(this::listen,Math.max(1000L,d.retryDelayMs));
        }
    }
    @Override public void onDestroy(){++manualLeaseGeneration;session.stop();stopped=true;armedUntil=0;activeTurnToken=-1L;clearAmplitude();clearLaunchFeedback();h.removeCallbacksAndMessages(null);release();if(JoyControls.instance!=null)JoyControls.instance.cancelVoiceWork();if(receiverRegistered){unregisterReceiver(screenReceiver);receiverRegistered=false;}if(instance==this)instance=null;super.onDestroy();}
}


