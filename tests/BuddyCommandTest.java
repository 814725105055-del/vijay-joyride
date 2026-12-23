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
        expect("Buddy open Gemini",BuddyCommand.Kind.OPEN_APP,"Gemini");
        expect("படி ஜெமினி ஓபன் பண்ணு",BuddyCommand.Kind.OPEN_APP,"Gemini");
        expect("Buddy Google",BuddyCommand.Kind.OPEN_APP,"Google");
        expect("Buddy Google search: weather",BuddyCommand.Kind.GOOGLE_SEARCH,"weather");
        expect("படி கூகுள் தேடு சென்னை",BuddyCommand.Kind.GOOGLE_SEARCH,"சென்னை");
        expect("Buddy type: charger plug",BuddyCommand.Kind.UI_TYPE,"charger plug");
        expect("படி டைப் பண்ணு: சார்ஜர் பிள்ளை",BuddyCommand.Kind.UI_TYPE,"சார்ஜர் பிள்ளை");
        expect("Buddy click: Search",BuddyCommand.Kind.UI_CLICK,"Search");
        expect("படி அழுத்து: தேடு",BuddyCommand.Kind.UI_CLICK,"தேடு");
        expect("Buddy scroll down",BuddyCommand.Kind.UI_SCROLL_DOWN,"");
        expect("Buddy scroll up",BuddyCommand.Kind.UI_SCROLL_UP,"");
        expect("Buddy go back",BuddyCommand.Kind.UI_BACK,"");
        expect("Buddy go home",BuddyCommand.Kind.UI_HOME,"");
        expect("Don't type: secret",BuddyCommand.Kind.CHAT,"Don't type: secret");
        expect("Buddy share photo",BuddyCommand.Kind.SHARE_PHOTO,"");
        expect("படி படம் அனுப்பு",BuddyCommand.Kind.SHARE_PHOTO,"");
        expect("Buddy ఫోటో పంపు",BuddyCommand.Kind.SHARE_PHOTO,"");
        expect("Buddy call +919999999999",BuddyCommand.Kind.DIAL,"+919999999999");
        expect("Buddy Google తెరువు",BuddyCommand.Kind.OPEN_APP,"Google");
        expect("Buddy నమస్కారం",BuddyCommand.Kind.GREET,"");
        expect("Don't call +919999999999",BuddyCommand.Kind.CHAT,"Don't call +919999999999");
        expect("படி யூட்யூப் போ",BuddyCommand.Kind.OPEN_APP,"YouTube");
        expect("Buddy YouTube போ",BuddyCommand.Kind.OPEN_APP,"YouTube");
        expect("யூடியூப் ஓபன் பண்ணுங்க",BuddyCommand.Kind.OPEN_APP,"YouTube");
        expect("Buddy type charger plug",BuddyCommand.Kind.UI_TYPE,"charger plug");
        expect("சார்ஜர் பிளக் டைப் பண்ணு",BuddyCommand.Kind.UI_TYPE,"சார்ஜர் பிளக்");
        expect("சுதர்சனுக்கு ஹாய் என்று மெசேஜ் போடு",BuddyCommand.Kind.NAMED_MESSAGE,"சுதர்சனு\nஹாய்");
        expect("message Sudarsan saying Hi",BuddyCommand.Kind.NAMED_MESSAGE,"Sudarsan\nHi");
        expect("போட்டோ செண்ட் பண்ணு",BuddyCommand.Kind.SHARE_PHOTO,"");
        expect("Don't open YouTube",BuddyCommand.Kind.CHAT,"Don't open YouTube");
        System.out.println("48 local command tests passed.");
    }
}
