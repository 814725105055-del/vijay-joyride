package com.vijay.joyride;
public class WakeCommandTest {
    static void eq(String a,String b){if(!java.util.Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        eq(WakeCommand.extract("Hey Buddy open WhatsApp",false),"open WhatsApp");
        eq(WakeCommand.extract("ஹே படி வாட்ஸ்அப் போ",false),"வாட்ஸ்அப் போ");
        eq(WakeCommand.extract("open WhatsApp",false),null);
        eq(WakeCommand.extract("Hey Buddy",false),"");
        eq(WakeCommand.extract("Buddy, WhatsApp open பண்ணு",false),"WhatsApp open பண்ணு");
        eq(WakeCommand.extract("buddy",false),"");
        eq(WakeCommand.extract("Study Buddy open Sample Notebook",false),null);
        eq(WakeCommand.extract("Buddyship open Sample Notebook",false),null);
        eq(WakeCommand.extract("படி",false),null);
        eq(WakeCommand.extract("WhatsApp open பண்ணு",false),null);
        eq(WakeCommand.extract("Buddy வேண்டாம்",false),"வேண்டாம்");
        if(!WakeCommand.stop(WakeCommand.extract("Buddy வேண்டாம்",false)))throw new AssertionError("Tamil stop");
        if(!WakeCommand.stop(WakeCommand.extract("Hey Buddy stop listening!",false)))throw new AssertionError("English stop");
        if(WakeCommand.stop("stopwatch")||WakeCommand.stop("do not stop")||WakeCommand.stop("open Stop"))throw new AssertionError("false stop");
        for(String utterance:new String[]{"Hey Buddy, WhatsApp open பண்ணு","Buddy WhatsApp open pannu","Buddy open WhatsApp","ஹே படி வாட்ஸ்அப் ஓபன் பண்ணு"}){
            String cmd=WakeCommand.extract(utterance,false);
            if(cmd==null||BuddyCommand.parse(cmd).kind!=BuddyCommand.Kind.OPEN_WHATSAPP)throw new AssertionError("mixed-script wake/launch");
        }
        BuddyCommand generic=BuddyCommand.parse(WakeCommand.extract("Buddy Sample Notebook open பண்ணு",false));
        if(generic.kind!=BuddyCommand.Kind.OPEN_APP||!generic.value.equals("Sample Notebook"))throw new AssertionError("generic mixed-script label");
        if(!AppSafety.financial("",BuddyCommand.parse(WakeCommand.extract("Buddy open GPay",false)).value))throw new AssertionError("financial launch must be denied by gate");
        eq(WakeCommand.extract("open WhatsApp",true),"open WhatsApp");
        eq(VoiceMessage.send("message Hari saying Hi")[0],"Hari");
        eq(VoiceMessage.send("send WhatsApp message to Hari saying Call me Vijay")[1],"Call me Vijay");
        eq(VoiceMessage.send("வாட்ஸ்அப்ல ஹரிஹரனுக்கு ஹாய் மெசேஜ் போடு")[1],"ஹாய்");
        eq(VoiceMessage.send("don't message Hari saying Hi")==null?"yes":"no","yes");
        eq(VoiceMessage.read("read message from Hari on Instagram")[1],"instagram");
        eq(VoiceMessage.read("ஹரி என்ன மெசேஜ் போட்டிருக்கான் பாரு")[0],"ஹரி");
        String[] holdoutNegative={"Open Sample Notebook","my buddy open Sample Notebook","study buddy","Hey everybody","Buddyship","open YouTube now","படி திற","Hey study","goodbye buddy","please open settings","hey bud","not Buddy","Nobody open Gmail","Hey buddyish","hey","வணக்கம்","போன் திற","Buddying","hey somebody","hey buddyship"};
        for(String s:holdoutNegative)eq(WakeCommand.extract(s,false),null);
        String[] notLaunch={"Buddy call 1234567890","Buddy message Test Person saying Hi","Buddy type: Hi","Hey Buddy click: Send","Buddy email: Hi","Buddy scroll down","Buddy search Google for example","Buddy explain Android","Buddy is my friend","Buddy go home"};
        for(String s:notLaunch){String cmd=WakeCommand.extract(s,false);if(cmd==null||WakeCommand.launchOnly(BuddyCommand.parse(cmd)))throw new AssertionError("unexpected hands-free launch: "+s);}
        System.out.println("Synthetic holdout: 20/20 no-wake negatives, 10/10 non-launch commands refused by launch-only policy (text, not audio).");
        eq(WakeCommand.extract("go to YouTube",false),null);
        eq(WakeCommand.explicitApp(WakeCommand.extract("Buddy, go to YouTube",false)),"YouTube");
        eq(WakeCommand.explicitApp(WakeCommand.extract("Hey Buddy go to YouTube!",false)),"YouTube");
        String[][] explicit={
            {"WhatsApp open பண்ணு","WhatsApp"},{"open WhatsApp","WhatsApp"},
            {"WhatsApp open pannu","WhatsApp"},{"வாட்ஸ்அப் ஓபன் பண்ணு","WhatsApp"},
            {"ஓபன் பண்ணு யூடியூப்","YouTube"},{"Sample Notebook open பண்ணு","Sample Notebook"},
            {"open Sample Notebook Extra","Sample Notebook Extra"},{"open Gemini","Gemini"},
            {"ஜெமினி திற","Gemini"},{"please open Google","Google"},
            {"Settings open pannunga","Settings"},{"open WhatsApp Business","WhatsApp Business"}
        };
        for(String[] sample:explicit)eq(WakeCommand.explicitApp(sample[0]),sample[1]);
        String[] rejected={"Gemini","Google","WhatsApp","ask Gemini to open WhatsApp","Gemini search Google",
            "do not open WhatsApp","don't open Gemini","open Gemini வேண்டாம்","open GPay","open Sample Bank",
            "open PhonePe","open Net Banking","open Gemini; send money","message Test Person saying Hi",
            "call Test Person","type: Hi","open","open Google and send money","open Google pay",
            "open Gemini? call Test Person","stop listening","go home","go to GPay","go to Chrome","go to YouTube and play","do not go to YouTube"};
        for(String command:rejected)eq(WakeCommand.explicitApp(command),null);
        eq(WakeCommand.extract("open Sample Notebook",false),null);
        eq(WakeCommand.explicitApp(WakeCommand.extract("Buddy do not open Sample Notebook",false)),null);
        System.out.println("Explicit launch grammar: "+explicit.length+"/"+explicit.length+" positive, "+rejected.length+"/"+rejected.length+" negative examples (text, not ASR).");
        long start=System.nanoTime();for(int i=0;i<10000;i++){WakeCommand.extract("Hey Buddy open WhatsApp",false);BuddyCommand.parse("open WhatsApp");}
        System.out.printf("Wake/message, mixed-script launch, stop and negative transcript tests passed; mean parser time %.3f ms (host JVM, not device).%n",(System.nanoTime()-start)/1e10);
    }
}

