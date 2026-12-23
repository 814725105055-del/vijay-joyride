package com.vijay.joyride;
public class PaymentDraftTest {
    public static void main(String[] args){
        PaymentDraft d=PaymentDraft.parseCommand("Buddy pay 500 to Sudarshan");
        if(d==null||!d.amount.equals("500.00")||!d.recipient.equals("Sudarshan")||!d.upiId.isEmpty())throw new AssertionError("English draft");
        d=PaymentDraft.parseCommand("சுதர்சனுக்கு 500 ரூபாய் அனுப்பு");
        if(d==null||!d.amount.equals("500.00"))throw new AssertionError("Tamil draft");
        if(PaymentDraft.validate("Test","person@example","12.50",true)==null)throw new AssertionError("valid draft");
        for(String a:new String[]{"0","-5","1.001","1e4","1,000","NaN","9999999999"})if(PaymentDraft.validate("Test","person@example",a,true)!=null)throw new AssertionError(a);
        for(String id:new String[]{"","wrong","person@example?am=500","user name@bank","test@","upi://pay?pa=test@bank"})if(PaymentDraft.validate("Test",id,"100",true)!=null)throw new AssertionError(id);
        if(PaymentDraft.parseCommand("don't pay 500 to Sudarshan")!=null)throw new AssertionError("negative command");
        if(PaymentDraft.parseCommand("open GPay")!=null)throw new AssertionError("finance guard");
        if(!PaymentDraft.looksLikePayment("Buddy pay 0 to Sudarshan"))throw new AssertionError("invalid payment remains local");
        System.out.println("PASS: 19 payment draft validation checks (no transaction)");
    }
}
