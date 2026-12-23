package com.vijay.joyride;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.ModelDownloadListener;
import android.speech.SpeechRecognizer;
import java.util.function.Consumer;

/** Check/download only the selected offline language through Android; never starts the microphone. */
final class SpeechModelRecovery {
    private final Activity owner;
    private final Consumer<String> status;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private long generation;
    SpeechModelRecovery(Activity owner, Consumer<String> status){this.owner=owner;this.status=status;}
    void close(){generation++;timer.removeCallbacksAndMessages(null);if(recognizer!=null){recognizer.destroy();recognizer=null;}}
    void check(String locale){
        close();
        if(Build.VERSION.SDK_INT<33){status.accept("Language download settings are managed by your Android speech provider.");return;}
        if(!SpeechRecognizer.isOnDeviceRecognitionAvailable(owner)){status.accept("No on-device speech service is installed. Use typing or explicitly allow online speech.");return;}
        final long id=++generation;
        Intent request=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,locale)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
        try{
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(owner);
            status.accept("Checking offline language "+locale+"…");
            timer.postDelayed(()->{if(id==generation)done("Offline language check timed out. Review Android speech settings.");},15000);
            recognizer.checkRecognitionSupport(request,owner.getMainExecutor(),new RecognitionSupportCallback(){
                @Override public void onSupportResult(RecognitionSupport support){
                    if(!active(id))return;
                    timer.removeCallbacksAndMessages(null);
                    if(support.getInstalledOnDeviceLanguages().contains(locale)){done("Offline "+locale+" installed. Tap Start Buddy to test.");return;}
                    if(support.getPendingOnDeviceLanguages().contains(locale)){done("Offline "+locale+" download is pending. Check again later.");return;}
                    if(!support.getSupportedOnDeviceLanguages().contains(locale)){done("This speech provider does not list "+locale+" for offline download. Try English India or another provider.");return;}
                    new AlertDialog.Builder(owner).setTitle("Download offline "+locale+"?")
                        .setMessage("Android's speech provider may use the internet to download a model. No microphone recording is needed.")
                        .setNegativeButton("Cancel",(d,w)->close())
                        .setOnCancelListener(d->close())
                        .setPositiveButton("Download",(d,w)->download(id,request,locale)).show();
                }
                @Override public void onError(int error){if(active(id))done("Speech provider could not check language (code "+error+"). Use Android speech settings.");}
            });
        }catch(RuntimeException e){done("Offline language check unavailable.");}
    }
    private boolean active(long id){return id==generation&&recognizer!=null&&!owner.isDestroyed()&&!owner.isFinishing();}
    private void done(String result){close();if(!owner.isDestroyed()&&!owner.isFinishing())status.accept(result);}
    private void download(long id,Intent request,String locale){
        if(!active(id)||Build.VERSION.SDK_INT<33)return;
        try{
            if(Build.VERSION.SDK_INT>=34){
                timer.postDelayed(()->{if(active(id))done("Language download requested. Check installation again later.");},120000);
                recognizer.triggerModelDownload(request,owner.getMainExecutor(),new ModelDownloadListener(){
                    public void onProgress(int percent){if(active(id))status.accept("Downloading "+locale+": "+percent+"%");}
                    public void onSuccess(){if(active(id))done("Offline "+locale+" installed. Tap Start Buddy to test.");}
                    public void onScheduled(){if(active(id))done("Android scheduled the language download. Check again later.");}
                    public void onError(int error){if(active(id))done("Language download failed (code "+error+"). Review speech provider settings.");}
                });
            }else{
                recognizer.triggerModelDownload(request);
                timer.postDelayed(()->{if(active(id))done("Language download requested. Check installation again later.");},5000);
            }
        }catch(RuntimeException e){done("Could not request language download.");}
    }
}
