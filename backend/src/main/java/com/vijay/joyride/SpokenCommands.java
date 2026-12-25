package com.vijay.joyride;

import java.util.Locale;
import java.util.regex.*;
/** Anchored common spoken forms, without requiring punctuation or an AI account. */
final class SpokenCommands {
    private static final String OPEN="(?:open(?:\\s+(?:pannu|pannunga|chey|பண்ணு|பண்ணுங்க))?|launch|start|go(?:\\s+to)?|திற(?:க்கவும்)?|ஓபன்(?:\\s+பண்ண(?:ு|ுங்க|ணும்))?|போ(?:ங்க|ணும்)?|போயிடு|தெற|తెరువు|ఓపెన్ చేయి)";
    private static final String[] APPS={"YouTube","WhatsApp","WhatsApp Business","Gmail","Facebook","Instagram","Google","Gemini","ChatGPT","Chrome","Camera","Calculator","Settings","Photos"};
    private static final String[] ALIASES={
        "youtube|you tube|யூடியூப்|யூடியூபு|யூட்யூப்|யூ டியூப்|யூடியூப் பக்கம்|యూట్యూబ్",
        "whatsapp|whats app|வாட்ஸ்அப்|வாட்ஸப்|வாட்ஸாப்|வாட்சப்|వాట్సాప్",
        "whatsapp business|வாட்ஸ்அப் பிசினஸ்","gmail|g mail|ஜிமெயில்|ஜிமெய்ல்|மெயில்|mail",
        "facebook|ஃபேஸ்புக்|பேஸ்புக்|பேஸ்புக்|ఫేస్‌బుక్","instagram|இன்ஸ்டாகிராம்",
        "google|கூகுள்|கூகிள்|గూగుల్","gemini|ஜெமினி|ஜெமினீ|జెమిని",
        "chatgpt|chat gpt|சாட்ஜிபிடி|சாட் ஜிபிடி|சாட்ஜிபிட்டி","chrome|குரோம்",
        "camera|கேமரா","calculator|கால்குலேட்டர்","settings|செட்டிங்ஸ்|செட்டிங்","photos|gallery|போட்டோஸ்|கேலரி"};
    private static BuddyCommand of(BuddyCommand.Kind k,String v){return new BuddyCommand(k,v);}
    static BuddyCommand parse(String raw){
        String text=raw.trim().replaceAll("[?!.]+$","").trim();
        String low=text.toLowerCase(Locale.ROOT);
        if(low.matches("^(?:don't|do not|never|not|வேண்டாம்|பண்ணாதே|చేయవద్దు)(?:\\s.*)?$")||
           low.matches(".*(?:பண்ணாதே|வேண்டாம்|చేయవద్దు)$"))return null;
        for(int i=0;i<ALIASES.length;i++){
            String a="(?:"+ALIASES[i]+")";
            if(low.matches(a)||low.matches(OPEN+"\\s+"+a)||low.matches(a+"\\s+"+OPEN)){
                if(i==1)return of(BuddyCommand.Kind.OPEN_WHATSAPP,"");
                return of(BuddyCommand.Kind.OPEN_APP,APPS[i]);
            }
        }
        Matcher type=Pattern.compile("^(?:type pannu|type|write|dictate|டைப் பண்ணு|டைப் செய்|எழுது)\\s+(.+)$",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(text);
        if(type.matches()&&!type.group(1).startsWith(":")&&type.group(1).length()<=500)return of(BuddyCommand.Kind.UI_TYPE,type.group(1));
        Matcher tail=Pattern.compile("^(.{1,500}?)\\s+(?:டைப் பண்ணு|டைப் செய்|டைப் பண்ணுங்க|type pannu)$",Pattern.CASE_INSENSITIVE).matcher(text);
        if(tail.matches())return of(BuddyCommand.Kind.UI_TYPE,tail.group(1));
        if(low.matches("(?:photo|photos|image|picture|போட்டோ|போட்டோஸ்|படம்|புகைப்படம்)\\s+(?:share|send|அனுப்பு|ஷேர் பண்ணு|செண்ட் பண்ணு|send pannu)")||
           low.matches("(?:share|send|அனுப்பு)\\s+(?:a\\s+)?(?:photo|image|picture|படம்)"))return of(BuddyCommand.Kind.SHARE_PHOTO,"");
        Matcher msg=Pattern.compile("^(?:send\\s+(?:a\\s+)?(?:whatsapp\\s+)?message\\s+to|message)\\s+([^:]{1,70}?)\\s*(?::|\\s+saying\\s+)\\s*(.{1,1000})$",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(text);
        if(msg.matches())return of(BuddyCommand.Kind.NAMED_MESSAGE,msg.group(1).trim()+"\n"+msg.group(2).trim());
        Matcher tamil=Pattern.compile("^(.{1,60}?)(?:க்கு|கு|கிட்ட| kitte| ku)\\s+(.{1,1000}?)\\s*(?:ன்னு|னு|என்று| nu)\\s*(?:ஒரு\\s+)?(?:மெசேஜ்|மெஸேஜ்|message|செய்தி)\\s*(?:போடு|போடுங்க|அனுப்பு|send|podu)$",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(text);
        if(tamil.matches())return of(BuddyCommand.Kind.NAMED_MESSAGE,tamil.group(1).trim()+"\n"+tamil.group(2).trim());
        return null;
    }
}
