package com.vijay.joyride;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Exact local foreground-only commands; no external, compound, negated or implied playback. */
final class LocalAudioCommand {
    enum Kind { NONE, REJECTED, PLAY, PAUSE, RESUME, STOP }
    private static final Set<String> PLAY=Set.of("play","play audio","play local","play local audio","start audio","start playback","play pannu","paattu podu","pattu podu","பாட்டு போடு","ப்ளே பண்ணு","பாட்டை ஆன் பண்ணு","பாட்டு ஆன் பண்ணு","paattu on pannu","song on pannu");
    private static final Set<String> PAUSE=Set.of("pause","pause audio","pause playback","pause pannu","இடைநிறுத்து","பாஸ் பண்ணு");
    private static final Set<String> RESUME=Set.of("resume","resume audio","resume playback","resume pannu","thodaru","தொடரு","மீண்டும் தொடரு");
    private static final Set<String> STOP=Set.of("stop","stop audio","stop local audio","stop playback","stop music","stop song","stop pannu","niruthu","பாட்டை நிறுத்து","பாட்டு நிறுத்து","நிறுத்து","பாட்டை ஆஃப் பண்ணு","பாட்டு ஆஃப் பண்ணு","paattu off pannu","song off pannu");
    // Anchor to a control-like request, not an incidental media word in ordinary text.
    private static final Pattern MEDIA=Pattern.compile("(?iu)^(?:(?:(?:please|don't|dont|do not|never|not|no|cancel|vendam|vendaam)\\s+)*(?:play|pause|resume|stop|paattu|pattu|niruthu|thodaru)\\b|(?:பாட்டை|பாட்டு|பாடல்|இசை|ப்ளே|பாஸ்|இடைநிறுத்து|நிறுத்து|தொடரு)|start\\s+(?:audio|music|song|playback)\\b|(?:youtube|spotify|music|song|audio)\\b.*\\b(?:play|pause|resume|stop)\\b).*");
    private static final Pattern COMPOUND_LAUNCH=Pattern.compile("(?iu)^(?:open|launch|start|go to)\\b.*\\b(?:and|then|to)\\s+(?:play|pause|resume|stop)\\b.*");
    static Kind parse(String raw){
        if(raw==null)return Kind.NONE;
        String s=WakeCommand.extract(raw.trim(),true);
        if(s==null)return Kind.NONE;
        s=s.trim().replaceAll("[?!.]+$","").replaceAll("\\s+"," ").toLowerCase(Locale.ROOT).trim();
        if(PLAY.contains(s))return Kind.PLAY;
        if(PAUSE.contains(s))return Kind.PAUSE;
        if(RESUME.contains(s))return Kind.RESUME;
        if(STOP.contains(s))return Kind.STOP;
        if(s.equals("stop listening")||s.equals("stop background listening"))return Kind.NONE;
        if(s.startsWith("note:")||s.startsWith("add note:")||s.startsWith("remember:")||s.startsWith("teach:")||s.startsWith("learn reply:")||s.startsWith("கற்றுக்கொள்:")||s.startsWith("பதில் கற்றுக்கொள்:"))return Kind.NONE;
        // Existing explicit UI commands still require their normal one-action review and cursor tap.
        // A media word in the exact target/value must not shadow that established route.
        BuddyCommand existing=BuddyCommand.parse(s);
        if(existing.kind==BuddyCommand.Kind.UI_CLICK||existing.kind==BuddyCommand.Kind.UI_TYPE||existing.kind==BuddyCommand.Kind.UI_SCROLL_DOWN||existing.kind==BuddyCommand.Kind.UI_SCROLL_UP)return Kind.NONE;
        // Preserve ordinary explicit app launches, but never route compound media control to another app.
        if(COMPOUND_LAUNCH.matcher(s).matches())return Kind.REJECTED;
        if(MEDIA.matcher(s).matches())return Kind.REJECTED;
        if(WakeCommand.explicitApp(s)!=null)return Kind.NONE;
        return Kind.NONE;
    }
    private LocalAudioCommand(){}
}
