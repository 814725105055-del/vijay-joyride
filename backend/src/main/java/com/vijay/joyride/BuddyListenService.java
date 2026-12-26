package com.vijay.joyride;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.speech.*;
import android.widget.Toast;
import java.util.ArrayList;

/** Explicitly started, visible microphone session. No background cloud recognition. */
public final class BuddyListenService extends Service {
    static BuddyListenService instance;
    private final Handler h=new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private boolean listening, manual, stopped;
    private long armedUntil;
    private int failures, generation;
    private static final int ID=1601;
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(i!=null&&"stop".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if(instance==this)return START_NOT_STICKY;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("buddy_mic","Buddy microphone",NotificationManager.IMPORTANCE_LOW));
        try{startForeground(ID,notice("Hey Buddy listening • on-device speech"),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);}
        catch(RuntimeException ex){stopSelf();return START_NOT_STICKY;}
        instance=this;
        if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){
            Toast.makeText(this,"On-device speech unavailable. Use Buddy microphone or install a speech language pack.",Toast.LENGTH_LONG).show();
            stopSelf();return START_NOT_STICKY;
        }
        h.post(this::listen);
        return START_NOT_STICKY;
    }
    private Notification notice(String message){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,BuddyListenService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,"buddy_mic").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Buddy").setContentText(message).setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(null,"Stop listening",stop).build()).build();
    }
    void status(String message){
        getSystemService(NotificationManager.class).notify(ID,notice(message));
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
    }
    void pauseForManual(){manual=true;release();}
    void resumeAfterManual(){manual=false;h.postDelayed(this::listen,350);}
    private void release(){
        generation++;listening=false;
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();recognizer=null;}
    }
    private boolean locked(){KeyguardManager k=getSystemService(KeyguardManager.class);return k!=null&&k.isDeviceLocked();}
    private void listen(){
        if(stopped||manual||listening)return;
        if(Build.VERSION.SDK_INT<31){stopSelf();return;}
        if(locked()||JoyControls.instance==null||JoyControls.instance.voiceBusy()){
            armedUntil=0;h.postDelayed(this::listen,500);return;
        }
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stopSelf();return;}
        final int token=++generation;
        try{
            if(recognizer==null)recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener(){
                private boolean active(){return !stopped&&listening&&token==generation;}
                public void onReadyForSpeech(Bundle b){}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float r){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){}
                public void onPartialResults(Bundle b){}
                public void onEvent(int e,Bundle b){}
                public void onError(int e){
                    if(!active())return;
                    listening=false;
                    if(e==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS){status("Vijay, microphone permission needed.");stopSelf();return;}
                    if(e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED||e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE){
                        status("Vijay, install the selected offline speech language, then restart Buddy.");stopSelf();return;
                    }
                    boolean normal=e==SpeechRecognizer.ERROR_NO_MATCH||e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
                    if(!normal){release();failures++;}else failures=0;
                    if(failures>=5){status("Speech engine repeatedly failed. Restart Buddy from its app.");stopSelf();return;}
                    h.postDelayed(BuddyListenService.this::listen,normal?180:Math.min(3000,400L*failures));
                }
                public void onResults(Bundle b){
                    if(!active())return;
                    listening=false;failures=0;
                    ArrayList<String> words=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(!locked()&&JoyControls.instance!=null&&JoyControls.instance.voiceAllowed()&&words!=null&&!words.isEmpty()){
                        String cmd=WakeCommand.extract(words.get(0),SystemClock.elapsedRealtime()<armedUntil);
                        armedUntil=0;
                        if(cmd!=null){
                            JoyControls c=JoyControls.instance;
                            if(cmd.isEmpty()){armedUntil=SystemClock.elapsedRealtime()+7000;if(c!=null)c.react(BuddyFaceView.Mood.LISTEN,"Buddy listening",7000);}
                            else if(c!=null){release();c.voiceCommand(cmd);}
                        }
                    }
                    h.postDelayed(BuddyListenService.this::listen,180);
                }
            });
            Intent request=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,BuddyLanguage.recognize(getSharedPreferences("buddy_setup",MODE_PRIVATE).getInt("language",0)))
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            listening=true;recognizer.startListening(request);
            h.postDelayed(()->{if(listening&&generation==token){release();h.postDelayed(this::listen,300);}},20000);
        }catch(RuntimeException ex){release();if(++failures>=5){status("Offline voice failed. Review speech settings.");stopSelf();}else h.postDelayed(this::listen,1000);}
    }
    @Override public void onDestroy(){stopped=true;h.removeCallbacksAndMessages(null);release();if(instance==this)instance=null;super.onDestroy();}
}
