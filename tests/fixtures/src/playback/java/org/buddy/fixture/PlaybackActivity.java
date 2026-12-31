package org.buddy.fixture;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.widget.*;

/** Test-only actual Android audio engine with generated nonmusical tone, no media file/account/network. */
public final class PlaybackActivity extends Activity {
    private AudioTrack audio;
    private TextView status;
    private int count;
    private final String instanceId=java.util.UUID.randomUUID().toString();
    private final Handler handler=new Handler(android.os.Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){public void run(){show();handler.postDelayed(this,250);}};
    private String phase="EMPTY";
    private int rate=16000;
    private void show(){
        int state=audio==null?0:audio.getPlayState();
        long head=audio==null?0:Integer.toUnsignedLong(audio.getPlaybackHeadPosition());
        status.setText("Engine "+phase+" | accepted "+count+" | state "+state+" | frames "+head);
    }
    private void perform(String action){
        try{
            switch(action){
                case "Prepare clip":
                    if(audio!=null)return;
                    short[] pcm=new short[rate*2];
                    for(int n=0;n<pcm.length;n++)pcm[n]=(short)(800*Math.sin(2*Math.PI*440*n/rate));
                    audio=new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(pcm.length*2).setTransferMode(AudioTrack.MODE_STATIC).build();
                    if(audio.write(pcm,0,pcm.length)!=pcm.length||audio.getState()!=AudioTrack.STATE_INITIALIZED||audio.setLoopPoints(0,pcm.length,-1)!=AudioTrack.SUCCESS)throw new IllegalStateException("audio setup");
                    phase="READY";break;
                case "Play clip":
                    if(!phase.equals("READY"))return;
                    audio.play();if(audio.getPlayState()!=AudioTrack.PLAYSTATE_PLAYING)throw new IllegalStateException("play");
                    phase="PLAYING";break;
                case "Pause clip":
                    if(!phase.equals("PLAYING"))return;
                    audio.pause();if(audio.getPlayState()!=AudioTrack.PLAYSTATE_PAUSED)throw new IllegalStateException("pause");
                    phase="PAUSED";break;
                case "Resume clip":
                    if(!phase.equals("PAUSED"))return;
                    audio.play();if(audio.getPlayState()!=AudioTrack.PLAYSTATE_PLAYING)throw new IllegalStateException("resume");
                    phase="RESUMED";break;
                case "Stop clip":
                    if(!phase.equals("RESUMED"))return;
                    audio.stop();if(audio.getPlayState()!=AudioTrack.PLAYSTATE_STOPPED)throw new IllegalStateException("stop");
                    phase="STOPPED";break;
                default:return;
            }
            count++;show();
        }catch(RuntimeException failure){phase="ERROR";show();}
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        int padding=(int)(12*getResources().getDisplayMetrics().density);box.setPadding(padding,padding,padding,padding);
        TextView title=new TextView(this);title.setText("LOCAL AUDIO TEST FIXTURE • original nonmusical tone");title.setTextSize(18);box.addView(title);
        status=new TextView(this);status.setContentDescription("Synthetic playback instance "+instanceId);status.setTextSize(18);status.setLines(2);box.addView(status);
        for(String action:new String[]{"Prepare clip","Play clip","Pause clip","Resume clip","Stop clip"}){
            Button button=new Button(this);button.setText(action);button.setOnClickListener(v->perform(action));box.addView(button);
        }
        setContentView(box);show();handler.post(refresh);
    }
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);if(audio!=null){audio.release();audio=null;}super.onDestroy();}
}
