package com.vijay.joyride;

import java.util.Locale;
import java.text.Normalizer;

/** Exact-match user lessons, no cloud/model training and no recursive commands. */
final class LocalLesson {
    final String phrase, answer;
    final boolean reply;
    LocalLesson(String phrase,String answer,boolean reply){this.phrase=phrase;this.answer=answer;this.reply=reply;}
    static String key(String phrase){
        return Normalizer.normalize(phrase,Normalizer.Form.NFC).trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ").replaceAll("[?!.]+$","");
    }
    static LocalLesson parse(String input){
        String text=input.trim();
        String lower=text.toLowerCase(Locale.ROOT);
        boolean reply=lower.startsWith("learn reply:")||lower.startsWith("பதில் கற்றுக்கொள்:");
        boolean command=lower.startsWith("teach:")||lower.startsWith("கற்றுக்கொள்:");
        if(!reply&&!command)return null;
        int colon=text.indexOf(':');
        int equals=text.indexOf('=',colon+1);
        if(equals<0)return null;
        String phrase=text.substring(colon+1,equals).trim(), answer=text.substring(equals+1).trim();
        if(phrase.isEmpty()||phrase.length()>80||answer.isEmpty()||answer.length()>500)return null;
        if(AppSafety.sensitiveText(phrase)||AppSafety.financial("",phrase)||AppSafety.sensitiveText(answer)||AppSafety.financial("",answer))return null;
        if(BuddyCommand.parse(phrase).kind!=BuddyCommand.Kind.CHAT)return null; // don't override defaults
        if(!reply&&BuddyCommand.parse(answer).kind==BuddyCommand.Kind.CHAT)return null;
        String k=key(phrase);
        if(k.startsWith("teach:")||k.startsWith("learn reply:")||k.startsWith("கற்றுக்கொள்:")||k.startsWith("பதில் கற்றுக்கொள்:"))return null;
        return new LocalLesson(phrase,answer,reply);
    }
}
