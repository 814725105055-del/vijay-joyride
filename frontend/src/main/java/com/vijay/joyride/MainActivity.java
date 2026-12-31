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
    private static final int VOICE_REQUEST_FIRST=1000,VOICE_REQUEST_LAST=60000;
    private static final java.util.concurrent.atomic.AtomicInteger nextVoiceRequest=new java.util.concurrent.atomic.AtomicInteger(VOICE_REQUEST_FIRST);
    private static final int TEAL=0xff176b61, INK=0xff17312c, MUTED=0xff536963;
    private EditText key, model, prompt;
    private Spinner provider, language;
    private TextView status, output, captureLabel, proposalLabel, taskDashboard;
    private Button send, approve, discard, speak;
    private Switch autoSpeak, offlineOnly;
    private LinearLayout settingsPanel,snapshotPanel;
    private Button settingsButton, speakerButton;
    static BuddyListenService.EngineFactory manualEngines=BuddyListenService.ANDROID_ENGINES;
    private BuddyListenService.Engine offlineRecognizer;
    private SpeechModelRecovery speechModelRecovery;
    private boolean voiceActive, externalVoice, activityResumed;
    private long voiceSequence;
    private BuddyListenService manualSpeechOwner;
    private long manualSpeechLease=-1L,externalSpeechSequence=-1L;
    private int externalVoiceRequest=-1;
    private LanguageOutputFlow.Mode externalSpeechMode;
    private static final int AUDIO_PERMISSION=43, PHOTO_PICK=44, CODE_EXPORT=48, VIDEO_EXPORT_PICK=49, VIDEO_EXPORT_SAVE=50, FILE_SHARE_PICK=51, RAW_DICTATION_PERMISSION=52, LOCAL_AUDIO_PICK=53;
    private LocalAudioController localAudio;
    private TextView localAudioState,localAudioName,localAudioSamples,localAudioStatus;
    private CheckBox localAudioConsent;
    private boolean updatingAudioConsent,audioPickerPending,audioReceiverRegistered;
    private long audioPickerDeadline;
    private android.net.Uri pendingAudioUri;
    private final BroadcastReceiver audioScreenReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){
                audioPickerPending=false;pendingAudioUri=null;cancelLocalAudio("Screen off; audio released.");
            }
        }
    };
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
        final String stagedSha256,originalSha256;
        final boolean stageVerified;
        MediaJob(android.net.Uri inputUri,String inputDisplayName,boolean inputNameKnown,long durationMs,MediaTrimSpec spec,java.io.File stagedFile,long stagedBytes,String stagedSha256,String originalSha256,boolean stageVerified){
            this.inputUri=inputUri;this.inputDisplayName=inputDisplayName;this.inputNameKnown=inputNameKnown;
            this.durationMs=durationMs;this.spec=spec;this.stagedFile=stagedFile;
            this.stagedBytes=stagedBytes;this.stagedSha256=stagedSha256;this.originalSha256=originalSha256;this.stageVerified=stageVerified;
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
    private Button videoExportButton, cancelVideoButton, cancelAiButton;
    private LanguageOutputFlow.Mode inputMode=LanguageOutputFlow.Mode.COMMAND;
    private LinearLayout languagePanel;
    private TextView languageModeHint, englishStatusLabel, englishOutputLabel;
    private EditText sourceTranscriptBox, englishOutputBox;
    private Button translateEnglishButton, englishFixtureButton, copyEnglishButton, exportEnglishButton, cancelDictationButton;
    private LinearLayout codeWorkPanel;
    private Spinner codeLanguageSpinner;
    private EditText codeRequestBox, codeFilenameBox, codeSourceBox;
    private TextView codeExplanationLabel, codeStatusLabel;
    private Button generateCodeButton, codeFixtureButton, retryCodeButton, copyCodeButton, exportCodeFromModeButton;
    private long aiRequestToken;
    private long shareRequestToken;
    private long translationRequestToken;
    private long codeRequestToken;
    private boolean codeRetryAllowed;
    private boolean codeRetryUsed;
    private String lastCodeRequest="";
    private String lastCodeLanguage="Python";
    private boolean lastCodeGemini=true;
    private java.util.concurrent.atomic.AtomicBoolean aiCancelled;
    private final Set<String> seenAiCallIds=Collections.synchronizedSet(new LinkedHashSet<>());
    private final Set<String> seenShareIds=Collections.synchronizedSet(new LinkedHashSet<>());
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
        button(main,"Stop background listening",()->{if(JoyControls.instance!=null)JoyControls.instance.cancelVoiceWork();stopService(new Intent(this,BuddyListenService.class));cancelLocalAudio("Stop requested; audio released.");toast("Background listening stopped.");});
        RadioGroup modeGroup=new RadioGroup(this);modeGroup.setOrientation(RadioGroup.VERTICAL);
        RadioButton modeCmd=new RadioButton(this);modeCmd.setId(View.generateViewId());modeCmd.setText("Command (local actions / wake)");
        RadioButton modeDictate=new RadioButton(this);modeDictate.setId(View.generateViewId());modeDictate.setText("Dictate source (plain text only • no tool dispatch)");
        RadioButton modeEnglish=new RadioButton(this);modeEnglish.setId(View.generateViewId());modeEnglish.setText("Write proper English (source → English review only)");
        RadioButton modeCode=new RadioButton(this);modeCode.setId(View.generateViewId());modeCode.setText("Code work (multi-language • review & SAF export)");
        modeGroup.addView(modeCmd);modeGroup.addView(modeDictate);modeGroup.addView(modeEnglish);modeGroup.addView(modeCode);
        modeGroup.check(modeCmd.getId());
        main.addView(modeGroup);
        modeGroup.setOnCheckedChangeListener((g,id)->{
            if(id==modeDictate.getId())inputMode=LanguageOutputFlow.Mode.DICTATE_SOURCE;
            else if(id==modeEnglish.getId())inputMode=LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH;
            else if(id==modeCode.getId())inputMode=LanguageOutputFlow.Mode.CODE_WORK;
            else inputMode=LanguageOutputFlow.Mode.COMMAND;
            ++translationRequestToken;
            audioPickerPending=false;pendingAudioUri=null;cancelLocalAudio("Input mode changed; audio released.");
            if(busy)cancelAiRequest();
            if(externalVoice){int request=externalVoiceRequest;externalVoiceRequest=-1;abandonManualSpeech();externalVoice=false;finishActivity(request);}
            stopOffline();
            if(!LanguageOutputFlow.allowsToolDispatch(inputMode)){
                BuddyListenService listener=BuddyListenService.instance;
                if(listener!=null)listener.stopForPlainTextMode();
                if(busy)cancelAiRequest();else ++aiRequestToken;
                clearProposal();Session.clearAction();if(JoyControls.instance!=null)JoyControls.instance.cancelReviewReturn();
            }
            ++codeRequestToken;
            refreshModeUi();
        });
        prompt=field(main,"Say or type a command…",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        prompt.setMinLines(2);prompt.setSaveEnabled(false);
        button(main,"🎙 Speak to Buddy",this::listen);
        send=button(main,"Send",this::confirmSend);
        languagePanel=new LinearLayout(this);languagePanel.setOrientation(LinearLayout.VERTICAL);
        languagePanel.setPadding(dp(12),dp(8),dp(12),dp(8));
        android.graphics.drawable.GradientDrawable langBg=new android.graphics.drawable.GradientDrawable();
        langBg.setColor(0xffeaf4f1);langBg.setCornerRadius(dp(10));languagePanel.setBackground(langBg);
        languageModeHint=label(languagePanel,"",13,INK);
        label(languagePanel,"Source transcript (plain data • never runs commands):",13,MUTED);
        sourceTranscriptBox=field(languagePanel,"Speak or type source text (Tamil / Tanglish / Telugu / English)…",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        sourceTranscriptBox.setMinLines(2);
        cancelDictationButton=button(languagePanel,"Cancel dictation",()->{stopOffline();output.setText("Dictation cancelled. Last accepted text unchanged.");});
        englishOutputLabel=label(languagePanel,"Proper English output (editable • approve before copy/export • no direct send):",13,MUTED);
        englishOutputBox=field(languagePanel,"Reviewed English output appears here…",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        englishOutputBox.setMinLines(2);
        englishStatusLabel=label(languagePanel,"",13,MUTED);
        translateEnglishButton=button(languagePanel,"Translate source to English (review send)",this::reviewEnglishTranslation);
        englishFixtureButton=button(languagePanel,"Test English fixture (synthetic • not live AI)",this::runSyntheticEnglishFixture);
        copyEnglishButton=button(languagePanel,"Copy approved English",this::copyApprovedEnglish);
        exportEnglishButton=button(languagePanel,"Export English text (SAF)",this::exportApprovedEnglish);
        languagePanel.setVisibility(View.GONE);
        main.addView(languagePanel);

        codeWorkPanel=new LinearLayout(this);codeWorkPanel.setOrientation(LinearLayout.VERTICAL);
        codeWorkPanel.setPadding(dp(12),dp(8),dp(12),dp(8));
        android.graphics.drawable.GradientDrawable codeBg=new android.graphics.drawable.GradientDrawable();
        codeBg.setColor(0xffeef2f9);codeBg.setCornerRadius(dp(10));codeWorkPanel.setBackground(codeBg);
        label(codeWorkPanel,"CODE WORK • Plain data only (NO tool dispatch, NO auto-run, NO shell, NO repo write)",13,INK);
        label(codeWorkPanel,"Target language:",13,MUTED);
        codeLanguageSpinner=new Spinner(this);
        codeLanguageSpinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,CodeExport.supportedLanguageLabels()));
        codeWorkPanel.addView(codeLanguageSpinner);
        label(codeWorkPanel,"Code request (preserved verbatim):",13,MUTED);
        codeRequestBox=field(codeWorkPanel,"Example: Write Ohm law calculator (2 A x 12 ohm = 24 V)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        codeRequestBox.setMinLines(2);
        generateCodeButton=button(codeWorkPanel,"Generate code (review send)",this::reviewCodeGeneration);
        codeFixtureButton=button(codeWorkPanel,"Test code fixture (synthetic • not live AI)",this::runSyntheticCodeFixture);
        retryCodeButton=button(codeWorkPanel,"Retry last code request (once)",this::retryLastCodeRequest);
        retryCodeButton.setVisibility(View.GONE);
        codeStatusLabel=label(codeWorkPanel,"",13,MUTED);
        label(codeWorkPanel,"Filename (validated extension, no paths):",13,MUTED);
        codeFilenameBox=field(codeWorkPanel,"e.g. ohm_law.py, OhmLaw.java, ohm_law.js",InputType.TYPE_CLASS_TEXT);
        codeFilenameBox.setSingleLine(true);
        label(codeWorkPanel,"Source code preview (editable • never auto-executed):",13,MUTED);
        codeSourceBox=field(codeWorkPanel,"Reviewed code appears here…",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        codeSourceBox.setMinLines(5);codeSourceBox.setTypeface(android.graphics.Typeface.MONOSPACE);
        codeExplanationLabel=label(codeWorkPanel,"",13,INK);codeExplanationLabel.setTextIsSelectable(true);
        copyCodeButton=button(codeWorkPanel,"Copy reviewed code",this::copyReviewedCode);
        exportCodeFromModeButton=button(codeWorkPanel,"Export code file (SAF • verify)",this::exportReviewedCode);
        codeWorkPanel.setVisibility(View.GONE);
        main.addView(codeWorkPanel);
        button(main,"Prompt Studio • coding & content",this::showPromptStudio);
        button(main,"Export code file (review & verify)",this::showCodeExportDialog);
        button(main,"Share file (verified • SAF)",this::showSafeFileSharePicker);
        videoExportButton=button(main,"Trim & mute video (MP4 • beta)",this::showVideoTrimPicker);
        cancelVideoButton=button(main,"Cancel video export",this::cancelVideoExport);
        cancelVideoButton.setVisibility(View.GONE);
        button(main,"Local notes (opt-in)",this::showLocalNotesDialog);
        button(main,"Local reminder (opt-in)",this::showLocalReminderDialog);
        button(main,"Test AI tool flow (synthetic • not live AI)",this::runSyntheticAiFixture);
        cancelAiButton=button(main,"Cancel AI request",this::cancelAiRequest);
        cancelAiButton.setVisibility(View.GONE);
        output=label(main,"",16,INK);output.setTextIsSelectable(true);
        taskDashboard=label(main,"",14,0xffe1f7f4);
        taskDashboard.setPadding(dp(14),dp(10),dp(14),dp(10));taskDashboard.setMaxLines(7);
        android.graphics.drawable.GradientDrawable panel=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff153448,0xff24475c});
        panel.setCornerRadius(dp(14));taskDashboard.setBackground(panel);
        refreshDashboard();
        proposalLabel=label(main,"",16,INK);proposalLabel.setTextIsSelectable(true);
        approve=button(main,"Approve one action and return to app",this::approveAction);
        discard=button(main,"Cancel proposed / armed action",()->{Session.clearAction();clearProposal();if(JoyControls.instance!=null){JoyControls.instance.cancelReviewReturn();JoyControls.instance.updateOverlay();}BuddyTaskStatus.set(BuddyTaskStatus.Phase.IDLE,0,0);refreshDashboard();toast("Action cancelled.");});
        LinearLayout quick=new LinearLayout(this);quick.setOrientation(LinearLayout.HORIZONTAL);main.addView(quick);
        speakerButton=button(quick,getSharedPreferences("buddy_setup",MODE_PRIVATE).getBoolean("sound",true)?"Speaker on":"Speaker off",()->autoSpeak.setChecked(!autoSpeak.isChecked()));
        speakerButton.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        settingsButton=button(quick,"Settings",()->{
            boolean show=settingsPanel.getVisibility()!=View.VISIBLE;
            if(show)cancelLocalAudio("Settings opened; audio released.");
            settingsPanel.setVisibility(show?View.VISIBLE:View.GONE);settingsButton.setText(show?"Close settings":"Settings");
        });
        settingsButton.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        Button photoButton=button(quick,"Photo",this::pickPhoto);photoButton.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        snapshotPanel=new LinearLayout(this);snapshotPanel.setOrientation(LinearLayout.VERTICAL);main.addView(snapshotPanel);
        captureLabel=label(snapshotPanel,"No snapshot",14,MUTED);
        label(snapshotPanel,"Local app context only. No screenshot collected or uploaded.",13,MUTED);
        button(snapshotPanel,"Discard app context",()->{Session.clearCapture();Session.clearAction();clearProposal();if(JoyControls.instance!=null)JoyControls.instance.cancelReviewReturn();refreshCapture();});
        snapshotPanel.setVisibility(View.GONE);

        settingsPanel=new LinearLayout(this);settingsPanel.setOrientation(LinearLayout.VERTICAL);main.addView(settingsPanel);
        section(settingsPanel,"Voice & learning");
        language=new Spinner(this);language.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,BuddyLanguage.LABELS));settingsPanel.addView(language);
        language.setSelection(BuddyLanguage.safe(getSharedPreferences("buddy_setup",MODE_PRIVATE).getInt("language",0)));
        language.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id){if(voiceActive&&inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE)stopOffline();getSharedPreferences("buddy_setup",MODE_PRIVATE).edit().putInt("language",pos).apply();refreshModeUi();}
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
        LinearLayout audioPanel=new LinearLayout(this);audioPanel.setOrientation(LinearLayout.VERTICAL);main.addView(audioPanel);
        label(audioPanel,"LOCAL AUDIO • local document only • read-only • foreground only",13,INK);
        button(audioPanel,"Select local audio (SAF)",this::pickLocalAudio);
        localAudioName=label(audioPanel,"Local audio: (none)",13,MUTED);
        localAudioState=label(audioPanel,"Audio state: EMPTY",14,INK);
        localAudioSamples=label(audioPanel,"Engine samples unavailable",13,MUTED);
        localAudioStatus=label(audioPanel,"No local file selected.",13,INK);
        localAudioConsent=new CheckBox(this);localAudioConsent.setText("Allow this selected file for this foreground session (10 min max; no autoplay)");
        audioPanel.addView(localAudioConsent);
        localAudioConsent.setOnCheckedChangeListener((v,checked)->{if(!updatingAudioConsent&&localAudio!=null)localAudio.consent(checked);});
        button(audioPanel,"Play local audio",()->localAudioButton(LocalAudioCommand.Kind.PLAY));
        button(audioPanel,"Pause local audio",()->localAudioButton(LocalAudioCommand.Kind.PAUSE));
        button(audioPanel,"Resume local audio",()->localAudioButton(LocalAudioCommand.Kind.RESUME));
        button(audioPanel,"Stop local audio",()->localAudioButton(LocalAudioCommand.Kind.STOP));
        button(audioPanel,"Release selected audio",()->cancelLocalAudio("Selection released by user."));
        localAudioConsent.setEnabled(false);
        localAudio=new LocalAudioController(this,this::localAudioSafe,this::renderLocalAudio);
        IntentFilter audioScreenFilter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(audioScreenReceiver,audioScreenFilter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(audioScreenReceiver,audioScreenFilter);
        audioReceiverRegistered=true;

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
    @Override protected void onResume(){super.onResume();activityResumed=true; if(status!=null) refreshCapture();acceptPendingAudio();}
    @Override protected void onPause(){activityResumed=false;pendingAudioUri=null;boolean hadAudio=hasLocalAudioSelection();cancelLocalAudio("Activity left foreground; audio released.");if((hadAudio||inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE)&&!externalVoice)stopOffline();super.onPause();}
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!focused){boolean hadAudio=hasLocalAudioSelection();cancelLocalAudio("Window focus lost; audio released.");if(voiceActive&&(hadAudio||inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE)&&!externalVoice)stopOffline();}
        else acceptPendingAudio();
    }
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
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,inputMode!=LanguageOutputFlow.Mode.DICTATE_SOURCE);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE?1:3);
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,offlineOnly.isChecked());
        return i;
    }
    private void startHandsFree(){
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)||locked()||!activityResumed){toast("Choose Command mode while awake and unlocked to start background listening.");return;}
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
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)||locked()||!activityResumed)return;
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
        if(!canStartManualSpeech())return;
        if(voiceActive){toast("Already listening. Finish your speech.");return;}
        if(inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE&&BuddyListenService.instance!=null){BuddyListenService.instance.stopForPlainTextMode();output.setText("Background listener stopped. Tap the mic again when ready.");return;}
        if(busy){toast("AI request is still running. Try again shortly.");return;}
        if(tts!=null)tts.stop();
        if(JoyControls.instance!=null)JoyControls.instance.stopStatusSpeech();
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE?RAW_DICTATION_PERMISSION:AUDIO_PERMISSION);return;
        }
        boolean offline=offlineOnly.isChecked();
        if(offline&&!manualEngines.offlineAvailable(this)){
            output.setText("Offline speech unavailable on this device. Turn off Offline-only or type a command.");return;
        }
        if(!offline&&!manualEngines.systemAvailable(this)){if(inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE)output.setText("Direct speech provider unavailable. Type source text instead.");else listenSystem();return;}
        stopOffline();beginManualSpeech();voiceActive=true;long stamp=++voiceSequence;
        final LanguageOutputFlow.Mode startedMode=inputMode;
        output.setText(startedMode==LanguageOutputFlow.Mode.DICTATE_SOURCE?"Listening… speak raw source text.":"Listening… Speak one command.");mood(BuddyFaceView.Mood.LISTEN,"Buddy listening",0);
        try{
            offlineRecognizer=manualEngines.create(this,offline);
            offlineRecognizer.setRecognitionListener(new android.speech.RecognitionListener(){
                private boolean active(){return voiceActive&&stamp==voiceSequence&&startedMode==inputMode&&(startedMode!=LanguageOutputFlow.Mode.DICTATE_SOURCE||(canStartManualSpeech()&&hasWindowFocus()));}
                public void onReadyForSpeech(Bundle b){}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){if(active())output.setText(startedMode==LanguageOutputFlow.Mode.DICTATE_SOURCE?"Waiting for final transcript…":"Understanding your command…");}
                public void onError(int error){
                    if(!active())return;stopOffline();
                    String reason=switch(error){
                        case android.speech.SpeechRecognizer.ERROR_NO_MATCH,android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT->"No speech understood. Tap microphone once and try again.";
                        case android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY->"Microphone busy. Wait a moment and try again.";
                        case android.speech.SpeechRecognizer.ERROR_NETWORK,android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT->"Speech network unavailable. Type or try offline voice if installed.";
                        case android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS->"Microphone permission missing.";
                        case android.speech.SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,android.speech.SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE->"Selected language unavailable. Choose another language or type source text.";
                        default->"Speech recognition failed ("+error+"). Try typing or change speech language.";
                    };output.setText(reason);mood(BuddyFaceView.Mood.SAD,"Voice retry",1400);
                }
                public void onResults(Bundle b){
                    if(!active())return;
                    ArrayList<String> words=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    float[] conf=b.getFloatArray(android.speech.SpeechRecognizer.CONFIDENCE_SCORES);
                    stopOffline();acceptVoice(words,conf);
                }
                public void onPartialResults(Bundle b){if(active()){ArrayList<String> w=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);if(w!=null&&!w.isEmpty()&&inputMode==LanguageOutputFlow.Mode.COMMAND)prompt.setText(w.get(0));}}
                public void onEvent(int event,Bundle b){}
            });
            offlineRecognizer.startListening(recognitionIntent());
            handler.postDelayed(()->{if(voiceActive&&stamp==voiceSequence){stopOffline();output.setText("Listening timed out. Tap microphone to retry.");mood(BuddyFaceView.Mood.IDLE,"Ready",1200);}},15000);
        }catch(RuntimeException e){stopOffline();if(!offline&&startedMode!=LanguageOutputFlow.Mode.DICTATE_SOURCE)listenSystem();else output.setText("Direct speech unavailable. Type instead.");}
    }
    private boolean canStartManualSpeech(){return activityResumed&&!locked()&&!isDestroyed()&&!isFinishing();}
    private void beginManualSpeech(){
        BuddyListenService listener=BuddyListenService.instance;
        if(listener!=null){
            long lease=listener.pauseForManual();
            if(lease>=0){manualSpeechOwner=listener;manualSpeechLease=lease;}
        }
    }
    private void finishManualSpeech(){
        BuddyListenService owner=manualSpeechOwner;
        long lease=manualSpeechLease;
        manualSpeechOwner=null;manualSpeechLease=-1L;
        if(owner!=null&&owner==BuddyListenService.instance)owner.resumeAfterManual(lease);
    }
    private void abandonManualSpeech(){
        BuddyListenService owner=manualSpeechOwner;
        long lease=manualSpeechLease;
        manualSpeechOwner=null;manualSpeechLease=-1L;
        if(owner!=null&&owner==BuddyListenService.instance)owner.abandonManual(lease);
    }
    private void listenSystem(){
        if(voiceActive||!canStartManualSpeech())return;
        int request=nextVoiceRequest.getAndIncrement();
        if(request>VOICE_REQUEST_LAST){output.setText("Manual speech request limit reached. Reopen Buddy or type instead.");return;}
        beginManualSpeech();
        externalVoiceRequest=request;externalSpeechMode=inputMode;externalSpeechSequence=++voiceSequence;
        try{voiceActive=true;externalVoice=true;startActivityForResult(recognitionIntent().putExtra(RecognizerIntent.EXTRA_PROMPT,inputMode==LanguageOutputFlow.Mode.COMMAND?"Say one command":"Speak source text"),request);}
        catch(RuntimeException e){voiceActive=false;externalVoice=false;externalVoiceRequest=-1;externalSpeechSequence=-1L;externalSpeechMode=null;
            finishManualSpeech();output.setText("No speech service available. Type a command.");}
    }
    private void acceptVoice(ArrayList<String> words,float[] confidences){
        if(locked()||words==null||words.isEmpty()){output.setText("No words recognized. Try again.");return;}
        float topConf=(confidences!=null&&confidences.length>0)?confidences[0]:-1f;
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)){
            LanguageOutputFlow.SourceValidation sv=inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE?LanguageOutputFlow.validateRawTranscript(words.get(0),topConf,false):LanguageOutputFlow.validateSource(words.get(0),topConf,false);
            if(!sv.ok){
                if(englishStatusLabel!=null)englishStatusLabel.setText(sv.error);
                output.setText(sv.error);
                return;
            }
            if(inputMode==LanguageOutputFlow.Mode.CODE_WORK){
                if(codeRequestBox!=null)codeRequestBox.setText(sv.cleanedSource);
                if(codeStatusLabel!=null)codeStatusLabel.setText("Code request captured as plain text (no command or tool executed). Review and tap Generate code or synthetic fixture.");
                output.setText("Code request captured (no action run).");
                return;
            }
            if(sourceTranscriptBox!=null)sourceTranscriptBox.setText(sv.cleanedSource);
            if(inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE){
                if(englishStatusLabel!=null)englishStatusLabel.setText("Raw final transcript ready to edit (no translation, command, or tool executed).");
                output.setText("Source dictated (plain text only — no action run).");
            }else{
                if(englishOutputBox!=null)englishOutputBox.setText("");
                if(englishStatusLabel!=null)englishStatusLabel.setText("Review source text, then tap Translate source to English (review send) or edit manually. No action run.");
                output.setText("Source captured for English review (no command or tool executed).");
            }
            return;
        }
        prompt.setText(words.get(0));if(!busy)confirmSend();
    }
    private void stopOffline(){
        voiceSequence++;voiceActive=false;
        if(offlineRecognizer!=null){BuddyListenService.Engine engine=offlineRecognizer;offlineRecognizer=null;
            try{engine.cancel();}catch(RuntimeException ignored){}
            try{engine.destroy();}catch(RuntimeException ignored){}
        }
        finishManualSpeech();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==RAW_DICTATION_PERMISSION){if(inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE&&output!=null)output.setText(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED?"Microphone permission granted. Tap Speak again to dictate.":"Microphone permission denied. Type source text instead.");return;}
        if(request==AUDIO_PERMISSION&&grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)listen();
        if((request==46||request==47)&&grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startHandsFree();
    }
    @Override protected void onStop(){
        if(!externalVoice)stopOffline();
        if(tts!=null)tts.stop();
        if(locked()&&busy)cancelAiRequest();
        super.onStop();
    }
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
        if(r==LOCAL_AUDIO_PICK){
            boolean valid=audioPickerPending&&SystemClock.elapsedRealtime()<audioPickerDeadline;
            audioPickerPending=false;pendingAudioUri=null;
            if(!valid||locked()||inputMode!=LanguageOutputFlow.Mode.COMMAND||result!=RESULT_OK||data==null||data.getData()==null){
                cancelLocalAudio("Audio selection cancelled.");if(localAudioStatus!=null)localAudioStatus.setText("Audio selection cancelled; no file retained.");return;
            }
            if((data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)==0||!LocalAudioController.isLocalUri(data.getData())){
                if(localAudioStatus!=null)localAudioStatus.setText("Only local read-only audio documents supported.");return;
            }
            pendingAudioUri=data.getData();acceptPendingAudio();return;
        }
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
        if(r==FILE_SHARE_PICK){
            if(locked()){toast("Unlock your phone before sharing a file.");return;}
            if(result!=RESULT_OK||data==null||data.getData()==null){toast("File share cancelled. Nothing shared.");return;}
            inspectSharedFile(data.getData());return;
        }
        if(r==PHOTO_PICK&&result==RESULT_OK&&data!=null&&data.getData()!=null){sharePickedPhoto(data.getData());return;}
        if(r>=VOICE_REQUEST_FIRST&&r<=VOICE_REQUEST_LAST){
            if(!externalVoice||r!=externalVoiceRequest)return; // stale result cannot release a newer lease
            boolean valid=voiceActive&&externalSpeechSequence==voiceSequence&&externalSpeechMode==inputMode;
            externalVoice=false;voiceActive=false;externalVoiceRequest=-1;externalSpeechSequence=-1L;externalSpeechMode=null;
            finishManualSpeech();
            if(!valid||locked()||isFinishing()||isDestroyed())return;
            if(result==RESULT_OK&&data!=null)acceptVoice(data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS),data.getFloatArrayExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES));
            else output.setText("Voice cancelled. Tap microphone to retry.");
        }
    }
    private boolean locked() {
        KeyguardManager kg=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);
        return (kg!=null&&kg.isDeviceLocked())||(pm!=null&&!pm.isInteractive());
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
        clearProposal(); Session.clearAction();if(JoyControls.instance!=null)JoyControls.instance.cancelReviewReturn();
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
        boolean usingSample=lastReply==null||lastReply.trim().isEmpty();
        showCodeExportDialog(
            usingSample?"ohm_law_example.py":"snippet.py",
            usingSample?CodeExport.sampleOhmLawPython():lastReply,
            usingSample?"Built-in Python example • not AI-generated. Review before exporting.":"Review exact filename and source before saving. Buddy does not run code or write anywhere until you choose a file."
        );
    }
    private void showCodeExportDialog(String initialName,String initialSource,String infoNote){
        if(busy||locked())return;
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(12),dp(20),dp(12));scroll.addView(box);
        label(box,infoNote,13,MUTED);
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
        if(!"content".equalsIgnoreCase(inputUri.getScheme())){toast("Choose a local document through the system picker.");return;}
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
        label(box,"Trim and mute audio; optional 9:16 crop/fit, moody green grade, and short ASCII caption. Enhanced edits require unrotated limited-range SDR, <=30 fps, <=60 s, up to 1920 input pixels per dimension. Vertical output is 288×512 for lower RAM. Original remains read-only; a new file is saved only after stage verification.",13,MUTED);
        Spinner layoutPicker=new Spinner(this);
        ArrayAdapter<String> layoutAdapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,
            new String[]{"Original dimensions","9:16 centre crop (288×512)","9:16 fit with black bars (288×512)"});
        layoutAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        layoutPicker.setAdapter(layoutAdapter);box.addView(layoutPicker);
        CheckBox gradePicker=new CheckBox(this);gradePicker.setText("Moody green grade / warm highlights");box.addView(gradePicker);
        EditText captionPicker=field(box,"Optional caption (A-Z, digits, spaces; max 12)",InputType.TYPE_CLASS_TEXT);
        captionPicker.setSingleLine(true);captionPicker.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(12)});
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
                spec=MediaTrimSpec.of(startMs,endMs,true,outField.getText().toString(),nameKnown?actualName:null,
                    MediaPixelTransform.Layout.values()[layoutPicker.getSelectedItemPosition()],gradePicker.isChecked(),captionPicker.getText().toString());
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
            String stagedSha="",originalSha="";
            try{
                if(locked())throw new java.io.IOException("Device locked before trimming.");
                originalSha=fingerprintVideoInput(inputUri,cancelFlag);
                if(locked()||cancelFlag.get())throw new java.io.IOException("Device locked or export cancelled before trimming.");
                staged=java.io.File.createTempFile("buddy-trim-",".mp4",videoStagingDir());
                stageReport=MediaTrimEngine.trimAndMute(this,inputUri,staged,spec,cancelFlag,MediaTrimEngine.DEFAULT_TIMEOUT_MS);
                if(stageReport.ok){
                    if(cancelFlag.get())throw new java.io.IOException("Export cancelled by user.");
                    stagedBytes=staged.length();
                    stagedSha=MediaExportHelper.sha256File(staged.toPath());
                    if(!originalSha.equals(fingerprintVideoInput(inputUri,cancelFlag)))throw new java.io.IOException("Original changed during staging. Nothing exported.");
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
            final String finalOriginalSha=originalSha;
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
                pendingMedia=new MediaJob(inputUri,actualName,nameKnown,durationMs,spec,finalStaged,finalBytes,finalSha,finalOriginalSha,true);
                output.setText("Staged MP4 verified by track probe"+(spec.enhanced()?" and frame decode":"")+" ("+finalReport.videoFrames+" video samples, "+finalReport.audioTracks+" audio, "+finalBytes+" bytes); original fingerprint unchanged. Choose a new destination…");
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
    private String fingerprintVideoInput(android.net.Uri uri,java.util.concurrent.atomic.AtomicBoolean cancelled)throws java.io.IOException{
        if(uri==null||!"content".equalsIgnoreCase(uri.getScheme()))throw new java.io.IOException("A document-picker URI is required.");
        return MediaExportHelper.inputFingerprint(getContentResolver().openInputStream(uri),cancelled,
            System.currentTimeMillis()+MediaTrimEngine.DEFAULT_TIMEOUT_MS);
    }
    private boolean videoSameDocument(android.net.Uri inputUri,android.net.Uri outputUri){
        if(inputUri==null||outputUri==null||inputUri.equals(outputUri))return true;
        if(!java.util.Objects.equals(inputUri.getAuthority(),outputUri.getAuthority()))return false;
        try{return android.provider.DocumentsContract.getDocumentId(inputUri).equals(android.provider.DocumentsContract.getDocumentId(outputUri));}
        catch(IllegalArgumentException e){return false;}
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
            boolean wroteAny=false,confirmedNewEmpty=false;
            try{
                if(locked()||cancelFlag.get())throw new java.io.IOException("Device locked or export cancelled before saving.");
                if(!job.originalSha256.equals(fingerprintVideoInput(job.inputUri,cancelFlag)))
                    throw new java.io.IOException("Original changed after review; select a fresh input.");
                if(destUri==null||!"content".equalsIgnoreCase(destUri.getScheme())||videoSameDocument(job.inputUri,destUri))
                    throw new java.io.IOException("Destination might be the original input. Select a new document.");
                // ACTION_CREATE_DOCUMENT should return a new empty file, never truncate an existing document.
                try(java.io.InputStream existing=getContentResolver().openInputStream(destUri)){
                    if(existing==null||existing.read()!=-1)throw new java.io.IOException("Destination is not a new empty file. Nothing written.");
                    confirmedNewEmpty=true;
                }
                if(locked()||cancelFlag.get())throw new java.io.IOException("Device locked or export cancelled before saving.");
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
                if(!job.originalSha256.equals(fingerprintVideoInput(job.inputUri,cancelFlag)))
                    throw new java.io.IOException("Original fingerprint changed during save; output not verified.");
                if(locked()||cancelFlag.get())throw new java.io.IOException("Device locked or export cancelled before verification completed.");
                ok=true;
            }catch(Exception e){
                reason=e.getMessage()==null?"Copy/verification failed.":e.getMessage();
                if(wroteAny||confirmedNewEmpty){
                    try{if(!android.provider.DocumentsContract.deleteDocument(getContentResolver(),destUri))reason+=" Provider did not confirm partial output deletion.";}
                    catch(Exception ignored){reason+=" Provider could not remove partial output; delete the incomplete destination manually.";}
                }
            }finally{
                cleanupMediaJob(job);
            }
            final String msg=MediaExportHelper.trimStatusMessage(ok,actualName,nameKnown,durationUs,frames,audioTracks,verifiedBytes,verifiedSha,reason)
                +(ok?"\nOriginal SHA-256 unchanged; "+(job.spec.enhanced()?"independent frame decode passed":"track probe passed")+".":"");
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
    private void refreshModeUi(){
        if(languagePanel==null)return;
        boolean langMode=inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE
            ||inputMode==LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH;
        boolean codeMode=inputMode==LanguageOutputFlow.Mode.CODE_WORK;
        languagePanel.setVisibility(langMode?View.VISIBLE:View.GONE);
        if(codeWorkPanel!=null)codeWorkPanel.setVisibility(codeMode?View.VISIBLE:View.GONE);
        if(send!=null){
            send.setText(codeMode?"Keep as code request":langMode?"Keep as source text":"Send");
        }
        if(langMode&&languageModeHint!=null){
            languageModeHint.setText("Mode: "+inputMode.label
                +" • Source: "+LanguageOutputFlow.sourceLanguageName(languageIndex())
                + (inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE?" • Speech locale: "+languageTag()+" • Raw final text; mixed-language recognition depends on provider; no translation":" → Target: English")+"\nPlain data only — commands and tool calls are DISABLED in this mode.");
        }
        boolean englishMode=inputMode==LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH;
        if(cancelDictationButton!=null)cancelDictationButton.setVisibility(inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE?View.VISIBLE:View.GONE);
        if(englishOutputLabel!=null)englishOutputLabel.setVisibility(englishMode?View.VISIBLE:View.GONE);
        if(englishOutputBox!=null)englishOutputBox.setVisibility(englishMode?View.VISIBLE:View.GONE);
        if(copyEnglishButton!=null)copyEnglishButton.setVisibility(englishMode?View.VISIBLE:View.GONE);
        if(exportEnglishButton!=null)exportEnglishButton.setVisibility(englishMode?View.VISIBLE:View.GONE);
        if(translateEnglishButton!=null){
            translateEnglishButton.setVisibility(inputMode==LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH?View.VISIBLE:View.GONE);
        }
        if(englishFixtureButton!=null){
            englishFixtureButton.setVisibility(inputMode==LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH?View.VISIBLE:View.GONE);
        }
    }
    private String selectedCodeLanguage(){
        if(codeLanguageSpinner==null||codeLanguageSpinner.getSelectedItem()==null)return "Python";
        return codeLanguageSpinner.getSelectedItem().toString();
    }
    private void clearCodeOutput(){
        if(codeFilenameBox!=null)codeFilenameBox.setText("");
        if(codeSourceBox!=null)codeSourceBox.setText("");
        if(codeExplanationLabel!=null)codeExplanationLabel.setText("");
    }
    private void reviewCodeGeneration(){
        if(busy||locked()||inputMode!=LanguageOutputFlow.Mode.CODE_WORK)return;
        String req=codeRequestBox==null?"":codeRequestBox.getText().toString();
        LanguageOutputFlow.SourceValidation sv=CodeOutputFlow.validateRequest(req,-1f,false);
        if(!sv.ok){
            if(codeStatusLabel!=null)codeStatusLabel.setText(sv.error);
            toast(sv.error);return;
        }
        if(offlineOnly.isChecked()){
            String msg="Code generation unavailable in Offline-only mode. Use the synthetic fixture or edit code manually.";
            if(codeStatusLabel!=null)codeStatusLabel.setText(msg);
            output.setText(msg);return;
        }
        String k=key.getText().toString().trim(), m=model.getText().toString().trim();
        if(k.isEmpty()||m.isEmpty()){
            String msg="Live code-generation provider not configured. Open Settings to enter a session-only API key and model, or edit code manually.";
            if(codeStatusLabel!=null)codeStatusLabel.setText(msg);
            output.setText(msg);return;
        }
        if(!PrivacyPolicy.cloudTextAllowed(sv.cleanedSource)){
            String msg="Private or credential-like request blocked.";
            if(codeStatusLabel!=null)codeStatusLabel.setText(msg);
            output.setText(msg);return;
        }
        boolean gem=provider.getSelectedItemPosition()==0;
        String providerLabel=gem?"Gemini API":"OpenAI API";
        String targetLang=selectedCodeLanguage();
        new AlertDialog.Builder(this).setTitle("Review code-generation request")
            .setMessage(CodeOutputFlow.reviewMessage(providerLabel,m,targetLang,sv.cleanedSource))
            .setNegativeButton("Cancel",(d,w)->{if(codeStatusLabel!=null)codeStatusLabel.setText("Code request cancelled. Nothing sent.");})
            .setPositiveButton("Generate code only",(d,w)->{
                if(!busy&&!locked()&&!offlineOnly.isChecked()&&inputMode==LanguageOutputFlow.Mode.CODE_WORK){
                    codeRetryUsed=false;
                    lastCodeRequest=sv.cleanedSource;
                    lastCodeLanguage=targetLang;
                    lastCodeGemini=gem;
                    runCodeGeneration(null,gem,k,m,sv.cleanedSource,targetLang);
                }
            }).show();
    }
    private void retryLastCodeRequest(){
        if(busy||locked()||!codeRetryAllowed||codeRetryUsed||inputMode!=LanguageOutputFlow.Mode.CODE_WORK)return;
        String k=key.getText().toString().trim(), m=model.getText().toString().trim();
        if(k.isEmpty()||m.isEmpty()||offlineOnly.isChecked()){
            toast("Provider not available for retry.");return;
        }
        codeRetryUsed=true;
        codeRetryAllowed=false;
        if(retryCodeButton!=null)retryCodeButton.setVisibility(View.GONE);
        runCodeGeneration(null,lastCodeGemini,k,m,lastCodeRequest,lastCodeLanguage);
    }
    private void runSyntheticCodeFixture(){
        if(busy||locked()||inputMode!=LanguageOutputFlow.Mode.CODE_WORK)return;
        String req=codeRequestBox==null?"":codeRequestBox.getText().toString();
        String targetLang=selectedCodeLanguage();
        CodeOutputFlow.CodeResult fx=CodeOutputFlow.syntheticFixture(req,targetLang);
        if(!fx.ok){
            clearCodeOutput();
            codeRetryAllowed=false;
            if(retryCodeButton!=null)retryCodeButton.setVisibility(View.GONE);
            if(codeStatusLabel!=null)codeStatusLabel.setText(fx.error);
            output.setText(fx.error);return;
        }
        String json=CodeOutputFlow.toJsonPayload(fx.filename,fx.language,fx.source,fx.explanation);
        AiTransport mock=AiClient.syntheticFixtureTransport(true,json);
        runCodeGeneration(mock,true,"fixture-only-no-key","gemini-3.1-flash-lite",req.trim(),targetLang);
    }
    private void runCodeGeneration(AiTransport transport,boolean gem,String k,String m,String requestText,String targetLang){
        final long reqToken=++codeRequestToken;
        final java.util.concurrent.atomic.AtomicBoolean cancelFlag=new java.util.concurrent.atomic.AtomicBoolean(false);
        aiCancelled=cancelFlag;
        busy=true;
        codeRetryAllowed=false;
        if(generateCodeButton!=null)generateCodeButton.setEnabled(false);
        if(retryCodeButton!=null)retryCodeButton.setVisibility(View.GONE);
        if(cancelAiButton!=null)cancelAiButton.setVisibility(View.VISIBLE);
        if(codeStatusLabel!=null)codeStatusLabel.setText(transport==null?"Waiting for code-generation provider…":"Running synthetic code fixture (NOT live AI)…");
        network.submit(()->{
            CodeOutputFlow.CodeResult res=transport==null
                ?AiClient.askCodeOnly(gem,k,m,requestText,targetLang,codeRequestToken,reqToken,cancelFlag,AiClient.DEFAULT_TIMEOUT_MS)
                :AiClient.askCodeOnlyWithTransport(transport,gem,k,m,requestText,targetLang,codeRequestToken,reqToken,cancelFlag,AiClient.DEFAULT_TIMEOUT_MS);
            runOnUiThread(()->{
                if(isDestroyed()||BuddyToolRouter.isStale(reqToken,codeRequestToken))return;
                busy=false;
                if(generateCodeButton!=null)generateCodeButton.setEnabled(true);
                if(cancelAiButton!=null)cancelAiButton.setVisibility(View.GONE);
                if(cancelFlag.get()||locked()){
                    clearCodeOutput();
                    if(codeStatusLabel!=null)codeStatusLabel.setText("Code request cancelled or device locked.");
                    return;
                }
                if(!res.ok){
                    clearCodeOutput();
                    boolean canRetry=transport==null&&res.recovery.retryable&&!codeRetryUsed;
                    codeRetryAllowed=canRetry;
                    if(retryCodeButton!=null)retryCodeButton.setVisibility(canRetry?View.VISIBLE:View.GONE);
                    if(codeStatusLabel!=null)codeStatusLabel.setText("Unavailable / rejected ("+res.recovery.category+"): "+res.error);
                    output.setText("Code output NOT accepted: "+res.error);
                    return;
                }
                if(codeFilenameBox!=null)codeFilenameBox.setText(res.filename);
                if(codeSourceBox!=null)codeSourceBox.setText(res.source);
                if(codeExplanationLabel!=null)codeExplanationLabel.setText(res.explanation);
                String tag=res.synthetic?"[SYNTHETIC FIXTURE • NOT LIVE AI] ":"[Provider code output • review before copy/export] ";
                if(codeStatusLabel!=null)codeStatusLabel.setText(tag+res.language+" • "+res.filename+" ("+res.plan.byteLength()+" bytes). Not executed automatically.");
                output.setText("Code preview ready (no command, tool, or auto-run executed).");
            });
        });
    }
    private void copyReviewedCode(){
        if(locked()||codeSourceBox==null)return;
        String src=codeSourceBox.getText().toString();
        String fn=codeFilenameBox==null?"":codeFilenameBox.getText().toString().trim();
        if(src.trim().isEmpty()){toast("No source code to copy.");return;}
        try{CodeExport.prepare(fn.isEmpty()?"snippet.txt":fn,src);}
        catch(IllegalArgumentException e){toast(e.getMessage());return;}
        new AlertDialog.Builder(this).setTitle("Copy reviewed source code?")
            .setMessage("Filename: "+(fn.isEmpty()?"(unspecified)":fn)+"\nLength: "+src.length()+" chars\n\nCode is NOT executed by Buddy.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Copy",(d,w)->{
                if(locked())return;
                ClipboardManager clip=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                if(clip!=null){clip.setPrimaryClip(ClipData.newPlainText("Buddy code",src));toast("Copied reviewed code.");}
                else toast("Clipboard unavailable.");
            }).show();
    }
    private void exportReviewedCode(){
        if(locked()||codeSourceBox==null||codeFilenameBox==null)return;
        String fn=codeFilenameBox.getText().toString().trim();
        String src=codeSourceBox.getText().toString();
        if(fn.isEmpty()||src.trim().isEmpty()){toast("Generate or enter both filename and source code first.");return;}
        showCodeExportDialog(fn,src,"Review exact filename and code before saving via SAF (read-back SHA-256/name/size/UTF-8 verified; never executed).");
    }
    private void reviewEnglishTranslation(){
        if(busy||locked()||inputMode!=LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH)return;
        String src=sourceTranscriptBox==null?"":sourceTranscriptBox.getText().toString();
        LanguageOutputFlow.SourceValidation sv=LanguageOutputFlow.validateSource(src,-1f,false);
        if(!sv.ok){
            if(englishStatusLabel!=null)englishStatusLabel.setText(sv.error);
            toast(sv.error);return;
        }
        if(offlineOnly.isChecked()){
            String msg="Translation unavailable in Offline-only mode. Edit the English text manually or disable Offline-only in Settings.";
            if(englishStatusLabel!=null)englishStatusLabel.setText(msg);
            output.setText(msg);return;
        }
        String k=key.getText().toString().trim(), m=model.getText().toString().trim();
        if(k.isEmpty()||m.isEmpty()){
            String msg="Live translation provider not configured. Open Settings to enter a session-only API key and model, or edit the English text manually.";
            if(englishStatusLabel!=null)englishStatusLabel.setText(msg);
            output.setText(msg);return;
        }
        boolean gem=provider.getSelectedItemPosition()==0;
        String providerLabel=gem?"Gemini API":"OpenAI API";
        if(!PrivacyPolicy.cloudTextAllowed(sv.cleanedSource)){
            String msg="Private or credential-like text blocked from translation.";
            if(englishStatusLabel!=null)englishStatusLabel.setText(msg);
            output.setText(msg);return;
        }
        new AlertDialog.Builder(this).setTitle("Review English translation request")
            .setMessage(LanguageOutputFlow.reviewMessage(providerLabel,m,languageIndex(),sv.cleanedSource))
            .setNegativeButton("Cancel",(d,w)->{if(englishStatusLabel!=null)englishStatusLabel.setText("Translation cancelled. Nothing sent.");})
            .setPositiveButton("Translate text only",(d,w)->{
                if(!busy&&!locked()&&!offlineOnly.isChecked()&&inputMode==LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH){
                    runEnglishTranslation(null,gem,k,m,sv.cleanedSource);
                }
            }).show();
    }
    private void runSyntheticEnglishFixture(){
        if(busy||locked()||inputMode!=LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH)return;
        String src=sourceTranscriptBox==null?"":sourceTranscriptBox.getText().toString();
        LanguageOutputFlow.EnglishResult fx=LanguageOutputFlow.syntheticFixture(src);
        if(!fx.ok){
            if(englishStatusLabel!=null)englishStatusLabel.setText(fx.error);
            output.setText(fx.error);return;
        }
        String json=LanguageOutputFlow.toJsonPayload(fx.englishText,fx.sourceDetected,fx.notes);
        AiTransport mock=AiClient.syntheticFixtureTransport(true,json);
        runEnglishTranslation(mock,true,"fixture-only-no-key","gemini-3.1-flash-lite",src.trim());
    }
    private void runEnglishTranslation(AiTransport transport,boolean gem,String k,String m,String sourceText){
        final long reqToken=++translationRequestToken;
        final java.util.concurrent.atomic.AtomicBoolean cancelFlag=new java.util.concurrent.atomic.AtomicBoolean(false);
        aiCancelled=cancelFlag;
        busy=true;
        if(translateEnglishButton!=null)translateEnglishButton.setEnabled(false);
        if(cancelAiButton!=null)cancelAiButton.setVisibility(View.VISIBLE);
        if(englishStatusLabel!=null)englishStatusLabel.setText(transport==null?"Waiting for English-only provider…":"Running synthetic fixture (NOT live AI)…");
        final int langIdx=languageIndex();
        network.submit(()->{
            LanguageOutputFlow.EnglishResult res=transport==null
                ?AiClient.askEnglishOnly(gem,k,m,sourceText,langIdx,translationRequestToken,reqToken,cancelFlag,AiClient.DEFAULT_TIMEOUT_MS)
                :AiClient.askEnglishOnlyWithTransport(transport,gem,k,m,sourceText,langIdx,translationRequestToken,reqToken,cancelFlag,AiClient.DEFAULT_TIMEOUT_MS);
            runOnUiThread(()->{
                if(isDestroyed()||BuddyToolRouter.isStale(reqToken,translationRequestToken))return;
                busy=false;
                if(translateEnglishButton!=null)translateEnglishButton.setEnabled(true);
                if(cancelAiButton!=null)cancelAiButton.setVisibility(View.GONE);
                if(cancelFlag.get()||locked()){
                    if(englishStatusLabel!=null)englishStatusLabel.setText("Translation cancelled or device locked.");
                    return;
                }
                if(!res.ok){
                    if(englishStatusLabel!=null)englishStatusLabel.setText("Unavailable / rejected: "+res.error);
                    output.setText("English output NOT accepted: "+res.error);
                    return;
                }
                if(englishOutputBox!=null)englishOutputBox.setText(res.englishText);
                String tag=res.synthetic?"[SYNTHETIC FIXTURE • NOT LIVE AI] ":"[Provider English output • review before copy/export] ";
                String note=res.sourceDetected.isEmpty()?"":"Detected: "+res.sourceDetected+". ";
                if(englishStatusLabel!=null)englishStatusLabel.setText(tag+note+"Edit if needed, then approve Copy or SAF Export. No direct send.");
                output.setText("English text ready for review (no command or tool executed).");
            });
        });
    }
    private void copyApprovedEnglish(){
        if(locked()||englishOutputBox==null)return;
        String text=englishOutputBox.getText().toString().trim();
        if(text.isEmpty()){toast("No English text to copy.");return;}
        if(PrivacyPolicy.credentials(text)||text.contains("PRIVATE KEY-----")){toast("Credential-like text blocked from copy.");return;}
        new AlertDialog.Builder(this).setTitle("Copy reviewed English text?")
            .setMessage(text+"\n\nNothing is sent automatically.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Copy",(d,w)->{
                if(locked())return;
                ClipboardManager clip=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                if(clip!=null){clip.setPrimaryClip(ClipData.newPlainText("Buddy English",text));toast("Copied approved English text.");}
                else toast("Clipboard unavailable.");
            }).show();
    }
    private void exportApprovedEnglish(){
        if(locked()||englishOutputBox==null)return;
        String text=englishOutputBox.getText().toString().trim();
        if(text.isEmpty()){toast("No English text to export.");return;}
        showCodeExportDialog("english_output.txt",text,"Review approved English text before saving via SAF (no direct send, verified by read-back).");
    }
    private void confirmSend(){
        if(busy||locked())return;
        String p=prompt.getText().toString().trim();
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)){
            LanguageOutputFlow.SourceValidation sv=inputMode==LanguageOutputFlow.Mode.DICTATE_SOURCE?LanguageOutputFlow.validateRawTranscript(prompt.getText().toString(),-1f,false):LanguageOutputFlow.validateSource(p,-1f,false);
            if(!sv.ok){
                if(inputMode==LanguageOutputFlow.Mode.CODE_WORK&&codeStatusLabel!=null)codeStatusLabel.setText(sv.error);
                else if(englishStatusLabel!=null)englishStatusLabel.setText(sv.error);
                toast(sv.error);return;
            }
            if(inputMode==LanguageOutputFlow.Mode.CODE_WORK){
                if(codeRequestBox!=null)codeRequestBox.setText(sv.cleanedSource);
                if(codeStatusLabel!=null)codeStatusLabel.setText("Stored as plain code request (no command or tool dispatched).");
                output.setText("Code request captured (no action run).");
                return;
            }
            if(sourceTranscriptBox!=null)sourceTranscriptBox.setText(sv.cleanedSource);
            if(englishStatusLabel!=null)englishStatusLabel.setText("Stored as plain source text (no command or tool dispatched).");
            output.setText("Plain text captured in "+inputMode.label+" mode (no action run).");
            return;
        }
        if(p.isEmpty()){toast("Say or type a command.");return;}
        
        if(PaymentDraft.looksLikePayment(p)){showReply("Buddy does not access payments or banking. No action was taken.");return;}
        if(AppSafety.sensitiveText(p)){showReply("Buddy does not access payment or banking apps or screens.");return;}
        String localBody=WakeCommand.extract(p,true);
        if("stop listening".equalsIgnoreCase(localBody)||"stop background listening".equalsIgnoreCase(localBody)){
            stopOffline();stopService(new Intent(this,BuddyListenService.class));cancelLocalAudio("Stop requested; audio released.");output.setText("Stop requested.");return;
        }
        LocalAudioCommand.Kind audioCommand=LocalAudioCommand.parse(p);
        if(audioCommand==LocalAudioCommand.Kind.REJECTED){output.setText("Only exact selected local audio controls are supported. No external app or AI action.");return;}
        if(audioCommand!=LocalAudioCommand.Kind.NONE){localAudioButton(audioCommand);return;}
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
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)){toast("Choose Command mode for AI command tools.");return;}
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
    private void cancelAiRequest(){
        ++aiRequestToken;
        ++translationRequestToken;
        ++codeRequestToken;
        codeRetryAllowed=false;
        if(aiCancelled!=null)aiCancelled.set(true);
        busy=false;
        if(send!=null)send.setEnabled(true);
        if(translateEnglishButton!=null)translateEnglishButton.setEnabled(true);
        if(generateCodeButton!=null)generateCodeButton.setEnabled(true);
        if(retryCodeButton!=null)retryCodeButton.setVisibility(View.GONE);
        if(cancelAiButton!=null)cancelAiButton.setVisibility(View.GONE);
        clearCodeOutput();
        lastReply="";
        if(speak!=null)speak.setEnabled(false);
        if(tts!=null)tts.stop();
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.PAUSED,0,0);refreshDashboard();
        output.setText("AI request cancelled. No action executed.");
        mood(BuddyFaceView.Mood.IDLE,"Cancelled",1200);
    }
    private void runSyntheticAiFixture(){
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)){toast("Choose Command mode for AI command tools.");return;}
        if(busy||locked())return;
        final String fixtureJson="{\"reply\":\"SYNTHETIC FIXTURE (not live AI): Ready to calculate 12 * 3 after your review.\",\"tool_call\":{\"id\":\"fixture_"+(aiRequestToken+1)+"\",\"tool\":\"LOCAL_WORK\",\"arg\":\"calculate 12 * 3\"}}";
        AiTransport mock=AiClient.syntheticFixtureTransport(true,fixtureJson);
        askWithTransport(mock,true,"fixture-only-no-key","gemini-3.1-flash-lite","calculate 12 times 3");
    }
    private void ask(boolean gem,String k,String m,String p){
        askWithTransport(null,gem,k,m,p);
    }
    private void askWithTransport(AiTransport transport,boolean gem,String k,String m,String p){
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)||locked())return;
        long now=SystemClock.elapsedRealtime();if(now-workWindow>60000){localWork=0;workWindow=now;}localWork++;
        mood(localWork>=4?BuddyFaceView.Mood.TIRED:BuddyFaceView.Mood.WORK,"Buddy processing",0);
        BuddyTaskStatus.set(BuddyTaskStatus.Phase.WORKING,0,1);refreshDashboard();
        final long reqToken=++aiRequestToken;
        final java.util.concurrent.atomic.AtomicBoolean cancelFlag=new java.util.concurrent.atomic.AtomicBoolean(false);
        aiCancelled=cancelFlag;
        busy=true;send.setEnabled(false);
        if(cancelAiButton!=null)cancelAiButton.setVisibility(View.VISIBLE);
        clearProposal();Session.clearAction();if(JoyControls.instance!=null)JoyControls.instance.updateOverlay();
        lastReply="";output.setText(transport==null?"Waiting for AI…":"Running synthetic fixture (not live AI)…");
        speak.setEnabled(false);speakStatus(BuddyLanguage.working(languageIndex()));
        final String replyLanguage=BuddyLanguage.ai(languageIndex());
        network.submit(()->{
            AiResponseDecoder.DecodedResponse response=transport==null
                ?AiClient.askStructured(gem,k,m,p,replyLanguage,aiRequestToken,reqToken,seenAiCallIds,cancelFlag,AiClient.DEFAULT_TIMEOUT_MS)
                :AiClient.askWithTransport(transport,gem,k,m,p,replyLanguage,aiRequestToken,reqToken,seenAiCallIds,cancelFlag,AiClient.DEFAULT_TIMEOUT_MS);
            runOnUiThread(()->{
                if(isDestroyed()||BuddyToolRouter.isStale(reqToken,aiRequestToken))return;
                busy=false;send.setEnabled(true);
                if(cancelAiButton!=null)cancelAiButton.setVisibility(View.GONE);
                if(cancelFlag.get()||locked()){
                    lastReply="";speak.setEnabled(false);output.setText("");
                    BuddyTaskStatus.set(BuddyTaskStatus.Phase.PAUSED,0,0);refreshDashboard();
                    return;
                }
                if(!response.ok){
                    lastReply="";speak.setEnabled(false);
                    BuddyTaskStatus.set(BuddyTaskStatus.Phase.FAILED,0,1);refreshDashboard();
                    output.setText("AI error (cleared): "+response.error);
                    mood(BuddyFaceView.Mood.SAD,"Request failed",2500);
                    return;
                }
                String tag=response.synthetic?"[SYNTHETIC FIXTURE • NOT LIVE AI]\n":"";
                BuddyTaskStatus.set(BuddyTaskStatus.Phase.AI_REPLY,1,1);refreshDashboard();
                showReply(tag+response.reply);
                if(response.toolCall!=null){
                    reviewAiToolProposal(response.toolCall,reqToken,response.synthetic);
                }
            });
        });
    }
    private void reviewAiToolProposal(BuddyToolRouter.ToolCall call,long reqToken,boolean synthetic){
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)||locked()||BuddyToolRouter.isStale(reqToken,aiRequestToken))return;
        String sourceLabel=synthetic?"Synthetic fixture suggestion (not live AI)":"AI suggestion (requires review)";
        new AlertDialog.Builder(this).setTitle(sourceLabel)
            .setMessage("Proposed tool: "+call.tool+"\nArgument: "+(call.argument.isEmpty()?"(none)":call.argument)
                +"\nCall ID: "+call.callId
                +"\n\nNothing runs until you approve. Buddy never runs shell, arbitrary code, sending, deleting, or banking actions from AI output.")
            .setNegativeButton("Decline",(d,w)->toast("Suggested action declined."))
            .setPositiveButton("Approve & run",(d,w)->dispatchReviewedTool(call,reqToken)).show();
    }
    private void dispatchReviewedTool(BuddyToolRouter.ToolCall call,long reqToken){
        if(!LanguageOutputFlow.allowsToolDispatch(inputMode)||locked()||BuddyToolRouter.isStale(reqToken,aiRequestToken)){
            toast("Expired or locked. Suggested action skipped.");return;
        }
        if(AppSafety.financial("",call.argument)||AppSafety.sensitiveText(call.argument)||PrivacyPolicy.credentials(call.argument)){
            toast("Blocked by fresh safety gate.");return;
        }
        switch(call.tool){
            case OPEN_APP -> {
                List<AppLauncher.Entry> matches=AppLauncher.findForVoice(this,call.argument);
                if(matches.size()!=1||SafetyGate.screenBlocked(this,matches.get(0).packageName)){
                    showReply("App unavailable, ambiguous, or protected. Nothing opened.");return;
                }
                openApp(matches.get(0));
            }
            case LOCAL_WORK -> {
                BuddyLocalWork.Result local=BuddyLocalWork.run(call.argument,new java.util.Date());
                if(local==null){showReply("Unsupported local skill.");return;}
                BuddyTaskStatus.local(local);refreshDashboard();showReply(local.text());
            }
            case ADD_NOTE -> confirmAddLocalNote(call.argument);
            case LIST_NOTES -> showLocalNotesDialog();
            default -> showReply("Tool not permitted for dispatch.");
        }
    }
    private void showLocalReminderDialog(){
        if(locked())return;
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(12),dp(20),dp(12));scroll.addView(box);
        label(box,LocalReminderSpec.TIMING_NOTE,13,MUTED);
        EditText title=field(box,"Reminder title (no secrets or banking)",InputType.TYPE_CLASS_TEXT);
        title.setSingleLine(true);
        EditText mins=field(box,"Delay in minutes (1–43200)",InputType.TYPE_CLASS_NUMBER);
        mins.setSingleLine(true);mins.setText("5");
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Local reminder (opt-in)")
            .setView(scroll)
            .setNeutralButton("Cancel existing",(d,w)->{ScheduledMessageReceiver.cancelLocalReminder(this);toast("Local reminder cancelled.");})
            .setNegativeButton("Close",null)
            .setPositiveButton("Review & set",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(locked()){dialog.dismiss();return;}
            long delayMin;
            try{delayMin=Long.parseLong(mins.getText().toString().trim());}
            catch(NumberFormatException e){mins.setError("Enter whole minutes.");return;}
            LocalReminderSpec spec;
            try{spec=LocalReminderSpec.of(title.getText().toString(),delayMin,System.currentTimeMillis());}
            catch(IllegalArgumentException e){title.setError(e.getMessage());toast(e.getMessage());return;}
            dialog.dismiss();
            String whenText=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(new java.util.Date(spec.triggerAtMs));
            new AlertDialog.Builder(this).setTitle("Confirm local reminder")
                .setMessage(spec.title+"\nTarget time: "+whenText+"\n\n"+LocalReminderSpec.TIMING_NOTE)
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Set reminder",(a,w)->{
                    if(locked())return;
                    boolean ok=ScheduledMessageReceiver.scheduleLocalReminder(this,spec);
                    showReply(ok?"Local reminder set for ~"+whenText+" (inexact notification only, no message sent).":
                        "Could not schedule reminder. Allow Notifications permission in Settings.");
                }).show();
        }));
        dialog.show();
    }
    private void approveAction(){
        if(proposal==null || !Session.fresh() || proposalCapture!=Session.capturedAt || JoyControls.instance==null){
            clearProposal();toast("Open the destination app and tap Buddy again.");return;
        }
        Session.Action a=proposal;
        new AlertDialog.Builder(this).setTitle("Approve this one action?")
            .setMessage(a.description()+"\n\nReturn with this draft only. On the original screen, explicitly approve it there, then tap Buddy separately. Nothing runs before both taps.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Return for review",(d,w)->{
                if(JoyControls.instance==null || !Session.fresh() || proposalCapture!=Session.capturedAt)return;
                JoyControls c=JoyControls.instance;
                if(!c.beginReviewReturn(a,proposalCapture)){clearProposal();toast("Review expired. Open the original app and start again.");return;}
                clearProposal();
                if(!moveTaskToBack(true)){c.cancelReviewReturn();toast("Could not return. No action armed.");}
            }).show();
    }
    private void clearProposal(){
        proposal=null;proposalCapture=0;
        if(proposalLabel!=null){proposalLabel.setText("");proposalLabel.setVisibility(View.GONE);}
        if(approve!=null)approve.setVisibility(View.GONE);
        if(discard!=null)discard.setVisibility(View.GONE);
    }
    private void showSafeFileSharePicker(){
        if(busy||mediaBusy||locked())return;
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*");
        try{startActivityForResult(pick,FILE_SHARE_PICK);}
        catch(ActivityNotFoundException|SecurityException e){toast("No document picker available. Nothing shared.");}
    }
    private void inspectSharedFile(android.net.Uri uri){
        final long reqToken=++shareRequestToken;
        final String reqId="share_"+reqToken+"_"+System.currentTimeMillis();
        output.setText("Inspecting selected document for safe sharing…");
        io.submit(()->{
            SafeFileShare.Review review;
            try{
                if(locked())throw new java.io.IOException("Device locked.");
                String mime=getContentResolver().getType(uri);
                String name=resolveDisplayName(uri);
                java.io.InputStream in=getContentResolver().openInputStream(uri);
                review=SafeFileShare.inspectStream(
                    uri.toString(),name,mime,in,shareRequestToken,reqToken,seenShareIds,reqId);
            }catch(Exception e){
                review=new SafeFileShare.Review(false,null,false,"",0,"","","Could not inspect file: "+e.getMessage());
            }
            final SafeFileShare.Review result=review;
            runOnUiThread(()->{
                if(isDestroyed()||BuddyToolRouter.isStale(reqToken,shareRequestToken))return;
                if(locked()){output.setText("Device locked. Share cancelled.");return;}
                if(!result.ok){
                    output.setText("File NOT shared: "+result.reason);
                    toast("File share blocked or failed.");
                    return;
                }
                showShareReviewDialog(uri,result,reqToken);
            });
        });
    }
    private void showShareReviewDialog(android.net.Uri uri,SafeFileShare.Review review,long reqToken){
        String shownName=review.displayNameKnown?review.displayName:"unknown (provider did not report name)";
        String shortSha=review.sha256.length()>12?review.sha256.substring(0,12):review.sha256;
        StringBuilder msg=new StringBuilder();
        msg.append("File: ").append(shownName)
            .append("\nMIME: ").append(review.mimeType)
            .append("\nSize: ").append(review.byteCount).append(" bytes")
            .append("\nSHA-256: ").append(shortSha).append("…\n")
            .append("\nBuddy will open Android Sharesheet with temporary read-only access only. You choose the app and press Send yourself. Original file is never modified.");
        if(!review.preview.isEmpty()){
            msg.append("\n\nPreview:\n").append(review.preview);
        }
        ScrollView scroll=new ScrollView(this);
        TextView tv=new TextView(this);
        tv.setPadding(dp(20),dp(12),dp(20),dp(12));
        tv.setText(msg.toString());tv.setTextIsSelectable(true);
        scroll.addView(tv);
        new AlertDialog.Builder(this).setTitle("Review file before Sharesheet")
            .setView(scroll)
            .setNegativeButton("Cancel",(d,w)->{++shareRequestToken;output.setText("File share cancelled. Nothing shared.");})
            .setPositiveButton("Open Sharesheet",(d,w)->openSharesheetForReviewedFile(uri,review,reqToken)).show();
    }
    private void openSharesheetForReviewedFile(android.net.Uri uri,SafeFileShare.Review review,long reqToken){
        if(locked()||BuddyToolRouter.isStale(reqToken,shareRequestToken)||!SafeFileShare.isContentScheme(uri.toString())){
            toast("Share expired, locked, or invalid URI. Please reselect.");return;
        }
        output.setText("Re-verifying file is unchanged before opening Sharesheet…");
        io.submit(()->{
            SafeFileShare.Review recheck;
            try{
                if(locked())throw new java.io.IOException("Device locked.");
                String freshMime=getContentResolver().getType(uri);
                java.io.InputStream freshIn=getContentResolver().openInputStream(uri);
                recheck=SafeFileShare.verifyUnchangedOnConfirm(
                    review,uri.toString(),freshMime,freshIn,shareRequestToken,reqToken);
            }catch(Exception e){
                recheck=new SafeFileShare.Review(false,review.displayName,review.displayNameKnown,review.mimeType,0,"","",
                    "Could not re-verify file before confirmation. Share refused; please reselect the file.");
            }
            final SafeFileShare.Review verified=recheck;
            runOnUiThread(()->{
                if(isDestroyed()||BuddyToolRouter.isStale(reqToken,shareRequestToken))return;
                if(locked()){
                    ++shareRequestToken;
                    output.setText("Device locked. Share refused; please reselect after unlocking.");
                    toast("Device locked. Nothing shared.");
                    return;
                }
                if(!verified.ok){
                    ++shareRequestToken;
                    output.setText("File NOT shared: "+verified.reason);
                    toast("File changed or unavailable. Please reselect.");
                    return;
                }
                Intent sendIntent=new Intent(Intent.ACTION_SEND)
                    .setType(verified.mimeType)
                    .putExtra(Intent.EXTRA_STREAM,uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                sendIntent.setClipData(ClipData.newRawUri(verified.displayName,uri));
                try{
                    startActivity(Intent.createChooser(sendIntent,"Share verified file"));
                    output.setText(SafeFileShare.chooserOpenedStatus(verified));
                }catch(ActivityNotFoundException|SecurityException e){
                    output.setText("No compatible share target available. Nothing shared.");
                }
            });
        });
    }
    private boolean localAudioSafe(){
        return activityResumed&&hasWindowFocus()&&!locked()&&!isDestroyed()&&!isFinishing()&&inputMode==LanguageOutputFlow.Mode.COMMAND&&(settingsPanel==null||settingsPanel.getVisibility()!=View.VISIBLE)&&(JoyControls.instance==null||JoyControls.instance.localAudioWindowAllowed(getPackageName()));
    }
    private void pickLocalAudio(){
        if(!localAudioSafe()||busy||mediaBusy||audioPickerPending)return;
        stopOffline();cancelLocalAudio("Previous audio selection released.");pendingAudioUri=null;
        audioPickerPending=true;audioPickerDeadline=SystemClock.elapsedRealtime()+60000;
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivityForResult(pick,LOCAL_AUDIO_PICK);}
        catch(RuntimeException ex){audioPickerPending=false;localAudioStatus.setText("No compatible audio picker.");}
    }
    private void acceptPendingAudio(){
        if(pendingAudioUri==null)return;
        if(!localAudioSafe()){
            if(activityResumed&&hasWindowFocus()&&!locked()&&SystemClock.elapsedRealtime()<audioPickerDeadline)handler.postDelayed(this::acceptPendingAudio,100);
            return;
        }
        android.net.Uri uri=pendingAudioUri;pendingAudioUri=null;
        if(SystemClock.elapsedRealtime()>=audioPickerDeadline){localAudioStatus.setText("Audio selection expired.");return;}
        try{localAudio.select(uri,getContentResolver().getType(uri),resolveDisplayName(uri));}
        catch(RuntimeException ex){localAudio.cancel("Audio selection unavailable.");localAudioStatus.setText("Audio selection unavailable.");}
    }
    private void localAudioButton(LocalAudioCommand.Kind command){
        if(!localAudioSafe()){cancelLocalAudio("Local audio requires safe foreground Command mode.");return;}
        if(localAudio!=null)localAudio.command(command);
    }
    private boolean hasLocalAudioSelection(){if(localAudio==null)return false;LocalAudioController.State state=localAudio.snapshot().state();return state==LocalAudioController.State.SELECTED||state==LocalAudioController.State.PREPARING||state==LocalAudioController.State.READY||state==LocalAudioController.State.PLAYING||state==LocalAudioController.State.PAUSED;}
    private void cancelLocalAudio(String message){if(localAudio!=null)localAudio.cancel(message);}
    private void renderLocalAudio(LocalAudioController.Snapshot snap){
        if(isDestroyed()||localAudioState==null)return;
        localAudioName.setText("Local audio: "+(snap.name().isEmpty()?"(none)":snap.name()));
        localAudioState.setText("Audio state: "+snap.state()+" | engine "+(snap.enginePresent()?"present":"released"));
        String first=snap.first()==null?"none":snap.first().playing()+"/"+snap.first().positionMs();
        String last=snap.last()==null?"none":snap.last().playing()+"/"+snap.last().positionMs();
        localAudioSamples.setText("Actual engine samples playing/positionMs: "+first+" → "+last);
        localAudioStatus.setText(snap.status());
        updatingAudioConsent=true;localAudioConsent.setChecked(snap.consent());
        localAudioConsent.setEnabled(snap.state()==LocalAudioController.State.SELECTED||snap.consent());updatingAudioConsent=false;
    }
    @Override protected void onDestroy(){
        if(JoyControls.instance!=null)JoyControls.instance.cancelReviewReturn();
        audioPickerPending=false;pendingAudioUri=null;
        if(localAudio!=null)localAudio.close();
        if(audioReceiverRegistered){unregisterReceiver(audioScreenReceiver);audioReceiverRegistered=false;}
        ++aiRequestToken;
        ++shareRequestToken;
        ++translationRequestToken;
        ++codeRequestToken;
        if(aiCancelled!=null)aiCancelled.set(true);
        if(mediaCancelled!=null)mediaCancelled.set(true);
        if(!isChangingConfigurations()){
            cleanupMediaJob(pendingMedia);
            pendingMedia=null;
            purgeStagedVideos();
        }
        if(speechModelRecovery!=null)speechModelRecovery.close();
        if(externalVoice){abandonManualSpeech();externalVoice=false;externalVoiceRequest=-1;}
        stopOffline();handler.removeCallbacksAndMessages(null);network.shutdownNow();io.shutdownNow();
        if(tts!=null){tts.stop();tts.shutdown();}
        super.onDestroy();
    }
}


