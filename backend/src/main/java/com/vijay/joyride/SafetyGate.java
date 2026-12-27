package com.vijay.joyride;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;

final class SafetyGate {
    static boolean blockedApp(Context c,String pkg,String label) {
        // The independent test package must not open, capture or control the old app.
        // Identity is checked before PackageManager or any screen content.
        if(("com.vijay.joyride".equals(pkg)||(pkg!=null&&pkg.startsWith("com.vijay.joyride.")))
            &&!pkg.equals(c.getPackageName()))return true;
        if(AppSafety.financial(pkg,label))return true;
        try {
            PackageManager pm=c.getPackageManager();
            return AppSafety.financial(pkg,pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString());
        }catch(PackageManager.NameNotFoundException|RuntimeException e){return true;}
    }
    // Arbitrary browser pages can include banking sites. Leave browsers usable manually.
    static boolean browser(Context c,String pkg) {
        Intent web=new Intent(Intent.ACTION_VIEW,Uri.parse("https://example.invalid"))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg);
        try{return !c.getPackageManager().queryIntentActivities(web,PackageManager.MATCH_DEFAULT_ONLY).isEmpty();}
        catch(RuntimeException e){return true;}
    }
    static boolean screenBlocked(Context c,String pkg){
        return blockedApp(c,pkg,"")||browser(c,pkg);
    }
}

