package com.vijay.joyride;

import java.util.Locale;

/** Local deny rules; no financial screen or package information is transmitted. */
final class AppSafety {
    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+"," ").trim();
    }
    static boolean financial(String pkg,String label) {
        String p=norm(pkg), l=norm(label), both=" "+p+" "+l+" ";
        if(pkg != null && (pkg.startsWith("com.google.android.apps.nbu.paisa") ||
            pkg.startsWith("com.google.android.apps.wallet") || pkg.startsWith("net.one97.paytm") ||
            pkg.startsWith("com.phonepe") || pkg.startsWith("in.org.npci") ||
            pkg.startsWith("com.csam.icici") || pkg.startsWith("com.sbi") ||
            pkg.startsWith("com.mobikwik") || pkg.startsWith("com.freecharge") ||
            pkg.startsWith("com.razorpay") || pkg.startsWith("com.google.android.apps.googlewallet"))) return true;
        return both.matches(".* (bank|banks|banking|netbanking|mobilebanking|internetbanking|upi|wallet|wallets|payment|payments|gpay|paisa|phonepe|paytm|bhim|sbi|hdfc|icici|axisbank|kotak|canara|idfc|pnb|indusind|iob|bob|yono|cred|mobikwik|paypal|payzapp|freecharge|zerodha|groww|trading|brokerage|finance|fintech) .*")
            || l.contains("googlepay") || l.contains("google pay") || l.contains("amazon pay") || l.contains("net banking")
            || l.contains("வங்கி") || l.contains("ஜிபே") || l.contains("போன்பே") || l.contains("பேடிஎம்");
    }
    static boolean sensitiveText(String s) {
        String t=" "+norm(s)+" ";
        if(t.trim().matches("pay|payment|transfer|banking|netbanking|upi|wallet"))return true;
        for(String phrase:new String[]{"net banking","netbanking","internet banking","mobile banking","upi pin","upi id","upi payment","bank account","pay now","send money","transfer money","bank transfer","payment amount","make payment","confirm payment","payment method","payment details","card number","credit card","debit card","cvv","account balance","enter otp","one time password","beneficiary account","account number","ifsc","bank statement","google pay","phonepe","paytm","gpay","வங்கி","பணம் செலுத்து","பணம் அனுப்பு"})
            if(t.contains(" "+phrase+" "))return true;
        return false;
    }
}
