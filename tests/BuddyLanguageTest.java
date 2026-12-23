package com.vijay.joyride;
public class BuddyLanguageTest {
    public static void main(String[] args) {
        String[] labels={"ta-IN","en-IN","te-IN","ta-IN"};
        for(int i=0;i<4;i++){
            if(!labels[i].equals(BuddyLanguage.recognize(i))) throw new AssertionError("locale "+i);
            if(BuddyLanguage.greeting(i).isBlank()||BuddyLanguage.working(i).isBlank()) throw new AssertionError("reply "+i);
        }
        if(!"en-IN".equals(BuddyLanguage.voice(3))||BuddyLanguage.safe(-1)!=0||BuddyLanguage.safe(4)!=0) throw new AssertionError("fallback");
        System.out.println("PASS: four language profiles and fallback");
    }
}
