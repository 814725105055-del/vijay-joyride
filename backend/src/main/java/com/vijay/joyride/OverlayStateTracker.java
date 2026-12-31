package com.vijay.joyride;

/**
 * Pure-Java state tracker that separates the TTS speaking indicator from the
 * overlay's observed result label, semantic state, verified check badge, and
 * ongoing result pulse/motion (fixes the B22 CI defect where TTS onStart
 * overwrote "Opened Sample Notebook." and onDone cancelled result motion).
 */
final class OverlayStateTracker {
    enum VisualMood { IDLE, LISTEN, WORK, HAPPY, SAD, TIRED, READY }

    private VisualMood mood = VisualMood.IDLE;
    private BuddyToolRouter.AssistantState assistantState = BuddyToolRouter.AssistantState.IDLE;
    private String label = "Buddy • tap to talk • drag to move • hold to pause";
    private boolean verifiedBadge;
    private boolean resultMotionActive;
    private long moodStamp;

    // Independent TTS speaking indicator state (never overwrites result state/label/motion).
    private long ttsGeneration;
    private String activeUtteranceId;
    private boolean ttsSpeaking;
    private float ttsAudioLevel;

    synchronized VisualMood mood() { return mood; }
    synchronized BuddyToolRouter.AssistantState assistantState() { return assistantState; }
    synchronized String label() { return label; }
    synchronized boolean verifiedBadge() { return verifiedBadge; }
    synchronized boolean resultMotionActive() { return resultMotionActive; }
    synchronized long moodStamp() { return moodStamp; }
    synchronized long ttsGeneration() { return ttsGeneration; }
    synchronized String activeUtteranceId() { return activeUtteranceId; }
    synchronized boolean ttsSpeaking() { return ttsSpeaking; }
    synchronized float ttsAudioLevel() { return ttsAudioLevel; }

    /** Show an explicit non-TTS state (e.g. WORK, OBSERVED_SUCCESS, ERROR_TIMEOUT, IDLE). */
    synchronized long showState(
        VisualMood nextMood,
        BuddyToolRouter.AssistantState nextState,
        String nextLabel,
        boolean motionActive,
        boolean verified
    ) {
        mood = nextMood;
        assistantState = nextState;
        label = (nextLabel == null || nextLabel.isEmpty()) ? "Buddy" : nextLabel;
        resultMotionActive = motionActive;
        verifiedBadge = verified;
        return ++moodStamp;
    }

    /** Timed result expiry resets back to IDLE only if no newer state replaced it. */
    synchronized boolean onResultExpired(long stamp, String idleLabel, boolean hasPendingAction) {
        if (stamp != moodStamp) return false;
        mood = hasPendingAction ? VisualMood.READY : VisualMood.IDLE;
        assistantState = hasPendingAction
            ? BuddyToolRouter.AssistantState.ACTION_REQUESTED
            : BuddyToolRouter.AssistantState.IDLE;
        label = idleLabel;
        resultMotionActive = false;
        verifiedBadge = false;
        ++moodStamp;
        return true;
    }

    /** Register one new outbound TTS utterance with a monotonic generation token. */
    synchronized String beginTtsUtterance() {
        long gen = ++ttsGeneration;
        activeUtteranceId = "buddy-action-" + gen;
        return activeUtteranceId;
    }

    synchronized boolean isActiveUtterance(String utteranceId) {
        return utteranceId != null && utteranceId.equals(activeUtteranceId);
    }

    /**
     * Matching TTS onStart callback: toggles ONLY the independent speaking
     * indicator and audio level. Preserves result label, verified badge,
     * semantic state, and ongoing result motion!
     */
    synchronized boolean onTtsStart(String utteranceId, boolean safeAllowed) {
        if (!safeAllowed || !isActiveUtterance(utteranceId)) return false;
        ttsSpeaking = true;
        ttsAudioLevel = 0.6f;
        return true;
    }

    /**
     * Matching TTS terminal callback (onDone/onStop/onError): clears ONLY the
     * TTS indicator and active utterance token. Preserves result label,
     * verified badge, semantic state, and ongoing result motion!
     */
    synchronized boolean onTtsFinish(String utteranceId) {
        if (!isActiveUtterance(utteranceId)) return false;
        ttsSpeaking = false;
        ttsAudioLevel = 0f;
        activeUtteranceId = null;
        return true;
    }

    /** Cancel pending/active TTS without touching the observed result state. */
    synchronized void invalidateTtsOnly() {
        ++ttsGeneration;
        activeUtteranceId = null;
        ttsSpeaking = false;
        ttsAudioLevel = 0f;
    }

    /** New accepted wake invalidates old pending speech and transitions to LISTENING. */
    synchronized long onWakeAccepted(String listeningLabel) {
        invalidateTtsOnly();
        return showState(
            VisualMood.LISTEN,
            BuddyToolRouter.AssistantState.LISTENING,
            listeningLabel,
            true,
            false
        );
    }

    /** Stop or protected screen immediately clears TTS, motion, badge, and state. */
    synchronized void onStopOrProtected() {
        invalidateTtsOnly();
        ++moodStamp;
        mood = VisualMood.IDLE;
        assistantState = BuddyToolRouter.AssistantState.STOP_PROTECTED;
        verifiedBadge = false;
        resultMotionActive = false;
    }
}
