package com.vijay.joyride;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original vector gift, animated by WelcomeActivity without external assets. */
final class GiftBoxView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float openness=0;
    GiftBoxView(Context c){super(c);setContentDescription("Welcome gift box");}
    void setOpenness(float progress){openness=Math.max(0,Math.min(1,progress));invalidate();}
    private void fill(Canvas c,float l,float t,float r,float b,float radius,int color){
        paint.setColor(color);paint.setShader(null);paint.setStyle(Paint.Style.FILL);c.drawRoundRect(l,t,r,b,radius,radius,paint);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float scale=Math.min(getWidth(),getHeight())/200f;
        c.save();c.translate((getWidth()-200*scale)/2,(getHeight()-200*scale)/2);c.scale(scale,scale);
        paint.setShader(null);paint.setColor(0x2034564d);c.drawOval(25,166,175,184,paint);
        fill(c,35,87,165,166,13,0xff398e80);
        fill(c,89,86,111,166,3,0xffffcf83);
        fill(c,38,99,162,107,2,0xff29796d);
        c.save();c.translate(openness*12,-openness*55);c.rotate(-openness*26,100,83);
        fill(c,26,69,174,101,10,0xff63b7a8);
        fill(c,89,69,111,101,4,0xffffd18a);
        paint.setColor(0xffffd18a);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(9);paint.setStrokeCap(Paint.Cap.ROUND);
        Path bow=new Path();bow.moveTo(100,69);bow.cubicTo(30,66,61,25,100,69);bow.cubicTo(139,25,170,66,100,69);c.drawPath(bow,paint);
        paint.setStyle(Paint.Style.FILL);c.restore();c.restore();
    }
}
