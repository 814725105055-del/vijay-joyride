package com.vijay.joyride;
import java.util.Locale;
import java.util.regex.*;
/** Final transcripts only. Bare English Buddy or explicit Hey + recognized name. */
final class WakeCommand {
    private static final Pattern PREFIX=Pattern.compile("^(?:(?:hey\\s+|ஹே\\s+|ஹேய்\\s+)(?:buddy|படி|பட்டி|படி்)|buddy)(?=$|[\\s,!:.-])[\\s,!:.-]*",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    static String extract(String transcript,boolean armed){
        String s=transcript==null?"":transcript.trim();
        Matcher m=PREFIX.matcher(s);
        if(m.find())return s.substring(m.end()).trim();
        return armed?s:null;
    }
    static boolean launchOnly(BuddyCommand command){
        return command.kind==BuddyCommand.Kind.OPEN_APP||command.kind==BuddyCommand.Kind.OPEN_WHATSAPP||command.kind==BuddyCommand.Kind.GREET;
    }
    static boolean stop(String command){
        if(command==null)return false;
        String s=command.trim().toLowerCase(Locale.ROOT).replaceAll("[?!.]+$","").trim();
        return s.equals("வேண்டாம்")||s.equals("stop")||s.equals("stop listening")||s.equals("cancel")||s.equals("vendam")||s.equals("vendaam");
    }
}
