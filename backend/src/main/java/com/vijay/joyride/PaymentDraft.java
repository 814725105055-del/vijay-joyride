package com.vijay.joyride;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local-only review data. No stored contacts, credentials, money movement or payment status. */
final class PaymentDraft {
    final String recipient, upiId, amount;
    private static final String NUM="([0-9]{1,9}(?:[.][0-9]{1,2})?)";
    private static final Pattern EN=Pattern.compile("^(?:buddy[ ,:]+)?(?:pay|send(?: money)?)\\s+(?:₹|rs[.]?\\s*)?"+NUM+"\\s*(?:rupees?\\s*)?to\\s+(.{1,80})$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static final Pattern TA=Pattern.compile("^(?:படி[ ,:]+)?(.{1,80}?)\\s+"+NUM+"\\s*(?:ரூபாய்|ரூபா|ரூ)\\s*(?:அனுப்பு|கொடு|அனுப்புங்க)$");
    private PaymentDraft(String recipient,String upiId,String amount){this.recipient=recipient;this.upiId=upiId;this.amount=amount;}
    static boolean looksLikePayment(String command){
        if(command==null)return false;
        String lower=command.trim().toLowerCase(java.util.Locale.ROOT).replaceFirst("^(?:buddy|படி)[ ,:]+","");
        return lower.startsWith("pay ")||lower.startsWith("send money ")||lower.matches("^send\\s+(?:₹|rs[.]?\\s*)?[0-9].*")||lower.contains("ரூபாய் அனுப்பு")||lower.contains("ரூபா அனுப்பு");
    }
    static PaymentDraft parseCommand(String command){
        if(command==null)return null;
        Matcher en=EN.matcher(command.trim());
        if(en.matches())return validate(en.group(2),"",en.group(1),false);
        Matcher ta=TA.matcher(command.trim());
        if(ta.matches())return validate(ta.group(1),"",ta.group(2),false);
        return null;
    }
    static PaymentDraft validate(String recipient,String upiId,String amount,boolean requireId){
        if(recipient==null||upiId==null||amount==null)return null;
        String name=recipient.trim(),id=upiId.trim(),amt=amount.trim();
        if(name.isEmpty()||name.length()>80||name.matches(".*[\\p{Cntrl}].*")||!amt.matches("[0-9]{1,9}(?:[.][0-9]{1,2})?"))return null;
        try{
            BigDecimal value=new BigDecimal(amt);
            if(value.signum()<=0)return null;
            if(requireId&&!id.matches("[A-Za-z0-9._-]{2,100}@[A-Za-z0-9.-]{2,64}"))return null;
            if(!id.isEmpty()&&!id.matches("[A-Za-z0-9._-]{2,100}@[A-Za-z0-9.-]{2,64}"))return null;
            return new PaymentDraft(name,id,value.setScale(2).toPlainString());
        }catch(NumberFormatException|ArithmeticException ex){return null;}
    }
}
