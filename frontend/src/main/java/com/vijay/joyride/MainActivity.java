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
    private TextView status, output, captureLabel, proposalLabel;
    private ImageView preview;
    private Button send, approve, discard, speak;
    private Switch useScreen, autoSpeak, offlineOnly;
    private android.speech.SpeechRecognizer offlineRecognizer;
    private static final int AUDIO_PERMISSION=43;
    private android.content.SharedPreferences lessons;
    private final ArrayDeque<String> recent = new ArrayDeque<>();
    private Session.Action proposal;
    private long proposalCapture;
    private String lastReply="";
    private TextToSpeech tts;
    private boolean ttsReady, busy;
    private BuddyFaceView avatar;
    private int localWork; private long workWindow;
    private long faceStamp;
    private int previewMood;
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(!WelcomeActivity.completed(this)){startActivity(new Intent(this,WelcomeActivity.class));finish();return;}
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
        TextView heading=new TextView(this);heading.setText("Buddy");heading.setTextColor(INK);heading.setTextSize(30);heading.setTypeface(null,android.graphics.Typeface.BOLD);
        hero.addView(heading);main.addView(hero);
        label(main,"உன் குரல், உன் உதவியாளர் • Voice assistant",15,MUTED);
        section(main,"Talk to Buddy");
        label(main,"Try: Buddy open Gemini • Buddy Google search: weather • Buddy type: வணக்கம்",13,MUTED);
        language=new Spinner(this);
        language.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Tamil (India)","English (India)"}));
        main.addView(language);
        prompt=field(main,"Ask a question or request an action…",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        prompt.setMinLines(3); prompt.setSaveEnabled(false);
        button(main,"🎙 Speak to Buddy",this::listen);
        offlineOnly=new Switch(this);offlineOnly.setText("Offline-only Buddy (no cloud AI or network speech)");
        offlineOnly.setChecked(false);main.addView(offlineOnly);
        button(main,"Teach Buddy a shortcut",this::teachHelp);
        button(main,"Saved offline lessons",this::showLessons);
        autoSpeak=new Switch(this); autoSpeak.setText("Speak replies aloud"); autoSpeak.setChecked(true); main.addView(autoSpeak);
        send=button(main,"Send",this::confirmSend);
        button(main,"Browse installed apps",()->chooseApp(""));
        button(main,"Replay setup & permissions",()->startActivity(new Intent(this,WelcomeActivity.class)));
        button(main,"Prepare payment draft (manual approval)",()->openPaymentDraft(null));
        output=label(main,"",16,INK); output.setTextIsSelectable(true);
        speak=button(main,"Read response aloud",()->{
            if (ttsReady && !lastReply.isEmpty()) {
                if (prepareVoice()) tts.speak(lastReply,TextToSpeech.QUEUE_FLUSH,null,"joy-reply");
                else toast("Install a compatible text-to-speech language.");
            } else toast("No response or speech engine not ready.");
        });
        speak.setEnabled(false);
        proposalLabel=label(main,"",16,INK); proposalLabel.setTextIsSelectable(true);
        approve=button(main,"Approve one action and return to app",this::approveAction);
        discard=button(main,"Cancel proposed / armed action",()->{Session.clearAction(); clearProposal(); if(JoyControls.instance!=null)JoyControls.instance.updateOverlay(); toast("Action cancelled.");});
        button(main,"Clear conversation",()->{recent.clear();lastReply="";output.setText("");speak.setEnabled(false);prompt.setText("");});
        button(main,"Preview Buddy animation",()->{
            BuddyFaceView.Mood[] moods={BuddyFaceView.Mood.WORK,BuddyFaceView.Mood.HAPPY,BuddyFaceView.Mood.SAD,BuddyFaceView.Mood.TIRED,BuddyFaceView.Mood.LISTEN};
            BuddyFaceView.Mood item=moods[previewMood++%moods.length];
            mood(item,"Preview: "+item.name().toLowerCase(Locale.ROOT),3000);
            toast("Preview: "+item.name().toLowerCase(Locale.ROOT));
        });
        section(main,"Connection");
        provider=new Spinner(this);
        provider.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Gemini (free-tier eligible)","OpenAI"}));
        main.addView(provider);
        model=field(main,"Model ID",InputType.TYPE_CLASS_TEXT);
        model.setText("gemini-3.1-flash-lite");
        provider.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> parent,View view,int pos,long id) {
                model.setText(pos==0?"gemini-3.1-flash-lite":"gpt-4o-mini"); if (key!=null) key.setText(""); recent.clear();
            }
            @Override public void onNothingSelected(AdapterView<?> parent){}
        });
        key=field(main,"API key (session only)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        key.setSaveEnabled(false);
        model.setSaveEnabled(false);
        label(main,"Personal testing only. Your key and approved requests go directly to the selected provider. API billing is separate from ChatGPT.",13,MUTED);
        section(main,"Screen access");
        status=label(main,"Checking controls…",14,MUTED);
        button(main,"Enable Android accessibility controls",()->{
            new AlertDialog.Builder(this).setTitle("Enable Joyride Controls?")
                .setMessage("Android grants this service access to the screen and UI controls. Joyride only captures when you tap the visible Joy button, asks before sending a snapshot, and performs one approved action at a time. Long-press Joy to pause or disable the service in Settings. Banking, payment and browser screens are excluded.")
                .setPositiveButton("Open settings",(d,w)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNegativeButton("Cancel",null).show();
        });
        button(main,"Show Joy capture button",()->{
            if (JoyControls.instance==null) toast("Enable accessibility controls first.");
            else { JoyControls.instance.showOverlay(); toast("Drag Buddy anywhere; tap to capture and speak; hold to pause."); }
        });
        captureLabel=label(main,"No snapshot. Switch apps and tap Buddy.",14,MUTED);
        preview=new ImageView(this); preview.setAdjustViewBounds(true); preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        main.addView(preview,new LinearLayout.LayoutParams(-1,dp(260))); preview.setVisibility(View.GONE);
        useScreen=new Switch(this); useScreen.setText("Include this snapshot in the next request"); useScreen.setChecked(false); main.addView(useScreen);
        button(main,"Discard snapshot",()->{Session.clearCapture();Session.clearAction();clearProposal(); refreshCapture();});
        clearProposal();
        tts=new TextToSpeech(this,s->ttsReady=s==TextToSpeech.SUCCESS);
        refreshCapture();
        handler.postDelayed(expiryCheck,1000);
        maybeVoice(getIntent());
    }
    private final Runnable expiryCheck=new Runnable(){
        @Override public void run() {
            if (!Session.fresh() && preview!=null && preview.getVisibility()==View.VISIBLE) { clearProposal(); refreshCapture(); }
            handler.postDelayed(this,1000);
        }
    };
    @Override protected void onResume(){super.onResume(); if(status!=null) refreshCapture();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent); setIntent(intent); clearProposal(); useScreen.setChecked(false); refreshCapture(); maybeVoice(intent);}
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
        EditText e=new EditText(this); e.setHint(hint);e.setTextColor(INK);e.setInputType(type);e.setSaveEnabled(false); parent.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;
    }
    private Button button(LinearLayout parent,String title,Runnable action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(title);b.setOnClickListener(v->action.run());parent.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private void refreshCapture(){
        status.setText(JoyControls.instance==null?"Controls disabled":"Controls connected • long-press Buddy to pause");
        if(Session.fresh()){
            preview.setImageBitmap(Session.screenshot);preview.setVisibility(View.VISIBLE);
            captureLabel.setText("Snapshot: "+Session.packageName+" • review before sending");
            useScreen.setEnabled(true);
        }else{
            Session.clearCapture();preview.setImageDrawable(null);preview.setVisibility(View.GONE);
            captureLabel.setText("No current snapshot. Switch apps and tap Buddy.");
            useScreen.setChecked(false);useScreen.setEnabled(false);
        }
    }
    private String languageTag(){return language.getSelectedItemPosition()==0?"ta-IN":"en-IN";}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void listen(){
        if(offlineOnly.isChecked()){listenOffline();return;}
        mood(BuddyFaceView.Mood.LISTEN,"Buddy listening",3500);
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,languageTag());
        i.putExtra(RecognizerIntent.EXTRA_PROMPT,"Say Buddy, then your command");
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
        try{startActivityForResult(i,VOICE);}catch(ActivityNotFoundException e){toast("Install a speech recognition app or type your command.");}
    }
    private void stopOffline(){
        if(offlineRecognizer!=null){offlineRecognizer.destroy();offlineRecognizer=null;}
    }
    private void listenOffline(){
        if(Build.VERSION.SDK_INT<31||!android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){
            showReply("On-device speech recognition is unavailable. Type your command offline.");return;
        }
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},AUDIO_PERMISSION);return;
        }
        stopOffline();
        try{
            offlineRecognizer=android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            offlineRecognizer.setRecognitionListener(new android.speech.RecognitionListener(){
                public void onReadyForSpeech(Bundle b){mood(BuddyFaceView.Mood.LISTEN,"Local microphone",0);}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){}
                public void onError(int error){stopOffline();showReply("Offline speech unavailable for this language/device ("+error+"). Type instead. No online fallback.");}
                public void onResults(Bundle b){
                    ArrayList<String> words=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    stopOffline();
                    if(words!=null&&!words.isEmpty()){prompt.setText(words.get(0));if(!busy)confirmSend();}
                }
                public void onPartialResults(Bundle b){}
                public void onEvent(int event,Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,languageTag());
            i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            offlineRecognizer.startListening(i);
        }catch(RuntimeException e){stopOffline();showReply("Offline speech unavailable. Type instead.");}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==AUDIO_PERMISSION&&grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED&&offlineOnly.isChecked())listenOffline();
    }
    @Override protected void onStop(){stopOffline();super.onStop();}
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
        if(r==VOICE && result==RESULT_OK && data!=null){
            ArrayList<String> words=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if(words!=null && !words.isEmpty()){ prompt.setText(words.get(0)); if(!busy) confirmSend(); }
        }
    }
    private boolean locked() {
        KeyguardManager kg=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        return kg!=null && kg.isDeviceLocked();
    }
    private boolean prepareVoice(){
        Locale locale=Locale.forLanguageTag(languageTag());
        if(offlineOnly!=null&&offlineOnly.isChecked()){
            try{
                java.util.Set<android.speech.tts.Voice> voices=tts.getVoices();
                if(voices==null)return false;
                for(android.speech.tts.Voice voice:voices)
                    if(!voice.isNetworkConnectionRequired()&&voice.getLocale().getLanguage().equals(locale.getLanguage()))
                        return tts.setVoice(voice)==TextToSpeech.SUCCESS;
            }catch(RuntimeException e){return false;}
            return false;
        }
        return tts.setLanguage(locale)>=TextToSpeech.LANG_AVAILABLE;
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
            case GREET: showReply(tamil?"சொல்லு விஜய், என்ன உதவி வேண்டும்?":"Yes Vijay, what can I do for you?"); return true;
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
            default: return false;
        }
    }
    private void proposeLocal(String kind,String target,String value){
        clearProposal(); Session.clearAction();
        if(locked()||JoyControls.instance==null||!Session.fresh()){
            showReply("First open the destination app, focus its text field if typing, and tap floating Buddy to capture its permitted screen. No API key needed.");return;
        }
        String pkg=Session.packageName;
        if(SafetyGate.screenBlocked(this,pkg)||AppSafety.financial("",target)||AppSafety.sensitiveText(target)||AppSafety.sensitiveText(value)){
            showReply("Buddy does not access payment, banking or protected screens.");return;
        }
        proposal=new Session.Action(kind,target,value,pkg);proposalCapture=Session.capturedAt;
        proposalLabel.setText("Local action (no AI API):\n"+proposal.description());
        proposalLabel.setVisibility(View.VISIBLE);approve.setVisibility(View.VISIBLE);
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
        if(AppLauncher.open(this,e))showReply(languageTag().equals("ta-IN")?e.label+" திறக்கிறேன்.":"Opening "+e.label+".");
        else {showReply("Unable to open "+e.label+".");mood(BuddyFaceView.Mood.SAD,"App failed to open",2500);}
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
            safe.add(r);labels.add(label);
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
                try{startActivity(launch);showReply(message==null?(languageTag().equals("ta-IN")?"WhatsApp திறக்கிறேன்.":"Opening WhatsApp."):"Choose the recipient and review the message before sending.");return;}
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
    private void confirmSend(){
        if(busy)return;
        String p=prompt.getText().toString().trim(), k=key.getText().toString().trim(), m=model.getText().toString().trim();
        if(p.isEmpty()){toast("Say or type a command.");return;}
        PaymentDraft payment=PaymentDraft.parseCommand(p);
        if(payment!=null){openPaymentDraft(payment);return;}
        if(PaymentDraft.looksLikePayment(p)){showReply("Enter a valid payment draft, or use Prepare payment draft. No money was sent.");return;}
        if(AppSafety.sensitiveText(p)){showReply("Buddy does not access payment or banking apps or screens.");return;}
        if(handleLocal(p)||handleLesson(p))return;
        if(offlineOnly.isChecked()){showReply("Offline mode: teach a reply or use a local command. General AI chat requires an online API.");return;}
        if(k.isEmpty()||m.isEmpty()){showReply(languageTag().equals("ta-IN")?"நான் இங்கதான் இருக்கேன்! பொதுவான கேள்விகளுக்கு இலவச Gemini API key ஒன்றை இணைக்கவும். Apps திறக்கவும், நேரம் சொல்லவும் API key தேவையில்லை.":"I’m here! Connect a free-tier Gemini API key for general chat. Opening installed apps and telling the time need no AI key.");return;}
        if(p.length()>4000){toast("Limit commands to 4,000 characters.");return;}
        boolean gem=provider.getSelectedItemPosition()==0;
        boolean attach=useScreen.isChecked() && Session.fresh();
        android.graphics.Bitmap bitmap=attach?Session.screenshot:null;
        String pkg=attach?Session.packageName:""; long stamp=attach?Session.capturedAt:0;
        new AlertDialog.Builder(this).setTitle("Send to "+(gem?"Gemini":"OpenAI")+"?")
            .setMessage("This sends your command"+(attach?" and the displayed snapshot from "+pkg:" (no screen image)")+
                " to the selected AI provider. Up to three recent text exchanges may be included for context. Do not include confidential information. Free-tier limits or API charges may apply.")
            .setNegativeButton("Cancel",null).setPositiveButton("Send",(d,w)->{
                if(attach && (!Session.fresh()||Session.capturedAt!=stamp)){toast("Snapshot expired. Capture again.");return;}
                ask(gem,k,m,p,bitmap,pkg,stamp);
            }).show();
    }
    private void ask(boolean gem,String k,String m,String p,android.graphics.Bitmap bitmap,String pkg,long stamp){
        long now=SystemClock.elapsedRealtime();if(now-workWindow>60000){localWork=0;workWindow=now;}localWork++;
        mood(localWork>=4?BuddyFaceView.Mood.TIRED:BuddyFaceView.Mood.WORK,"Buddy processing",0);
        busy=true;send.setEnabled(false);clearProposal();Session.clearAction();if(JoyControls.instance!=null)JoyControls.instance.updateOverlay();
        output.setText("Waiting for AI…");speak.setEnabled(false);
        String contextPrompt=bitmap==null && !recent.isEmpty()? "Previous conversation (context only):\n"+String.join("\n",recent)+"\nNew user request: "+p:p;
        network.submit(()->{
            try{
                JSONObject result=AiClient.ask(gem,k,m,contextPrompt,bitmap);
                String reply=result.optString("reply","No answer provided.");
                Session.Action action=Session.Action.parse(result.optJSONObject("action"),pkg);
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    busy=false;send.setEnabled(true);showReply(reply);
                    if(bitmap==null){ recent.addLast("User: "+p+"\nBuddy: "+reply); while(recent.size()>3)recent.removeFirst(); }
                    if(action!=null && !AppSafety.financial("",action.target) && !AppSafety.sensitiveText(action.target) && !AppSafety.sensitiveText(action.value) && Session.fresh() && Session.capturedAt==stamp){
                        proposal=action;proposalCapture=stamp;proposalLabel.setText("Proposed action:\n"+action.description());
                        approve.setVisibility(View.VISIBLE);proposalLabel.setVisibility(View.VISIBLE);
                    }
                });
            }catch(Exception e){
                String message=e instanceof java.io.IOException && e.getMessage()!=null && e.getMessage().startsWith("Provider HTTP")?
                    e.getMessage():"Request failed. Check network, API key, model and provider response.";
                runOnUiThread(()->{if(!isDestroyed()){busy=false;send.setEnabled(true);output.setText(message);mood(BuddyFaceView.Mood.SAD,"Request failed",2500);}});
            }
        });
    }
    private void approveAction(){
        if(proposal==null || !Session.fresh() || proposalCapture!=Session.capturedAt || JoyControls.instance==null){
            clearProposal();toast("Capture again and request a new action.");return;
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
    }
    @Override protected void onDestroy(){
        stopOffline();handler.removeCallbacksAndMessages(null);network.shutdownNow();
        if(tts!=null){tts.stop();tts.shutdown();}
        super.onDestroy();
    }
}
