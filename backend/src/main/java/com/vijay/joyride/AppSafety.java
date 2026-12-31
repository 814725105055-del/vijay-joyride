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
            pkg.startsWith("com.csam.icici") || pkg.startsWith("com.icicibank.") ||
            pkg.startsWith("com.sbi") || pkg.startsWith("com.axis.") ||
            pkg.startsWith("com.snapwork.hdfc") || pkg.startsWith("com.hdfcbank") ||
            pkg.startsWith("com.kotak") || pkg.startsWith("com.canara") ||
            pkg.startsWith("com.bob.") || pkg.startsWith("com.bankofbaroda") ||
            pkg.startsWith("com.pnb.") || pkg.startsWith("com.idfcfirstbank") ||
            pkg.startsWith("com.indusind.") || pkg.startsWith("com.unionbank") ||
            pkg.startsWith("com.yesbank") || pkg.startsWith("com.cred") ||
            pkg.startsWith("com.slice") || pkg.startsWith("com.jupiter") ||
            pkg.startsWith("com.fi.money") || pkg.startsWith("com.amazon.pay") ||
            pkg.startsWith("in.gov.bhim") || pkg.startsWith("com.mipay") ||
            pkg.startsWith("com.samsung.android.spay") ||
            pkg.startsWith("com.mobikwik") || pkg.startsWith("com.freecharge") ||
            pkg.startsWith("com.razorpay") || pkg.startsWith("com.google.android.apps.googlewallet"))) return true;
        return both.matches(".* (bank|banks|banking|netbanking|mobilebanking|internetbanking|upi|wallet|wallets|payment|payments|gpay|paisa|phonepe|paytm|bhim|sbi|hdfc|icici|axisbank|kotak|canara|idfc|pnb|indusind|iob|bob|yono|cred|mobikwik|paypal|payzapp|freecharge|zerodha|groww|trading|brokerage|finance|fintech|paytmupi|bhimupi|jupiter|fi money) .*")
            || l.contains("googlepay") || l.contains("google pay") || l.contains("amazon pay") || l.contains("net banking")
            || l.contains("வங்கி") || l.contains("ஜிபே") || l.contains("போன்பே") || l.contains("பேடிஎம்")
            || l.contains("யுபிஐ") || l.contains("బ్యాంక్") || l.contains("చెల్లింపు") || l.contains("జీపే")
            || l.contains("ఫోన్ పే") || l.contains("పేటీఎం") || l.contains("యూపీఐ");
    }
    static boolean sensitiveText(String s) {
        String t=" "+norm(s)+" ";
        if(t.trim().matches("pay|payment|transfer|banking|netbanking|upi|wallet"))return true;
        for(String phrase:new String[]{"net banking","netbanking","internet banking","mobile banking","upi pin","enter upi","upi id","upi payment","bhim upi","pay with upi","scan and pay","bank account","pay now","proceed to pay","send money","transfer money","bank transfer","payment amount","make payment","confirm payment","payment method","payment details","card number","credit card","debit card","cvv","account balance","enter otp","one time password","beneficiary account","account number","ifsc","bank statement","google pay","phonepe","paytm","gpay","வங்கி","பணம் செலுத்து","பணம் அனுப்பு","யுபிஐ","ஓடிபி","బ్యాంక్","చెల్లింపు","డబ్బు పంపు","యూపీఐ","ఓటీపీ"})
            if(t.contains(" "+phrase+" "))return true;
        return false;
    }
}
