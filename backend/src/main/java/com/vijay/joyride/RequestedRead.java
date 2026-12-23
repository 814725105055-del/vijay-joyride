package com.vijay.joyride;
import java.util.Locale;
import java.util.regex.*;
/** Only explicit read/check requests enter notification inspection. */
final class RequestedRead {
    static final Pattern GROUP=Pattern.compile("^(?:read|check) (?:latest )?(?:messages? (?:in|from)|group) (.{1,100}?)(?: on (whatsapp|instagram))?$",Pattern.CASE_INSENSITIVE);
    static final Pattern CHAT=Pattern.compile("^(.{1,100}?)\\s*(?:ல|ல்|la)\\s+(?:ஏதாச்சும்|ஏதாவது|any)?\\s*(?:மெசேஜ்|message|செய்தி)\\s+.*(?:பாரு|படி|சொல்லு|check)$",Pattern.CASE_INSENSITIVE);
    static final Pattern COUNT=Pattern.compile("^(?:any notifications|check notifications|read notifications|notifications வந்திருக்கா|நோட்டிபிகேஷன் வந்திருக்கா|என்ன நோட்டிபிகேஷன்)(?:\\s*[?.!])?$",Pattern.CASE_INSENSITIVE);
    final String name,app;final boolean count;
    RequestedRead(String n,String a,boolean count){name=n;app=a;this.count=count;}
    static RequestedRead parse(String raw){
        String text=raw.trim();if(COUNT.matcher(text).matches())return new RequestedRead("","",true);
        Matcher g=GROUP.matcher(text);
        if(g.matches())return new RequestedRead(g.group(1).trim(),g.group(2)==null?"":g.group(2).toLowerCase(Locale.ROOT),false);
        g=CHAT.matcher(text);if(g.matches())return new RequestedRead(g.group(1).trim(),"whatsapp",false);
        String[] r=VoiceMessage.read(text);return r==null?null:new RequestedRead(r[0],r[1],false);
    }
    static String normalize(String input){return VoiceMessage.normalized(input).replaceAll("[^\\p{L}\\p{M}\\p{N}]+"," ").trim();}
}
