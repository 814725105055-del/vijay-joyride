package com.vijay.joyride;
public class LocalLessonTest {
    public static void main(String[] args){
        for(String s:new String[]{"Teach: my assistant = Buddy open Gemini","கற்றுக்கொள்: என் உதவி = Buddy open Google","Learn reply: nickname = Vijay","பதில் கற்றுக்கொள்: ஊர் = திருச்சி","Teach: my note = Buddy type: Hello"})if(LocalLesson.parse(s)==null)throw new AssertionError(s);
        for(String s:new String[]{"Teach: Buddy = Buddy open Gemini","Teach: my bank = Buddy open GPay","Teach: my app = Buddy open Paytm","Teach: foo = unknown command","Teach: foo = Teach: bar = Buddy open Google","Learn reply: foo = UPI PIN","Teach: foo = Buddy click: Pay now","Teach: foo = Buddy open bank","Teach: = Buddy open Google","Teach: my app = "})if(LocalLesson.parse(s)!=null)throw new AssertionError(s);
        if(!LocalLesson.key("  HELLO  WORLD! ").equals("hello world"))throw new AssertionError("Normalization");
        System.out.println("PASS: 16 offline lesson tests");
    }
}
