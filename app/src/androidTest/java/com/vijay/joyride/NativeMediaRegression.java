package com.vijay.joyride;

import android.app.Instrumentation;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import java.io.File;
import java.io.InputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/** Separate native synthetic-only MediaCodec gate. Test assets contain silence, no personal content. */
final class NativeMediaRegression {
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static File fixture(Instrumentation i,String asset)throws Exception{
        File out=new File(i.getTargetContext().getCacheDir(),asset);
        try(InputStream in=i.getContext().getAssets().open(asset);FileOutputStream os=new FileOutputStream(out)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)os.write(b,0,n);}
        return out;
    }
    private static byte[] hash(File f)throws Exception{return MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f.toPath()));}
    static void run(Instrumentation i){
        Bundle result=new Bundle();
        try{
            Context c=i.getTargetContext();
            File source=fixture(i,"b24_synthetic.mp4"),rotated=fixture(i,"b24_rotated.mp4");
            byte[] before=hash(source),rotBefore=hash(rotated);
            for(MediaPixelTransform.Layout mode:new MediaPixelTransform.Layout[]{MediaPixelTransform.Layout.CROP_VERTICAL,MediaPixelTransform.Layout.FIT_VERTICAL}){
                String filename=mode==MediaPixelTransform.Layout.CROP_VERTICAL?"b24_crop.mp4":"b24_fit.mp4";
                File output=new File(c.getCacheDir(),filename);
                MediaTrimSpec spec=MediaTrimSpec.of(2000,7000,true,filename,source.getName(),mode,true,"V8 TEST");
                MediaTrimEngine.Report r=MediaTrimEngine.trimAndMute(c,Uri.fromFile(source),output,spec,new AtomicBoolean(false),60000);
                require(r.ok,mode+" native codec: "+r.reason);
                require(output.isFile()&&output.length()>0&&r.audioTracks==0,mode+" output missing/audio");
                require(Arrays.equals(before,hash(source)),mode+" original changed");
            }
            File bad=new File(c.getCacheDir(),"b24_refused.mp4");
            MediaTrimSpec spec=MediaTrimSpec.of(2000,7000,true,bad.getName(),rotated.getName(),MediaPixelTransform.Layout.CROP_VERTICAL,true,"V8 TEST");
            MediaTrimEngine.Report refused=MediaTrimEngine.trimAndMute(c,Uri.fromFile(rotated),bad,spec,new AtomicBoolean(false),60000);
            require(!refused.ok&&refused.reason.contains("unrotated SDR")&&!bad.exists(),"rotated enhanced input not cleanly refused: "+refused.reason);
            require(Arrays.equals(rotBefore,hash(rotated)),"rotated original changed");
            MediaTrimEngine.Report cancelled=MediaTrimEngine.trimAndMute(c,Uri.fromFile(source),bad,spec,new AtomicBoolean(true),60000);
            require(!cancelled.ok&&!bad.exists(),"cancelled output was created");
            result.putString("stream","NATIVE MEDIA ENGINE PASSED: crop, fit, rotated refusal, cancellation, original hashes (await independent decode)\n");
            i.finish(-1,result);
        }catch(Throwable t){result.putString("stream","NATIVE MEDIA ENGINE FAILED: "+t+"\n");i.finish(0,result);}
    }
}
