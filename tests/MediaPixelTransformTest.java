package com.vijay.joyride;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.Arrays;

/** Executes actual production YUV transform with padded/non-zero-position/interleaved synthetic planes. */
public final class MediaPixelTransformTest {
    static int checks;
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);checks++;}
    static MediaPixelTransform.Plane[] frame(int w,int h,int stridePad,int chromaPixel,int offset){
        MediaPixelTransform.Plane[] p=new MediaPixelTransform.Plane[3];
        for(int i=0;i<3;i++){
            int pw=i==0?w:w/2,ph=i==0?h:h/2,px=i==0?1:chromaPixel,r=pw*px+stridePad;
            ByteBuffer b=ByteBuffer.allocate(offset+ph*r);b.position(offset);
            p[i]=new MediaPixelTransform.Plane(b,r,px);
        }
        return p;
    }
    static void fill(MediaPixelTransform.Plane[] p,int w,int h)throws IOException{
        for(int k=0;k<3;k++){
            int div=k==0?1:2;
            for(int y=0;y<h/div;y++)for(int x=0;x<w/div;x++){
                // Distinct edge markers outside the centre 9:16 crop; uniform interior.
                int v=k==0?((x<w/div/4||x>=w/div*3/4)?40:150):k==1?90:125;
                p[k].put(x,y,v);
            }
        }
    }
    static void run(MediaPixelTransform.Plan a,MediaPixelTransform.Plane[] in,MediaPixelTransform.Plane[] out)throws IOException{
        MediaPixelTransform.transform(a,in,out,new AtomicBoolean(false),System.currentTimeMillis()+5000);
    }
    public static void main(String[] args)throws Exception{
        final int w=320,h=180,ow=288,oh=512;
        var in=frame(w,h,9,2,7);fill(in,w,h);
        var crop=MediaPixelTransform.plan(0,0,w,h,ow,oh,MediaPixelTransform.Layout.CROP_VERTICAL,false,"");
        check(crop.sw==100&&crop.sh==180&&crop.sx==110,"center crop aligned");
        var out=frame(ow,oh,13,2,5);run(crop,in,out);
        check(out[0].get(0,0)==150&&out[0].get(287,511)==150,"crop excludes edge markers");
        check(out[1].get(0,0)==90&&out[2].get(143,255)==125,"strided UV");
        check(in[0].get(0,0)==40&&in[1].get(0,0)==90,"source untouched");
        var fit=MediaPixelTransform.plan(0,0,w,h,ow,oh,MediaPixelTransform.Layout.FIT_VERTICAL,false,"");
        run(fit,in,out);
        check(fit.dy>0&&fit.dh==162,"fit geometry");
        check(out[0].get(144,0)==16&&out[1].get(72,0)==128&&out[2].get(72,255)==128,"fit black matte");
        check(out[0].get(144,256)==150,"fit center preserved");
        var graded=MediaPixelTransform.plan(0,0,w,h,ow,oh,MediaPixelTransform.Layout.CROP_VERTICAL,true,"V8 TEST");
        run(graded,in,out);
        check(out[0].get(144,256)==MediaPixelTransform.gradeY(150),"grade Y");
        check(out[1].get(72,128)==86&&out[2].get(72,128)==118,"grade green shift");
        check(MediaPixelTransform.gradeChroma(2,125,200)==130,"warm highlight");
        int ink=0,background=0;
        for(int y=graded.mask.y;y<graded.mask.y+graded.mask.h;y++)for(int x=graded.mask.x;x<graded.mask.x+graded.mask.w;x++){
            if(graded.mask.ink(x,y)){check(out[0].get(x,y)==220,"caption ink");ink++;}
            else {check(out[0].get(x,y)<100,"caption shadow");background++;}
        }
        check(ink>0&&background>0,"caption raster");
        check(out[1].get((graded.mask.x+4)/2,(graded.mask.y+4)/2)==128,"caption neutral chroma");
        var croppedOffset=MediaPixelTransform.plan(2,2,w-4,h-4,ow,oh,MediaPixelTransform.Layout.CROP_VERTICAL,true,"");
        run(croppedOffset,in,out);check(out[0].get(144,256)==MediaPixelTransform.gradeY(150),"visible offset");
        try{MediaPixelTransform.transform(graded,in,out,new AtomicBoolean(true),System.currentTimeMillis()+5000);throw new AssertionError("cancel accepted");}
        catch(IOException expected){checks++;}
        try{MediaPixelTransform.caption("reject!");throw new AssertionError("unsafe caption accepted");}
        catch(IllegalArgumentException expected){checks++;}
        try{MediaTrimSpec.of(0,61_000,true,"x.mp4","in.mp4",MediaPixelTransform.Layout.CROP_VERTICAL,true,"OK");throw new AssertionError("long enhanced accepted");}
        catch(IllegalArgumentException expected){checks++;}
        String fp=MediaExportHelper.inputFingerprint(new ByteArrayInputStream(new byte[]{1,2,3}),new AtomicBoolean(false),System.currentTimeMillis()+5000);
        check(fp.equals("039058c6f2c0cb492c533b0a4d14ef77cc0f78abccced5287d84a1a2011cfb81"),"input SHA256");
        try{MediaExportHelper.inputFingerprint(new ByteArrayInputStream(new byte[]{1}),new AtomicBoolean(true),System.currentTimeMillis()+5000);throw new AssertionError("cancel hash accepted");}
        catch(IOException expected){checks++;}
        System.out.println("MediaPixelTransformTest: "+checks+" checks passed (real production Java YUV, NOT Android MediaCodec)");
    }
}
