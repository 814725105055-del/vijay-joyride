package com.vijay.joyride;

/**
 * Validated opt-in local notification reminder (no autonomous sending, no broad
 * permissions, no secret/financial text). Uses inexact Doze-safe AlarmManager
 * delivery with truthful timing disclosure.
 */
final class LocalReminderSpec {
    static final int MAX_TITLE_LENGTH = 120;
    static final long MIN_LEAD_MS = 60_000L;
    static final long MAX_LEAD_MS = 30L * 24L * 60L * 60L * 1000L;
    static final String TIMING_NOTE =
        "Inexact local notification only (no sending, no exact-alarm permission). Battery saver or Doze may delay delivery.";

    final String title;
    final long triggerAtMs;

    private LocalReminderSpec(String title, long triggerAtMs) {
        this.title = title;
        this.triggerAtMs = triggerAtMs;
    }

    static LocalReminderSpec of(String rawTitle, long minutesFromNow, long nowMs) {
        if (rawTitle == null || rawTitle.trim().isEmpty()) {
            throw new IllegalArgumentException("Enter a short reminder title.");
        }
        String clean = rawTitle.trim().replaceAll("\\s+", " ");
        if (clean.length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("Reminder title must be 120 characters or fewer.");
        }
        if (PrivacyPolicy.credentials(clean) || AppSafety.sensitiveText(clean)
            || PaymentDraft.looksLikePayment(clean) || AppSafety.financial("", clean)) {
            throw new IllegalArgumentException("Credentials, banking, and payment text cannot be used in reminders.");
        }
        if (minutesFromNow < 1 || minutesFromNow > 30L * 24L * 60L) {
            throw new IllegalArgumentException("Choose a delay between 1 minute and 30 days.");
        }
        long leadMs = minutesFromNow * 60_000L;
        if (leadMs < MIN_LEAD_MS || leadMs > MAX_LEAD_MS) {
            throw new IllegalArgumentException("Reminder time out of safe range.");
        }
        return new LocalReminderSpec(clean, nowMs + leadMs);
    }
}
