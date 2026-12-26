package com.vijay.joyride;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

/** A short first-run flow, with actual Android permission prompts and optional fallback. */
public final class WelcomeActivity extends Activity {
    private static final int INK=0xff17312c,MUTED=0xff526a63;
    private TextView title,detail;
    private Button primary,secondary;
    private GiftBoxView gift;
    private BuddyFaceView face;
    private int stage=0;
    private boolean requestedControls;
    private boolean opened;
    static boolean completed(Context c){return c.getSharedPreferences("buddy_setup",MODE_PRIVATE).getBoolean("complete",false);}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setGravity(Gravity.CENTER);
        page.setPadding(dp(24),dp(24),dp(24),dp(24));page.setBackgroundColor(0xfff3f7f5);
        setContentView(page);
        page.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            page.setPadding(dp(24)+i.left,i.top+dp(24),dp(24)+i.right,i.bottom+dp(24));return WindowInsets.CONSUMED;
        });
        FrameLayout scene=new FrameLayout(this);page.addView(scene,new LinearLayout.LayoutParams(-1,dp(240)));
        gift=new GiftBoxView(this);scene.addView(gift,new FrameLayout.LayoutParams(dp(205),dp(205),Gravity.CENTER));
        gift.setTranslationY(-dp(160));gift.setAlpha(0f);gift.animate().translationY(0).alpha(1).setDuration(600).start();
        face=new BuddyFaceView(this);scene.addView(face,new FrameLayout.LayoutParams(dp(104),dp(104),Gravity.CENTER));
        face.setAlpha(0f);face.setScaleX(.3f);face.setScaleY(.3f);face.setTranslationY(dp(55));
        title=text(page,"Your Buddy is here",29,true);
        detail=text(page,"வணக்கம் விஜய்!",17,false);
        primary=new Button(this);primary.setAllCaps(false);page.addView(primary,new LinearLayout.LayoutParams(-1,-2));
        secondary=new Button(this);secondary.setAllCaps(false);page.addView(secondary,new LinearLayout.LayoutParams(-1,-2));
        primary.setOnClickListener(v->{if(stage==0)reveal();else if(stage==1)requestMic();else openControls();});
        secondary.setOnClickListener(v->{if(stage==1)permissionStep(2);else if(stage==2)finishSetup();});
        render();
    }
    private TextView text(LinearLayout page,String value,int size,boolean bold){
        TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(bold?INK:MUTED);
        view.setGravity(Gravity.CENTER);if(bold)view.setTypeface(null,Typeface.BOLD);view.setPadding(0,dp(10),0,dp(10));
        page.addView(view,new LinearLayout.LayoutParams(-1,-2));return view;
    }
    private void render(){
        if(stage==0){primary.setText("Start");secondary.setVisibility(View.GONE);}
        else if(stage==1){title.setText("Microphone");detail.setText("Allow voice commands. You can also type.");primary.setText("Allow microphone");secondary.setText("Use typing instead");secondary.setVisibility(View.VISIBLE);}
        else{title.setText("Floating Buddy");detail.setText("Enable Buddy Test Controls in Android Accessibility. Stop old Buddy listening first. Only approved actions; payment and banking screens are excluded.");primary.setText("Open accessibility settings");secondary.setText("Continue without cursor");secondary.setVisibility(View.VISIBLE);}
    }
    private void reveal(){
        if(opened)return;opened=true;primary.setEnabled(false);
        ValueAnimator opening=ValueAnimator.ofFloat(0,1);opening.setDuration(600);opening.setInterpolator(new DecelerateInterpolator());
        opening.addUpdateListener(a->gift.setOpenness((float)a.getAnimatedValue()));opening.start();
        face.setMood(BuddyFaceView.Mood.HAPPY,"Buddy is ready");
        face.animate().alpha(1).scaleX(1).scaleY(1).translationY(-dp(40)).rotation(720).setDuration(1200).withEndAction(()->{
            if(!isFinishing()){primary.setEnabled(true);permissionStep(1);}
        }).start();
    }
    private void permissionStep(int next){
        if(next==1&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)next=2;
        if(next==2&&JoyControls.instance!=null){finishSetup();return;}
        stage=next;render();
    }
    private void requestMic(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){permissionStep(2);return;}
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},71);
    }
    private void openControls(){
        requestedControls=true;
        try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
        catch(ActivityNotFoundException|SecurityException e){requestedControls=false;Toast.makeText(this,"Open Android Accessibility settings manually.",Toast.LENGTH_LONG).show();}
    }
    private void finishSetup(){
        if(isFinishing())return;
        getSharedPreferences("buddy_setup",MODE_PRIVATE).edit().putBoolean("complete",true).apply();
        if(JoyControls.instance!=null)JoyControls.instance.showOverlay();
        startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));finish();
    }
    @Override protected void onResume(){
        super.onResume();
        if(stage==2&&requestedControls&&JoyControls.instance!=null)finishSetup();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==71&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)permissionStep(2);
        else if(code==71)detail.setText("Microphone was not granted. You can retry or continue with typing.");
    }
}

