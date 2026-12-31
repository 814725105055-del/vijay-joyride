package com.vijay.joyride;

public final class OverlayStateTrackerTest {
    private static int checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) {
        OverlayStateTracker t = new OverlayStateTracker();

        // 1. Exact B22 CI scenario: WORK -> OBSERVED_SUCCESS -> TTS onStart -> TTS onDone -> expiry
        t.showState(OverlayStateTracker.VisualMood.WORK, BuddyToolRouter.AssistantState.THINKING,
            "Opening Sample Notebook", true, false);
        long resultStamp = t.showState(OverlayStateTracker.VisualMood.HAPPY, BuddyToolRouter.AssistantState.OBSERVED_SUCCESS,
            "Opened Sample Notebook.", true, true);
        check(t.label().equals("Opened Sample Notebook.")
            && t.assistantState() == BuddyToolRouter.AssistantState.OBSERVED_SUCCESS
            && t.verifiedBadge() && t.resultMotionActive() && !t.ttsSpeaking(),
            "observed success state set");

        String utt1 = t.beginTtsUtterance();
        check(t.onTtsStart(utt1, true), "matching TTS onStart accepted");
        check(t.ttsSpeaking() && t.ttsAudioLevel() > 0f, "independent TTS indicator active");
        check(t.label().equals("Opened Sample Notebook.")
            && t.assistantState() == BuddyToolRouter.AssistantState.OBSERVED_SUCCESS
            && t.mood() == OverlayStateTracker.VisualMood.HAPPY
            && t.verifiedBadge() && t.resultMotionActive(),
            "TTS onStart preserves exact result label, state, badge, and motion");

        check(t.onTtsFinish(utt1), "matching TTS onDone accepted");
        check(!t.ttsSpeaking() && t.ttsAudioLevel() == 0f, "TTS onDone clears only TTS indicator");
        check(t.label().equals("Opened Sample Notebook.")
            && t.assistantState() == BuddyToolRouter.AssistantState.OBSERVED_SUCCESS
            && t.verifiedBadge() && t.resultMotionActive(),
            "TTS onDone preserves result label, state, badge, and ongoing motion");

        check(t.onResultExpired(resultStamp, "Buddy • tap to talk", false), "timed result expiry runs");
        check(t.mood() == OverlayStateTracker.VisualMood.IDLE
            && t.assistantState() == BuddyToolRouter.AssistantState.IDLE
            && !t.verifiedBadge() && !t.resultMotionActive()
            && t.label().startsWith("Buddy •"),
            "timed result expiry resets cleanly to idle");

        // 2. Stale / mismatched TTS callbacks are ignored without disturbing current state or active utterance
        long s2 = t.showState(OverlayStateTracker.VisualMood.HAPPY, BuddyToolRouter.AssistantState.OBSERVED_SUCCESS,
            "Opened Sample Notebook Extra.", true, true);
        String utt2 = t.beginTtsUtterance();
        check(!t.onTtsStart(utt1, true), "stale onStart ignored");
        check(!t.ttsSpeaking(), "stale onStart did not activate indicator");
        check(t.onTtsStart(utt2, true), "current onStart accepted");
        check(!t.onTtsFinish(utt1), "stale onFinish ignored");
        check(t.ttsSpeaking() && t.isActiveUtterance(utt2), "stale onFinish preserved current active TTS");
        check(!t.onResultExpired(resultStamp, "idle", false), "stale expiry stamp ignored");
        check(t.moodStamp() == s2 && t.label().equals("Opened Sample Notebook Extra."), "stale expiry preserved result");

        // 3. New accepted wake invalidates old pending speech and transitions to LISTENING
        t.onWakeAccepted("Buddy listening");
        check(!t.ttsSpeaking() && !t.isActiveUtterance(utt2)
            && t.assistantState() == BuddyToolRouter.AssistantState.LISTENING
            && t.label().equals("Buddy listening") && !t.verifiedBadge(),
            "new wake invalidates old speech and switches to listening");
        check(!t.onTtsFinish(utt2), "old TTS finish rejected after new wake");

        // 4. Stop / protected screen immediately clears TTS, motion, badge, and blocks onStart
        String utt3 = t.beginTtsUtterance();
        t.onTtsStart(utt3, true);
        t.onStopOrProtected();
        check(!t.ttsSpeaking() && !t.resultMotionActive() && !t.verifiedBadge()
            && t.assistantState() == BuddyToolRouter.AssistantState.STOP_PROTECTED
            && !t.onTtsStart(utt3, true) && !t.onTtsFinish(utt3),
            "stop/protected clears everything and rejects pending TTS");

        System.out.println("OverlayStateTrackerTest: " + checks + " checks passed");
    }
}
