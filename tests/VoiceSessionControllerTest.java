package com.vijay.joyride;

public final class VoiceSessionControllerTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) {
        VoiceSessionController vc = new VoiceSessionController();
        vc.startSession();
        check(vc.state() == VoiceSessionController.State.READY, "session ready");

        // 1. Single mic owner / serial turns
        long t1 = vc.beginTurn(true, true, false);
        check(t1 > 0 && vc.micOwned() && vc.turnInFlight(), "turn 1 started");
        check(vc.beginTurn(true, true, false) == -1L, "duplicate concurrent turn blocked");

        // Stale final result rejected
        check(!vc.onFinalResult(t1 - 1), "stale final rejected");
        check(vc.onFinalResult(t1), "matching final accepted");
        check(!vc.onFinalResult(t1), "duplicate final rejected");
        check(!vc.micOwned() && !vc.turnInFlight(), "mic released after final");

        // 2. Half-duplex own-TTS pause & resume
        long t2 = vc.beginTurn(true, true, false);
        check(t2 > 0, "turn 2 started");
        long ttsTok = vc.onTtsStarted();
        check(vc.ttsActive() && !vc.micOwned() && !vc.turnInFlight(), "TTS paused mic immediately");
        check(vc.beginTurn(true, true, false) == -1L, "mic refused during own TTS");
        check(!vc.onFinalResult(t2), "stale speech callback dropped during TTS");
        check(!vc.onTtsFinished(ttsTok - 1, true, true), "stale TTS finished rejected");
        check(!vc.onTtsFinished(ttsTok, false, true), "unsafe window prevents resume after TTS");
        check(vc.state() == VoiceSessionController.State.PAUSED_PROTECTED, "stays protected");
        vc.resumeFromSafeWindow(true, true);
        check(vc.state() == VoiceSessionController.State.READY, "resumes cleanly on safe window");

        // 3. NO_MATCH / TIMEOUT returns cleanly to READY
        long t3 = vc.beginTurn(true, true, false);
        VoiceSessionController.Decision nm = vc.onError(t3, VoiceSessionController.ErrorKind.NO_MATCH_OR_TIMEOUT);
        check(nm.accept && !nm.destroyRecognizer && !nm.stopService && nm.nextState == VoiceSessionController.State.READY,
            "no-match returns READY");

        // 4. Bounded BUSY backoff -> advance on 3rd error
        long b1 = vc.beginTurn(true, true, false);
        VoiceSessionController.Decision bd1 = vc.onError(b1, VoiceSessionController.ErrorKind.BUSY);
        long b2 = vc.beginTurn(true, true, false);
        VoiceSessionController.Decision bd2 = vc.onError(b2, VoiceSessionController.ErrorKind.BUSY);
        long b3 = vc.beginTurn(true, true, false);
        VoiceSessionController.Decision bd3 = vc.onError(b3, VoiceSessionController.ErrorKind.BUSY);
        check(bd1.retryDelayMs == 800L && bd1.destroyRecognizer && !bd1.advanceFallback, "busy backoff 1");
        check(bd2.retryDelayMs == 1600L && !bd2.advanceFallback, "busy backoff 2");
        check(bd3.retryDelayMs == 3200L && bd3.advanceFallback, "busy backoff 3 advances fallback");

        // 5. Bounded NETWORK backoff
        long n1 = vc.beginTurn(true, true, false);
        VoiceSessionController.Decision nd1 = vc.onError(n1, VoiceSessionController.ErrorKind.NETWORK);
        long n2 = vc.beginTurn(true, true, false);
        VoiceSessionController.Decision nd2 = vc.onError(n2, VoiceSessionController.ErrorKind.NETWORK);
        check(nd1.retryDelayMs == 1000L && nd2.retryDelayMs == 2000L && nd1.destroyRecognizer, "network backoff");

        // 6. LANGUAGE_UNAVAILABLE advances fallback
        long l1 = vc.beginTurn(true, true, false);
        VoiceSessionController.Decision ld = vc.onError(l1, VoiceSessionController.ErrorKind.LANGUAGE_UNAVAILABLE);
        check(ld.advanceFallback && ld.destroyRecognizer, "language unavailable advances");

        // 7. Protected window / lock rejects turn
        check(vc.beginTurn(false, true, false) == -1L && vc.state() == VoiceSessionController.State.PAUSED_PROTECTED,
            "protected window pauses");
        vc.resumeFromSafeWindow(true, true);

        // 8. Manual pause rejects turn
        check(vc.beginTurn(true, true, true) == -1L, "manual pause blocks turn");

        long beforeManual=vc.beginTurn(true,true,false);
        check(beforeManual>0&&vc.micOwned(), "background turn before manual handoff");
        vc.cancelTurnForManual();
        check(!vc.micOwned()&&!vc.turnInFlight(), "manual handoff releases background lease");
        check(!vc.onFinalResult(beforeManual), "manual handoff invalidates old recognizer callback");
        check(vc.beginTurn(true,true,true)==-1L, "manual owner blocks background restart");
        long afterManual=vc.beginTurn(true,true,false);
        check(afterManual>beforeManual&&vc.onFinalResult(afterManual), "fresh background turn after manual release");

        // 9. PERMISSION_OR_SERVICE_ABSENT stops cleanly with actionable message
        long p1 = vc.beginTurn(true, true, false);
        VoiceSessionController.Decision pd = vc.onError(p1, VoiceSessionController.ErrorKind.PERMISSION_OR_SERVICE_ABSENT);
        check(pd.stopService && vc.state() == VoiceSessionController.State.STOPPED && !pd.userMessage.isEmpty(),
            "permission error stops with actionable message");
        check(vc.beginTurn(true, true, false) == -1L, "stopped session never restarts turn");

        // 10. Bounded delay helper ceiling
        check(VoiceSessionController.boundedDelay(1000L, 6000L, 10) == 6000L, "backoff capped");

        System.out.println("VoiceSessionControllerTest: " + checks + " checks passed");
    }
}
