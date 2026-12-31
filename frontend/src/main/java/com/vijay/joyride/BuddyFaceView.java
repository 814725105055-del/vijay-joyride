package com.vijay.joyride;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;

/**
 * Lightweight, state-driven translucent mint companion drawn directly on Android Canvas.
 * Supports real mic/speaking amplitude pulses, cancellation generation tokens, static
 * distinct states when animations are disabled or Battery Saver is active, and zero
 * per-frame accessibility chatter.
 */
final class BuddyFaceView extends View {
    enum Mood { IDLE, LISTEN, WORK, HAPPY, SAD, TIRED, READY, SPEAKING }
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final Path body=new Path();
    private final Path glint=new Path();
    private final Path checkPath=new Path();
    private Mood mood=Mood.IDLE;
    private BuddyToolRouter.AssistantState assistantState=BuddyToolRouter.AssistantState.IDLE;
    private long changed=SystemClock.uptimeMillis();
    private long faceGeneration;
    private float audioLevel;
    private boolean ttsSpeaking;
    private float ttsAudioLevel;
    private boolean floating;
    private String lastDescription="";
    private boolean tickScheduled;
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            tickScheduled=false;
            if(!isShown()||assistantState==BuddyToolRouter.AssistantState.STOP_PROTECTED)return;
            if(!canAnimate())return;
            invalidate();
        }
    };

    BuddyFaceView(Context context){
        super(context);
        // Original curved comet-pointer silhouette drawn locally with no external assets.
        body.moveTo(16,34);
        body.cubicTo(13,17,26,9,43,13);
        body.cubicTo(57,14,77,24,88,36);
        body.cubicTo(99,48,91,59,78,61);
        body.cubicTo(65,62,59,67,51,80);
        body.cubicTo(42,95,27,93,22,77);
        body.cubicTo(15,64,9,46,16,34);
        body.close();
        glint.moveTo(26,25);glint.cubicTo(22,33,22,44,25,50);
        checkPath.moveTo(67,73);checkPath.lineTo(73,79);checkPath.lineTo(84,66);
        updateDescription("Buddy • tap to talk");
        setFocusable(true);
    }

    private boolean canAnimate(){
        boolean animEnabled=true;
        try{animEnabled=ValueAnimator.areAnimatorsEnabled();}catch(RuntimeException ignored){}
        boolean powerSave=false;
        try{
            PowerManager pm=getContext().getSystemService(PowerManager.class);
            powerSave=pm!=null&&pm.isPowerSaveMode();
        }catch(RuntimeException ignored){}
        return BuddyToolRouter.shouldAnimate(animEnabled,powerSave);
    }

    private void updateDescription(String status){
        String next=(status==null||status.isEmpty())?"Buddy":status;
        if(!next.equals(lastDescription)){
            lastDescription=next;
            setContentDescription(next);
        }
    }

    long generation(){return faceGeneration;}
    BuddyToolRouter.AssistantState assistantState(){return assistantState;}
    boolean isTtsSpeaking(){return ttsSpeaking;}
    void setFloating(boolean value){floating=value;invalidate();}

    /** Real callback amplitude in [0..1] (mic RMS only; TTS uses setTtsSpeaking). */
    void setAudioLevel(float level){
        float clamped=Float.isNaN(level)||Float.isInfinite(level)?0f:Math.max(0f,Math.min(1f,level));
        if(Math.abs(clamped-audioLevel)>=0.04f){
            audioLevel=clamped;
            if(isShown())invalidate();
        }
    }

    /**
     * Independent TTS speaking indicator (actual matching callback only).
     * Never overwrites mood, assistantState, verified check badge, result label,
     * or ongoing result pulse/motion.
     */
    void setTtsSpeaking(boolean speaking,float level){
        float clamped=speaking?(Float.isNaN(level)||Float.isInfinite(level)?0f:Math.max(0f,Math.min(1f,level))):0f;
        if(ttsSpeaking!=speaking||Math.abs(clamped-ttsAudioLevel)>=0.04f){
            ttsSpeaking=speaking;
            ttsAudioLevel=clamped;
            if(isShown())invalidate();
        }
    }

    /** Immediately hides face, cancels pending invalidations, and invalidates stale callbacks. */
    void hideImmediately(){
        ++faceGeneration;
        assistantState=BuddyToolRouter.AssistantState.STOP_PROTECTED;
        audioLevel=0f;
        ttsSpeaking=false;
        ttsAudioLevel=0f;
        removeCallbacks(tick);
        tickScheduled=false;
        setVisibility(View.INVISIBLE);
    }

    void setMood(Mood value,String status){
        BuddyToolRouter.AssistantState mapped=switch(value){
            case LISTEN -> BuddyToolRouter.AssistantState.LISTENING;
            case WORK -> BuddyToolRouter.AssistantState.THINKING;
            case HAPPY -> BuddyToolRouter.AssistantState.OBSERVED_SUCCESS;
            case SAD, TIRED -> BuddyToolRouter.AssistantState.ERROR_TIMEOUT;
            case SPEAKING -> BuddyToolRouter.AssistantState.SPEAKING;
            case READY -> BuddyToolRouter.AssistantState.ACTION_REQUESTED;
            default -> BuddyToolRouter.AssistantState.IDLE;
        };
        applyState(value,mapped,status);
    }

    void setAssistantState(BuddyToolRouter.AssistantState state,String status){
        if(state==BuddyToolRouter.AssistantState.STOP_PROTECTED){
            updateDescription(status);
            hideImmediately();
            return;
        }
        Mood mapped=switch(state){
            case LISTENING -> Mood.LISTEN;
            case THINKING -> Mood.WORK;
            case ACTION_REQUESTED -> Mood.READY;
            case OBSERVED_SUCCESS -> Mood.HAPPY;
            case SPEAKING -> Mood.SPEAKING;
            case ERROR_TIMEOUT -> Mood.SAD;
            default -> Mood.IDLE;
        };
        applyState(mapped,state,status);
    }

    private void applyState(Mood nextMood,BuddyToolRouter.AssistantState nextState,String status){
        if(mood!=nextMood||assistantState!=nextState){
            ++faceGeneration;
            mood=nextMood;
            assistantState=nextState;
            changed=SystemClock.uptimeMillis();
            if(nextState!=BuddyToolRouter.AssistantState.LISTENING&&nextState!=BuddyToolRouter.AssistantState.SPEAKING){
                audioLevel=0f;
            }
        }
        updateDescription(status);
        removeCallbacks(tick);
        tickScheduled=false;
        invalidate();
    }

    @Override protected void onDetachedFromWindow(){
        ++faceGeneration;
        audioLevel=0f;
        ttsSpeaking=false;
        ttsAudioLevel=0f;
        removeCallbacks(tick);
        tickScheduled=false;
        super.onDetachedFromWindow();
    }

    private void color(int color){p.setShader(null);p.setColor(color);p.setStyle(Paint.Style.FILL);}
    private void circle(Canvas c,float x,float y,float r,int color){color(color);c.drawCircle(x,y,r,p);}
    private void oval(Canvas c,float x,float y,float w,float h,int color){color(color);rect.set(x-w/2,y-h/2,x+w/2,y+h/2);c.drawOval(rect,p);}
    private void line(Canvas c,float x1,float y1,float x2,float y2,int shade,float width){color(shade);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x1,y1,x2,y2,p);}
    private void arc(Canvas c,float l,float t,float r,float b,float start,float sweep,int shade,float width){color(shade);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);rect.set(l,t,r,b);c.drawArc(rect,start,sweep,false,p);}

    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        boolean animate=canAnimate();
        float scale=Math.min(getWidth(),getHeight())/100f;
        c.save();c.translate((getWidth()-100*scale)/2,(getHeight()-100*scale)/2);c.scale(scale,scale);
        long now=SystemClock.uptimeMillis();
        float t=animate?(now-changed)/1000f:0f;
        float bob=animate?(float)Math.sin(t*3)*1.5f:0f;
        float breath=animate?(float)Math.sin(t*2.2)*.022f:0f;
        c.translate(0,bob);c.scale(1f+breath,1f-breath,50,50);
        if(animate){
            if(mood==Mood.WORK){
                c.rotate((t*360/2.2f)%360,50,50);
                c.scale(.86f,.86f,50,50);
            } else if(mood==Mood.TIRED){
                c.rotate((float)Math.sin(t*3)*7-9,50,50);
            } else if(mood==Mood.HAPPY){
                c.rotate((float)Math.sin(t*5)*5,50,50);
            }
        }
        int dark=0xff253d4b;
        int shade=mood==Mood.SAD?0xffa9c9ef:mood==Mood.TIRED?0xffc9c3ee:
            mood==Mood.WORK?0xffffdeb0:mood==Mood.READY?0xffa6e9d4:
            mood==Mood.SPEAKING?0xff9ce6dc:0xffbce8e1;
        if(floating){
            c.save();c.translate(2.5f,4f);color(0x35062d32);c.drawPath(body,p);c.restore();
        }
        // Subtle live mic ring when actually LISTENING (driven by real RMS callback).
        if(mood==Mood.LISTEN){
            float ringR=44f+audioLevel*8f;
            color(0x44179e88);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.4f+audioLevel*2.2f);
            c.drawCircle(50,50,ringR,p);
        }
        color(shade);p.setShader(new RadialGradient(34,27,65,new int[]{0xffffffff,0xfff3fffd,shade,0xff7faebf},new float[]{0,.23f,.64f,1f},Shader.TileMode.CLAMP));
        c.drawPath(body,p);p.setShader(null);
        p.setColor(0xb367a4ad);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.8f);p.setStrokeJoin(Paint.Join.ROUND);c.drawPath(body,p);
        p.setColor(0xcfffffff);p.setStrokeWidth(4f);p.setStrokeCap(Paint.Cap.ROUND);c.drawPath(glint,p);

        boolean blink=animate&&(now%4700)<145;
        float eyeH=blink?2:mood==Mood.TIRED?9:19;
        float gaze=(animate&&mood==Mood.LISTEN)?(float)Math.sin(t*5)*1.4f:0f;
        if(mood==Mood.HAPPY){
            arc(c,30,33,47,49,205,130,dark,3.4f);
            arc(c,55,35,72,51,205,130,dark,3.4f);
        }else{
            oval(c,38+gaze,42,12,eyeH,dark);oval(c,62+gaze,44,12,eyeH,dark);
            if(!blink&&eyeH>10){circle(c,35.5f+gaze,37.5f,2.1f,0xfff1fffc);circle(c,59.5f+gaze,39.5f,2.1f,0xfff1fffc);}
        }
        if(mood==Mood.SAD){
            line(c,33,31,43,28,dark,2f);line(c,53,30,63,34,dark,2f);
            arc(c,42,54,56,65,205,130,dark,2.7f);
            float drop=animate?52+(t%1.0f)*19:60;
            oval(c,33,drop,6,10,0xff4099e1);oval(c,65,drop+4,6,10,0xff4099e1);
        }else if(mood==Mood.TIRED){
            line(c,33,34,44,36,dark,2f);line(c,52,36,63,34,dark,2f);
            oval(c,49,57,8,7,dark);
        }else if(mood==Mood.WORK){
            circle(c,42,57,2.0f,dark);circle(c,49,58,2.0f,dark);circle(c,56,58,2.0f,dark);
        }else if(mood==Mood.LISTEN){
            float mouthH=7f+audioLevel*8f;
            oval(c,49,57,7f+audioLevel*3f,mouthH,dark);
            arc(c,69,21,91,46,230,85,0xff2b9b89,2.4f);
        }else if(mood==Mood.SPEAKING){
            float speakH=animate?(8f+(float)Math.abs(Math.sin(t*14))*7f+audioLevel*4f):10f;
            oval(c,49,58,13f,speakH,dark);
            arc(c,70,22,90,46,235,80,0xff176b61,2.6f);
            arc(c,74,18,96,50,235,80,0x99176b61,1.8f);
        }else if(mood==Mood.HAPPY){
            oval(c,50,58,19,14,dark);oval(c,50,62,11,4,0xffeea0b6);
            oval(c,28,53,11,6,0x99f39bb6);oval(c,72,55,11,6,0x99f39bb6);
            // Small verified-success check badge (only shown on OBSERVED_SUCCESS).
            circle(c,75,73,12,0xff1b8a5a);
            p.setColor(0xffffffff);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3.2f);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            c.drawPath(checkPath,p);
        }else{
            // Calm dim smile for IDLE / READY
            arc(c,41,49,60,65,15,150,dark,mood==Mood.READY?3.0f:2.4f);
        }
        // Independent TTS speaking wave arcs (never replaces result smile or verified badge).
        if(ttsSpeaking&&mood!=Mood.SPEAKING){
            float pulse=animate?(0.7f+(float)Math.abs(Math.sin(t*12))*0.3f):1f;
            float spread=ttsAudioLevel*3f*pulse;
            arc(c,70-spread*0.2f,14,88+spread,38,295,95,0xff176b61,2.4f);
            arc(c,75-spread*0.2f,10,94+spread,42,295,95,0xaa176b61,1.8f);
            circle(c,86,15,2.4f,0xff176b61);
        }
        c.restore();
        if(animate&&isShown()&&!tickScheduled&&assistantState!=BuddyToolRouter.AssistantState.STOP_PROTECTED){
            tickScheduled=true;
            postDelayed(tick,(ttsSpeaking||mood==Mood.WORK||mood==Mood.SPEAKING||mood==Mood.SAD||mood==Mood.TIRED)?50:140);
        }
    }
}
