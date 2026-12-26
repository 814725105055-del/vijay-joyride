package com.vijay.joyride;
import android.app.*;
import android.content.*;
import android.os.Build;
/** One alarm, explicit recipient/body/clock time; fallback notification rather than retry. */
public final class ScheduledMessageReceiver extends BroadcastReceiver {
    private static String action(Context c){return c.getPackageName()+".SCHEDULE_SEND";}
    private static final int ALARM=1701;
    static boolean schedule(Context c,ScheduledCommand cmd){
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return false;
        Intent i=new Intent(c,ScheduledMessageReceiver.class).setAction(action(c)).putExtra("name",cmd.name).putExtra("body",Tanglish.convert(cmd.body)).putExtra("when",cmd.when);
        PendingIntent p=PendingIntent.getBroadcast(c,ALARM,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_CANCEL_CURRENT);
        try{c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,cmd.when,p);return true;}catch(RuntimeException e){p.cancel();return false;}
    }
    static void cancel(Context c){
        PendingIntent p=PendingIntent.getBroadcast(c,ALARM,new Intent(c,ScheduledMessageReceiver.class).setAction(action(c)),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_NO_CREATE);
        if(p!=null){c.getSystemService(AlarmManager.class).cancel(p);p.cancel();}
    }
    @Override public void onReceive(Context c,Intent i){
        if(!action(c).equals(i.getAction()))return;
        String name=i.getStringExtra("name"),body=i.getStringExtra("body");long when=i.getLongExtra("when",0),now=System.currentTimeMillis();
        if(name==null||body==null||when<=0)return;
        JoyControls joy=JoyControls.instance;
        if(now>=when&&now-when<=10*60*1000&&joy!=null&&BuddyListenService.instance!=null&&joy.runScheduled(name,body))return;
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("buddy_scheduled","Buddy Test scheduled tasks",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open=PendingIntent.getActivity(c,ALARM,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n=new Notification.Builder(c,"buddy_scheduled").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Buddy Test: scheduled message not sent")
            .setContentText("Unlock and open Buddy to send manually. No automatic retry.").setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build();
        try{nm.notify(ALARM,n);}catch(SecurityException ignored){}
    }
}

