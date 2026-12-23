package com.vijay.joyride;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;

/** Explicit one-time payment draft review; the separate UPI app owns all authorization. */
public final class PaymentAssistActivity extends Activity {
    private EditText name,id,amount;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        // Disallow accessibility actions inside the draft, even if the app is otherwise trusted.
        Session.clearAction();Session.clearCapture();
        ScrollView scroll=new ScrollView(this);LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        int padding=Math.round(22*getResources().getDisplayMetrics().density);page.setPadding(padding,padding,padding,padding);
        scroll.addView(page);setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars());scroll.setPadding(i.left,i.top,i.right,i.bottom);return WindowInsets.CONSUMED;});
        TextView title=new TextView(this);title.setText("Payment assist • review only");title.setTextSize(24);page.addView(title);
        TextView note=new TextView(this);note.setText("Verify the recipient's actual UPI ID independently. Buddy does not look up contacts or bank accounts. No money is sent here. Your payment app must show the recipient, amount and its own PIN or authentication.");page.addView(note);
        name=field(page,"Recipient name (your label)",InputType.TYPE_CLASS_TEXT);
        id=field(page,"Verified UPI ID",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        amount=field(page,"Amount (INR)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        name.setText(getIntent().getStringExtra("recipient"));amount.setText(getIntent().getStringExtra("amount"));
        Button review=new Button(this);review.setAllCaps(false);review.setText("Review payment draft");page.addView(review);review.setOnClickListener(v->review());
        Button cancel=new Button(this);cancel.setAllCaps(false);cancel.setText("Cancel");page.addView(cancel);cancel.setOnClickListener(v->finish());
    }
    private EditText field(LinearLayout p,String hint,int type){
        EditText e=new EditText(this);e.setHint(hint);e.setInputType(type);e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);p.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;
    }
    private boolean locked(){KeyguardManager kg=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);return kg!=null&&kg.isDeviceLocked();}
    private void review(){
        if(locked()){finish();return;}
        PaymentDraft draft=PaymentDraft.validate(name.getText().toString(),id.getText().toString(),amount.getText().toString(),true);
        if(draft==null){Toast.makeText(this,"Enter the correct recipient, a verified UPI ID and a positive INR amount.",Toast.LENGTH_LONG).show();return;}
        new AlertDialog.Builder(this).setTitle("Verify before opening payment app")
            .setMessage("Recipient label: "+draft.recipient+"\nUPI ID: "+draft.upiId+"\nAmount: ₹"+draft.amount+"\n\nThis is only a draft. Check the actual recipient and amount again in your trusted UPI app. Buddy will pause accessibility and cannot complete the transaction. You may need to enable it again later.")
            .setNegativeButton("Cancel",null).setPositiveButton("Open UPI app",(d,w)->handoff(draft)).show();
    }
    private void handoff(PaymentDraft draft){
        if(locked())return;
        // Payment app handles the P2P request if its installed version supports generic UPI links.
        Uri uri=new Uri.Builder().scheme("upi").authority("pay").appendQueryParameter("pa",draft.upiId)
            .appendQueryParameter("pn",draft.recipient).appendQueryParameter("am",draft.amount).appendQueryParameter("cu","INR").build();
        Intent intent=new Intent(Intent.ACTION_VIEW,uri);
        // No accessibility while an external payment screen is open, even for unrecognized PSPs.
        if(JoyControls.instance!=null)JoyControls.instance.suspendForPayment();
        Session.clearCapture();Session.clearAction();
        try{
            startActivity(Intent.createChooser(intent,"Choose your trusted UPI app"));
            finish();
        }catch(ActivityNotFoundException|SecurityException e){
            Toast.makeText(this,"No compatible UPI handler. Open your trusted payment app manually. No payment was submitted.",Toast.LENGTH_LONG).show();
        }
    }
}
