package com.vijay.joyride;
import java.time.*;
import java.util.regex.*;
/** Only future, one-shot explicit schedule commands. */
final class ScheduledCommand {
    private static final Pattern P=Pattern.compile("^schedule (?:whatsapp )?message to (.{1,80}?) saying (.{1,500}?) at (\\d{1,2}):(\\d{2})\\s*(am|pm)?(?: (today|tomorrow))?$",Pattern.CASE_INSENSITIVE);
    final String name,body;final long when;
    ScheduledCommand(String name,String body,long when){this.name=name;this.body=body;this.when=when;}
    static ScheduledCommand parse(String raw,ZonedDateTime now){
        Matcher m=P.matcher(raw.trim());if(!m.matches())return null;
        int h=Integer.parseInt(m.group(3)),min=Integer.parseInt(m.group(4));
        String ap=m.group(5), day=m.group(6);
        if(min>59||h>23||h<0)return null;
        if(ap!=null){if(h<1||h>12)return null;h=h%12+(ap.equalsIgnoreCase("pm")?12:0);}
        ZonedDateTime date=now.toLocalDate().plusDays("tomorrow".equalsIgnoreCase(day)?1:0).atTime(h,min).atZone(now.getZone());
        if(!date.isAfter(now))return null;
        if(AppSafety.sensitiveText(m.group(1))||AppSafety.sensitiveText(m.group(2)))return null;
        return new ScheduledCommand(m.group(1).trim(),m.group(2).trim(),date.toInstant().toEpochMilli());
    }
}
