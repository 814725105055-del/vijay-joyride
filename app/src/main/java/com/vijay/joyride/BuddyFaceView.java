package com.vijay.joyride;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** A small procedural companion; expressions represent application status, not real emotions. */
final class BuddyFaceView extends View {
    enum Mood { IDLE, LISTEN, WORK, HAPPY, SAD, TIRED, READY }
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private Mood mood=Mood.IDLE;
    private long changed=SystemClock.uptimeMillis();
    private boolean floating;
    private String status="Buddy • tap to capture";
    BuddyFaceView(Context context){super(context);setContentDescription(status);setFocusable(true);}
    void setFloating(boolean value){floating=value;invalidate();}
    void setMood(Mood value,String description){
        if(mood!=value){mood=value;changed=SystemClock.uptimeMillis();}
        status=description==null?"Buddy":description;
        setContentDescription(status);
        invalidate();
    }
    private void color(int color){p.setColor(color);p.setStyle(Paint.Style.FILL);}
    private void circle(Canvas c,float x,float y,float r,int color){color(color);c.drawCircle(x,y,r,p);}
    private void oval(Canvas c,float x,float y,float w,float h,int color){color(color);rect.set(x-w/2,y-h/2,x+w/2,y+h/2);c.drawOval(rect,p);}
    private void line(Canvas c,float x1,float y1,float x2,float y2,int color,float width){
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);p.setColor(color);c.drawLine(x1,y1,x2,y2,p);
    }
    private void arc(Canvas c,float left,float top,float right,float bottom,float start,float angle,int color,float width){
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);p.setColor(color);
        rect.set(left,top,right,bottom);c.drawArc(rect,start,angle,false,p);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float scale=Math.min(getWidth(),getHeight())/100f;
        c.save();c.translate((getWidth()-100*scale)/2,(getHeight()-100*scale)/2);c.scale(scale,scale);
        long now=SystemClock.uptimeMillis();
        float t=(now-changed)/1000f;
        float bob=(float)Math.sin(t*3)*1.6f;
        int dark=0xff244250, white=0xfffffff9;
        int face=mood==Mood.SAD?0xff8bc4eb:mood==Mood.TIRED?0xffa9a9dc:mood==Mood.WORK?0xffffd58c:0xffa8e6d8;
        int ring=mood==Mood.WORK?0xffe9a342:mood==Mood.READY?0xff24b67c:mood==Mood.SAD?0xff77a7dc:0xff379c91;
        if(floating){circle(c,50,52,44,0x25000000);circle(c,50,49,43,0xeef7fffc);}
        c.translate(0,bob);
        circle(c,50,48,39,ring);
        circle(c,50,48,35,face);
        // Two visible eyes. Blink briefly at predictable intervals.
        boolean blink=(now%4700)<140;
        float eyeH=blink?2:mood==Mood.TIRED?10:19;
        float gaze=mood==Mood.WORK?(float)Math.sin(t*4)*3:0;
        if(mood==Mood.HAPPY){
            arc(c,26,31,44,47,205,130,dark,3.4f);
            arc(c,56,31,74,47,205,130,dark,3.4f);
        }else{
            oval(c,36,41,17,eyeH,white);oval(c,64,41,17,eyeH,white);
            if(!blink){oval(c,36+gaze,42,7,Math.min(11,eyeH),dark);oval(c,64+gaze,42,7,Math.min(11,eyeH),dark);}
        }
        if(mood==Mood.SAD){
            line(c,28,27,41,22,dark,2.5f);line(c,59,22,72,27,dark,2.5f);
            arc(c,40,58,60,74,205,130,dark,3.2f);
            float drop=57+(t%0.9f)*15;
            oval(c,32,drop,5,10,0xff4d9eda);oval(c,68,drop-3,5,9,0xff4d9eda);
        } else if(mood==Mood.TIRED){
            line(c,27,33,45,35,dark,3f);line(c,55,35,73,33,dark,3f);
            oval(c,50,64,12,9,dark);
            oval(c,72,57+(t%1f)*12,5,8,0xff6297e1);
        } else if(mood==Mood.WORK){
            circle(c,40,64,2.5f,dark);circle(c,50,64,2.5f,dark);circle(c,60,64,2.5f,dark);
            arc(c,7,5,93,91,(t*220)%360,85,0xffe9a342,3f);
        } else if(mood==Mood.LISTEN){
            oval(c,50,64,11,13,dark);
            arc(c,8,7,92,91,150,60,0xff2f9f92,3);
            arc(c,8,7,92,91,330,60,0xff2f9f92,3);
        } else {
            arc(c,38,48,62,69,15,150,dark,3.4f);
            if(mood==Mood.HAPPY){oval(c,29,56,9,5,0xffee9eb2);oval(c,71,56,9,5,0xffee9eb2);}
        }
        if(floating && mood==Mood.READY){
            Path pointer=new Path();pointer.moveTo(76,69);pointer.lineTo(94,95);pointer.lineTo(74,88);pointer.close();
            color(0xff176b61);c.drawPath(pointer,p);
        }
        c.restore();
        if(isShown())postInvalidateDelayed(mood==Mood.WORK||mood==Mood.SAD||mood==Mood.TIRED?45:125);
    }
}
