package com.vijay.joyride;
import java.time.*;
public class BuddyB17Test {
    static int checks;
    static void ok(boolean condition){checks++;if(!condition)throw new AssertionError("B17 check "+checks+" failed");}
    public static void main(String[] args){
        ok(Tanglish.convert("ஹாய் Vijay").equals("Hi Vijay"));
        ok(Tanglish.convert("வணக்கம்").equals("Vanakkam"));
        ok(Tanglish.convert("Call me Vijay").equals("Call me Vijay"));
        ok(Tanglish.convert("சரி 123").equals("seri 123"));
        ok(Tanglish.convert("தமிழ்").equals("thamizh"));
        ok(RequestedRead.parse("any notifications").count);
        ok(RequestedRead.parse("read messages in Second Year EEE on WhatsApp").name.equals("Second Year EEE"));
        ok(RequestedRead.parse("read messages in Second Year EEE on WhatsApp").app.equals("whatsapp"));
        ok(RequestedRead.parse("hello Hari")==null);
        ok(RequestedRead.parse("don't read notifications")==null);
        ok(RequestedRead.parse("read message from Hari on Instagram").name.equals("Hari"));
        ok(BuddyCommand.parse("search Google for bathroom photos").kind==BuddyCommand.Kind.GOOGLE_SEARCH);
        ok(BuddyCommand.parse("search YouTube for Tamil songs").kind==BuddyCommand.Kind.YOUTUBE_SEARCH);
        ZonedDateTime now=ZonedDateTime.of(2026,12,23,20,0,0,0,ZoneId.of("Asia/Kolkata"));
        ScheduledCommand s=ScheduledCommand.parse("schedule WhatsApp message to Hari saying Hi at 9:30 pm today",now);
        ok(s!=null&&s.name.equals("Hari")&&s.body.equals("Hi"));
        ok(Instant.ofEpochMilli(s.when).atZone(now.getZone()).getHour()==21);
        ok(ScheduledCommand.parse("schedule WhatsApp message to Hari saying Hi at 09:00 today",now)==null);
        ok(ScheduledCommand.parse("schedule message to Hari saying Hi at 09:00 tomorrow",now)!=null);
        ok(ScheduledCommand.parse("schedule message to Hari saying Hi at 25:00 tomorrow",now)==null);
        ok(ScheduledCommand.parse("schedule message to Hari saying Hi at 12:99 tomorrow",now)==null);
        ok(ScheduledCommand.parse("schedule message to Hari saying bank account at 09:00 tomorrow",now)==null);
        System.out.println(checks+" B17 checks passed");
    }
}
