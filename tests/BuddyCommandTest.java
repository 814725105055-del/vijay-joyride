package com.vijay.joyride;

public final class BuddyCommandTest {
    private static void expect(String input,BuddyCommand.Kind kind,String value){
        BuddyCommand cmd=BuddyCommand.parse(input);
        if(cmd.kind!=kind || (value!=null && !value.equals(cmd.value)))
            throw new AssertionError("Unexpected route for "+input+": "+cmd.kind+" / "+cmd.value);
    }
    public static void main(String[] args){
        expect("Buddy",BuddyCommand.Kind.GREET,"");
        expect("படி",BuddyCommand.Kind.GREET,"");
        expect("Buddy, open WhatsApp",BuddyCommand.Kind.OPEN_WHATSAPP,"");
        expect("படி வாட்ஸ்அப் ஓபன் பண்ணு",BuddyCommand.Kind.OPEN_WHATSAPP,"");
        expect("Buddy WhatsApp message: Hello!",BuddyCommand.Kind.DRAFT_WHATSAPP,"Hello!");
        expect("படி வாட்ஸ்அப் செய்தி: வணக்கம்",BuddyCommand.Kind.DRAFT_WHATSAPP,"வணக்கம்");
        expect("Buddy மணி என்ன?",BuddyCommand.Kind.TIME,"");
        expect("Buddy explain Android",BuddyCommand.Kind.CHAT,"explain Android");
        expect("Don't open WhatsApp",BuddyCommand.Kind.CHAT,"Don't open WhatsApp");
        expect("Buddy open Facebook",BuddyCommand.Kind.OPEN_APP,"Facebook");
        expect("படி Gmail ஓபன் பண்ணு",BuddyCommand.Kind.OPEN_APP,"Gmail");
        expect("Buddy list apps",BuddyCommand.Kind.LIST_APPS,"");
        expect("Buddy email: Hello",BuddyCommand.Kind.EMAIL_DRAFT,"Hello");
        expect("Buddy share: Test",BuddyCommand.Kind.SHARE_DRAFT,"Test");
        expect("Don't open Facebook",BuddyCommand.Kind.CHAT,"Don't open Facebook");
        expect("Buddy YouTube",BuddyCommand.Kind.OPEN_APP,"YouTube");
        expect("Buddy YouTube search: melody",BuddyCommand.Kind.YOUTUBE_SEARCH,"melody");
        expect("Buddy YouTube play Tamil song",BuddyCommand.Kind.YOUTUBE_SEARCH,"Tamil song");
        System.out.println("18 local command tests passed.");
    }
}
