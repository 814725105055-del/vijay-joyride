package com.vijay.joyride;

/**
 * Pure policy separating neutral in-flight app launches from protected cutoffs.
 * Fails closed whenever uncertainty exists.
 */
final class LaunchTransitionPolicy {
    enum Outcome { SAFE_SAME, NEUTRAL_TRANSITION, PROTECTED_CUTOFF }

    static final long BASE_PROTECTED_DELAY_MS = 500L;
    static final long MAX_PROTECTED_DELAY_MS = 3000L;

    // Only passive receipt observation; never extends a recognition or action lease.
    static final long PASSIVE_RECEIPT_MS=6000L;
    static boolean receiptExpired(long now,long deadline){return now>=deadline;}
    private LaunchTransitionPolicy() {}

    static boolean expectedReceiptPackage(String pkg,String source,String target) {
        return pkg!=null&&!pkg.isEmpty()&&(pkg.equals(source)||pkg.equals(target));
    }
    static Outcome receiptSnapshot(String source,String target,String first,String last,boolean unsafe) {
        if(unsafe||source==null||source.isEmpty()||target==null||target.isEmpty()||first==null||last==null)
            return Outcome.PROTECTED_CUTOFF;
        if((!first.isEmpty()&&!expectedReceiptPackage(first,source,target))||(!last.isEmpty()&&!expectedReceiptPackage(last,source,target)))
            return Outcome.PROTECTED_CUTOFF;
        if(first.isEmpty()||last.isEmpty()||!first.equals(last))return Outcome.NEUTRAL_TRANSITION;
        return Outcome.SAFE_SAME;
    }

    static Outcome classify(
        boolean hasActiveReceipt,
        boolean activePackageEmpty,
        boolean eventPackageProtected,
        boolean activePackageProtected,
        boolean matchesReceiptOrSource
    ) {
        if (eventPackageProtected) return Outcome.PROTECTED_CUTOFF;
        if (!activePackageProtected && !activePackageEmpty) return Outcome.SAFE_SAME;
        if (activePackageEmpty && hasActiveReceipt && matchesReceiptOrSource) {
            return Outcome.NEUTRAL_TRANSITION;
        }
        return Outcome.PROTECTED_CUTOFF;
    }

    static boolean shouldOverwriteDiagnostic(Outcome outcome) {
        return outcome == Outcome.PROTECTED_CUTOFF;
    }

    static boolean shouldCancelScheduledAlarm(Outcome outcome) {
        return outcome == Outcome.PROTECTED_CUTOFF;
    }

    static long nextProtectedDelayMs(long currentMs) {
        if (currentMs < BASE_PROTECTED_DELAY_MS) return BASE_PROTECTED_DELAY_MS;
        long next = currentMs * 2L;
        return Math.min(MAX_PROTECTED_DELAY_MS, next);
    }
}
