package com.vijay.joyride;
import java.net.URI;
import java.util.Locale;
import java.util.regex.*;
/** Independent of contact names. Narrow grammars preserve exact recipient and payload. */
final class GeneralVoice {
    private static final Pattern PREFIX=Pattern.compile("^(?:(?:please|mapla|mappillai|மாப்ள|மாப்பிள்ளை)[,\\s]+)+",Pattern.CASE_INSENSITIVE);
    private static final Pattern LINK=Pattern.compile("^(?:share|send) (?:the )?link (https://[^\\s]+) to (.{1,100}?) (?:on|via) (whatsapp|instagram)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern IG_SEARCH=Pattern.compile("^(?:search instagram for|instagram search)\\s+@?([a-zA-Z0-9._]{1,30})$",Pattern.CASE_INSENSITIVE);
    private static final Pattern LOGIN=Pattern.compile("^(?:sign in to|log in to|login to)\\s+([\\p{L}\\p{N} ._-]{1,80})$",Pattern.CASE_INSENSITIVE);
    static String clean(String s){return PREFIX.matcher(s==null?"":s.trim()).replaceFirst("").trim();}
    static String[] link(String raw){
        Matcher m=LINK.matcher(raw);if(!m.matches())return null;
        String link=m.group(1),recipient=m.group(2).trim(),app=m.group(3).toLowerCase(Locale.ROOT);
        try{
            URI u=new URI(link);
            if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getRawUserInfo()!=null||u.getPort()!=-1||link.length()>500||AppSafety.financial("",u.getHost())||AppSafety.sensitiveText(link))return null;
        }catch(Exception e){return null;}
        if(recipient.isEmpty()||AppSafety.financial("",recipient)||AppSafety.sensitiveText(recipient))return null;
        if(app.equals("instagram")){recipient=recipient.replaceFirst("^@","");if(!recipient.matches("[A-Za-z0-9._]{1,30}"))return null;}
        return new String[]{app,recipient,link};
    }
    static String instagramSearch(String raw){Matcher m=IG_SEARCH.matcher(raw);return m.matches()?m.group(1):null;}
    static String login(String raw){Matcher m=LOGIN.matcher(raw);return m.matches()?m.group(1).trim():null;}
}
