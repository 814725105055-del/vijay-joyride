package com.vijay.joyride;
import android.app.Notification;
import android.service.notification.*;
import android.os.Bundle;
/** Reads active notifications only, on explicit user request; no storage or upload. */
public final class BuddyNotifications extends NotificationListenerService {
    static BuddyNotifications instance;
    @Override public void onListenerConnected(){instance=this;}
    @Override public void onListenerDisconnected(){if(instance==this)instance=null;}
    @Override public void onDestroy(){if(instance==this)instance=null;super.onDestroy();}
    String latest(String name,String app){
        String found=null;long time=0;String match=VoiceMessage.normalized(name);
        try{
            for(StatusBarNotification s:getActiveNotifications()){
                String p=s.getPackageName();
                boolean wa=p.equals("com.whatsapp")||p.equals("com.whatsapp.w4b"), ig=p.equals("com.instagram.android");
                if(!(wa||ig)||("whatsapp".equals(app)&&!wa)||("instagram".equals(app)&&!ig))continue;
                Notification n=s.getNotification();if((n.flags&Notification.FLAG_GROUP_SUMMARY)!=0)continue;
                Bundle e=n.extras;CharSequence title=e.getCharSequence(Notification.EXTRA_TITLE), body=e.getCharSequence(Notification.EXTRA_TEXT);
                if(title==null||body==null||!VoiceMessage.normalized(title.toString()).equals(match)||AppSafety.sensitiveText(body.toString()))continue;
                if(s.getPostTime()>time){time=s.getPostTime();found=title+": "+body;}
            }
        }catch(RuntimeException ex){return null;}
        return found;
    }
}
