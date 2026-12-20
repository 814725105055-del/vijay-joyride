package com.vijay.joyride;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Original, translucent mint pointer companion drawn directly on the Android Canvas. */
final class BuddyFaceView extends View {
    enum Mood { IDLE, LISTEN, WORK, HAPPY, SAD, TIRED, READY }
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final Path body=new Path();
    private final Path glint=new Path();
    private Mood mood=Mood.IDLE;
    private long changed=SystemClock.uptimeMillis();
    private boolean floating;
    BuddyFaceView(Context context){
        super(context);
        // A curved comet-pointer silhouette, distinct from the original Joyride asset.
        body.moveTo(19,17);
        body.cubicTo(18,10,23,7,31,11);
        body.cubicTo(50,18,78,29,88,40);
        body.cubicTo(94,47,90,53,80,55);
        body.lineTo(58,59);
        body.cubicTo(51,63,46,71,40,84);
        body.cubicTo(35,94,28,90,26,80);
        body.cubicTo(22,58,15,35,19,17);
        body.close();
        glint.moveTo(28,18);glint.cubicTo(24,29,27,42,31,52);
        setContentDescription("Buddy • tap to talk");setFocusable(true);
    }
    void setFloating(boolean value){floating=value;invalidate();}
    void setMood(Mood value,String status){
        if(mood!=value){mood=value;changed=SystemClock.uptimeMillis();}
        setContentDescription(status==null?"Buddy":status);invalidate();
    }
    private void color(int color){p.setShader(null);p.setColor(color);p.setStyle(Paint.Style.FILL);}
    private void circle(Canvas c,float x,float y,float r,int color){color(color);c.drawCircle(x,y,r,p);}
    private void oval(Canvas c,float x,float y,float w,float h,int color){color(color);rect.set(x-w/2,y-h/2,x+w/2,y+h/2);c.drawOval(rect,p);}
    private void line(Canvas c,float x1,float y1,float x2,float y2,int shade,float width){color(shade);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x1,y1,x2,y2,p);}
    private void arc(Canvas c,float l,float t,float r,float b,float start,float sweep,int shade,float width){color(shade);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);rect.set(l,t,r,b);c.drawArc(rect,start,sweep,false,p);}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float scale=Math.min(getWidth(),getHeight())/100f;
        c.save();c.translate((getWidth()-100*scale)/2,(getHeight()-100*scale)/2);c.scale(scale,scale);
        long now=SystemClock.uptimeMillis();
        float t=(now-changed)/1000f;
        float bob=(float)Math.sin(t*3)*1.7f;
        c.translate(0,bob);
        if(mood==Mood.WORK){
            // One continuous turn every 2.2 seconds while processing; no fake action.
            c.rotate((t*360/2.2f)%360,50,50);
            c.scale(.86f,.86f,50,50);
        } else if(mood==Mood.TIRED){
            c.rotate((float)Math.sin(t*3)*7-9,50,50);
        } else if(mood==Mood.HAPPY){
            c.rotate((float)Math.sin(t*5)*6,50,50);
        }
        int dark=0xff253d4b;
        int shade=mood==Mood.SAD?0xffa0c1f4:mood==Mood.TIRED?0xffc4bcf2:
            mood==Mood.WORK?0xffffd597:mood==Mood.READY?0xff91efc8:0xffa8e8db;
        // No circular plate: just the pointer body and a soft translucent shadow.
        if(floating){
            c.save();c.translate(2.5f,4f);color(0x35062d32);c.drawPath(body,p);c.restore();
        }
        color(shade);p.setShader(new LinearGradient(20,15,77,78,new int[]{0xfff5fffc,shade,0xff6db9b5},null,Shader.TileMode.CLAMP));
        c.drawPath(body,p);p.setShader(null);
        p.setColor(0xff4b9b9a);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.25f);p.setStrokeJoin(Paint.Join.ROUND);c.drawPath(body,p);
        p.setColor(0xcfffffff);p.setStrokeWidth(2.6f);p.setStrokeCap(Paint.Cap.ROUND);c.drawPath(glint,p);
        boolean blink=(now%4700)<145;
        float eyeH=blink?2:mood==Mood.TIRED?8:15;
        float gaze=mood==Mood.LISTEN?(float)Math.sin(t*5)*1.4f:0f;
        if(mood==Mood.HAPPY){
            arc(c,33,34,45,47,205,130,dark,2.8f);
            arc(c,51,36,63,49,205,130,dark,2.8f);
        }else{
            oval(c,39+gaze,41,8,eyeH,dark);oval(c,57+gaze,43,8,eyeH,dark);
            if(!blink&&eyeH>10){circle(c,37.5f+gaze,37.5f,1.4f,0xfff1fffc);circle(c,55.5f+gaze,39.5f,1.4f,0xfff1fffc);}
        }
        if(mood==Mood.SAD){
            line(c,33,31,43,28,dark,2f);line(c,53,30,63,34,dark,2f);
            arc(c,42,54,56,65,205,130,dark,2.7f);
            // Animated tears fall down the same character rather than separate emoji.
            float drop=52+(t%1.0f)*19;
            oval(c,37,drop,4.5f,8,0xff4099e1);oval(c,59,drop+4,4.5f,8,0xff4099e1);
        }else if(mood==Mood.TIRED){
            line(c,33,34,44,36,dark,2f);line(c,52,36,63,34,dark,2f);
            oval(c,49,57,8,7,dark);oval(c,65,52+(t%1.1f)*13,4,8,0xff4f97e4);
        }else if(mood==Mood.WORK){
            circle(c,42,57,1.8f,dark);circle(c,49,58,1.8f,dark);circle(c,56,58,1.8f,dark);
        }else if(mood==Mood.LISTEN){
            oval(c,49,57,7,10,dark);
            arc(c,69,21,91,46,230,85,0xff2b9b89,2.4f);
        }else{
            arc(c,41,49,57,63,15,150,dark,2.6f);
            if(mood==Mood.HAPPY){oval(c,32,50,6,4,0xffec9bb7);oval(c,64,53,6,4,0xffec9bb7);}
        }
        c.restore();
        if(isShown())postInvalidateDelayed(mood==Mood.WORK||mood==Mood.SAD||mood==Mood.TIRED?45:125);
    }
}
