package com.vijay.joyride;
import java.util.Locale;
import java.util.regex.*;
/** Explicit send/read forms; no inferred recipient or message. */
final class VoiceMessage {
    static final Pattern SEND=Pattern.compile("^(?:send\\s+(?:a\\s+)?(?:whatsapp\\s+)?message\\s+to|message)\\s+(.{1,80}?)\\s*(?::\\s*|\\s+saying\\s+)(.{1,500})$",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
    static final Pattern TA=Pattern.compile("^(?:(?:whatsapp|வாட்ஸ்அப்|வாட்ஸாப்)(?:ல|ல்|\\s+ல)?\\s+)?(.{1,80}?)(?:க்கு|கிட்ட|\\s+ku)\\s+(.{1,500}?)\\s+(?:(?:ன்னு|னு|என்று)\\s+)?(?:ஒரு\\s+)?(?:மெசேஜ்|மெஸேஜ்|message|செய்தி)\\s*(?:போடு|போடுங்க|அனுப்பு|send|podu)$",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
    static final Pattern READ=Pattern.compile("^(?:read(?: latest)? message from|what did)\\s+(.{1,80}?)(?:\\s+say)?(?:\\s+on\\s+(whatsapp|instagram))?$",Pattern.CASE_INSENSITIVE);
    static final Pattern TA_READ=Pattern.compile("^(.{1,80}?)\\s+என்ன\\s+மெசேஜ்\\s+(?:போட்டிருக்கான்|போட்டிருக்காங்க|போட்டிருக்கா|அனுப்பியிருக்கான்)(?:\\s+.*)?$");
    static String[] send(String raw){
        Matcher m=SEND.matcher(raw);if(!m.matches()){m=TA.matcher(raw);if(!m.matches())return null;}
        String name=m.group(1).trim(), body=m.group(2).trim();
        if(name.isEmpty()||body.isEmpty()||AppSafety.sensitiveText(name)||AppSafety.sensitiveText(body))return null;
        return new String[]{name,body};
    }
    static String[] read(String raw){
        Matcher m=READ.matcher(raw);if(m.matches())return new String[]{m.group(1).trim(),m.group(2)==null?"":m.group(2).toLowerCase(Locale.ROOT)};
        m=TA_READ.matcher(raw);return m.matches()?new String[]{m.group(1).trim(),""}:null;
    }
    static String normalized(String s){return s==null?"":s.trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);}
}
