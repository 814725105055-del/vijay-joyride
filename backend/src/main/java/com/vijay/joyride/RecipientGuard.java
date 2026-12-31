package com.vijay.joyride;
/** Pure send boundary. Only one verified identity, one composer, one send control, exact body. */
final class RecipientGuard {
    static boolean whatsappIdentity(String observed,String exactName,String e164){
        if(observed==null||exactName==null||e164==null)return false;
        String digits=observed.replaceAll("[^0-9]","");
        return VoiceMessage.normalized(observed).equals(VoiceMessage.normalized(exactName))||
            (observed.matches("[+0-9() .-]+")&&e164.matches("\\+[1-9][0-9]{7,14}")&&digits.equals(e164.substring(1)));
    }
    static boolean maySend(boolean alreadyClicked,int exactHeaders,int totalHeaders,int composers,int sendButtons,String observed,String authorized){
        return !alreadyClicked&&exactHeaders==1&&totalHeaders==1&&composers==1&&sendButtons==1&&authorized!=null&&!authorized.codePoints().allMatch(Character::isWhitespace)&&authorized.equals(observed);
    }
}
