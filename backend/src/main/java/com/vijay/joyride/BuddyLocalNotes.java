package com.vijay.joyride;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Opt-in, bounded local note store logic (no network, no broad permissions, no background sends).
 * Refuses blank notes, oversized text, and financial/credential content.
 */
final class BuddyLocalNotes {
    static final int MAX_NOTES = 50;
    static final int MAX_NOTE_LENGTH = 240;

    static final class Note {
        final String id;
        final String text;
        final long createdAtMs;
        Note(String id, String text, long createdAtMs) {
            this.id = id;
            this.text = text;
            this.createdAtMs = createdAtMs;
        }
    }

    private final Map<String, Note> notes = new LinkedHashMap<>();
    private int sequence;

    static String validateText(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException("Note cannot be blank.");
        }
        String clean = raw.trim().replaceAll("\\s+", " ");
        if (clean.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("Note must be 240 characters or fewer.");
        }
        if (PrivacyPolicy.credentials(clean) || AppSafety.sensitiveText(clean) || PaymentDraft.looksLikePayment(clean)) {
            throw new IllegalArgumentException("Credentials, OTPs, and banking/payment details cannot be stored in Buddy notes.");
        }
        return clean;
    }

    synchronized Note add(String raw, long nowMs) {
        String clean = validateText(raw);
        if (notes.size() >= MAX_NOTES) {
            throw new IllegalStateException("Local note limit reached (50). Delete a note first.");
        }
        String id = "n" + (++sequence) + "_" + nowMs;
        Note note = new Note(id, clean, nowMs);
        notes.put(id, note);
        return note;
    }

    synchronized void restore(String id, String text, long createdAtMs) {
        if (id == null || id.isEmpty() || notes.size() >= MAX_NOTES) return;
        try {
            String clean = validateText(text);
            notes.put(id, new Note(id, clean, createdAtMs));
        } catch (IllegalArgumentException ignored) {}
    }

    synchronized List<Note> list() {
        return Collections.unmodifiableList(new ArrayList<>(notes.values()));
    }

    synchronized boolean delete(String id) {
        return id != null && notes.remove(id) != null;
    }

    synchronized int size() {
        return notes.size();
    }

    /** Serializes non-sensitive notes into a compact single-line-per-note format for private app prefs. */
    static String encodeLine(Note note) {
        return note.createdAtMs + "|" + note.text.replace("|", "/");
    }
}
