package com.vijay.joyride;
import android.app.Notification;
import android.service.notification.*;
import android.os.Bundle;
import java.util.*;
/** Active messages only. No collection callbacks, history, cloud, or unsolicited speech. */
public final class BuddyNotifications extends NotificationListenerService {
    static BuddyNotifications instance;
    @Override public void onListenerConnected(){instance=this;}
    @Override public void onListenerDisconnected(){if(instance==this)instance=null;}
    @Override public void onDestroy(){if(instance==this)instance=null;super.onDestroy();}
    String answer(RequestedRead read){
        int waCount=0,igCount=0;
        String found=null;long time=-1;Set<String> matchingSources=new HashSet<>();
        try{
            for(StatusBarNotification s:getActiveNotifications()){
                String p=s.getPackageName();
                boolean wa=p.equals("com.whatsapp")||p.equals("com.whatsapp.w4b"), ig=p.equals("com.instagram.android");
                if(!(wa||ig)||("whatsapp".equals(read.app)&&!wa)||("instagram".equals(read.app)&&!ig))continue;
                Notification n=s.getNotification();if((n.flags&Notification.FLAG_GROUP_SUMMARY)!=0)continue;
                if(read.count){if(wa)waCount++;else igCount++;continue;}
                Bundle e=n.extras;
                CharSequence title=e.getCharSequence(Notification.EXTRA_TITLE);
                List<Notification.MessagingStyle.Message> messages=Notification.MessagingStyle.Message.getMessagesFromBundleArray(e.getParcelableArray(Notification.EXTRA_MESSAGES));
                CharSequence conversation=e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
                String match=RequestedRead.normalize(read.name);
                String group=RequestedRead.normalize(conversation==null?"":conversation.toString());
                String heading=RequestedRead.normalize(title==null?"":title.toString());
                if(!match.equals(group)&&!match.equals(heading))continue;
                matchingSources.add(p+"|"+(group.isEmpty()?heading:group));
                if(!messages.isEmpty()){
                    for(Notification.MessagingStyle.Message message:messages){
                        CharSequence body=message.getText();
                        android.app.Person person=message.getSenderPerson();
                        CharSequence sender=person==null?null:person.getName();
                        if(body==null||sender==null||(AppSafety.sensitiveText(body.toString())||PrivacyPolicy.credentials(body.toString())))continue;
                        long stamp=message.getTimestamp();
                        if(stamp>time){time=stamp;found=(conversation==null?title:conversation)+": "+sender+" said "+body;}
                    }
                }else if(title!=null){
                    CharSequence body=e.getCharSequence(Notification.EXTRA_TEXT);
                    if(body!=null&&!(AppSafety.sensitiveText(body.toString())||PrivacyPolicy.credentials(body.toString()))&&s.getPostTime()>time){time=s.getPostTime();found=title+": "+body;}
                }
            }
        }catch(RuntimeException ex){return null;}
        if(read.count)return "Mapla, active notifications: WhatsApp "+waCount+", Instagram "+igCount+".";
        return matchingSources.size()==1?found:null;
    }
}
