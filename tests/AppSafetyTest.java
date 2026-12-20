package com.vijay.joyride;
public class AppSafetyTest {
    public static void main(String[] args){
        String[][] deny={{"com.google.android.apps.nbu.paisa.user","GPay"},{"com.phonepe.app","PhonePe"},{"net.one97.paytm","Paytm"},{"com.csam.icici.bank.imobile","iMobile"},{"com.sbi.lotusintouch","YONO"},{"com.example.app","Net Banking"},{"com.google.android.apps.walletnfcrel","Wallet"},{"","Google Pay"},{"","BHIM UPI"},{"","வங்கி"},{"com.example.bank.app","Example"}};
        for(String[] x:deny)if(!AppSafety.financial(x[0],x[1]))throw new AssertionError(x[1]);
        String[][] allow={{"com.whatsapp","WhatsApp"},{"com.facebook.katana","Facebook"},{"com.google.android.youtube","YouTube"},{"com.google.android.gm","Gmail"},{"com.android.settings","Settings"},{"com.google.android.calendar","Calendar"},{"com.google.android.apps.photos","Photos"},{"com.android.chrome","Chrome"}};
        for(String[] x:allow)if(AppSafety.financial(x[0],x[1]))throw new AssertionError(x[1]);
        for(String x:new String[]{"UPI PIN","Enter OTP","Net banking login","Pay now","Bank account","Card number","பணம் செலுத்து"})if(!AppSafety.sensitiveText(x))throw new AssertionError(x);
        for(String x:new String[]{"Hello Vijay","Play music","Search YouTube","Draft email"})if(AppSafety.sensitiveText(x))throw new AssertionError(x);
        System.out.println("PASS: 30 financial safety rules");
    }
}
