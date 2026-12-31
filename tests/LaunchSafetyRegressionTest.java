package com.vijay.joyride;

public final class LaunchSafetyRegressionTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) {
        // 1. LaunchTransitionPolicy: neutral launch transition vs protected cutoff
        LaunchTransitionPolicy.Outcome neutral =
            LaunchTransitionPolicy.classify(true, true, false, true, true);
        check(neutral == LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION, "neutral launch transition");
        check(!LaunchTransitionPolicy.shouldOverwriteDiagnostic(neutral), "neutral preserves LAUNCH_REQUESTED");
        check(!LaunchTransitionPolicy.shouldCancelScheduledAlarm(neutral), "neutral preserves scheduled alarm");

        LaunchTransitionPolicy.Outcome protectedEvent =
            LaunchTransitionPolicy.classify(true, true, true, true, true);
        check(protectedEvent == LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF, "protected event overrides receipt");
        check(LaunchTransitionPolicy.shouldOverwriteDiagnostic(protectedEvent), "protected sets diagnostic");
        check(LaunchTransitionPolicy.shouldCancelScheduledAlarm(protectedEvent), "protected cancels scheduled alarm");

        check(LaunchTransitionPolicy.classify(false, true, false, true, true)
            == LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF, "empty root without receipt fails closed");
        check(LaunchTransitionPolicy.classify(true, true, false, true, false)
            == LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF, "mismatched package fails closed");
        check(LaunchTransitionPolicy.classify(true, false, false, true, true)
            == LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF, "non-empty protected root fails closed");
        check(LaunchTransitionPolicy.classify(false, false, false, false, false)
            == LaunchTransitionPolicy.Outcome.SAFE_SAME, "safe window stays safe");

        // Actual cold launch receipt: only passive verification through exact source/target
        // root races, never paper over a protected/credential/lock verdict.
        final String source="org.buddy.fixture.notebookextra", target="com.google.android.youtube";
        check(LaunchTransitionPolicy.PASSIVE_RECEIPT_MS==6000L, "bounded passive cold-start receipt");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,source,"",false)==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION,"source root disappears");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,target,"",false)==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION,"target root disappears");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,"",target,false)==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION,"target first appears");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,source,target,false)==LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION,"refresh changed exact root");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,target,target,false)==LaunchTransitionPolicy.Outcome.SAFE_SAME,"same exact target");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,source,"com.example.bank",false)==LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF,"bank unexpected root");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,"unknown","",false)==LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF,"unknown root followed by absence");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,source,"",true)==LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF,"credential/lock verdict survives blank root");
        check(LaunchTransitionPolicy.receiptSnapshot("",target,"","",false)==LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF,"no source receipt");
        check(LaunchTransitionPolicy.receiptSnapshot(source,target,null,target,false)==LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF,"null package sample");
        check(!LaunchTransitionPolicy.receiptExpired(5999,6000),"receipt valid before deadline");
        check(LaunchTransitionPolicy.receiptExpired(6000,6000),"receipt expires exactly at deadline");
        check(LaunchTransitionPolicy.receiptExpired(6001,6000),"expired receipt never extends");
        // 2. Bounded protected polling backoff
        check(LaunchTransitionPolicy.nextProtectedDelayMs(0) == 500L, "backoff floor");
        check(LaunchTransitionPolicy.nextProtectedDelayMs(500L) == 1000L, "backoff 1");
        check(LaunchTransitionPolicy.nextProtectedDelayMs(1000L) == 2000L, "backoff 2");
        check(LaunchTransitionPolicy.nextProtectedDelayMs(2000L) == 3000L, "backoff cap");
        check(LaunchTransitionPolicy.nextProtectedDelayMs(3000L) == 3000L, "backoff stays capped");

        // 3. Expanded AppSafety financial & locale coverage (synthetic negatives only)
        String[][] denied = {
            {"com.axis.mobile", "Axis Mobile"},
            {"com.snapwork.hdfc", "HDFC Bank"},
            {"com.hdfcbank.payzapp", "PayZapp"},
            {"com.kotak.mobile.banking", "Kotak"},
            {"com.icicibank.mobile", "ICICI"},
            {"com.bankofbaroda.mconnect", "bob World"},
            {"com.idfcfirstbank.optimus", "IDFC"},
            {"com.indusind.mobile", "IndusMobile"},
            {"com.cred.club", "CRED"},
            {"com.slice.pay", "slice"},
            {"com.jupiter.money", "Jupiter"},
            {"com.fi.money", "Fi Money"},
            {"in.gov.bhim", "BHIM"},
            {"com.samsung.android.spay", "Samsung Wallet"},
            {"com.amazon.pay.android", "Amazon Pay"},
            {"com.example.generic", "బ్యాంక్ యాప్"},
            {"com.example.generic", "ఫోన్‌పే"},
            {"com.example.generic", "యూపీఐ"},
            {"com.example.generic", "யுபிஐ ஆப்"}
        };
        for (String[] pair : denied) {
            check(AppSafety.financial(pair[0], pair[1]), "financial deny: " + pair[0] + " / " + pair[1]);
        }

        // 4. Expanded sensitive text phrases
        String[] sensitive = {
            "Scan and pay", "Proceed to pay", "Pay with UPI", "Enter UPI PIN",
            "BHIM UPI", "ஓடிபி உள்ளிடவும்", "யுபிஐ பின்", "డబ్బు పంపు", "ఓటీపీ"
        };
        for (String s : sensitive) {
            check(AppSafety.sensitiveText(s), "sensitive deny: " + s);
        }

        // 5. Ordinary non-financial apps remain permitted
        String[][] allowed = {
            {"com.whatsapp", "WhatsApp"},
            {"com.google.android.youtube", "YouTube"},
            {"com.google.android.gm", "Gmail"},
            {"com.instagram.android", "Instagram"},
            {"com.facebook.katana", "Facebook"},
            {"com.android.chrome", "Chrome"},
            {"com.android.settings", "Settings"},
            {"com.google.android.calculator", "Calculator"},
            {"com.google.android.apps.photos", "Photos"}
        };
        for (String[] pair : allowed) {
            check(!AppSafety.financial(pair[0], pair[1]), "ordinary allow: " + pair[0]);
        }

        System.out.println("LaunchSafetyRegressionTest: " + checks + " checks passed");
    }
}
