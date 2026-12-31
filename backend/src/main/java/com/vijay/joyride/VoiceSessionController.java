package com.vijay.joyride;

/**
 * Pure-Java single-mic-owner voice session controller.
 * Enforces serial half-duplex turns: awaits terminal onResults/onError before
 * starting a new turn, pauses mic while own TTS speaks, cancels immediately on
 * Stop or protected window, rejects stale/duplicate tokens, and computes bounded
 * backoff for busy/network errors. Zero Android dependencies.
 */
final class VoiceSessionController {
    enum State {
        IDLE,
        READY,
        LISTENING,
        COMMAND_ACCEPTED,
        EXECUTING,
        SPEAKING,
        PAUSED_TTS,
        PAUSED_PROTECTED,
        ERROR_BACKOFF,
        STOPPED
    }

    enum ErrorKind {
        NO_MATCH_OR_TIMEOUT,
        BUSY,
        NETWORK,
        LANGUAGE_UNAVAILABLE,
        PERMISSION_OR_SERVICE_ABSENT,
        OTHER
    }

    static final class Decision {
        final boolean accept;
        final boolean destroyRecognizer;
        final boolean stopService;
        final boolean advanceFallback;
        final long retryDelayMs;
        final State nextState;
        final String userMessage;

        Decision(boolean accept, boolean destroyRecognizer, boolean stopService, boolean advanceFallback,
                 long retryDelayMs, State nextState, String userMessage) {
            this.accept = accept;
            this.destroyRecognizer = destroyRecognizer;
            this.stopService = stopService;
            this.advanceFallback = advanceFallback;
            this.retryDelayMs = retryDelayMs;
            this.nextState = nextState;
            this.userMessage = userMessage;
        }
    }

    static final long NO_MATCH_DELAY_MS = 200L;
    static final long BUSY_BASE_MS = 800L;
    static final long BUSY_MAX_MS = 5000L;
    static final long NETWORK_BASE_MS = 1000L;
    static final long NETWORK_MAX_MS = 6000L;
    static final long OTHER_BASE_MS = 500L;
    static final long OTHER_MAX_MS = 3000L;
    static final int MAX_CONSECUTIVE_ERRORS = 3;

    private State state = State.IDLE;
    private long generation;
    private long activeTurnToken = -1L;
    private boolean turnInFlight;
    private boolean micOwned;
    private boolean ttsActive;
    private int consecutiveErrors;

    State state() { return state; }
    long generation() { return generation; }
    boolean turnInFlight() { return turnInFlight; }
    boolean micOwned() { return micOwned; }
    boolean ttsActive() { return ttsActive; }
    int consecutiveErrors() { return consecutiveErrors; }

    /** Begin one awake/unlocked safe session. */
    synchronized long startSession() {
        ttsActive = false;
        turnInFlight = false;
        micOwned = false;
        consecutiveErrors = 0;
        activeTurnToken = -1L;
        state = State.READY;
        return ++generation;
    }

    /**
     * Request ownership of the single microphone turn.
     * Refuses while a prior turn has not terminated, while own TTS is speaking,
     * when protected/locked/stopped, or during manual pause.
     */
    synchronized long beginTurn(boolean safeWindow, boolean unlockedAndAwake, boolean manualPause) {
        if (state == State.STOPPED || state == State.PAUSED_TTS || ttsActive || manualPause) return -1L;
        if (!safeWindow || !unlockedAndAwake) {
            pauseForProtectedWindow();
            return -1L;
        }
        if (turnInFlight || micOwned) return -1L; // enforce serial single mic owner
        activeTurnToken = ++generation;
        turnInFlight = true;
        micOwned = true;
        state = State.LISTENING;
        return activeTurnToken;
    }

    /** Terminal success callback; stale/duplicate tokens are rejected. */
    synchronized boolean onFinalResult(long token) {
        if (state == State.STOPPED || !turnInFlight || token != activeTurnToken) return false;
        turnInFlight = false;
        micOwned = false;
        consecutiveErrors = 0;
        activeTurnToken = -1L;
        state = State.COMMAND_ACCEPTED;
        return true;
    }

    /** Transition into actual tool execution after wake/allowlist check. */
    synchronized void markExecuting() {
        if (state != State.STOPPED && state != State.PAUSED_PROTECTED) state = State.EXECUTING;
    }

    /** Terminal error callback with bounded backoff and stale-token rejection. */
    synchronized Decision onError(long token, ErrorKind kind) {
        if (state == State.STOPPED || !turnInFlight || token != activeTurnToken) {
            return new Decision(false, false, false, false, 0L, state, "Stale error ignored.");
        }
        turnInFlight = false;
        micOwned = false;
        activeTurnToken = -1L;
        if (kind == ErrorKind.PERMISSION_OR_SERVICE_ABSENT) {
            state = State.STOPPED;
            return new Decision(true, true, true, false, 0L, state,
                "Microphone permission or speech service unavailable. Open Settings or type commands manually.");
        }
        if (kind == ErrorKind.LANGUAGE_UNAVAILABLE) {
            consecutiveErrors = 0;
            state = State.ERROR_BACKOFF;
            return new Decision(true, true, false, true, 250L, state,
                "Selected speech language unavailable; falling back to supported profile.");
        }
        if (kind == ErrorKind.NO_MATCH_OR_TIMEOUT) {
            consecutiveErrors = 0;
            state = State.READY;
            return new Decision(true, false, false, false, NO_MATCH_DELAY_MS, state, "No speech match; ready.");
        }
        consecutiveErrors++;
        long delay = switch (kind) {
            case BUSY -> boundedDelay(BUSY_BASE_MS, BUSY_MAX_MS, consecutiveErrors);
            case NETWORK -> boundedDelay(NETWORK_BASE_MS, NETWORK_MAX_MS, consecutiveErrors);
            default -> boundedDelay(OTHER_BASE_MS, OTHER_MAX_MS, consecutiveErrors);
        };
        boolean advance = consecutiveErrors >= MAX_CONSECUTIVE_ERRORS;
        if (advance) consecutiveErrors = 0;
        state = State.ERROR_BACKOFF;
        String msg = switch (kind) {
            case BUSY -> "Speech recognizer busy; retrying safely.";
            case NETWORK -> "Speech network error/disconnected; retrying with backoff.";
            default -> "Speech engine error; resetting recognizer.";
        };
        return new Decision(true, true, false, advance, delay, state, msg);
    }

    /** An explicit manual microphone turn cancels the background recognizer lease. */
    synchronized void cancelTurnForManual() {
        if (state == State.STOPPED || (!turnInFlight && !micOwned)) return;
        ++generation;
        turnInFlight = false;
        micOwned = false;
        activeTurnToken = -1L;
        if (!ttsActive && state != State.PAUSED_PROTECTED) state = State.READY;
    }

    /** Own TTS started: immediately release mic so Buddy never hears itself. */
    synchronized long onTtsStarted() {
        ttsActive = true;
        turnInFlight = false;
        micOwned = false;
        activeTurnToken = -1L;
        if (state != State.STOPPED && state != State.PAUSED_PROTECTED) {
            state = State.PAUSED_TTS;
        }
        return ++generation;
    }

    /** Own TTS terminal callback (onDone/onStop/onError): resume only on fresh safe window. */
    synchronized boolean onTtsFinished(long ttsToken, boolean safeWindow, boolean unlockedAndAwake) {
        if (state == State.STOPPED) return false;
        if (ttsToken != generation) return false; // stale TTS terminal callback
        ttsActive = false;
        if (!safeWindow || !unlockedAndAwake) {
            state = State.PAUSED_PROTECTED;
            return false;
        }
        state = State.READY;
        return true;
    }

    synchronized void pauseForProtectedWindow() {
        ++generation;
        turnInFlight = false;
        micOwned = false;
        ttsActive = false;
        activeTurnToken = -1L;
        if (state != State.STOPPED) state = State.PAUSED_PROTECTED;
    }

    synchronized void resumeFromSafeWindow(boolean safeWindow, boolean unlockedAndAwake) {
        if (state == State.STOPPED || ttsActive) return;
        if (safeWindow && unlockedAndAwake && state == State.PAUSED_PROTECTED) {
            consecutiveErrors = 0;
            state = State.READY;
        }
    }

    synchronized void stop() {
        ++generation;
        turnInFlight = false;
        micOwned = false;
        ttsActive = false;
        activeTurnToken = -1L;
        consecutiveErrors = 0;
        state = State.STOPPED;
    }

    static long boundedDelay(long baseMs, long maxMs, int attempts) {
        int shift = Math.max(0, Math.min(6, attempts - 1));
        long val = baseMs * (1L << shift);
        return Math.min(maxMs, Math.max(baseMs, val));
    }
}
