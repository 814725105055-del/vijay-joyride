package com.vijay.joyride;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.CancellationSignal;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Activity-owned, read-only local SAF audio. All player operations except descriptor open occur on main. */
final class LocalAudioController {
    static final long SESSION_MS=10*60*1000L;
    static final long MAX_BYTES=64L*1024*1024;
    private static final Set<String> LOCAL_PROVIDERS=Set.of("com.android.providers.downloads.documents","com.android.externalstorage.documents","com.android.providers.media.documents");
    enum State { EMPTY, SELECTED, PREPARING, READY, PLAYING, PAUSED, RELEASED, ERROR }
    record Sample(boolean playing,int positionMs) {}
    record Snapshot(State state,boolean consent,String name,boolean enginePresent,Sample first,Sample last,String status){}
    private final Context context;
    private final BooleanSupplier safe;
    private final Consumer<Snapshot> listener;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private Uri selected;
    private MediaPlayer player;
    private CancellationSignal pendingOpen;
    private long generation, deadline, actionDeadline, prepareDeadline;
    private State state=State.EMPTY;
    private boolean consent,nativeStarted;
    private String name="",status="No local file selected.";
    private Sample first,last;
    private LocalAudioCommand.Kind pending;
    private long firstAt;
    LocalAudioController(Context c,BooleanSupplier s,Consumer<Snapshot> l){context=c.getApplicationContext();safe=s;listener=l;}
    static boolean isLocalUri(Uri u){return u!=null&&"content".equals(u.getScheme())&&LOCAL_PROVIDERS.contains(u.getAuthority());}
    Snapshot snapshot(){return new Snapshot(state,consent,name,player!=null,first,last,status);}
    private void emit(){listener.accept(snapshot());}
    private boolean allowed(){return safe.getAsBoolean()&&selected!=null&&SystemClock.elapsedRealtime()<deadline;}
    private boolean valid(long g,MediaPlayer p){return generation==g&&player==p&&p!=null;}
    private boolean current(long g){return generation==g&&allowed();}
    private void clear(String message,State end,boolean keepSamples){
        ++generation;h.removeCallbacks(tick);
        CancellationSignal signal=pendingOpen;pendingOpen=null;if(signal!=null)try{signal.cancel();}catch(RuntimeException ignored){}
        MediaPlayer p=player;player=null;
        selected=null;consent=false;nativeStarted=false;pending=null;name="";
        if(!keepSamples){first=null;last=null;}
        state=end;status=message;
        if(p!=null){
            try{p.setOnPreparedListener(null);p.setOnCompletionListener(null);p.setOnErrorListener(null);}catch(RuntimeException ignored){}
            try{p.release();}catch(RuntimeException ex){try{p.reset();p.release();}catch(RuntimeException second){state=State.ERROR;status="Engine release could not be confirmed; no further controls.";first=null;last=null;}}
        }
        emit();
    }
    void cancel(String message){if(selected!=null||player!=null||consent)clear(message,State.RELEASED,false);}
    void close(){cancel("Activity ended; audio released.");io.shutdownNow();}
    boolean select(Uri uri,String mime,String displayName){
        cancel("Previous selection released.");
        if(!safe.getAsBoolean()||!isLocalUri(uri)||mime==null||!mime.toLowerCase(java.util.Locale.ROOT).startsWith("audio/")){
            clear("Select a readable local audio document; cloud/stream/file URIs unsupported.",State.ERROR,false);return false;
        }
        first=null;last=null;pending=null;nativeStarted=false;selected=uri;name=displayName==null?"Unknown name":displayName.replaceAll("[\\p{Cntrl}]","").trim();
        if(name.length()>160)name=name.substring(0,160);
        deadline=SystemClock.elapsedRealtime()+SESSION_MS;
        state=State.SELECTED;consent=false;status="Selected only. Enable consent to prepare; no autoplay.";emit();schedule();
        return true;
    }
    void consent(boolean granted){
        if(!granted){cancel("Consent revoked; selection and engine released.");return;}
        if(state!=State.SELECTED||!allowed())return;
        consent=true;state=State.PREPARING;prepareDeadline=SystemClock.elapsedRealtime()+10000;status="Preparing local audio; no autoplay.";emit();
        final Uri uri=selected;final long g=++generation;final CancellationSignal signal=new CancellationSignal();pendingOpen=signal;
        io.execute(()->{
            AssetFileDescriptor afd=null;
            try{afd=context.getContentResolver().openAssetFileDescriptor(uri,"r",signal);}
            catch(IOException|RuntimeException ignored){}
            final AssetFileDescriptor opened=afd;
            if(!h.post(()->prepare(g,opened)))closeDescriptor(opened);
        });
        schedule();
    }
    private void prepare(long g,AssetFileDescriptor afd){
        if(!current(g)){closeDescriptor(afd);if(g==generation)cancel("Preparation cancelled.");return;}
        pendingOpen=null;
        try{
            long length=afd==null?-1:afd.getLength();
            if(length<=0||length>MAX_BYTES){clear("Unreadable or unsupported-size local file.",State.ERROR,false);return;}
            MediaPlayer p=new MediaPlayer();player=p; // assign before any fallible setup
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            p.setDataSource(afd.getFileDescriptor(),afd.getStartOffset(),length);
            p.setOnPreparedListener(m->{if(!valid(g,m))return;if(!allowed()){cancel("Preparation cancelled.");return;}
                try{last=read(m);if(last.playing())throw new IllegalStateException();state=State.READY;status="Ready; press Play. No autoplay.";emit();schedule();}
                catch(RuntimeException ex){clear("Audio readback unavailable; released.",State.ERROR,false);}
            });
            p.setOnCompletionListener(m->{if(!valid(g,m))return; if(!allowed()){cancel("Playback cancelled.");return;}
                try{last=read(m);if(last.playing())throw new IllegalStateException();clear("Playback completed; engine released. Select again to replay.",State.RELEASED,true);}
                catch(RuntimeException ex){clear("Completion could not be verified; released.",State.ERROR,false);}
            });
            p.setOnErrorListener((m,w,e)->{if(valid(g,m))clear("Native audio error; engine released.",State.ERROR,false);return true;});
            p.prepareAsync();
        }catch(IOException|RuntimeException ex){clear("Audio preparation failed; engine released.",State.ERROR,false);}
        finally{closeDescriptor(afd);}
    }
    private static void closeDescriptor(AssetFileDescriptor afd){if(afd!=null)try{afd.close();}catch(IOException ignored){}}
    private Sample read(MediaPlayer p){boolean playing=p.isPlaying();int position=p.getCurrentPosition();if(position<0)throw new IllegalStateException("Invalid position");return new Sample(playing,position);}
    void command(LocalAudioCommand.Kind cmd){
        if(cmd==LocalAudioCommand.Kind.NONE||cmd==LocalAudioCommand.Kind.REJECTED)return;
        if(!allowed()){cancel("Audio session expired or screen changed.");status="Select a local audio document and grant consent.";emit();return;}
        if(cmd==LocalAudioCommand.Kind.STOP&&(state==State.SELECTED||state==State.PREPARING||(state==State.READY&&!nativeStarted))){
            clear("Selection/preparation cancelled; engine released.",State.RELEASED,false);return;
        }
        if(!consent||player==null){status="Consent and prepared local audio required.";emit();return;}
        if(pending!=null&&cmd!=LocalAudioCommand.Kind.STOP){status="Wait for current engine observation.";emit();return;}
        boolean legal=(cmd==LocalAudioCommand.Kind.PLAY&&state==State.READY)||(cmd==LocalAudioCommand.Kind.PAUSE&&state==State.PLAYING)||(cmd==LocalAudioCommand.Kind.RESUME&&state==State.PAUSED)||(cmd==LocalAudioCommand.Kind.STOP&&(state==State.PLAYING||state==State.PAUSED||nativeStarted));
        if(!legal){status="Command not valid for current audio state.";emit();return;}
        try{
            if(cmd==LocalAudioCommand.Kind.PLAY||cmd==LocalAudioCommand.Kind.RESUME){player.start();nativeStarted=true;}
            else if(nativeStarted){player.pause();nativeStarted=false;}
            pending=cmd;first=null;last=null;firstAt=0;actionDeadline=SystemClock.elapsedRealtime()+3000;
            status=cmd+" requested; waiting for actual engine samples.";emit();schedule();
        }catch(RuntimeException ex){clear("Audio control failed; engine released.",State.ERROR,false);}
    }
    private final Runnable tick=new Runnable(){public void run(){
        if(!allowed()){cancel("Foreground lost, locked or session expired; audio released.");return;}
        if(state==State.PREPARING&&SystemClock.elapsedRealtime()>=prepareDeadline){clear("Audio preparation timed out; engine released.",State.ERROR,false);return;}
        if(player!=null&&state!=State.PREPARING){
            try{
                Sample now=read(player);last=now;
                if(pending!=null){
                    long t=SystemClock.elapsedRealtime();
                    boolean wantPlaying=pending==LocalAudioCommand.Kind.PLAY||pending==LocalAudioCommand.Kind.RESUME;
                    if(now.playing()==wantPlaying){
                        if(first==null){first=now;firstAt=t;}
                        else if(t-firstAt>=350){
                            boolean verified=wantPlaying?now.positionMs()>first.positionMs():now.positionMs()==first.positionMs();
                            if(verified){
                                LocalAudioCommand.Kind done=pending;pending=null;
                                if(done==LocalAudioCommand.Kind.STOP){clear("Stopped: actual nonplaying/stable samples then engine released.",State.RELEASED,true);return;}
                                state=wantPlaying?State.PLAYING:State.PAUSED;status=done+" observed from actual engine samples.";
                            }else{first=now;firstAt=t;}
                        }
                    }else{first=null;firstAt=0;}
                    if(pending!=null&&t>=actionDeadline){clear("Audio result not verified; engine released.",State.ERROR,false);return;}
                }
                emit();
            }catch(RuntimeException ex){clear("Audio state readback failed; engine released.",State.ERROR,false);return;}
        }
        schedule();
    }};
    private void schedule(){h.removeCallbacks(tick);if(selected!=null)h.postDelayed(tick,250);}
}
