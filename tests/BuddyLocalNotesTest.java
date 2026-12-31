package com.vijay.joyride;

public final class BuddyLocalNotesTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }
    private static void rejects(BuddyLocalNotes store, String raw, String label) {
        try {
            store.add(raw, 1000L);
            throw new AssertionError("Expected rejection: " + label);
        } catch (IllegalArgumentException | IllegalStateException expected) {
            checks++;
        }
    }

    public static void main(String[] args) {
        BuddyLocalNotes store = new BuddyLocalNotes();
        BuddyLocalNotes.Note n1 = store.add("  Buy solar   batteries  ", 100L);
        check(n1.text.equals("Buy solar batteries"), "whitespace normalized");
        check(store.size() == 1 && store.list().size() == 1, "note added");
        BuddyLocalNotes.Note n2 = store.add("ஓம் விதி பயிற்சி", 200L);
        check(n2.text.equals("ஓம் விதி பயிற்சி"), "Tamil note stored");
        check(BuddyLocalNotes.encodeLine(store.add("A|B", 300L)).equals("300|A/B"), "encodeLine escapes pipe");

        // Reject blank, oversized, financial, and credential notes
        rejects(store, null, "null note");
        rejects(store, "   ", "blank note");
        rejects(store, "x".repeat(BuddyLocalNotes.MAX_NOTE_LENGTH + 1), "oversized note");
        rejects(store, "my password is secret", "password");
        rejects(store, "OTP 445566", "OTP");
        rejects(store, "pay 500 to Ravi", "payment");
        rejects(store, "bank account 123", "banking");
        rejects(store, "ஓடிபி எண்", "Tamil OTP");
        rejects(store, "ఓటీపీ నంబర్", "Telugu OTP");

        // Delete works explicitly
        check(store.delete(n1.id), "delete existing");
        check(!store.delete(n1.id), "double delete false");

        // Capacity cap
        while (store.size() < BuddyLocalNotes.MAX_NOTES) {
            store.add("Task " + store.size(), 500L);
        }
        rejects(store, "One too many", "cap at 50");

        System.out.println("BuddyLocalNotesTest: " + checks + " checks passed");
    }
}
