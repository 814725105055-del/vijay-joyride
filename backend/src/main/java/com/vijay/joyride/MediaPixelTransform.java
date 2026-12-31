package com.vijay.joyride;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded CPU transforms on real YUV 4:2:0 planes. No Android or network dependencies. */
final class MediaPixelTransform {
    enum Layout { ORIGINAL, CROP_VERTICAL, FIT_VERTICAL }
    static final int VERTICAL_W=288, VERTICAL_H=512;
    static final long MAX_ENHANCED_MS=60_000;
    private static final String GLYPH_CHARS="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    // Original 5x7 monochrome ASCII glyph bit rows, 1 bit per pixel.
    private static final int[][] GLYPHS={
        {14,17,17,31,17,17,17},{30,17,17,30,17,17,30},{14,17,16,16,16,17,14},{30,17,17,17,17,17,30},
        {31,16,16,30,16,16,31},{31,16,16,30,16,16,16},{14,17,16,23,17,17,14},{17,17,17,31,17,17,17},
        {14,4,4,4,4,4,14},{7,2,2,2,18,18,12},{17,18,20,24,20,18,17},{16,16,16,16,16,16,31},
        {17,27,21,21,17,17,17},{17,25,21,19,17,17,17},{14,17,17,17,17,17,14},{30,17,17,30,16,16,16},
        {14,17,17,17,21,18,13},{30,17,17,30,20,18,17},{15,16,16,14,1,1,30},{31,4,4,4,4,4,4},
        {17,17,17,17,17,17,14},{17,17,17,17,17,10,4},{17,17,17,21,21,21,10},{17,17,10,4,10,17,17},
        {17,17,10,4,4,4,4},{31,1,2,4,8,16,31},{14,17,19,21,25,17,14},{4,12,4,4,4,4,14},
        {14,17,1,2,4,8,31},{30,1,1,14,1,1,30},{2,6,10,18,31,2,2},{31,16,16,30,1,1,30},
        {14,16,16,30,17,17,14},{31,1,2,4,8,8,8},{14,17,17,14,17,17,14},{14,17,17,15,1,1,14}
    };
    static String caption(String value){
        String v=value==null?"":value.trim().toUpperCase(Locale.ROOT);
        if(!v.matches("[A-Z0-9 ]{0,12}"))throw new IllegalArgumentException("Caption: up to 12 letters A-Z, digits or spaces.");
        return v;
    }
    static boolean enhanced(Layout layout,boolean grade,String caption){
        return layout!=Layout.ORIGINAL||grade||!caption.isEmpty();
    }
    static int outputWidth(Layout layout,int width){return layout==Layout.ORIGINAL?width:VERTICAL_W;}
    static int outputHeight(Layout layout,int height){return layout==Layout.ORIGINAL?height:VERTICAL_H;}
    /** Visible even rectangle in source image, and visible content rectangle in destination. */
    static final class Plan {
        final int sx,sy,sw,sh,dx,dy,dw,dh,ow,oh;
        final boolean grade;
        final Caption mask;
        Plan(int sx,int sy,int sw,int sh,int dx,int dy,int dw,int dh,int ow,int oh,boolean grade,String caption){
            this.sx=sx;this.sy=sy;this.sw=sw;this.sh=sh;this.dx=dx;this.dy=dy;this.dw=dw;this.dh=dh;
            this.ow=ow;this.oh=oh;this.grade=grade;this.mask=new Caption(ow,oh,caption);
        }
    }
    private static int even(int n){return n&~1;}
    static Plan plan(int left,int top,int width,int height,int outW,int outH,Layout layout,boolean grade,String caption){
        caption=caption(caption);
        if(layout==null||left<0||top<0||width<16||height<16||width>4096||height>4096||
            ((left|top|width|height|outW|outH)&1)!=0||outW<16||outH<16||outW>4096||outH>4096)
            throw new IllegalArgumentException("Unsupported visible YUV rectangle.");
        if(layout!=Layout.ORIGINAL&&(outW!=VERTICAL_W||outH!=VERTICAL_H))
            throw new IllegalArgumentException("Unexpected vertical output dimensions.");
        if(layout==Layout.ORIGINAL&&(width!=outW||height!=outH))
            throw new IllegalArgumentException("Unexpected original-format visible dimensions.");
        int sx=left,sy=top,sw=width,sh=height,dx=0,dy=0,dw=outW,dh=outH;
        if(layout==Layout.CROP_VERTICAL){
            if((long)width*outH>(long)height*outW){sw=even((int)((long)height*outW/outH));sx+=even((width-sw)/2);}
            else{sh=even((int)((long)width*outH/outW));sy+=even((height-sh)/2);}
        }else if(layout==Layout.FIT_VERTICAL){
            if((long)width*outH>(long)height*outW){dh=even((int)((long)height*outW/width));dy=even((outH-dh)/2);}
            else{dw=even((int)((long)width*outH/height));dx=even((outW-dw)/2);}
        }
        if(sw<2||sh<2||dw<2||dh<2)throw new IllegalArgumentException("Frame aspect ratio unsupported.");
        return new Plan(sx,sy,sw,sh,dx,dy,dw,dh,outW,outH,grade,caption);
    }
    /** A tiny raster mask: white glyphs on dark background. UV becomes neutral inside the box. */
    static final class Caption {
        final String text;final int scale,x,y,w,h,pad;
        Caption(int width,int height,String value){
            text=value;
            if(value.isEmpty()){scale=x=y=w=h=pad=0;return;}
            scale=Math.min(3,Math.min((width-8)/(value.length()*6+4),(height-8)/18));
            if(scale<1)throw new IllegalArgumentException("Caption does not fit this frame.");
            pad=2*scale;w=even(value.length()*6*scale+2*pad+1);h=even(7*scale+2*pad+1);
            x=even((width-w)/2);y=even(height-h-Math.max(4,height/16));
            if(x<0||y<0)throw new IllegalArgumentException("Caption does not fit this frame.");
        }
        boolean contains(int px,int py){return px>=x&&py>=y&&px<x+w&&py<y+h;}
        boolean ink(int px,int py){
            int a=px-x-pad,b=py-y-pad;
            if(a<0||b<0||b>=7*scale||a>=text.length()*6*scale)return false;
            int pos=a/(6*scale),col=(a/scale)%6,row=b/scale;
            if(col>=5)return false;
            int glyph=GLYPH_CHARS.indexOf(text.charAt(pos));
            return glyph>=0&&(GLYPHS[glyph][row]&(1<<(4-col)))!=0;
        }
    }
    static final class Plane {
        final ByteBuffer bytes;final int origin,row,pixel;
        Plane(ByteBuffer bytes,int row,int pixel){
            if(bytes==null||row<=0||pixel<=0)throw new IllegalArgumentException("Invalid YUV plane.");
            this.bytes=bytes.duplicate();this.origin=bytes.position();this.row=row;this.pixel=pixel;
        }
        int index(int x,int y)throws IOException{
            long n=(long)origin+(long)y*row+(long)x*pixel;
            if(x<0||y<0||n<origin||n>=bytes.limit())throw new IOException("YUV stride or extent exceeds buffer.");
            return (int)n;
        }
        int get(int x,int y)throws IOException{return bytes.get(index(x,y))&255;}
        void put(int x,int y,int v)throws IOException{bytes.put(index(x,y),(byte)v);}
    }
    private static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(hi,n));}
    static int gradeY(int y){
        return clamp(16+((y-16)*88)/100+(y>=180?8:0),16,235);
    }
    static int gradeChroma(int channel,int c,int luma){
        // Green/teal shadows and a small warmer highlight bias, in limited-range SDR YUV.
        return clamp(c+(channel==1?(luma>=170?-9:-4):(luma>=170?5:-7)),16,240);
    }
    private static void abort(AtomicBoolean cancelled,long deadline)throws IOException{
        if(cancelled.get()||Thread.currentThread().isInterrupted())throw new IOException("Export cancelled.");
        if(System.currentTimeMillis()>deadline)throw new IOException("Export timed out.");
    }
    static void transform(Plan a,Plane[] in,Plane[] out,AtomicBoolean cancelled,long deadline)throws IOException{
        if(in==null||out==null||in.length!=3||out.length!=3||cancelled==null)throw new IOException("Three YUV planes required.");
        for(int p=0;p<3;p++){
            int div=p==0?1:2;
            int sw=a.sw/div,sh=a.sh/div,sx=a.sx/div,sy=a.sy/div,dw=a.dw/div,dh=a.dh/div,dx=a.dx/div,dy=a.dy/div;
            for(int row=0;row<a.oh/div;row++){
                if((row&15)==0)abort(cancelled,deadline);
                boolean insideY=row>=dy&&row<dy+dh;
                int sourceY=insideY?sy+(row-dy)*sh/dh:0;
                for(int col=0;col<a.ow/div;col++){
                    boolean inside=insideY&&col>=dx&&col<dx+dw;
                    int v=p==0?16:128;
                    if(inside){
                        int sourceX=sx+(col-dx)*sw/dw;
                        v=in[p].get(sourceX,sourceY);
                        if(a.grade)v=p==0?gradeY(v):gradeChroma(p,v,in[0].get(sourceX*2,sourceY*2));
                    }
                    if(a.mask.contains(col*div,row*div)){
                        if(p==0)v=a.mask.ink(col,row)?220:(v+16)/2;
                        else v=128;
                    }
                    out[p].put(col,row,v);
                }
            }
        }
        abort(cancelled,deadline);
    }
}
