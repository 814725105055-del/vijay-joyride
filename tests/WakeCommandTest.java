package com.vijay.joyride;
public class WakeCommandTest {
    static void eq(String a,String b){if(!java.util.Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        eq(WakeCommand.extract("Hey Buddy open WhatsApp",false),"open WhatsApp");
        eq(WakeCommand.extract("ஹே படி வாட்ஸ்அப் போ",false),"வாட்ஸ்அப் போ");
        eq(WakeCommand.extract("open WhatsApp",false),null);
        eq(WakeCommand.extract("Hey Buddy",false),"");
        eq(WakeCommand.extract("open WhatsApp",true),"open WhatsApp");
        eq(VoiceMessage.send("message Hari saying Hi")[0],"Hari");
        eq(VoiceMessage.send("send WhatsApp message to Hari saying Call me Vijay")[1],"Call me Vijay");
        eq(VoiceMessage.send("வாட்ஸ்அப்ல ஹரிஹரனுக்கு ஹாய் மெசேஜ் போடு")[1],"ஹாய்");
        eq(VoiceMessage.send("don't message Hari saying Hi")==null?"yes":"no","yes");
        eq(VoiceMessage.read("read message from Hari on Instagram")[1],"instagram");
        eq(VoiceMessage.read("ஹரி என்ன மெசேஜ் போட்டிருக்கான் பாரு")[0],"ஹரி");
        long start=System.nanoTime();for(int i=0;i<10000;i++){WakeCommand.extract("Hey Buddy open WhatsApp",false);BuddyCommand.parse("open WhatsApp");}
        System.out.printf("11 wake/message tests passed; mean parser time %.3f ms (host JVM, not device).%n",(System.nanoTime()-start)/1e10);
    }
}
