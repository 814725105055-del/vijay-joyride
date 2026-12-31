package com.vijay.joyride;
public class PrivacyPolicyTest {
    static int checks;
    static void ok(boolean v){if(!v)throw new AssertionError("privacy "+checks);checks++;}
    public static void main(String[] args){
        for(String p:new String[]{"Explain a Java loop","தமிழில் வாழ்த்து சொல்லு","What time is it?","2 + 2"})ok(PrivacyPolicy.cloudTextAllowed(p));
        for(String p:new String[]{"my password is test","OTP 123456","my api key abc","mail test@example.invalid","phone +91 98765 43210","card number 1234","my secret key","sk-synthetic123456789","Bearer fakeToken1234","கடவுச்சொல் abc","1234567890","", " "})ok(!PrivacyPolicy.cloudTextAllowed(p));
        for(String p:new String[]{null,"\u2003","\t\u3000\n"})ok(!PrivacyPolicy.cloudTextAllowed(p));
        ok(PrivacyPolicy.cloudTextAllowed("\u00A0"));
        for(String pkg:new String[]{"com.whatsapp","com.whatsapp.w4b","com.instagram.android"})ok(PrivacyPolicy.photoDestination(pkg));
        for(String pkg:new String[]{"com.example.unknown","com.google.android.apps.docs","com.whatsapp.fake","com.google.android.gm",""})ok(!PrivacyPolicy.photoDestination(pkg));
        for(String label:new String[]{"Send","Share photo","forward message","Upload","அனுப்பு","Post"})ok(PrivacyPolicy.genericShareControl(label));
        for(String label:new String[]{"Search","Settings","Back","Sender","Open"})ok(!PrivacyPolicy.genericShareControl(label));
        // Bare Buddy is now an explicit wake prefix, but it grants no send permission.
        ok(WakeCommand.extract("send a message",false)==null);
        ok(WakeCommand.extract("Buddy send a message",false).equals("send a message"));
        ok(!WakeCommand.launchOnly(BuddyCommand.parse(WakeCommand.extract("Buddy message Test Person saying Hi",false))));
        ok(!WakeCommand.launchOnly(BuddyCommand.parse(WakeCommand.extract("Hey Buddy call 1234567890",false))));
        ok(!WakeCommand.launchOnly(BuddyCommand.parse(WakeCommand.extract("Buddy type: Hi",false))));
        ok(WakeCommand.extract("Hey Buddy send a message",false).equals("send a message"));
        ok(WakeCommand.extract("ஹே படி வாட்ஸ்அப் போ",false)!=null);
        System.out.println(checks+" privacy and explicit wake tests passed");
    }
}
