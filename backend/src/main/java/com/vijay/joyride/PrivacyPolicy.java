package com.vijay.joyride;
import java.util.Locale;
import java.util.regex.Pattern;
/** Data minimization gates; heuristics are not a complete PII detector. */
final class PrivacyPolicy {
    private static final Pattern CREDENTIAL=Pattern.compile("(?iu)\\b(?:password|passcode|otp|one[ -]time[ -]password|api[ -]?key|access[ -]?token|secret[ -]?key|recovery[ -]?code|verification[ -]?code|cvv|pin[ -]?code)\\b|கடவுச்சொல்|ஓடிபி");
    private static final Pattern EMAIL=Pattern.compile("(?i)[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}");
    private static final Pattern NUMBER=Pattern.compile("(?<!\\d)(?:\\+?\\d[ .()\\-]?){7,}(?!\\d)");
    private static final Pattern SECRET=Pattern.compile("(?i)\\b(?:sk-[a-z0-9_-]{10,}|AIza[a-z0-9_-]{15,}|bearer\\s+[a-z0-9._~+/=-]{8,})");
    static boolean credentials(String text){return text!=null&&(CREDENTIAL.matcher(text).find()||SECRET.matcher(text).find());}
    static boolean cloudTextAllowed(String text){
        return text!=null&&!text.codePoints().allMatch(Character::isWhitespace)&&text.length()<=4000&&!credentials(text)&&!EMAIL.matcher(text).find()&&!NUMBER.matcher(text).find()&&!AppSafety.sensitiveText(text);
    }
    static boolean photoDestination(String pkg){
        return "com.whatsapp".equals(pkg)||"com.whatsapp.w4b".equals(pkg)||"com.instagram.android".equals(pkg);
    }
    static boolean genericShareControl(String label){
        if(label==null)return false;
        String s=label.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+"," ").trim();
        return s.matches(".*(?:^| )(?:send|share|forward|publish|post|submit|upload|அனுப்பு|பகிர்|பதிவிடு)(?: |$).*");
    }
}
