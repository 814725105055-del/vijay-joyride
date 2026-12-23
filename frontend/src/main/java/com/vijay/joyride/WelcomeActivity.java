package com.vijay.joyride;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

/** First-run setup. Every sensitive permission is optional and uses the real Android UI. */
public final class WelcomeActivity extends Activity {
    private static final int MINT=0xff176b61,INK=0xff17312c,MUTED=0xff526a63;
    private TextView micStatus,controlsStatus,batteryStatus;
    private LinearLayout permissions;
    private GiftBoxView gift;
    private BuddyFaceView face;
    private boolean opened;
    private final Handler handler=new Handler(Looper.getMainLooper());
    static boolean completed(Context c){return c.getSharedPreferences("buddy_setup",MODE_PRIVATE).getBoolean("complete",false);}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(0xfff3f7f5);
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(dp(22),dp(20),dp(22),dp(28));page.setGravity(Gravity.CENTER_HORIZONTAL);
        sc.addView(page);setContentView(sc);
        sc.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            sc.setPadding(i.left,i.top,i.right,i.bottom);return WindowInsets.CONSUMED;
        });
        TextView title=text(page,"Your Buddy is here",29,INK,true);title.setGravity(Gravity.CENTER);
        TextView subtitle=text(page,"வணக்கம் விஜய்! உன் உதவியாளர் தயார்.",16,MUTED,false);subtitle.setGravity(Gravity.CENTER);
        FrameLayout scene=new FrameLayout(this);page.addView(scene,new LinearLayout.LayoutParams(-1,dp(215)));
        gift=new GiftBoxView(this);FrameLayout.LayoutParams gp=new FrameLayout.LayoutParams(dp(205),dp(205),Gravity.CENTER);scene.addView(gift,gp);
        face=new BuddyFaceView(this);FrameLayout.LayoutParams fp=new FrameLayout.LayoutParams(dp(100),dp(100),Gravity.CENTER);scene.addView(face,fp);face.setAlpha(0f);face.setTranslationY(dp(55));face.setScaleX(.3f);face.setScaleY(.3f);
        Button reveal=button(page,"Open your gift",()->reveal());gift.setOnClickListener(v->reveal());
        permissions=new LinearLayout(this);permissions.setOrientation(LinearLayout.VERTICAL);page.addView(permissions,new LinearLayout.LayoutParams(-1,-2));
        text(permissions,"Choose what Buddy can do",22,INK,true);
        text(permissions,"You can skip any permission and change it later. Buddy never reads payment, banking, or password screens. A payment draft can be handed off to your own payment app for manual confirmation.",14,MUTED,false);
        micStatus=permission("Microphone","For voice commands while you speak. Optional; typing still works.","Allow microphone",()->{
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},71);
            else refresh();
        });
        controlsStatus=permission("Accessibility & floating Buddy","Lets you see Buddy over other apps and use individually approved screen actions. Android requires you to enable the service yourself.","Open accessibility settings",()->openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        batteryStatus=permission("Background availability","Optional: review Android battery settings if the floating service gets stopped. No always-on microphone or guaranteed background running.","Review battery settings",()->openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        if(android.os.Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT).contains("honor")){
            text(permissions,"HONOR / MagicOS setup",18,INK,true);
            text(permissions,"If Buddy is stopped in the background, search Android Settings for App launch, select Buddy, and review Manage manually / Run in background. Menus vary by MagicOS version. Battery use may increase.",14,MUTED,false);
            button(permissions,"Open Buddy app settings",()->{
                try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));}
                catch(ActivityNotFoundException|SecurityException e){Toast.makeText(this,"Open Settings and search for Buddy.",Toast.LENGTH_LONG).show();}
            });
        }
        button(permissions,"Start Buddy",()->{
            getSharedPreferences("buddy_setup",MODE_PRIVATE).edit().putBoolean("complete",true).apply();
            startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));finish();
        });
        permissions.setVisibility(View.GONE);
        handler.postDelayed(()->{if(!isFinishing()&&!opened)reveal();},900);
        reveal.setContentDescription("Open your gift manually");
    }
    private TextView permission(String name,String description,String action,Runnable click){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(16),dp(10),dp(16),dp(10));
        GradientDrawable bg=new GradientDrawable();bg.setColor(Color.WHITE);bg.setCornerRadius(dp(16));bg.setStroke(dp(1),0xffd9e6e1);card.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(8),0,dp(8));permissions.addView(card,lp);
        text(card,name,17,INK,true);text(card,description,14,MUTED,false);TextView state=text(card,"Checking…",13,MINT,true);
        button(card,action,click);return state;
    }
    private TextView text(LinearLayout parent,String value,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);
        t.setPadding(0,dp(7),0,dp(7));parent.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;
    }
    private Button button(LinearLayout parent,String title,Runnable action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(title);b.setOnClickListener(v->action.run());parent.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private void reveal(){
        if(opened)return;opened=true;face.setMood(BuddyFaceView.Mood.HAPPY,"Buddy is ready");
        ValueAnimator animation=ValueAnimator.ofFloat(0,1);animation.setDuration(850);animation.setInterpolator(new DecelerateInterpolator());
        animation.addUpdateListener(a->gift.setOpenness((float)a.getAnimatedValue()));animation.start();
        face.animate().alpha(1).scaleX(1.2f).scaleY(1.2f).translationY(-dp(50)).rotation(720).setDuration(1500).withEndAction(()->{
            face.animate().scaleX(1).scaleY(1).setDuration(250).start();permissions.setVisibility(View.VISIBLE);refresh();
        }).start();
    }
    private void openSettings(String action){
        try{startActivity(new Intent(action));}
        catch(ActivityNotFoundException|SecurityException e){Toast.makeText(this,"Open Android Settings manually.",Toast.LENGTH_LONG).show();}
    }
    private void refresh(){
        if(micStatus==null)return;
        micStatus.setText(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED?"Granted":"Not enabled • optional");
        controlsStatus.setText(JoyControls.instance!=null?"Connected":"Not enabled • optional");
        PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
        batteryStatus.setText(pm!=null&&pm.isIgnoringBatteryOptimizations(getPackageName())?"Unrestricted":"System-managed • optional");
    }
    @Override protected void onResume(){super.onResume();refresh();}
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);refresh();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
