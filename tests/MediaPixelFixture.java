package com.vijay.joyride;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/** Host fixture bridge, exercises production pure-Java pixel function on actual decoded I420 frames. */
public final class MediaPixelFixture {
    private static MediaPixelTransform.Plane[] planes(byte[] a,int w,int h){
        int y=w*h,uv=y/4;ByteBuffer whole=ByteBuffer.wrap(a);
        ByteBuffer Y=whole.duplicate();Y.position(0);Y.limit(y);
        ByteBuffer U=whole.duplicate();U.position(y);U.limit(y+uv);
        ByteBuffer V=whole.duplicate();V.position(y+uv);V.limit(y+2*uv);
        return new MediaPixelTransform.Plane[]{new MediaPixelTransform.Plane(Y,w,1),new MediaPixelTransform.Plane(U,w/2,1),new MediaPixelTransform.Plane(V,w/2,1)};
    }
    public static void main(String[] args)throws Exception{
        int w=320,h=180,ow=288,oh=512,fps=24;
        boolean crop=args.length<3||args[2].equals("crop");
        var plan=MediaPixelTransform.plan(0,0,w,h,ow,oh,crop?MediaPixelTransform.Layout.CROP_VERTICAL:MediaPixelTransform.Layout.FIT_VERTICAL,true,"V8 TEST");
        byte[] src=new byte[w*h*3/2],dst=new byte[ow*oh*3/2];
        var inPlanes=planes(src,w,h);var outPlanes=planes(dst,ow,oh);
        int used=0,frames=0;
        try(InputStream in=new BufferedInputStream(new FileInputStream(args[0]));
            OutputStream out=new BufferedOutputStream(new FileOutputStream(args[1]))){
            while(true){
                int n=in.readNBytes(src,0,src.length);if(n==0)break;
                if(n!=src.length)throw new IOException("partial frame");
                if(frames>=2*fps&&frames<7*fps){
                    MediaPixelTransform.transform(plan,inPlanes,outPlanes,new AtomicBoolean(false),System.currentTimeMillis()+5000);
                    out.write(dst);used++;
                }
                frames++;
            }
        }
        if(frames!=240||used!=120)throw new AssertionError("unexpected fixture frame count "+frames+"/"+used);
        System.out.println("Transform "+(crop?"crop":"fit")+": "+frames+" decoded input frames, "+used+" real transformed output frames");
    }
}
