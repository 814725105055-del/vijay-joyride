package com.vijay.joyride;
import java.util.*;
public class BuddyB18Test {
    static int checks;
    static void check(boolean result){checks++;if(!result)throw new AssertionError("B18 check "+checks);}
    public static void main(String[] args){
        String[] names={"Alex Smith","Asha","Meena Kumar","Ravi 2","பிரியா","محمد","李明","Sofia","Jean-Luc","O'Connor","நிலா","Maya","J. Lee","Test User"};
        for(String name:names){
            String[] parsed=VoiceMessage.send(GeneralVoice.clean("mapla message "+name+" saying Hello"));
            check(parsed!=null&&name.equals(parsed[0])&&"Hello".equals(parsed[1]));
            String[] link=GeneralVoice.link("share link https://github.com/example/project to "+name+" on WhatsApp");
            check(link!=null&&link[1].equals(name)&&link[2].equals("https://github.com/example/project"));
        }
        for(int i=0;i<500;i++){
            String name="Generated Contact "+i;
            String[] parsed=VoiceMessage.send("send WhatsApp message to "+name+" saying Hello "+i);
            check(parsed!=null&&name.equals(parsed[0])&&("Hello "+i).equals(parsed[1]));
        }
        check(GeneralVoice.link("share link https://github.com/example/project to @test.profile via Instagram")[1].equals("test.profile"));
        check(GeneralVoice.link("share link https://username:password@example.com to Person on WhatsApp")==null);
        check(GeneralVoice.link("share link file:///private/a to Person on WhatsApp")==null);
        check(GeneralVoice.link("share link https://github.com/example/project to User Name on Instagram")==null);
        check(GeneralVoice.instagramSearch("search instagram for @some.name").equals("some.name"));
        check(GeneralVoice.instagramSearch("search instagram for random words")==null);
        check(GeneralVoice.login("sign in to Google").equals("Google"));
        check(GeneralVoice.clean("மாப்ள open WhatsApp").equals("open WhatsApp"));
        check(GeneralVoice.clean("message Person saying mapla").equals("message Person saying mapla"));
        System.out.println(checks+" dynamic-recipient and general command checks passed");
    }
}
