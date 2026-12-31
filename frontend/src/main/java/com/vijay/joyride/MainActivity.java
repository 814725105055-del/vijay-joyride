package com.vijay.joyride;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final int VOICE=42;
    private static final int TEAL=0xff176b61, INK=0xff17312c, MUTED=0xff536963;
    private EditText key, model, prompt;
    private Spinner provider, language;
    private TextView status, output, captureLabel, proposalLabel, taskDashboard;
    private Button send, approve, discard, speak;
    private Switch autoSpeak, offlineOnly;
    private LinearLayout settingsPanel,snapshotPanel;
    private Button settingsButton, speakerButton;
    private android.speech.SpeechRecognizer offlineRecognizer;
    private SpeechModelRecovery speechModelRecovery;
    private boolean voiceActive, externalVoice;
    private long voiceSequence;
    private static final int AUDIO_PERMISSION=43, PHOTO_PICK=44, CODE_EXPORT=48, VIDEO_EXPORT_PICK=49, VIDEO_EXPORT_SAVE=50;
    private android.content.SharedPreferences lessons;
    private Session.Action proposal;
    private long proposalCapture;
    private String lastReply="";
    private CodeExport.Plan pendingExport;
    private static final class MediaJob {
        final android.net.Uri inputUri;
        final String inputDisplayName;
        final boolean inputNameKnown;
        final long durationMs;
        final MediaTrimSpec spec;
        final java.io.File stagedFile;
        final long stagedBytes;
        final String stagedSha256;
        final boolean stageVerified;
        MediaJob(android.net.Uri inputUri,String inputDisplayName,boolean inputNameKnown,long durationMs,MediaTrimSpec spec,java.io.File stagedFile,long stagedBytes,String stagedSha256,boolean stageVerified){
            this.inputUri=inputUri;this.inputDisplayName=inputDisplayName;this.inputNameKnown=inputNameKnown;
            this.durationMs=durationMs;this.spec=spec;this.stagedFile=stagedFile;
            this.stagedBytes=stagedBytes;this.stagedSha256=stagedSha256;this.stageVerified=stageVerified;
        }
    }
    private static final class RetainedState {
        final CodeExport.Plan codePlan;
        final MediaJob mediaJob;
        RetainedState(CodeExport.Plan codePlan,MediaJob mediaJob){this.codePlan=codePlan;this.mediaJob=mediaJob;}
    }
    private MediaJob pendingMedia;
    private boolean mediaBusy;
    private java.util.concurrent.atomic.AtomicBoolean mediaCancelled;
    private Button videoExportButton, cancelVideoButton;
    private TextToSpeech tts;
    private boolean ttsReady, busy;
    private BuddyFaceView avatar;
    private int localWork; private long workWindow;
    private long faceStamp;
    private int previewMood;
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());

    @Override public Object onRetainNonConfigurationInstance(){
        // Only retain staged/awaiting-save work; active worker threads are cancelled on destroy.
        return new RetainedState(pendingExport,mediaBusy?null:pendingMedia);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(!WelcomeActivity.completed(this)){startActivity(new Intent(this,WelcomeActivity.class));finish();return;}
        Object retained=getLastNonConfigurationInstance();
        if(retained instanceof RetainedState){
            RetainedState rs=(RetainedState)retained;
            pendingExport=rs.codePlan;
            pendingMedia=rs.mediaJob;
        }else{
            purgeStagedVideos();
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        lessons=getSharedPreferences("buddy_lessons",MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true); scroll.setBackgroundColor(0xfff3f7f5);
        LinearLayout main=new LinearLayout(this); main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(dp(20),dp(20),dp(20),dp(24)); main.setFitsSystemWindows(true);
        scroll.addView(main); setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            scroll.setPadding(i.left,i.top,i.right,i.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout hero=new LinearLayout(this);hero.setOrientation(LinearLayout.HORIZONTAL);hero.setGravity(Gravity.CENTER_VERTICAL);
        avatar=new BuddyFaceView(this);hero.addView(avatar,new LinearLayout.LayoutParams(dp(58),dp(58)));
        TextView heading=new TextView(this);heading.setText("Buddy Beta");heading.setTextColor(INK);heading.setTextSize(30);heading.setTypeface(null,android.graphics.Typeface.BOLD);
        hero.addView(heading);main.addView(hero);
        label(main,"Ready to help • உன் உதவியாளர்",15,MUTED);
        button(main,"Start Buddy",this::startHandsFree);
        button(main,"Stop background listening",()->{stopService(new Intent(this,BuddyListenService.class));toast("Background listening stopped.");});
        prompt=field(main,"Say or type a command…",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        prompt.setMinLines(2);prompt.setSaveEnabled(false);
        button(main,"🎙 Speak to Buddy",this::listen);
        send=button(main,"Send",this::confirmSend);
        button(main,"Prompt Studio • coding & content",this::showPromptStudio);
        button(main,"Export code file (review & verify)",this::showCodeExportDialog);
        videoExportButton=button(main,"Trim & mute video (MP4 • beta)",this::showVideoTrimPicker);
        cancelVideoButton=button(main,"Cancel video export",this::cancelVideoExport);
        cancelVideoButton.setVisibility(View.GONE);
        button(main,"Local notes (opt-in)",this::showLocalNotesDialog);
        output=label(main,"",16,INK);output.setTextIsSelectable(true);
        taskDashboard=label(main,"",14,0xffe1f7f4);
        taskDashboard.setPadding(dp(14),dp(10),dp(14),dp(10));taskDashboard.setMaxLines(7);
        android.graphics.drawable.GradientDrawable panel=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff153448,0xff24475c});
        panel.setCornerRadius(dp(14));taskDashboard.setBackground(panel);
        refreshDashboard();
        proposalLabel=label(main,"",16,INK);proposalLabel.setTextIsSelectable(true);
        approve=button(main,"Approve one action and return to app",this::approveAction);
        discard=button(main,"Cancel proposed / armed action",()->{Session.clearAction();clearProposal();if(JoyControls.instance!=null)JoyControls.instance.updateOverlay();BuddyTaskStatus.set(BuddyTaskStatus.Phase.IDLE,0,0);refreshDashboard();toast("Action cancelled.");});
        LinearLayout quick=new LinearLayout(this);quick.setOrientation(LinearLayout.HORIZONTAL);main.addView(quick);
        speakerButton=button(quick,getSharedPreferences("buddy_setup",MODE_PRIVATE).getBoolean("sound",true)?"Speaker on":"Speaker off",()->autoSpeak.setChecked(!autoSpeak.isChecked()));
        speakerButton.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        settingsButton=button(quick,"Settings",()->{
            boolean show=settingsPanel.getVisibility()!=View.VISIBLE;
            settingsPanel.setVisibility(show?View.VISIBLE:View.GONE);settingsButton.setText(show?"Close settings":"Settings");
        });
        settingsButton.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        Button photoButton=button(quick,"Photo",this::pickPhoto);photoButton.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        snapshotPanel=new LinearLayout(this);snapshotPanel.setOrientation(LinearLayout.VERTICAL);main.addView(snapshotPanel);
        captureLabel=label(snapshotPanel,"No snapshot",14,MUTED);
        label(snapshotPanel,"Local app context only. No screenshot collected or uploaded.",13,MUTED);
        button(snapshotPanel,"Discard app context",()->{Session.clearCapture();Session.clearAction();clearProposal();refreshCapture();});
        snapshotPanel.setVisibility(View.GONE);

        settingsPanel=new LinearLayout(this);settingsPanel.setOrientation(LinearLayout.VERTICAL);main.addView(settingsPanel);
        section(settingsPanel,"Voice & learning");
        language=new Spinner(this);language.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,BuddyLanguage.LABELS));settingsPanel.addView(language);
        language.setSelection(BuddyLanguage.safe(getSharedPreferences("buddy_setup",MODE_PRIVATE).getInt("language",0)));
        language.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id){getSharedPreferences("buddy_setup",MODE_PRIVATE).edit().putInt("language",pos).apply();}
            public void onNothingSelected(AdapterView<?> p){}
        });
        offlineOnly=new Switch(this);offlineOnly.setText("Offline-only voice (optional)");offlineOnly.setChecked(getSharedPreferences("buddy_setup",MODE_PRIVATE).getBoolean("offline",false));settingsPanel.addView(offlineOnly);offlineOnly.setOnCheckedChangeListener((b,c)->getSharedPreferences("buddy_setup",MODE_PRIVATE).edit().putBoolean("offline",c).apply());
        autoSpeak=new Switch(this);autoSpeak.setText("Speaker • spoken replies and action status");autoSpeak.setChecked(getSharedPreferences("buddy_setup",MODE_PRIVATE).getBoolean("sound",true));settingsPanel.addView(autoSpeak);autoSpeak.setOnCheckedChangeListener((b,c)->{getSharedPreferences("buddy_setup",MODE_PRIVATE).edit().putBoolean("sound",c).apply();speakerButton.setText(c?"Speaker on":"Speaker off");if(!c){if(tts!=null)tts.stop();if(JoyControls.instance!=null)JoyControls.instance.stopStatusSpeech();}});
        speechModelRecovery=new SpeechModelRecovery(this,msg->{output.setText(msg);toast(msg);});
        button(settingsPanel,"Check / install offline speech language",()->{
            stopOffline();stopService(new Intent(this,BuddyListenService.class));speechModelRecovery.check(languageTag());
        });
        button(settingsPanel,"Teach Buddy a shortcut",this::teachHelp);
        button(settingsPanel,"Saved offline lessons",this::showLessons);
        speak=button(settingsPanel,"Read response aloud",()->{
            if(autoSpeak.isChecked()&&ttsReady&&!lastReply.isEmpty()&&prepareVoice())tts.speak(lastReply,TextToSpeech.QUEUE_FLUSH,null,"joy-reply");
            else toast("No compatible voice or response.");
        });speak.setEnabled(false);
        button(settingsPanel,"Clear conversation",()->{lastReply="";output.setText("");speak.setEnabled(false);prompt.setText("");});
        section(settingsPanel,"Cursor");
        int size=getSharedPreferences("buddy_setup",MODE_PRIVATE).getInt("cursor_size",60);
        TextView sizeText=label(settingsPanel,"Size: "+size+" dp",14,MUTED);
        SeekBar sizeBar=new SeekBar(this);sizeBar.setMax(56);sizeBar.setProgress(Math.max(0,Math.min(56,size-44)));settingsPanel.addView(sizeBar);
        sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){int newSize=b.getProgress()+44;getSharedPreferences("buddy_setup",MODE_PRIVATE).edit().putInt("cursor_size",newSize).apply();if(JoyControls.instance!=null)JoyControls.instance.applyCursorSize();}
            public void onProgressChanged(SeekBar b,int progress,boolean fromUser){sizeText.setText("Size: "+(progress+44)+" dp");}
        });
        button(settingsPanel,"Preview Buddy animation",()->{
            BuddyFaceView.Mood[] moods={BuddyFaceView.Mood.WORK,BuddyFaceView.Mood.HAPPY,BuddyFaceView.Mood.SAD,BuddyFaceView.Mood.TIRED,BuddyFaceView.Mood.LISTEN};
            BuddyFaceView.Mood item=moods[previewMood++%moods.length];mood(item,"Preview: "+item.name().toLowerCase(Locale.ROOT),3000);
        });
        section(settingsPanel,"Online AI connection");
        label(settingsPanel,"Local commands need no account. Optional AI sends only the current reviewed text; screen images and prior messages are never attached. API charges and free-tier limits vary.",13,MUTED);
        provider=new Spinner(this);provider.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Gemini API (if eligible for free tier)","OpenAI API"}));settingsPanel.addView(provider);
        model=field(settingsPanel,"Supported model ID",InputType.TYPE_CLASS_TEXT);model.setText("gemini-3.1-flash-lite");
        provider.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){model.setText(pos==0?"gemini-3.1-flash-lite":"gpt-4o-mini");if(key!=null)key.setText("");}
            @Override public void onNothingSelected(AdapterView<?> parent){}
        });
        key=field(settingsPanel,"API key (session only)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);key.setSaveEnabled(false);model.setSaveEnabled(false);
        section(settingsPanel,"Permissions & tools");
        status=label(settingsPanel,"Checking controls…",14,MUTED);
        button(settingsPanel,"Replay setup & permissions",()->startActivity(new Intent(this,WelcomeActivity.class)));
        button(settingsPanel,"Open accessibility settings",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button(settingsPanel,"Review battery settings",()->{try{startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}catch(RuntimeException e){toast("Open Android battery settings manually.");}});
        if(android.os.Build.MANUFACTURER.toLowerCase(Locale.ROOT).contains("honor"))label(settingsPanel,"HONOR / MagicOS: search Settings for App launch and review Buddy's Run in background setting if needed.",13,MUTED);
        button(settingsPanel,"Browse installed apps",()->chooseApp(""));
        button(settingsPanel,"Share a photo",this::pickPhoto);
        button(settingsPanel,"Allow contact lookup for voice messages",()->requestPermissions(new String[]{android.Manifest.permission.READ_CONTACTS},45));
        button(settingsPanel,"Allow active message reading",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        settingsPanel.setVisibility(View.GONE);

        clearProposal();
        tts=new TextToSpeech(this,s->ttsReady=s==TextToSpeech.SUCCESS);
        refreshCapture();
        handler.postDelayed(expiryCheck,1000);
        maybeVoice(getIntent());
    }
    private final Runnable expiryCheck=new Runnable(){
        @Override public void run() {
            if (!Session.fresh() && snapshotPanel!=null && snapshotPanel.getVisibility()==View.VISIBLE) { clearProposal(); refreshCapture(); }
            refreshDashboard();
            handler.postDelayed(this,1000);
        }
    };
    @Override protected void onResume(){super.onResume(); if(status!=null) refreshCapture();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent); setIntent(intent); clearProposal(); refreshCapture(); maybeVoice(intent);}
    private void maybeVoice(Intent intent){
        if(intent!=null&&Session.consumeVoice(intent.getStringExtra("voiceToken"))){
            intent.removeExtra("voiceToken");handler.postDelayed(()->{if(!isDestroyed()&&!locked()&&!busy)listen();},400);
        }
    }
    private void mood(BuddyFaceView.Mood value,String status,long millis){
        long stamp=++faceStamp;
        if(avatar!=null) avatar.setMood(value,status);
        if(JoyControls.instance!=null)JoyControls.instance.react(value,status,millis);
        if(millis>0)handler.postDelayed(()->{if(stamp==faceStamp&&avatar!=null)avatar.setMood(BuddyFaceView.Mood.IDLE,"Buddy ready");},millis);
    }
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(LinearLayout parent,String s,int sp,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color); t.setPadding(0,dp(8),0,dp(8));parent.addView(t);return t;
    }
    private void section(LinearLayout main,String s){TextView t=label(main,s,20,TEAL);t.setTypeface(null,android.graphics.Typeface.BOLD);t.setPadding(0,dp(23),0,dp(8));}
    private EditText field(LinearLayout parent,String hint,int type){
        EditText e=new EditText(this); e.setHint(hint);e.setTextColor(INK);e.setInputType(type);e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);e.setSaveEnabled(false); parent.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;
    }
    private Button button(LinearLayout parent,String title,Runnable action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(title);b.setOnClickListener(v->action.run());parent.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private void refreshDashboard(){
        if(taskDashboard==null)return;
        BuddyTaskStatus.Snapshot state=BuddyTaskStatus.current();
        BuddyListenService listener=BuddyListenService.instance;
        String mic=listener==null?"Voice service: OFF":"Voice service: active";
        String stage=listener==null?"Voice stage: not active":"Voice stage: "+listener.diagnostic().label;
        String controls=JoyControls.instance==null?"Controls: OFF":"Controls: connected";
        String text="BUDDY • TASK CENTER\n"+mic+" | "+controls+"\n"+stage+"\n"+state.phase().label
            +(state.total()>0?" • "+state.completed()+"/"+state.total():"");
        // The latest generated local result (no raw transcript) is available
        // when the user returns to the app. Limit dashboard length; typed output remains full.
        if(!state.localResult().isEmpty())text+="\n"+state.localResult().substring(0,Math.min(200,state.localResult().length()));
        if(!text.contentEquals(taskDashboard.getText()))taskDashboard.setText(text);
    }
    private void refreshCapture(){
        status.setText(JoyControls.instance==null?"Controls disabled":"Controls connected • long-press Buddy to pause");
        if(Session.fresh()){
            snapshotPanel.setVisibility(View.VISIBLE);
            captureLabel.setText("Local app: "+Session.packageName+" • expires in 60 seconds");
        }else{
            Session.clearCapture();snapshotPanel.setVisibility(View.GONE);
            captureLabel.setText("No active app context. Switch apps and tap Buddy.");
        }
    }
    private int languageIndex(){return language==null?0:BuddyLanguage.safe(language.getSelectedItemPosition());}
    private String languageTag(){return BuddyLanguage.recognize(languageIndex());}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private Intent recognitionIntent(){
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,languageTag());
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3);
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,offlineOnly.isChecked());
        return i;
    }
    private void startHandsFree(){
        if(JoyControls.instance==null){
            new AlertDialog.Builder(this).setTitle("Vijay, Accessibility permission needed")
                .setMessage("Enable Buddy Beta Controls manually. Stop the old Buddy listener first; this separate test does not change the old app or Gemini.")
                .setPositiveButton("Open settings",(d,w)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).setNegativeButton("Cancel",null).show();return;
        }
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},46);return;
        }
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},47);return;
        }
        android.content.SharedPreferences setup=getSharedPreferences("buddy_setup",MODE_PRIVATE);
        if(!offlineOnly.isChecked()&&setup.getBoolean("handsfree_online_chosen",false)){startHandsFreeService(true);return;}
        if(offlineOnly.isChecked()&&setup.getBoolean("handsfree_offline_chosen",false)){startHandsFreeService(false);return;}
        new AlertDialog.Builder(this).setTitle("Enable Buddy Beta?")
            .setMessage("Use the selected Android speech provider. Online mode may send microphone audio to that provider over the internet while Buddy's visible microphone notification is running. Stop background listening anytime. Buddy never accesses payment or banking apps. Offline speech is optional.")
            .setPositiveButton("Use online speech",(d,w)->{setup.edit().putBoolean("handsfree_online_chosen",true).putBoolean("offline",false).apply();offlineOnly.setChecked(false);startHandsFreeService(true);})
            .setNeutralButton("Offline only",(d,w)->{setup.edit().putBoolean("handsfree_offline_chosen",true).putBoolean("offline",true).apply();offlineOnly.setChecked(true);startHandsFreeService(false);})
            .setNegativeButton("Cancel",null).show();
    }
    private void startHandsFreeService(boolean network){
        try{
            stopOffline();JoyControls.instance.showOverlay();
            startForegroundService(new Intent(this,BuddyListenService.class).putExtra("allowNetworkSpeech",network));
            handler.postDelayed(()->{if(!isDestroyed())moveTaskToBack(true);},850);
        }catch(RuntimeException e){toast("Microphone service could not start. Review permissions.");}
    }
    private void listen(){
        if(!offlineOnly.isChecked()){new AlertDialog.Builder(this).setTitle("Online speech?").setMessage("Your selected Android speech provider may process this one recording online. No automatic upload by Buddy.").setNegativeButton("Cancel",null).setPositiveButton("Listen",(d,w)->listenAuthorized()).show();return;}
        listenAuthorized();
    }
    private void listenAuthorized(){
        if(locked())return;
        if(voiceActive){toast("Already listening. Finish your command.");return;}
        if(busy){toast("AI request is still running. Try again shortly.");return;}
        if(tts!=null)tts.stop();
        if(JoyControls.instance!=null)JoyControls.instance.stopStatusSpeech();
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},AUDIO_PERMISSION);return;
        }
        boolean offline=offlineOnly.isChecked();
        if(offline&&(Build.VERSION.SDK_INT<31||!android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this))){
            output.setText("Offline speech unavailable on this device. Turn off Offline-only or type a command.");return;
        }
        if(!offline&&!android.speech.SpeechRecognizer.isRecognitionAvailable(this)){listenSystem();return;}
        stopOffline();if(BuddyListenService.instance!=null)BuddyListenService.instance.pauseForManual();voiceActive=true;long stamp=++voiceSequence;
        output.setText("Listening… Speak one command.");mood(BuddyFaceView.Mood.LISTEN,"Buddy listening",0);
        try{
            offlineRecognizer=offline?android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(this):android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            offlineRecognizer.setRecognitionListener(new android.speech.RecognitionListener(){
                private boolean active(){return voiceActive&&stamp==voiceSequence;}
                public void onReadyForSpeech(Bundle b){}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){if(active())output.setText("Understanding your command…");}
                public void onError(int error){
                    if(!active())return;stopOffline();
                    String reason=switch(error){
                        case android.speech.SpeechRecognizer.ERROR_NO_MATCH,android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT->"No speech understood. Tap microphone once and try again.";
                        case android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY->"Microphone busy. Wait a moment and try again.";
                        case android.speech.SpeechRecognizer.ERROR_NETWORK,android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT->"Speech network unavailable. Type or try offline voice if installed.";
                        case android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS->"Microphone permission missing.";
                        default->"Speech recognition failed ("+error+"). Try typing or change speech language.";
                    };output.setText(reason);mood(BuddyFaceView.Mood.SAD,"Voice retry",1400);
                }
                public void onResults(Bundle b){
                    if(!active())return;
                    ArrayList<String> words=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    stopOffline();acceptVoice(words);
                }
                public void onPartialResults(Bundle b){if(active()){ArrayList<String> w=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);if(w!=null&&!w.isEmpty())prompt.setText(w.get(0));}}
                public void onEvent(int event,Bundle b){}
            });
            offlineRecognizer.startListening(recognitionIntent());
            handler.postDelayed(()->{if(voiceActive&&stamp==voiceSequence){stopOffline();output.setText("Listening timed out. Tap microphone to retry.");mood(BuddyFaceView.Mood.IDLE,"Ready",1200);}},15000);
        }catch(RuntimeException e){stopOffline();if(!offline)listenSystem();else output.setText("Offline voice unavailable. Type instead.");}
    }
    private void listenSystem(){
        if(voiceActive)return;
        try{voiceActive=true;externalVoice=true;startActivityForResult(recognitionIntent().putExtra(RecognizerIntent.EXTRA_PROMPT,"Say one command"),VOICE);}
        catch(RuntimeException e){voiceActive=false;externalVoice=false;output.setText("No speech service available. Type a command.");}
    }
    private void acceptVoice(ArrayList<String> words){
        if(locked()||words==null||words.isEmpty()){output.setText("No words recognized. Try again.");return;}
        prompt.setText(words.get(0));if(!busy)confirmSend();
    }
    private void stopOffline(){
        voiceSequence++;voiceActive=false;
        if(offlineRecognizer!=null){offlineRecognizer.destroy();offlineRecognizer=null;}
        if(BuddyListenService.instance!=null)BuddyListenService.instance.resumeAfterManual();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==AUDIO_PERMISSION&&grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)listen();
        if((request==46||request==47)&&grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startHandsFree();
    }
    @Override protected void onStop(){if(!externalVoice)stopOffline();if(tts!=null)tts.stop();super.onStop();}
    private void teachHelp(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(20),dp(8),dp(20),dp(8));
        Spinner mode=new Spinner(this);
        mode.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Run a known command","Speak a saved reply"}));
        form.addView(mode);
        EditText phrase=new EditText(this);phrase.setHint("What you will say");phrase.setSingleLine(true);form.addView(phrase);
        EditText meaning=new EditText(this);meaning.setHint("Buddy open Gemini, or your reply");form.addView(meaning);
        label(form,"Stored on this phone only. Don't save passwords or payment information.",13,MUTED);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Teach Buddy offline").setView(form)
            .setNegativeButton("Cancel",null).setPositiveButton("Review",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String p=phrase.getText().toString(),m=meaning.getText().toString();
            if(p.contains("=")){phrase.setError("Choose a phrase without an equals sign.");return;}
            LocalLesson lesson=LocalLesson.parse((mode.getSelectedItemPosition()==0?"Teach: ":"Learn reply: ")+p+" = "+m);
            if(lesson==null){meaning.setError("Use a valid non-financial command or reply; don't override built-in commands.");return;}
            dialog.dismiss();confirmLesson(lesson);
        }));
        dialog.show();
    }
    private void confirmLesson(LocalLesson lesson){
        String id=LocalLesson.key(lesson.phrase);
        if(lessons.getAll().size()>=100&&!lessons.contains(id)){showReply("100 lesson limit. Forget a lesson first.");return;}
        new AlertDialog.Builder(this).setTitle("Save this offline lesson?")
            .setMessage(lesson.phrase+" → "+lesson.answer+"\nStored only on this phone. This may replace an existing lesson.")
            .setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
                lessons.edit().putString(id,(lesson.reply?"R:":"C:")+lesson.answer).apply();
                showReply("Learned: "+lesson.phrase);
            }).show();
    }
    private void showLessons(){
        java.util.List<String> names=new ArrayList<>(lessons.getAll().keySet());
        Collections.sort(names);
        if(names.isEmpty()){toast("No saved lessons.");return;}
        new AlertDialog.Builder(this).setTitle("Saved lessons • tap to forget").setItems(names.toArray(new String[0]),(d,index)->{
            String name=names.get(index);
            new AlertDialog.Builder(this).setTitle("Forget "+name+"?").setNegativeButton("Cancel",null).setPositiveButton("Forget",(a,b)->lessons.edit().remove(name).apply()).show();
        }).setNegativeButton("Close",null).show();
    }
    private boolean handleLesson(String input){
        BuddyCommand raw=BuddyCommand.parse(input);
        if(raw.kind!=BuddyCommand.Kind.CHAT)return false;
        String k=LocalLesson.key(raw.value);
        if(k.startsWith("teach:")||k.startsWith("learn reply:")||k.startsWith("கற்றுக்கொள்:")||k.startsWith("பதில் கற்றுக்கொள்:")){
            LocalLesson lesson=LocalLesson.parse(raw.value);
            if(lesson==null){showReply("Invalid or protected lesson. Use Teach: phrase = known command, or Learn reply: phrase = reply.");return true;}
            confirmLesson(lesson);
            return true;
        }
        String saved=lessons.getString(k,"");
        if(saved.length()<3)return false;
        String value=saved.substring(2);
        if(AppSafety.sensitiveText(value)||AppSafety.financial("",value)){showReply("This lesson is blocked by safety rules.");return true;}
        if(saved.startsWith("R:")){showReply(value);return true;}
        return saved.startsWith("C:")&&handleLocal(value);
    }
    @Override protected void onActivityResult(int r,int result,Intent data){
        super.onActivityResult(r,result,data);
        if(r==CODE_EXPORT){
            CodeExport.Plan plan=pendingExport;pendingExport=null;
            if(locked()){toast("Unlock your phone before exporting. No file written.");return;}
            if(plan==null){toast("Export session cleared. Reopen Export code file to save.");return;}
            if(result!=RESULT_OK||data==null||data.getData()==null){toast("Export cancelled. No file written.");return;}
            saveAndVerifyExport(plan,data.getData());return;
        }
        if(r==VIDEO_EXPORT_PICK){
            if(locked()){toast("Unlock your phone before selecting a video.");return;}
            if(result!=RESULT_OK||data==null||data.getData()==null){toast("Video selection cancelled. Nothing changed.");return;}
            inspectPickedVideo(data.getData());return;
        }
        if(r==VIDEO_EXPORT_SAVE){
            MediaJob job=pendingMedia;pendingMedia=null;
            if(locked()){cleanupMediaJob(job);toast("Unlock your phone before saving. Nothing written.");return;}
            if(job==null||!job.stageVerified||job.stagedFile==null||!job.stagedFile.isFile()){
                cleanupMediaJob(job);
                toast("Video export session cleared. Select video and trim again.");
                return;
            }
            if(result!=RESULT_OK||data==null||data.getData()==null){
                cleanupMediaJob(job);
                output.setText("Video export cancelled. No output file saved.");
                toast("Video export cancelled.");
                return;
            }
            copyAndVerifyVideoExport(job,data.getData());return;
        }
        if(r==PHOTO_PICK&&result==RESULT_OK&&data!=null&&data.getData()!=null){sharePickedPhoto(data.getData());return;}
        if(r==VOICE){externalVoice=false;voiceActive=false;if(result==RESULT_OK&&data!=null)acceptVoice(data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS));else output.setText("Voice cancelled. Tap microphone to retry.");}
    }
    private boolean locked() {
        KeyguardManager kg=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        return kg!=null && kg.isDeviceLocked();
    }
    private boolean prepareVoice(){return VoiceFeedback.prepare(this,tts,languageIndex(),true);}
    private void speakStatus(String msg){
        if(autoSpeak!=null&&autoSpeak.isChecked()&&ttsReady&&prepareVoice())tts.speak(msg,TextToSpeech.QUEUE_FLUSH,null,"buddy-status");
    }
    private void showReply(String reply) {
        mood(BuddyFaceView.Mood.HAPPY,"Buddy replied",1800);
        lastReply=reply; output.setText(reply); speak.setEnabled(true);
        if(autoSpeak!=null && autoSpeak.isChecked() && ttsReady && tts!=null) {
            if(prepareVoice()) tts.speak(reply,TextToSpeech.QUEUE_FLUSH,null,"buddy");
        }
    }
    private boolean handleLocal(String original) {
        BuddyCommand cmd=BuddyCommand.parse(original);
        boolean tamil=languageTag().equals("ta-IN");
        switch(cmd.kind){
            case GREET: showReply(BuddyLanguage.greeting(languageIndex())); return true;
            case TIME: showReply((tamil?"இப்போது நேரம் ":"It is ")+java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date())); return true;
            case DATE: showReply(java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(new java.util.Date())); return true;
            case OPEN_WHATSAPP: case DRAFT_WHATSAPP:
                if(locked()){showReply(tamil?"முதலில் போனை unlock செய்.":"Please unlock your phone first.");return true;}
                if(cmd.kind==BuddyCommand.Kind.OPEN_WHATSAPP){launchWhatsApp(null);return true;}
                new AlertDialog.Builder(this).setTitle(tamil?"WhatsApp செய்தி":"WhatsApp message")
                    .setMessage(cmd.value+"\n\nChoose the recipient and press Send in WhatsApp yourself.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Open WhatsApp",(d,w)->launchWhatsApp(cmd.value)).show();
                return true;
            case YOUTUBE_SEARCH: searchYouTube(cmd.value); return true;
            case GOOGLE_SEARCH: searchGoogle(cmd.value); return true;
            case UI_TYPE: proposeLocal("type","",cmd.value); return true;
            case UI_CLICK: proposeLocal("click",cmd.value,""); return true;
            case UI_SCROLL_DOWN: proposeLocal("scroll_down","",""); return true;
            case UI_SCROLL_UP: proposeLocal("scroll_up","",""); return true;
            case UI_HOME: proposeLocal("home","",""); return true;
            case UI_BACK: proposeLocal("back","",""); return true;
            case LIST_APPS: chooseApp(""); return true;
            case OPEN_APP: chooseApp(cmd.value); return true;
            case EMAIL_DRAFT: composeDraft(cmd.value,true); return true;
            case SHARE_DRAFT: composeDraft(cmd.value,false); return true;
            case SHARE_PHOTO: pickPhoto(); return true;
            case NAMED_MESSAGE:
                String[] parts=cmd.value.split("\\n",2);
                if(parts.length==2&&!locked())new AlertDialog.Builder(this).setTitle("Review message for "+parts[0])
                    .setMessage(parts[1]+"\n\nIn WhatsApp select "+parts[0]+" and check the recipient before pressing Send.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Open WhatsApp",(d,w)->launchWhatsApp(parts[1])).show();
                return true;
            case DIAL: openDialer(cmd.value); return true;
            default: return false;
        }
    }
    private void proposeLocal(String kind,String target,String value){
        clearProposal(); Session.clearAction();
        if(locked()||JoyControls.instance==null||!Session.fresh()){
            showReply("First open the destination app, focus its text field if typing, and tap floating Buddy to identify the active app. No API key needed.");return;
        }
        String pkg=Session.packageName;
        if((kind.equals("click")&&PrivacyPolicy.genericShareControl(target))||SafetyGate.screenBlocked(this,pkg)||AppSafety.financial("",target)||AppSafety.sensitiveText(target)||AppSafety.sensitiveText(value)){
            showReply("Buddy does not access payment, banking or protected screens.");return;
        }
        proposal=new Session.Action(kind,target,value,pkg);proposalCapture=Session.capturedAt;
        proposalLabel.setText("Local action (no AI API):\n"+proposal.description());
        proposalLabel.setVisibility(View.VISIBLE);approve.setVisibility(View.VISIBLE);if(discard!=null)discard.setVisibility(View.VISIBLE);
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.REVIEW,0,1);refreshDashboard();
        showReply("Review the action, approve, return to the app and tap the visible Buddy.");
    }
    private void searchGoogle(String query){
        if(locked()||AppSafety.sensitiveText(query)||AppSafety.financial("",query)){showReply("Search not available for this request.");return;}
        String pkg="com.google.android.googlequicksearchbox";
        if(SafetyGate.blockedApp(this,pkg,"Google")){showReply("Google app is unavailable.");return;}
        Intent i=new Intent(Intent.ACTION_WEB_SEARCH).setPackage(pkg).putExtra(android.app.SearchManager.QUERY,query);
        try{startActivity(i);showReply("Google search: "+query);}
        catch(ActivityNotFoundException|SecurityException e){showReply("Google search unavailable on this device.");}
    }
    private void searchYouTube(String query){
        if(locked()){showReply("Unlock your phone first.");return;}
        android.net.Uri uri=new android.net.Uri.Builder().scheme("https").authority("www.youtube.com").path("/results").appendQueryParameter("search_query",query).build();
        Intent i=new Intent(Intent.ACTION_VIEW,uri).setPackage("com.google.android.youtube");
        try{if(SafetyGate.blockedApp(this,"com.google.android.youtube","YouTube"))throw new ActivityNotFoundException();startActivity(i);showReply("YouTube search: "+query);}
        catch(ActivityNotFoundException|SecurityException ex){
            showReply("YouTube is unavailable.");mood(BuddyFaceView.Mood.SAD,"YouTube unavailable",2500);
        }
    }
    private void chooseApp(String name) {
        if(locked()){showReply("Unlock your phone first.");return;}
        if(AppSafety.financial("",name)){showReply("Buddy does not access payment or banking apps.");return;}
        if(name.equalsIgnoreCase("YouTube")){
            String pkg="com.google.android.youtube";
            Intent launch=getPackageManager().getLaunchIntentForPackage(pkg);
            if(launch!=null&&!SafetyGate.blockedApp(this,pkg,"YouTube")){
                try{startActivity(launch);showReply(BuddyLanguage.opening(languageIndex(),"YouTube"));return;}catch(RuntimeException ignored){}
            }
        }
        java.util.List<AppLauncher.Entry> entries=AppLauncher.find(this,name);
        if(entries.isEmpty()){showReply("No matching installed launcher app: "+name);mood(BuddyFaceView.Mood.SAD,"App not found",2500);return;}
        if(!name.trim().isEmpty() && entries.size()==1){openApp(entries.get(0));return;}
        String[] labels=new String[entries.size()];
        for(int i=0;i<entries.size();i++)labels[i]=entries.get(i).label+" ("+entries.get(i).packageName+")";
        new AlertDialog.Builder(this).setTitle(name.isEmpty()?"Installed apps":"Choose the app")
            .setItems(labels,(d,index)->openApp(entries.get(index))).setNegativeButton("Cancel",null).show();
    }
    private void openApp(AppLauncher.Entry e){
        if(locked()){showReply("Unlock your phone first.");return;}
        if(AppLauncher.open(this,e))showReply(BuddyLanguage.opening(languageIndex(),e.label));
        else {showReply("Unable to open "+e.label+".");mood(BuddyFaceView.Mood.SAD,"App failed to open",2500);}
    }
    private void pickPhoto(){
        if(locked())return;
        Intent picker=new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        if(Build.VERSION.SDK_INT>=33)picker=new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        try{startActivityForResult(picker,PHOTO_PICK);}
        catch(ActivityNotFoundException e){
            try{startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),PHOTO_PICK);}
            catch(ActivityNotFoundException ex){showReply("No device photo picker is available.");}
        }
    }
    private void sharePickedPhoto(android.net.Uri uri){
        if(locked()||!"content".equals(uri.getScheme())){showReply("Photo could not be accessed.");return;}
        String mime;try{mime=getContentResolver().getType(uri);}catch(SecurityException e){showReply("Photo access expired. Select it again.");return;}
        if(mime==null||!mime.startsWith("image/")){showReply("Choose an image.");return;}
        new AlertDialog.Builder(this).setTitle("Share selected photo?")
            .setMessage("Only this selected image is shared with WhatsApp or Instagram. Check the exact recipient and press Send yourself. Buddy does not upload or save it.")
            .setNegativeButton("Cancel",null).setPositiveButton("Choose app",(d,w)->{
                Intent share=new Intent(Intent.ACTION_SEND).setType(mime==null?"image/*":mime)
                    .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                share.setClipData(ClipData.newRawUri("Selected photo",uri));
                chooseSafeDestination(share,"Share photo with");
            }).show();
    }
    private void openDialer(String number){
        if(locked())return;
        new AlertDialog.Builder(this).setTitle("Review call").setMessage("Open the dialer for "+number+"? You will press Call yourself.")
            .setNegativeButton("Cancel",null).setPositiveButton("Open dialer",(d,w)->{
                try{startActivity(new Intent(Intent.ACTION_DIAL,android.net.Uri.fromParts("tel",number,null)));showReply(BuddyLanguage.dial(languageIndex()));}
                catch(ActivityNotFoundException|SecurityException e){showReply("Dialer unavailable.");}
            }).show();
    }
    private void composeDraft(String body,boolean email){
        if(locked()){showReply("Unlock your phone first.");return;}
        new AlertDialog.Builder(this).setTitle(email?"Review email draft":"Review shared text")
            .setMessage(body+"\n\nSelect the destination and review before sending.")
            .setNegativeButton("Cancel",null).setPositiveButton("Choose app",(d,w)->{
                if(locked())return;
                Intent intent=email?new Intent(Intent.ACTION_SENDTO,android.net.Uri.parse("mailto:")):
                    new Intent(Intent.ACTION_SEND).setType("text/plain");
                intent.putExtra(Intent.EXTRA_TEXT,body);
                chooseSafeDestination(intent,email?"Choose mail app":"Choose sharing app");
            }).show();
    }
    private void chooseSafeDestination(Intent intent,String title){
        android.content.pm.PackageManager pm=getPackageManager();
        java.util.List<android.content.pm.ResolveInfo> safe=new ArrayList<>();
        java.util.List<String> labels=new ArrayList<>();
        for(android.content.pm.ResolveInfo r:pm.queryIntentActivities(intent,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)){
            if(r.activityInfo==null||!r.activityInfo.exported)continue;
            String label=r.loadLabel(pm).toString(), pkg=r.activityInfo.packageName;
            if(pkg.equals(getPackageName())||SafetyGate.blockedApp(this,pkg,label))continue;
            if(intent.getType()!=null&&intent.getType().startsWith("image/")&&!PrivacyPolicy.photoDestination(pkg))continue;
            safe.add(r);labels.add(label+" ("+pkg+")");
        }
        if(safe.isEmpty()){showReply("No compatible non-financial app available.");return;}
        new AlertDialog.Builder(this).setTitle(title).setItems(labels.toArray(new String[0]),(d,index)->{
            android.content.pm.ActivityInfo a=safe.get(index).activityInfo;
            if(locked()||SafetyGate.blockedApp(this,a.packageName,labels.get(index)))return;
            try{startActivity(intent.setComponent(new ComponentName(a.packageName,a.name)));}
            catch(ActivityNotFoundException|SecurityException e){showReply("App unavailable.");}
        }).setNegativeButton("Cancel",null).show();
    }
    private void launchWhatsApp(String message){
        if(locked()){showReply("Unlock your phone first.");return;}
        String[] packages={"com.whatsapp","com.whatsapp.w4b"};
        for(String pkg:packages){
            if(SafetyGate.blockedApp(this,pkg,"WhatsApp"))continue;
            Intent launch=message==null?getPackageManager().getLaunchIntentForPackage(pkg):
                new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg).putExtra(Intent.EXTRA_TEXT,message);
            if(launch!=null){
                try{startActivity(launch);showReply(message==null?BuddyLanguage.opening(languageIndex(),"WhatsApp"):"Choose the recipient and review the message before sending.");return;}
                catch(ActivityNotFoundException|SecurityException ignored){}
            }
        }
        showReply("WhatsApp is not installed or unavailable.");
    }
    private void openPaymentDraft(PaymentDraft draft){
        if(locked()){toast("Unlock your phone first.");return;}
        clearProposal();Session.clearAction();Session.clearCapture();
        Intent intent=new Intent(this,PaymentAssistActivity.class);
        if(draft!=null){intent.putExtra("recipient",draft.recipient);intent.putExtra("amount",draft.amount);}
        startActivity(intent);
    }
    private void showPromptStudio(){
        if(busy||locked())return;
        final String raw=prompt.getText().toString().trim();
        if(raw.isEmpty()){toast("Type your task first.");return;}
        new AlertDialog.Builder(this).setTitle("Build a structured prompt")
            .setItems(BuddyPromptStudio.MODES,(d,choice)->{
                if(busy||locked())return;
                try{
                    final String text=BuddyPromptStudio.build(choice,raw,languageIndex());
                    ScrollView preview=new ScrollView(this);
                    TextView exact=new TextView(this);
                    exact.setPadding(dp(20),dp(12),dp(20),dp(12));
                    exact.setText(text);exact.setTextIsSelectable(true);preview.addView(exact);
                    new AlertDialog.Builder(this).setTitle("Prompt preview • no AI called")
                        .setView(preview).setNegativeButton("Cancel",null)
                        .setNeutralButton("Review AI send",(v,w)->confirmOnlineText(text))
                        .setPositiveButton("Copy prompt",(v,w)->{
                            if(busy||locked())return;
                            ClipboardManager clip=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                            if(clip!=null){clip.setPrimaryClip(ClipData.newPlainText("Buddy prompt",text));toast("Copied exact prompt.");}
                            else toast("Clipboard unavailable.");
                        }).show();
                }catch(IllegalArgumentException e){toast(e.getMessage());}
            }).setNegativeButton("Cancel",null).show();
    }
    private void showCodeExportDialog(){
        if(busy||locked())return;
        final boolean usingSample=lastReply==null||lastReply.trim().isEmpty();
        final String initialName=usingSample?"ohm_law_example.py":"snippet.py";
        final String initialSource=usingSample?CodeExport.sampleOhmLawPython():lastReply;
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(12),dp(20),dp(12));scroll.addView(box);
        label(box,usingSample?"Built-in Python example • not AI-generated. Review before exporting.":"Review exact filename and source before saving. Buddy does not run code or write anywhere until you choose a file.",13,MUTED);
        EditText fileName=field(box,"Filename (e.g. app.py, Main.java, script.js)",InputType.TYPE_CLASS_TEXT);
        fileName.setSingleLine(true);fileName.setText(initialName);
        EditText code=field(box,"Source code",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        code.setMinLines(6);code.setText(initialSource);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Export code file")
            .setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Choose file & save",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(busy||locked()){dialog.dismiss();return;}
            try{
                CodeExport.Plan plan=CodeExport.prepare(fileName.getText().toString(),code.getText().toString());
                pendingExport=plan;
                Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(plan.mimeType())
                    .putExtra(Intent.EXTRA_TITLE,plan.fileName());
                dialog.dismiss();
                startActivityForResult(create,CODE_EXPORT);
            }catch(IllegalArgumentException e){
                fileName.setError(e.getMessage());toast(e.getMessage());
            }catch(ActivityNotFoundException|SecurityException e){
                pendingExport=null;toast("No document picker available. Nothing written.");
            }
        }));
        dialog.show();
    }
    private String resolveDisplayName(android.net.Uri uri){
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()){
                String actual=c.getString(0);
                if(actual!=null&&!actual.trim().isEmpty())return actual.trim();
            }
        }catch(RuntimeException ignored){}
        return null;
    }
    private void saveAndVerifyExport(CodeExport.Plan plan,android.net.Uri uri){
        output.setText("Saving and independently verifying "+plan.fileName()+"…");
        io.submit(()->{
            CodeExport.Verification verification;
            try{
                if(locked())throw new java.io.IOException("Device locked before write.");
                java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt");
                if(out==null)throw new java.io.IOException("Document provider refused write stream.");
                try(java.io.OutputStream stream=out){
                    stream.write(plan.copyBytes());
                    stream.flush();
                }
                String actualName=resolveDisplayName(uri);
                java.io.InputStream readBack=getContentResolver().openInputStream(uri);
                verification=CodeExport.verifyStream(plan,readBack,actualName);
            }catch(Exception e){
                verification=new CodeExport.Verification(false,null,false,0,"","Write failed: "+e.getMessage());
            }
            final CodeExport.Verification result=verification;
            runOnUiThread(()->{
                if(isDestroyed())return;
                String shownName=result.displayNameKnown()?result.displayName():"unknown (provider did not report name)";
                if(result.ok()){
                    String shortSha=result.sha256().substring(0,Math.min(12,result.sha256().length()));
                    output.setText("Saved & verified: "+shownName+" ("+plan.language()+", "+result.byteCount()+" bytes, sha256:"+shortSha+"…)");
                    toast("Export verified by read-back.");
                }else{
                    output.setText("Export NOT verified ("+shownName+"): "+result.reason());
                    toast("Export verification failed.");
                }
            });
        });
    }
    private java.io.File videoStagingDir(){
        java.io.File dir=new java.io.File(getCacheDir(),"video-export");
        if(!dir.exists())dir.mkdirs();
        return dir;
    }
    private void purgeStagedVideos(){
        java.io.File dir=new java.io.File(getCacheDir(),"video-export");
        java.io.File[] files=dir.listFiles();
        if(files==null)return;
        for(java.io.File f:files){
            if(f.isFile()&&f.getName().startsWith("buddy-trim-")&&f.getName().endsWith(".mp4"))f.delete();
        }
    }
    private void cleanupMediaJob(MediaJob job){
        if(job!=null&&job.stagedFile!=null&&job.stagedFile.exists())job.stagedFile.delete();
    }
    private void setMediaBusy(boolean active){
        mediaBusy=active;
        if(videoExportButton!=null)videoExportButton.setEnabled(!active);
        if(cancelVideoButton!=null)cancelVideoButton.setVisibility(active?View.VISIBLE:View.GONE);
    }
    private void cancelVideoExport(){
        if(mediaCancelled!=null)mediaCancelled.set(true);
        cleanupMediaJob(pendingMedia);
        pendingMedia=null;
        output.setText("Video export cancelled. Cleaning up staging file…");
        toast("Cancelling video export…");
    }
    private void showVideoTrimPicker(){
        if(mediaBusy||busy||locked()){if(mediaBusy)toast("A video export is already running.");return;}
        cleanupMediaJob(pendingMedia);pendingMedia=null;
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("video/*");
        try{startActivityForResult(pick,VIDEO_EXPORT_PICK);}
        catch(ActivityNotFoundException|SecurityException e){toast("No video document picker available.");}
    }
    private void inspectPickedVideo(android.net.Uri inputUri){
        output.setText("Inspecting selected video…");
        io.submit(()->{
            String actualName=resolveDisplayName(inputUri);
            boolean nameKnown=MediaExportHelper.isDisplayNameKnown(actualName);
            long durationMs=MediaTrimEngine.probeDurationMs(this,inputUri);
            runOnUiThread(()->{
                if(isDestroyed())return;
                if(locked()){toast("Unlock your phone to continue.");return;}
                if(durationMs<=0){
                    output.setText("Video could not be read or duration is unavailable. No file modified.");
                    toast("Unsupported or unreadable video.");
                    return;
                }
                showVideoTrimDialog(inputUri,actualName,nameKnown,durationMs);
            });
        });
    }
    private void showVideoTrimDialog(android.net.Uri inputUri,String actualName,boolean nameKnown,long durationMs){
        String shownName=nameKnown?actualName.trim():"unknown (provider did not report name)";
        long defaultStart=durationMs>8000L?2000L:0L;
        long defaultEnd=Math.min(durationMs,defaultStart+5000L);
        String defaultOut=MediaExportHelper.suggestOutputName(nameKnown?actualName:null,defaultStart,defaultEnd);
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(12),dp(20),dp(12));scroll.addView(box);
        label(box,"Selected file: "+shownName+"\nDuration: "+durationMs+" ms ("+String.format(Locale.ROOT,"%.2f",durationMs/1000.0)+" s)",14,INK);
        label(box,"Initial scope: trim + mute audio only. Original clip is never altered. Output is re-encoded to a private staging MP4, verified, then saved via the Android document picker.",13,MUTED);
        EditText startField=field(box,"Start time (ms)",InputType.TYPE_CLASS_NUMBER);
        startField.setSingleLine(true);startField.setText(String.valueOf(defaultStart));
        EditText endField=field(box,"End time (ms)",InputType.TYPE_CLASS_NUMBER);
        endField.setSingleLine(true);endField.setText(String.valueOf(defaultEnd));
        EditText outField=field(box,"Suggested output filename (.mp4)",InputType.TYPE_CLASS_TEXT);
        outField.setSingleLine(true);outField.setText(defaultOut);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Trim & mute video (beta)")
            .setView(scroll).setNegativeButton("Cancel",(d,w)->output.setText("Video trim cancelled. Nothing changed."))
            .setPositiveButton("Export",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(mediaBusy||locked()){dialog.dismiss();return;}
            long startMs,endMs;
            try{
                startMs=Long.parseLong(startField.getText().toString().trim());
                endMs=Long.parseLong(endField.getText().toString().trim());
            }catch(NumberFormatException e){
                startField.setError("Enter valid whole millisecond numbers.");return;
            }
            if(endMs>durationMs){
                endField.setError("End time exceeds clip duration ("+durationMs+" ms).");return;
            }
            MediaTrimSpec spec;
            try{
                spec=MediaTrimSpec.of(startMs,endMs,true,outField.getText().toString(),nameKnown?actualName:null);
            }catch(IllegalArgumentException e){
                outField.setError(e.getMessage());toast(e.getMessage());return;
            }
            dialog.dismiss();
            startVideoTrimStage(inputUri,actualName,nameKnown,durationMs,spec);
        }));
        dialog.show();
    }
    private void startVideoTrimStage(android.net.Uri inputUri,String actualName,boolean nameKnown,long durationMs,MediaTrimSpec spec){
        if(mediaBusy||locked())return;
        java.util.concurrent.atomic.AtomicBoolean cancelFlag=new java.util.concurrent.atomic.AtomicBoolean(false);
        mediaCancelled=cancelFlag;
        setMediaBusy(true);
        output.setText("Trimming & muting to private staging MP4 ("+spec.startMs+"–"+spec.endMs+" ms)…");
        io.submit(()->{
            java.io.File staged=null;
            MediaTrimEngine.Report stageReport;
            long stagedBytes=0L;
            String stagedSha="";
            try{
                if(locked())throw new java.io.IOException("Device locked before trimming.");
                staged=java.io.File.createTempFile("buddy-trim-",".mp4",videoStagingDir());
                stageReport=MediaTrimEngine.trimAndMute(this,inputUri,staged,spec,cancelFlag,MediaTrimEngine.DEFAULT_TIMEOUT_MS);
                if(stageReport.ok){
                    if(cancelFlag.get())throw new java.io.IOException("Export cancelled by user.");
                    stagedBytes=staged.length();
                    stagedSha=MediaExportHelper.sha256File(staged.toPath());
                }
            }catch(Exception e){
                if(staged!=null&&staged.exists())staged.delete();
                staged=null;
                stageReport=new MediaTrimEngine.Report(false,0,0,-1,e.getMessage()==null?"Staging failed.":e.getMessage());
            }
            final java.io.File finalStaged=staged;
            final MediaTrimEngine.Report finalReport=stageReport;
            final long finalBytes=stagedBytes;
            final String finalSha=stagedSha;
            runOnUiThread(()->{
                setMediaBusy(false);
                if(mediaCancelled==cancelFlag)mediaCancelled=null;
                if(isDestroyed()||cancelFlag.get()||!finalReport.ok||finalStaged==null||!finalStaged.isFile()){
                    if(finalStaged!=null&&finalStaged.exists())finalStaged.delete();
                    if(!isDestroyed()){
                        output.setText("Video trim NOT completed: "+(cancelFlag.get()?"Cancelled by user.":finalReport.reason));
                        toast(cancelFlag.get()?"Video export cancelled.":"Video trim failed.");
                    }
                    return;
                }
                if(locked()){
                    finalStaged.delete();
                    output.setText("Device locked after staging. Nothing saved.");
                    return;
                }
                pendingMedia=new MediaJob(inputUri,actualName,nameKnown,durationMs,spec,finalStaged,finalBytes,finalSha,true);
                output.setText("Staged MP4 verified ("+finalReport.videoFrames+" frames, "+finalReport.audioTracks+" audio, "+finalBytes+" bytes). Choose destination to save…");
                Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("video/mp4")
                    .putExtra(Intent.EXTRA_TITLE,spec.outputFileName);
                try{startActivityForResult(create,VIDEO_EXPORT_SAVE);}
                catch(ActivityNotFoundException|SecurityException e){
                    cleanupMediaJob(pendingMedia);pendingMedia=null;
                    output.setText("No document picker available to save MP4. Staging file deleted.");
                }
            });
        });
    }
    private void bestEffortDeleteDocument(android.net.Uri uri){
        try{android.provider.DocumentsContract.deleteDocument(getContentResolver(),uri);}catch(Exception ignored){}
    }
    private void copyAndVerifyVideoExport(MediaJob job,android.net.Uri destUri){
        java.util.concurrent.atomic.AtomicBoolean cancelFlag=new java.util.concurrent.atomic.AtomicBoolean(false);
        mediaCancelled=cancelFlag;
        setMediaBusy(true);
        output.setText("Copying verified MP4 to selected destination and re-verifying…");
        io.submit(()->{
            boolean ok=false;
            String actualName=null;
            boolean nameKnown=false;
            long verifiedBytes=0L;
            String verifiedSha="";
            long durationUs=0L;
            int frames=0, audioTracks=-1;
            String reason="";
            boolean wroteAny=false;
            try{
                if(locked())throw new java.io.IOException("Device locked before saving.");
                long deadlineMs=System.currentTimeMillis()+MediaTrimEngine.DEFAULT_TIMEOUT_MS;
                java.io.OutputStream rawOut=getContentResolver().openOutputStream(destUri,"wt");
                if(rawOut==null)throw new java.io.IOException("Document provider refused write stream.");
                wroteAny=true;
                MediaExportHelper.CopyResult copy;
                try(java.io.InputStream in=new java.io.FileInputStream(job.stagedFile);
                    java.io.OutputStream out=rawOut){
                    copy=MediaExportHelper.copyWithCancel(in,out,job.stagedBytes,cancelFlag,deadlineMs);
                }
                if(!copy.ok)throw new java.io.IOException(copy.reason);
                actualName=resolveDisplayName(destUri);
                nameKnown=MediaExportHelper.isDisplayNameKnown(actualName);
                java.io.InputStream readBack=getContentResolver().openInputStream(destUri);
                MediaExportHelper.StreamVerification sv=MediaExportHelper.verifyCopiedStream(
                    readBack,job.stagedBytes,job.stagedSha256,actualName,cancelFlag);
                if(!sv.ok)throw new java.io.IOException(sv.reason);
                verifiedBytes=sv.byteCount;
                verifiedSha=sv.sha256;
                MediaTrimEngine.Report mediaCheck=MediaTrimEngine.verifyUriOutput(this,destUri,job.spec);
                if(!mediaCheck.ok)throw new java.io.IOException(mediaCheck.reason);
                durationUs=mediaCheck.durationUs;
                frames=mediaCheck.videoFrames;
                audioTracks=mediaCheck.audioTracks;
                ok=true;
            }catch(Exception e){
                reason=e.getMessage()==null?"Copy/verification failed.":e.getMessage();
                if(wroteAny)bestEffortDeleteDocument(destUri);
            }finally{
                cleanupMediaJob(job);
            }
            final String msg=MediaExportHelper.trimStatusMessage(ok,actualName,nameKnown,durationUs,frames,audioTracks,verifiedBytes,verifiedSha,reason);
            final boolean finalOk=ok;
            runOnUiThread(()->{
                setMediaBusy(false);
                if(mediaCancelled==cancelFlag)mediaCancelled=null;
                if(isDestroyed())return;
                output.setText(msg);
                toast(finalOk?"Video exported & verified.":"Video export NOT verified.");
            });
        });
    }
    private BuddyLocalNotes loadLocalNotes(){
        BuddyLocalNotes store=new BuddyLocalNotes();
        android.content.SharedPreferences prefs=getSharedPreferences("buddy_notes",MODE_PRIVATE);
        java.util.List<String> keys=new ArrayList<>(prefs.getAll().keySet());
        Collections.sort(keys);
        for(String k:keys){
            String raw=prefs.getString(k,"");
            int sep=raw==null?-1:raw.indexOf('|');
            if(sep>0){
                try{
                    long ts=Long.parseLong(raw.substring(0,sep));
                    store.restore(k,raw.substring(sep+1),ts);
                }catch(RuntimeException ignored){}
            }
        }
        return store;
    }
    private void confirmAddLocalNote(String text){
        if(locked())return;
        String validated;
        try{validated=BuddyLocalNotes.validateText(text);}
        catch(IllegalArgumentException e){toast(e.getMessage());showReply(e.getMessage());return;}
        final String clean=validated;
        new AlertDialog.Builder(this).setTitle("Save local note?")
            .setMessage(clean+"\n\nStored on this phone only (no cloud sync, no backup). Do not store passwords or banking info.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Save note",(d,w)->{
                if(locked())return;
                try{
                    BuddyLocalNotes store=loadLocalNotes();
                    BuddyLocalNotes.Note note=store.add(clean,System.currentTimeMillis());
                    getSharedPreferences("buddy_notes",MODE_PRIVATE).edit()
                        .putString(note.id,BuddyLocalNotes.encodeLine(note)).apply();
                    showReply("Saved local note ("+store.size()+"/"+BuddyLocalNotes.MAX_NOTES+").");
                }catch(IllegalArgumentException|IllegalStateException e){
                    showReply(e.getMessage());
                }
            }).show();
    }
    private void showLocalNotesDialog(){
        if(locked())return;
        BuddyLocalNotes store=loadLocalNotes();
        java.util.List<BuddyLocalNotes.Note> list=store.list();
        String[] labels=new String[list.size()];
        for(int i=0;i<list.size();i++)labels[i]=list.get(i).text;
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Local notes ("+list.size()+"/"+BuddyLocalNotes.MAX_NOTES+")");
        if(list.isEmpty()){
            b.setMessage("No local notes yet. Tap Add note or type 'note: buy milk'. Stored only on this device; no secrets or banking data.");
        }else{
            b.setItems(labels,(d,idx)->{
                BuddyLocalNotes.Note target=list.get(idx);
                new AlertDialog.Builder(this).setTitle("Delete this note?")
                    .setMessage(target.text)
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Delete",(a,w)->{
                        getSharedPreferences("buddy_notes",MODE_PRIVATE).edit().remove(target.id).apply();
                        toast("Local note deleted.");
                    }).show();
            });
        }
        b.setNegativeButton("Close",null)
         .setPositiveButton("Add note",(d,w)->{
             EditText input=new EditText(this);
             input.setHint("Short non-sensitive note (max 240 chars)");
             input.setSaveEnabled(false);
             new AlertDialog.Builder(this).setTitle("New local note").setView(input)
                 .setNegativeButton("Cancel",null)
                 .setPositiveButton("Review",(a,v)->confirmAddLocalNote(input.getText().toString())).show();
         }).show();
    }
    private void confirmSend(){
        if(busy||locked())return;
        String p=prompt.getText().toString().trim();
        if(p.isEmpty()){toast("Say or type a command.");return;}
        
        if(PaymentDraft.looksLikePayment(p)){showReply("Buddy does not access payments or banking. No action was taken.");return;}
        if(AppSafety.sensitiveText(p)){showReply("Buddy does not access payment or banking apps or screens.");return;}
        String low=p.toLowerCase(Locale.ROOT);
        if(low.equals("list notes")||low.equals("show notes")){showLocalNotesDialog();return;}
        if(low.startsWith("note:")||low.startsWith("add note:")||low.startsWith("remember:")){
            confirmAddLocalNote(p.substring(p.indexOf(':')+1));return;
        }
        BuddyLocalWork.Result local=BuddyLocalWork.run(p,new java.util.Date());
        if(local!=null){BuddyTaskStatus.local(local);refreshDashboard();showReply(local.text());return;}
        if(handleLocal(p)||handleLesson(p))return;
        confirmOnlineText(p);
    }
    /** The prompt preview invokes this explicitly, bypassing all local command execution. */
    private void confirmOnlineText(String p){
        if(busy||locked())return;
        if(PaymentDraft.looksLikePayment(p)||AppSafety.sensitiveText(p)){
            showReply("Buddy does not access payments or banking. No action was taken.");return;
        }
        String k=key.getText().toString().trim(), m=model.getText().toString().trim();
        if(offlineOnly.isChecked()){showReply("Offline mode: teach a reply or use a local command. General AI chat requires an online API.");return;}
        if(k.isEmpty()||m.isEmpty()){output.setText("No online AI connection configured. Open Settings and enter a supported provider model and your session-only API key, or try a local command.\nCommand: "+p+"\nTry: YouTube open / யூடியூப் போ / டைப் பண்ணு hello / message Sudarsan saying Hi / share photo. These need no API. Edit the recognised words and press Send.");mood(BuddyFaceView.Mood.SAD,"Command needs clarification",2000);return;}
        if(p.length()>4000){toast("Limit commands to 4,000 characters.");return;}
        boolean gem=provider.getSelectedItemPosition()==0;
        if(!PrivacyPolicy.cloudTextAllowed(p)){showReply("Private or credential-like text cannot be sent to AI. Use a local command.");return;}
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.REVIEW,0,1);refreshDashboard();
        new AlertDialog.Builder(this).setTitle("Send this text to "+(gem?"Gemini":"OpenAI")+"?")
            .setMessage(p+"\n\nOnly this exact command is sent. No screenshot, photo, contact list, messages or previous conversation is attached. Provider processing and charges may apply.")
            .setNegativeButton("Cancel",(d,w)->{BuddyTaskStatus.set(BuddyTaskStatus.Phase.IDLE,0,0);refreshDashboard();}).setPositiveButton("Send",(d,w)->{
                if(!busy&&!locked()&&!offlineOnly.isChecked())ask(gem,k,m,p);
            }).show();
    }
    private void ask(boolean gem,String k,String m,String p){
        long now=SystemClock.elapsedRealtime();if(now-workWindow>60000){localWork=0;workWindow=now;}localWork++;
        mood(localWork>=4?BuddyFaceView.Mood.TIRED:BuddyFaceView.Mood.WORK,"Buddy processing",0);
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.WORKING,0,1);refreshDashboard();
        busy=true;send.setEnabled(false);clearProposal();Session.clearAction();if(JoyControls.instance!=null)JoyControls.instance.updateOverlay();
        output.setText("Waiting for AI…");speak.setEnabled(false);speakStatus(BuddyLanguage.working(languageIndex()));
        final String replyLanguage=BuddyLanguage.ai(languageIndex());
        network.submit(()->{
            try{
                JSONObject result=AiClient.ask(gem,k,m,p,replyLanguage);
                String reply=result.optString("reply","No answer provided.");
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    busy=false;send.setEnabled(true);
                    if(!locked()){BuddyTaskStatus.set(BuddyTaskStatus.Phase.AI_REPLY,1,1);refreshDashboard();showReply(reply);}
                    else {BuddyTaskStatus.set(BuddyTaskStatus.Phase.PAUSED,0,0);refreshDashboard();output.setText("");lastReply="";}
                });
            }catch(Exception e){
                String message=e instanceof java.io.IOException && e.getMessage()!=null && e.getMessage().startsWith("Provider HTTP")?
                    e.getMessage():"Request failed. Check network, API key, model and provider response.";
                runOnUiThread(()->{if(!isDestroyed()){busy=false;send.setEnabled(true);BuddyTaskStatus.set(BuddyTaskStatus.Phase.FAILED,0,1);refreshDashboard();output.setText(message);mood(BuddyFaceView.Mood.SAD,"Request failed",2500);}});
            }
        });
    }
    private void approveAction(){
        if(proposal==null || !Session.fresh() || proposalCapture!=Session.capturedAt || JoyControls.instance==null){
            clearProposal();toast("Open the destination app and tap Buddy again.");return;
        }
        Session.Action a=proposal;
        new AlertDialog.Builder(this).setTitle("Approve this one action?")
            .setMessage(a.description()+"\n\nOnly approve if you recognize the target and intend this action. Return to the original screen, then tap Joy • run approved within 45 seconds. No action will run until that tap.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Arm action",(d,w)->{
                if(JoyControls.instance==null || !Session.fresh() || proposalCapture!=Session.capturedAt)return;
                JoyControls.instance.arm(a);clearProposal();moveTaskToBack(true);
            }).show();
    }
    private void clearProposal(){
        proposal=null;proposalCapture=0;
        if(proposalLabel!=null){proposalLabel.setText("");proposalLabel.setVisibility(View.GONE);}
        if(approve!=null)approve.setVisibility(View.GONE);
        if(discard!=null)discard.setVisibility(View.GONE);
    }
    @Override protected void onDestroy(){
        if(mediaCancelled!=null)mediaCancelled.set(true);
        if(!isChangingConfigurations()){
            cleanupMediaJob(pendingMedia);
            pendingMedia=null;
            purgeStagedVideos();
        }
        if(speechModelRecovery!=null)speechModelRecovery.close();
        stopOffline();handler.removeCallbacksAndMessages(null);network.shutdownNow();io.shutdownNow();
        if(tts!=null){tts.stop();tts.shutdown();}
        super.onDestroy();
    }
}


