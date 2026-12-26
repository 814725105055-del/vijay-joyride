package com.vijay.joyride;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.ContactsContract;
import android.telephony.PhoneNumberUtils;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** One explicitly authorized message. Fail closed on ambiguous contacts or changed UI. */
final class WhatsAppFlow {
    private final JoyControls c;
    private final Handler h=new Handler(Looper.getMainLooper());
    private long generation;
    private boolean active;
    WhatsAppFlow(JoyControls c){this.c=c;}
    boolean active(){return active;}
    void cancel(){generation++;active=false;}
    void start(String name,String body){
        if(active)return;
        if(c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            c.voiceStatus(false,"Vijay, Contacts permission is needed. Open Buddy Settings.");return;
        }
        active=true;final long token=++generation;
        c.react(BuddyFaceView.Mood.WORK,"Finding contact",0);
        new Thread(()->{
            Set<String> numbers=new HashSet<>();
            String country=Locale.getDefault().getCountry();
            try(Cursor q=c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{"display_name","data1","data4"},"display_name = ? COLLATE NOCASE",new String[]{name},null)){
                if(q!=null)while(q.moveToNext()){
                    if(!VoiceMessage.normalized(q.getString(0)).equals(VoiceMessage.normalized(name)))continue;
                    String n=q.getString(2);
                    if(n==null)n=PhoneNumberUtils.formatNumberToE164(q.getString(1),country);
                    if(n!=null&&n.matches("\\+[1-9][0-9]{7,14}"))numbers.add(n);
                }
            }catch(RuntimeException ignored){}
            h.post(()->{
                if(!active||token!=generation)return;
                if(numbers.size()!=1){finish(false,"No unique exact contact with an international number. Say the saved name exactly.");return;}
                if(!c.voiceAllowed()){finish(false,"Phone locked or protected app open.");return;}
                String number=numbers.iterator().next();
                String pkg=c.getPackageManager().getLaunchIntentForPackage("com.whatsapp")!=null?"com.whatsapp":"com.whatsapp.w4b";
                Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse("https://wa.me/"+number.substring(1)+"?text="+Uri.encode(body)))
                    .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try{c.startActivity(i);}catch(RuntimeException e){finish(false,"WhatsApp unavailable.");return;}
                long end=SystemClock.elapsedRealtime()+12000;
                h.post(()->poll(token,pkg,name,number,body,end,false));
            });
        },"buddy-contact").start();
        h.postDelayed(()->{if(active&&generation==token)finish(false,"Contact or WhatsApp timed out. No automatic retry.");},18000);
    }
    private String v(AccessibilityNodeInfo n){return n.getViewIdResourceName()==null?"":n.getViewIdResourceName();}
    private String t(AccessibilityNodeInfo n){return n.getText()==null?"":n.getText().toString();}
    private void poll(long token,String pkg,String name,String number,String body,long end,boolean clicked){
        if(!active||token!=generation)return;
        if(!c.voiceAllowed()||SystemClock.elapsedRealtime()>end){finish(false,clicked?"Send was pressed, but result is unverified. Check WhatsApp; no retry.":"WhatsApp screen did not match. Nothing sent.");return;}
        AccessibilityNodeInfo root=c.getRootInActiveWindow();
        if(root!=null&&pkg.contentEquals(root.getPackageName())&&c.voiceScreenAllowed()){
            boolean header=false;AccessibilityNodeInfo entry=null,send=null;int entries=0,sends=0;
            for(AccessibilityNodeInfo n:c.nodes(root)){
                if(!n.isVisibleToUser()||!n.isEnabled())continue;
                String id=v(n), text=t(n);
                if(id.equals(pkg+":id/conversation_contact_name")){
                    String digits=text.replaceAll("[^0-9]","");
                    header=VoiceMessage.normalized(text).equals(VoiceMessage.normalized(name))||digits.equals(number.substring(1));
                }
                if(id.equals(pkg+":id/entry")&&n.isEditable()&&!n.isPassword()){entry=n;entries++;}
                if(id.equals(pkg+":id/send")&&n.isClickable()){send=n;sends++;}
            }
            if(header&&entries==1&&entry!=null){
                if(clicked&&t(entry).isEmpty()){
                    c.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
                    finish(true,"Message submitted to "+name+". Delivery not verified.");return;
                }
                if(!clicked&&sends==1&&send!=null&&body.equals(t(entry))){
                    // Recheck target identity and exact prefilled body; send at most once.
                    if(!send.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finish(false,"Send button rejected action.");return;}
                    h.postDelayed(()->poll(token,pkg,name,number,body,SystemClock.elapsedRealtime()+3500,true),180);return;
                }
            }
        }
        h.postDelayed(()->poll(token,pkg,name,number,body,end,clicked),160);
    }
    private void finish(boolean ok,String status){cancel();c.voiceStatus(ok,status);}
}
