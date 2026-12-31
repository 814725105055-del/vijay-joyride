package com.vijay.joyride;
public final class BuddyPromptStudioTest {
    static int count;
    static void check(boolean ok){if(!ok)throw new AssertionError("check "+count);count++;}
    static void rejects(int mode,String task){
        try{BuddyPromptStudio.build(mode,task,1);throw new AssertionError("accepted invalid task");}
        catch(IllegalArgumentException expected){count++;}
    }
    public static void main(String[] args){
        for(int i=0;i<4;i++){
            String p=BuddyPromptStudio.build(i,"Design a solar calculator",0);
            check(p.contains("Design a solar calculator"));check(p.contains("Tamil script"));check(PrivacyPolicy.cloudTextAllowed(p));
        }
        for(String lang:new String[]{"Python","Java","C++","JavaScript","Rust","Go","TypeScript","தமிழ்"}){
            String task="Write a small example in "+lang;
            check(BuddyPromptStudio.build(0,task,1).contains(task));
        }
        check(BuddyPromptStudio.build(0,"Ohm law calculator",1).contains("expected results"));
        check(BuddyPromptStudio.build(2,"Workshop intro",1).contains("shot list"));
        check(BuddyPromptStudio.build(3,"Build Buddy",2).contains("Telugu script"));
        check(BuddyPromptStudio.build(1,"Workshop ideas",3).contains("Tanglish"));
        rejects(-1,"task");rejects(4,"task");rejects(0,null);rejects(0,"");rejects(0,"x".repeat(2201));
        rejects(0,"\u2003\t\u3000");
        rejects(0,"send money to someone");rejects(0,"password abc");rejects(0,"contact me at test@example.com");rejects(0,"pay 100 to Ravi");rejects(0,"open GPay");
        System.out.println("Buddy Prompt Studio: "+count+" checks passed");
    }
}
