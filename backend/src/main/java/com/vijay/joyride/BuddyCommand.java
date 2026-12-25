package com.vijay.joyride;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local intent routing: known commands do not require an external AI or account. */
final class BuddyCommand {
    enum Kind { GREET, TIME, DATE, OPEN_WHATSAPP, DRAFT_WHATSAPP, OPEN_APP, LIST_APPS, EMAIL_DRAFT, SHARE_DRAFT, YOUTUBE_SEARCH, GOOGLE_SEARCH, UI_TYPE, UI_CLICK, UI_SCROLL_DOWN, UI_SCROLL_UP, UI_HOME, UI_BACK, SHARE_PHOTO, NAMED_MESSAGE, DIAL, CHAT }
    final Kind kind;
    final String value;
    BuddyCommand(Kind kind,String value){this.kind=kind;this.value=value;}
    private static final Pattern NAME=Pattern.compile("^(?:hey\\s+)?(?:buddy|படி|பட்டி)(?=$|[\\s,!:.-])[\\s,!:.-]*",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static final Pattern DRAFT=Pattern.compile("^(?:whatsapp(?: message)?|send whatsapp message|வாட்ஸ்அப்(?: செய்தி| மெசேஜ்)?)\\s*[:：]\\s*(.+)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    static BuddyCommand parse(String input){
        String raw=input.trim();
        Matcher wake=NAME.matcher(raw);
        boolean named=wake.find();
        String text=named?raw.substring(wake.end()).trim():raw;
        String lower=text.toLowerCase(Locale.ROOT).replaceAll("[?!.]+$","").trim();
        if((named&&lower.isEmpty())||lower.equals("hello")||lower.equals("hi")||lower.equals("வணக்கம்")||lower.equals("నమస్కారం")||lower.equals("vanakkam"))
            return new BuddyCommand(Kind.GREET,"");
        if(lower.equals("share photo")||lower.equals("send photo")||lower.equals("படம் அனுப்பு")||lower.equals("ఫోటో పంపు")||lower.equals("photo anuppu"))return new BuddyCommand(Kind.SHARE_PHOTO,"");
        Matcher dial=Pattern.compile("^(?:call|dial|கால்|ఫోన్)\\s+(\\+?[0-9]{7,15})$").matcher(lower);
        if(dial.matches())return new BuddyCommand(Kind.DIAL,dial.group(1));
        Matcher teluguOpen=Pattern.compile("^(.{1,80}?)\\s+(?:తెరువు|ఓపెన్ చేయి)$").matcher(text);
        if(teluguOpen.matches())return new BuddyCommand(Kind.OPEN_APP,teluguOpen.group(1));
        if(lower.equals("time")||lower.equals("what time is it")||lower.equals("நேரம் என்ன")||lower.equals("மணி என்ன")||lower.equals("நேரம் சொல்லு"))
            return new BuddyCommand(Kind.TIME,"");
        if(lower.equals("date")||lower.equals("what is today's date")||lower.equals("தேதி என்ன")||lower.equals("இன்று என்ன தேதி"))
            return new BuddyCommand(Kind.DATE,"");
        if(lower.equals("open whatsapp")||lower.equals("whatsapp open")||lower.equals("whatsapp திற")||lower.equals("வாட்ஸ்அப் திற")||lower.equals("வாட்ஸ்அப் ஓபன் பண்ணு")||lower.equals("whatsapp open pannu")||lower.equals("whatsapp open பண்ணு"))
            return new BuddyCommand(Kind.OPEN_WHATSAPP,"");
        Matcher message=DRAFT.matcher(text);
        if(message.matches()&&message.group(1).length()<=1000)
            return new BuddyCommand(Kind.DRAFT_WHATSAPP,message.group(1).trim());
        if(lower.equals("list apps") || lower.equals("show apps") || lower.equals("எல்லா ஆப்ஸ்") || lower.equals("ஆப்ஸ் காட்டு"))
            return new BuddyCommand(Kind.LIST_APPS,"");
        if(lower.startsWith("email:") || lower.startsWith("mail:") || lower.startsWith("மெயில்:") || lower.startsWith("மின்னஞ்சல்:")){
            String body=text.substring(text.indexOf(':')+1).trim();
            if(!body.isEmpty() && body.length()<=3000)return new BuddyCommand(Kind.EMAIL_DRAFT,body);
        }
        if(lower.startsWith("share:") || lower.startsWith("பகிர்:")){
            String body=text.substring(text.indexOf(':')+1).trim();
            if(!body.isEmpty() && body.length()<=3000)return new BuddyCommand(Kind.SHARE_DRAFT,body);
        }
        Matcher typing=Pattern.compile("^(?:type|write|dictate|டைப் பண்ணு|டைப் செய்|எழுது)\\s*[:：]\\s*(.+)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL).matcher(text);
        if(typing.matches()&&typing.group(1).trim().length()<=500)return new BuddyCommand(Kind.UI_TYPE,typing.group(1).trim());
        Matcher clicking=Pattern.compile("^(?:click|tap|press|கிளிக் பண்ணு|கிளிக் செய்|அழுத்து)\\s*[:：]\\s*(.+)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text);
        if(clicking.matches()&&clicking.group(1).trim().length()<=150)return new BuddyCommand(Kind.UI_CLICK,clicking.group(1).trim());
        if(lower.equals("scroll down")||lower.equals("கீழே ஸ்க்ரோல் பண்ணு")||lower.equals("கீழே போ"))return new BuddyCommand(Kind.UI_SCROLL_DOWN,"");
        if(lower.equals("scroll up")||lower.equals("மேலே ஸ்க்ரோல் பண்ணு")||lower.equals("மேலே போ"))return new BuddyCommand(Kind.UI_SCROLL_UP,"");
        if(lower.equals("go back")||lower.equals("back")||lower.equals("பின்னாடி போ"))return new BuddyCommand(Kind.UI_BACK,"");
        if(lower.equals("go home")||lower.equals("home screen")||lower.equals("ஹோம் போ"))return new BuddyCommand(Kind.UI_HOME,"");
        Matcher searchFirst=Pattern.compile("^search\\s+(google|youtube)\\s+(?:for\\s+)?(.{1,300})$",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(text);
        if(searchFirst.matches())return new BuddyCommand(searchFirst.group(1).equalsIgnoreCase("youtube")?Kind.YOUTUBE_SEARCH:Kind.GOOGLE_SEARCH,searchFirst.group(2).trim());
        Matcher google=Pattern.compile("^(?:google|கூகுள்|கூகிள்)\\s+(?:search|தேடு)(?:\\s*[:：]\\s*|\\s+)(.+)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text);
        if(google.matches()&&google.group(1).trim().length()<=300)return new BuddyCommand(Kind.GOOGLE_SEARCH,google.group(1).trim());
        Matcher yt=Pattern.compile("^(?:youtube|யூடியூப்)\\s+(?:search|play|பாட்டு|தேடு)(?:\\s*[:：]\\s*|\\s+)(.+)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text);
        if(yt.matches()&&yt.group(1).trim().length()<=300)return new BuddyCommand(Kind.YOUTUBE_SEARCH,yt.group(1).trim());
        if(lower.equals("youtube")||lower.equals("யூடியூப்"))return new BuddyCommand(Kind.OPEN_APP,"YouTube");
        if(lower.equals("facebook")||lower.equals("gmail")||lower.equals("instagram")||lower.equals("camera")||lower.equals("calculator")||lower.equals("google")||lower.equals("gemini")||lower.equals("chatgpt")||lower.equals("chrome")||lower.equals("கூகுள்")||lower.equals("ஜெமினி")||lower.equals("சாட்ஜிபிடி"))return new BuddyCommand(Kind.OPEN_APP,text);
        BuddyCommand spoken=SpokenCommands.parse(text);
        if(spoken!=null)return spoken;
        Matcher open=Pattern.compile("^(?:open|launch|start|திற)\\s+(.+)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text);
        if(open.matches() && open.group(1).trim().length()<=80)
            return new BuddyCommand(Kind.OPEN_APP,open.group(1).trim().replaceAll("[?!.]+$",""));
        Matcher suffix=Pattern.compile("^(.+?)\\s+(?:open(?:\\s+(?:pannu|pannunga|பண்ணு|பண்ணுங்க))?|திற|திறக்கவும்|ஓபன்(?:\\s+பண்ணு)?|ஓபன்\\s+பண்ணுங்க)[?!.]*$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text);
        if(suffix.matches() && suffix.group(1).trim().length()<=80)
            return new BuddyCommand(Kind.OPEN_APP,suffix.group(1).trim());
        return new BuddyCommand(Kind.CHAT,text);
    }
}

