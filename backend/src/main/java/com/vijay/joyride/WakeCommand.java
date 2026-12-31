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

    // Require a complete launch phrase, not just an app name, nor a general assistant
    // command. Canonical aliases are used only after this explicit verb check.
    private static final String VERB="(?:open(?:\\s+(?:pannu|pannunga|பண்ணு|பண்ணுங்க|பண்ணணும்))?|launch|start|திற(?:க்கவும்)?|ஓபன்(?:\\s+(?:பண்ணு|பண்ணுங்க|பண்ணணும்))?|తెరువు|ఓపెన్ చేయి)";
    private static final Pattern LAUNCH=Pattern.compile("^(?:"+VERB+"\\s+([\\p{L}\\p{M}\\p{N} ._-]{1,80})|([\\p{L}\\p{M}\\p{N} ._-]{1,80}?)\\s+"+VERB+")$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    static String explicitApp(String command){
        if(command==null)return null;
        String text=GeneralVoice.clean(command).replaceAll("[?!.]+$","").trim();
        // Explicit requested YouTube phrase only; not a general go-to alias.
        if(text.equalsIgnoreCase("go to YouTube"))return "YouTube";
        Matcher match=LAUNCH.matcher(text);
        if(!match.matches())return null;
        String label=(match.group(1)==null?match.group(2):match.group(1)).trim();
        if(label.isEmpty()||label.matches("(?iu).*(?:\\b(?:don't|do not|never|not|cancel|stop)\\b|வேண்டாம்|பண்ணாதே|చేయవద్దు).*"))return null;
        if(AppSafety.financial("",label)||AppSafety.sensitiveText(text)||PaymentDraft.looksLikePayment(text))return null;
        // Existing spoken aliases (including Tamil spellings), without the broad
        // parser's arbitrary target or non-launch actions.
        BuddyCommand alias=SpokenCommands.parse(text);
        if(alias!=null&&alias.kind==BuddyCommand.Kind.OPEN_WHATSAPP)return "WhatsApp";
        if(alias!=null&&alias.kind==BuddyCommand.Kind.OPEN_APP)return alias.value;
        return label;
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

