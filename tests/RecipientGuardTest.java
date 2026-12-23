package com.vijay.joyride;
public class RecipientGuardTest {
    static int count;
    static void ok(boolean b){if(!b)throw new AssertionError("recipient guard "+count);count++;}
    public static void main(String[] args){
        String name="Example Person", number="+919876543210",body="Hi, synthetic test.";
        ok(RecipientGuard.whatsappIdentity("Example Person",name,number));
        ok(RecipientGuard.whatsappIdentity("+91 98765 43210",name,number));
        ok(!RecipientGuard.whatsappIdentity("Not Example Person",name,number));
        ok(!RecipientGuard.whatsappIdentity("Wrong recipient +91 98765 43210",name,number));
        ok(!RecipientGuard.whatsappIdentity("+91 98765 43211",name,number));
        ok(RecipientGuard.maySend(false,1,1,1,1,body,body));
        ok(!RecipientGuard.maySend(true,1,1,1,1,body,body));
        ok(!RecipientGuard.maySend(false,0,1,1,1,body,body));
        ok(!RecipientGuard.maySend(false,1,2,1,1,body,body));
        ok(!RecipientGuard.maySend(false,2,2,1,1,body,body));
        ok(!RecipientGuard.maySend(false,1,1,2,1,body,body));
        ok(!RecipientGuard.maySend(false,1,1,1,2,body,body));
        ok(!RecipientGuard.maySend(false,1,1,1,1,"Hi",body));
        ok(!RecipientGuard.maySend(false,1,1,1,1,"", ""));
        System.out.println(count+" exact-recipient and duplicate-send boundary checks passed");
    }
}
