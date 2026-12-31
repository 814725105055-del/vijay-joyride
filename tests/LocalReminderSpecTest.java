package com.vijay.joyride;

public final class LocalReminderSpecTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }
    private static void rejects(String title, long mins, String label) {
        try {
            LocalReminderSpec.of(title, mins, 1_000_000L);
            throw new AssertionError("Expected rejection: " + label);
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    public static void main(String[] args) {
        long now = 1_000_000L;
        LocalReminderSpec ok = LocalReminderSpec.of("  Drink   water  ", 5, now);
        check(ok.title.equals("Drink water"), "normalized title");
        check(ok.triggerAtMs == now + 5 * 60_000L, "exact trigger computation");
        check(LocalReminderSpec.TIMING_NOTE.toLowerCase(java.util.Locale.ROOT).contains("inexact"), "truthful timing disclosure");

        LocalReminderSpec ta = LocalReminderSpec.of("தண்ணீர் குடிக்கவும்", 10, now);
        check(ta.title.equals("தண்ணீர் குடிக்கவும்"), "Tamil title");

        rejects(null, 5, "null title");
        rejects("   ", 5, "blank title");
        rejects("x".repeat(121), 5, "too long");
        rejects("Buy tea", 0, "zero minutes");
        rejects("Buy tea", -5, "negative minutes");
        rejects("Buy tea", 30L * 24L * 60L + 1L, "over 30 days");
        rejects("Enter OTP 1234", 5, "OTP blocked");
        rejects("my password", 5, "password blocked");
        rejects("pay 500 to Ravi", 5, "payment blocked");
        rejects("open GPay", 5, "financial app blocked");

        System.out.println("LocalReminderSpecTest: " + checks + " checks passed");
    }
}
