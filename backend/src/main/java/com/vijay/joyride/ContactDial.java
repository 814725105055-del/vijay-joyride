package com.vijay.joyride;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.telephony.PhoneNumberUtils;
import java.util.*;
/** Exact contact matching. Opens dialer only; no CALL_PHONE permission or automatic calls. */
final class ContactDial {
    static void open(JoyControls c,String name){
        if(c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){c.voiceStatus(false,"Contacts permission needed to find the person.");return;}
        new Thread(()->{
            Set<String> numbers=new HashSet<>();
            try(Cursor q=c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,new String[]{"display_name","data1","data4"},"display_name = ? COLLATE NOCASE",new String[]{name},null)){
                if(q!=null)while(q.moveToNext()){
                    if(!VoiceMessage.normalized(name).equals(VoiceMessage.normalized(q.getString(0))))continue;
                    String num=q.getString(2);
                    if(num==null)num=PhoneNumberUtils.formatNumberToE164(q.getString(1),Locale.getDefault().getCountry());
                    if(num!=null&&num.matches("\\+[1-9][0-9]{7,14}"))numbers.add(num);
                }
            }catch(RuntimeException ignored){}
            c.getMainExecutor().execute(()->{
                if(numbers.size()!=1){c.voiceStatus(false,"Contact or phone number is ambiguous. Say the exact saved contact name.");return;}
                if(!c.voiceAllowed()){c.voiceStatus(false,"Unlock phone and retry.");return;}
                try{c.startActivity(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",numbers.iterator().next(),null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));c.voiceStatus(true,"Dialer requested. Check number and press Call.");}
                catch(RuntimeException e){c.voiceStatus(false,"Dialer unavailable.");}
            });
        },"buddy-dial").start();
    }
}
