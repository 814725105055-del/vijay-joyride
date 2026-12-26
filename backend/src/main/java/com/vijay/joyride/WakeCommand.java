package com.vijay.joyride;
import java.util.regex.*;
/** Only a wake prefix or a short, explicitly armed follow-up authorizes an action. */
final class WakeCommand {
    private static final Pattern PREFIX=Pattern.compile("^(?:hey\\s+|ஹே\\s+|ஹேய்\\s+)?(?:buddy|படி|பட்டி|படி்|பட்டி|படி)(?=$|[\\s,!:.-])[\\s,!:.-]*",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    static String extract(String transcript,boolean armed){
        String s=transcript==null?"":transcript.trim();
        Matcher m=PREFIX.matcher(s);
        if(m.find())return s.substring(m.end()).trim();
        return armed?s:null;
    }
}
