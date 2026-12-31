package com.vijay.joyride;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
/** Experimental, strict username-only navigation. Unknown UI layouts stop instead of guessing. */
final class InstagramFlow {
    private static final String PKG="com.instagram.android", ID=PKG+":id/";
    private final JoyControls c;
    private final Handler h=new Handler(Looper.getMainLooper());
    private long sequence;private boolean active;
    InstagramFlow(JoyControls c){this.c=c;}
    boolean active(){return active;}
    void cancel(){active=false;sequence++;}
    void start(String user,String message){
        if(active||!user.matches("[A-Za-z0-9._]{1,30}")||message.codePoints().allMatch(Character::isWhitespace))return;
        active=true;long ticket=++sequence;
        try{c.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.instagram.com/"+user+"/")).setPackage(PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
        catch(RuntimeException e){finish(false,"Instagram unavailable.");return;}
        poll(ticket,user,message,0,SystemClock.elapsedRealtime()+15000);
    }
    void openProfile(String user){
        if(active||!user.matches("[A-Za-z0-9._]{1,30}"))return;
        active=true;long ticket=++sequence;
        try{c.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.instagram.com/"+user+"/")).setPackage(PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
        catch(RuntimeException e){finish(false,"Instagram unavailable.");return;}
        profilePoll(ticket,user,SystemClock.elapsedRealtime()+9000);
    }
    private void profilePoll(long ticket,String user,long end){
        if(!active||ticket!=sequence)return;
        if(!c.voiceAllowed()||SystemClock.elapsedRealtime()>end){finish(false,"Exact Instagram profile not verified. Check the username or sign-in.");return;}
        AccessibilityNodeInfo root=c.getRootInActiveWindow();
        if(root!=null&&PKG.contentEquals(root.getPackageName())&&c.voiceScreenAllowed()){
            for(AccessibilityNodeInfo n:c.nodes(root)){
                String id=n.getViewIdResourceName(),t=n.getText()==null?"":n.getText().toString();
                if(n.isVisibleToUser()&&((ID+"action_bar_title").equals(id)||(ID+"row_profile_header_username").equals(id))&&(t.equalsIgnoreCase(user)||t.equalsIgnoreCase("@"+user))){finish(true,"Verified Instagram profile "+user);return;}
            }
        }
        h.postDelayed(()->profilePoll(ticket,user,end),180);
    }
    void follow(String user){
        if(active||!user.matches("[A-Za-z0-9._]{1,30}"))return;
        active=true;long ticket=++sequence;
        try{c.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.instagram.com/"+user+"/")).setPackage(PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
        catch(RuntimeException e){finish(false,"Instagram unavailable.");return;}
        followPoll(ticket,user,false,SystemClock.elapsedRealtime()+12000);
    }
    private void followPoll(long ticket,String user,boolean clicked,long end){
        if(!active||ticket!=sequence)return;
        if(!c.voiceAllowed()||SystemClock.elapsedRealtime()>end){finish(false,clicked?"Follow action attempted; outcome unverified. No retry.":"Could not verify exact Instagram profile. Nothing done.");return;}
        AccessibilityNodeInfo root=c.getRootInActiveWindow();
        if(root!=null&&PKG.contentEquals(root.getPackageName())&&c.voiceScreenAllowed()){
            boolean exact=false,following=false;AccessibilityNodeInfo follow=null;int count=0;
            for(AccessibilityNodeInfo n:c.nodes(root)){
                if(!n.isVisibleToUser()||!n.isEnabled())continue;
                String id=n.getViewIdResourceName(),t=n.getText()==null?"":n.getText().toString();
                if((ID+"action_bar_title").equals(id)||(ID+"row_profile_header_username").equals(id))if(t.equalsIgnoreCase(user)||t.equalsIgnoreCase("@"+user))exact=true;
                if((ID+"row_profile_header_button_follow").equals(id)||(ID+"row_profile_header_button_follow_container").equals(id)){
                    if(t.equalsIgnoreCase("Following")||t.equalsIgnoreCase("Requested"))following=true;
                    if(t.equalsIgnoreCase("Follow")&&n.isClickable()){follow=n;count++;}
                }
            }
            if(exact&&following){finish(true,"Instagram shows Following or Requested for "+user);return;}
            if(exact&&!clicked&&count==1&&follow!=null){
                if(!follow.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finish(false,"Follow action rejected.");return;}
                h.postDelayed(()->followPoll(ticket,user,true,SystemClock.elapsedRealtime()+4500),180);return;
            }
        }
        h.postDelayed(()->followPoll(ticket,user,clicked,end),180);
    }
    private void poll(long ticket,String user,String message,int phase,long deadline){
        if(!active||ticket!=sequence)return;
        if(!c.voiceAllowed()||SystemClock.elapsedRealtime()>deadline){finish(false,phase==3?"Instagram send unverified; check chat. No retry.":"Instagram username or screen could not be verified. Nothing sent.");return;}
        AccessibilityNodeInfo root=c.getRootInActiveWindow();
        if(root!=null&&PKG.contentEquals(root.getPackageName())&&c.voiceScreenAllowed()){
            boolean exact=false;AccessibilityNodeInfo button=null,entry=null;int buttons=0,entries=0;
            for(AccessibilityNodeInfo n:c.nodes(root)){
                if(!n.isVisibleToUser()||!n.isEnabled())continue;
                String id=n.getViewIdResourceName(), t=n.getText()==null?"":n.getText().toString();
                if((ID+"action_bar_title").equals(id)||(ID+"row_profile_header_username").equals(id)){
                    if(t.equalsIgnoreCase(user)||t.equalsIgnoreCase("@"+user))exact=true;
                }
                if((ID+(phase==0?"row_profile_header_button_message":"row_thread_composer_button_send")).equals(id)&&n.isClickable()){button=n;buttons++;}
                if((ID+"row_thread_composer_edittext").equals(id)&&n.isEditable()&&!n.isPassword()){entry=n;entries++;}
            }
            if(exact){
                if(phase==0&&buttons==1&&button.performAction(AccessibilityNodeInfo.ACTION_CLICK)){again(ticket,user,message,1,deadline);return;}
                if(phase==1&&entries==1&&(entry.getText()==null||entry.getText().toString().codePoints().allMatch(Character::isWhitespace))){
                    Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,message);
                    if(entry.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b)){again(ticket,user,message,2,deadline);return;}
                }
                if(phase==2&&entries==1&&buttons==1&&message.contentEquals(entry.getText()==null?"":entry.getText())){
                    if(button.performAction(AccessibilityNodeInfo.ACTION_CLICK)){again(ticket,user,message,3,SystemClock.elapsedRealtime()+3500);return;}
                    finish(false,"Instagram send action rejected.");return;
                }
                if(phase==3&&entries==1&&(entry.getText()==null||entry.getText().length()==0)){
                    c.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);finish(true,"Instagram message submitted; delivery not verified.");return;
                }
            }
        }
        again(ticket,user,message,phase,deadline);
    }
    private void again(long ticket,String user,String message,int phase,long deadline){h.postDelayed(()->poll(ticket,user,message,phase,deadline),180);}
    private void finish(boolean ok,String status){cancel();c.voiceStatus(ok,status);}
}
