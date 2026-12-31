package com.vijay.joyride;

import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.*;

final class AppLauncher {
    static final class Entry {
        final String label, packageName, activity;
        Entry(String label,String pkg,String activity){this.label=label;this.packageName=pkg;this.activity=activity;}
    }
    private static String normalized(String s){
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s._-]+","");
    }
    private static String alias(String s){
        switch(normalized(s)){
            case "ஃபேஸ்புக்": case "பேஸ்புக்": case "facebook": return "Facebook";
            case "ஜிமெயில்": case "ஜிமெய்ல்": case "gmail": return "Gmail";
            case "மெயில்": case "மின்னஞ்சல்": case "mail": case "email": return "mail";
            case "யூடியூப்": return "YouTube";
            case "இன்ஸ்டாகிராம்": return "Instagram";
            case "வாட்ஸ்அப்": case "வாட்ஸப்": return "WhatsApp";
            case "கூகுள்": case "கூகிள்": return "Google";
            case "ஜெமினி": case "ஜெமினீ": return "Gemini";
            case "சாட்ஜிபிடி": case "சாட்ஜிபிட்டி": return "ChatGPT";
            case "குரோம்": return "Chrome";
            case "கேமரா": return "Camera";
            case "கால்குலேட்டர்": return "Calculator";
            default:return s;
        }
    }
    // Common app commands avoid scanning every installed launcher. Fallback still
    // resolves user-installed/OEM apps, and the financial check runs before launch.
    private static String knownPackage(String query){
        return switch(normalized(alias(query))){
            case "whatsapp" -> "com.whatsapp";
            case "whatsappbusiness" -> "com.whatsapp.w4b";
            case "instagram" -> "com.instagram.android";
            case "facebook" -> "com.facebook.katana";
            case "gmail" -> "com.google.android.gm";
            case "youtube" -> "com.google.android.youtube";
            case "google" -> "com.google.android.googlequicksearchbox";
            case "gemini" -> "com.google.android.apps.bard";
            case "chatgpt" -> "com.openai.chatgpt";
            case "chrome" -> "com.android.chrome";
            case "settings" -> "com.android.settings";
            case "photos" -> "com.google.android.apps.photos";
            default -> null;
        };
    }
    private static Entry resolveKnown(Context context,String pkg){
        if(pkg==null||SafetyGate.blockedApp(context,pkg,""))return null;
        PackageManager pm=context.getPackageManager();
        try{
            Intent launch=pm.getLaunchIntentForPackage(pkg);
            if(launch==null||launch.getComponent()==null||!pkg.equals(launch.getComponent().getPackageName()))return null;
            android.content.pm.ActivityInfo activity=pm.getActivityInfo(launch.getComponent(),0);
            if(!activity.exported||!activity.enabled)return null;
            String label=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();
            return new Entry(label,pkg,activity.name);
        }catch(PackageManager.NameNotFoundException|RuntimeException e){return null;}
    }
    static List<Entry> findForVoice(Context context,String query){
        String q=normalized(alias(query));
        if(q.isEmpty()||AppSafety.financial("",query))return Collections.emptyList();
        String known=knownPackage(query);
        if(known!=null){
            Entry target=resolveKnown(context,known);
            if(target!=null)return Collections.singletonList(target);
            // Never substitute a similarly named assistant. Other OEM apps
            // may use different packages, and still require an exact label.
            if(known.equals("com.google.android.apps.bard")||known.equals("com.openai.chatgpt")||known.equals("com.google.android.youtube"))return Collections.emptyList();
        }
        ArrayList<Entry> exact=new ArrayList<>();
        for(Entry e:find(context,query)){
            if(normalized(e.label).equals(q)||normalized(e.packageName).equals(q))exact.add(e);
        }
        return exact;
    }
    static List<Entry> find(Context context,String query){
        if(AppSafety.financial("",query))return Collections.emptyList();
        Entry fast=resolveKnown(context,knownPackage(query));
        if(fast!=null)return Collections.singletonList(fast);
        PackageManager pm=context.getPackageManager();
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> activities=pm.queryIntentActivities(launcher,0);
        ArrayList<Entry> all=new ArrayList<>();
        HashSet<String> seen=new HashSet<>();
        for(ResolveInfo r:activities){
            if(r.activityInfo==null || !r.activityInfo.exported || !r.activityInfo.enabled)continue;
            String pkg=r.activityInfo.packageName, name=r.activityInfo.name;
            if(pkg.equals(context.getPackageName()) || !seen.add(pkg+"/"+name))continue;
            CharSequence label=r.loadLabel(pm);
            if(!SafetyGate.blockedApp(context,pkg,label==null?pkg:label.toString()))
                all.add(new Entry(label==null?pkg:label.toString(),pkg,name));
        }
        all.sort(Comparator.comparing(e->e.label.toLowerCase(Locale.ROOT)));
        String q=normalized(alias(query));
        if(q.isEmpty())return all;
        ArrayList<Entry> exact=new ArrayList<>(), partial=new ArrayList<>();
        for(Entry e:all){
            String label=normalized(e.label), pkg=normalized(e.packageName);
            if(label.equals(q)||pkg.equals(q))exact.add(e);
            else if(label.contains(q)||pkg.contains(q))partial.add(e);
        }
        return !exact.isEmpty()?exact:partial;
    }
    static boolean open(Context context,Entry e){
        if(SafetyGate.blockedApp(context,e.packageName,e.label))return false;
        Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(new ComponentName(e.packageName,e.activity)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {context.startActivity(i);return true;}catch(ActivityNotFoundException|SecurityException ex){return false;}
    }
}


