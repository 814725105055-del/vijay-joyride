package com.vijay.joyride;

import java.util.HashSet;
import java.util.Set;

public final class BuddyToolRouterTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) {
        // 1. Mixed-script explicit ordinary app launch (after wake stripping)
        String ytCmd = WakeCommand.extract("Hey Buddy, YouTube open பண்ணு", false);
        BuddyToolRouter.ToolCall yt = BuddyToolRouter.classifyCommand(ytCmd, "c1", 10L, false);
        check(yt.tool == BuddyToolRouter.ToolName.OPEN_APP && yt.argument.equals("YouTube") && !yt.requiresConfirmation,
            "mixed-script YouTube launch");

        // 2. Wake-only and no-wake rejection
        check(WakeCommand.extract("YouTube open பண்ணு", false) == null, "no-wake rejected");
        BuddyToolRouter.ToolCall wakeOnly = BuddyToolRouter.classifyCommand(WakeCommand.extract("Hey Buddy", false), "c2", 10L, false);
        check(wakeOnly.tool == BuddyToolRouter.ToolName.NONE, "wake-only waits");

        // 3. Stop commands
        check(BuddyToolRouter.classifyCommand(WakeCommand.extract("Buddy வேண்டாம்", false), "c3", 10L, false).tool
            == BuddyToolRouter.ToolName.STOP, "Tamil stop");
        check(BuddyToolRouter.classifyCommand(WakeCommand.extract("Hey Buddy stop listening", false), "c4", 10L, false).tool
            == BuddyToolRouter.ToolName.STOP, "English stop");

        // 4. Financial, payment, credential, and browser targets blocked
        for (String unsafe : new String[]{
            "open GPay", "open HDFC Bank", "open PhonePe", "send money to Ravi",
            "pay 500 to Ravi", "open Chrome", "password 1234", "enter OTP"
        }) {
            BuddyToolRouter.ToolCall tc = BuddyToolRouter.classifyCommand(unsafe, "u_" + checks, 10L, false);
            check(tc.tool == BuddyToolRouter.ToolName.REJECTED_PROTECTED
                || tc.tool == BuddyToolRouter.ToolName.REQUIRES_CONFIRMATION,
                "blocked unsafe: " + unsafe + " -> " + tc.tool);
        }

        // 5. External SEND/DELETE/CALL always require explicit confirmation
        for (String mut : new String[]{"send message to Hari", "delete note 1", "email Vijay hi", "call 1234567890"}) {
            BuddyToolRouter.ToolCall tc = BuddyToolRouter.classifyCommand(mut, "m_" + checks, 10L, false);
            check(tc.tool == BuddyToolRouter.ToolName.REQUIRES_CONFIRMATION && tc.requiresConfirmation,
                "requires confirmation: " + mut);
        }

        // 6. Local skills and opt-in notes
        check(BuddyToolRouter.classifyCommand("calculate 12 * 3", "l1", 10L, false).tool == BuddyToolRouter.ToolName.LOCAL_WORK,
            "local calculate");
        BuddyToolRouter.ToolCall noteOk = BuddyToolRouter.classifyCommand("note: buy batteries", "n1", 10L, false);
        check(noteOk.tool == BuddyToolRouter.ToolName.ADD_NOTE && noteOk.requiresConfirmation, "note requires confirmation");
        check(BuddyToolRouter.classifyCommand("note: my OTP is 123456", "n2", 10L, false).tool
            == BuddyToolRouter.ToolName.REJECTED_PROTECTED, "note rejects OTP");
        check(BuddyToolRouter.classifyCommand("list notes", "n3", 10L, false).tool
            == BuddyToolRouter.ToolName.LIST_NOTES, "list notes");

        // 7. Return home only after authorized completed task
        check(BuddyToolRouter.classifyCommand("return home", "h1", 10L, false).tool
            == BuddyToolRouter.ToolName.REJECTED_UNKNOWN, "return home refused before completed task");
        check(BuddyToolRouter.classifyCommand("return home", "h2", 10L, true).tool
            == BuddyToolRouter.ToolName.RETURN_HOME, "return home allowed after completed task");

        // 8. Unknown free-form commands rejected safely
        check(BuddyToolRouter.classifyCommand("do something crazy", "x1", 10L, false).tool
            == BuddyToolRouter.ToolName.REJECTED_UNKNOWN, "unknown refused");

        // 9. Structured model JSON tool parsing: valid, duplicate ID, stale token, unknown, unsafe
        Set<String> seen = new HashSet<>();
        BuddyToolRouter.ToolCall modelOk = BuddyToolRouter.parseStructuredModelToolCall(
            "{\"id\":\"m1\",\"tool\":\"OPEN_APP\",\"arg\":\"YouTube\"}", 20L, 20L, seen);
        check(modelOk.tool == BuddyToolRouter.ToolName.OPEN_APP && modelOk.requiresConfirmation && modelOk.callId.equals("m1"),
            "valid model OPEN_APP requires review");

        BuddyToolRouter.ToolCall dup = BuddyToolRouter.parseStructuredModelToolCall(
            "{\"id\":\"m1\",\"tool\":\"OPEN_APP\",\"arg\":\"YouTube\"}", 20L, 20L, seen);
        check(dup.tool == BuddyToolRouter.ToolName.NONE, "duplicate callId discarded");

        BuddyToolRouter.ToolCall stale = BuddyToolRouter.parseStructuredModelToolCall(
            "{\"id\":\"m2\",\"tool\":\"OPEN_APP\",\"arg\":\"YouTube\"}", 21L, 20L, seen);
        check(stale.tool == BuddyToolRouter.ToolName.NONE, "stale token discarded");

        BuddyToolRouter.ToolCall shell = BuddyToolRouter.parseStructuredModelToolCall(
            "{\"id\":\"m3\",\"tool\":\"SHELL\",\"arg\":\"rm -rf /\"}", 21L, 21L, seen);
        check(shell.tool == BuddyToolRouter.ToolName.REQUIRES_CONFIRMATION && shell.requiresConfirmation,
            "model SHELL never auto-runs");

        BuddyToolRouter.ToolCall sendMsg = BuddyToolRouter.parseStructuredModelToolCall(
            "{\"id\":\"m4\",\"tool\":\"SEND_MESSAGE\",\"arg\":\"hi\"}", 21L, 21L, seen);
        check(sendMsg.tool == BuddyToolRouter.ToolName.REQUIRES_CONFIRMATION && sendMsg.requiresConfirmation,
            "model SEND_MESSAGE never auto-runs");

        BuddyToolRouter.ToolCall bank = BuddyToolRouter.parseStructuredModelToolCall(
            "{\"id\":\"m5\",\"tool\":\"OPEN_APP\",\"arg\":\"GPay\"}", 21L, 21L, seen);
        check(bank.tool == BuddyToolRouter.ToolName.REJECTED_PROTECTED, "model GPay blocked");

        BuddyToolRouter.ToolCall unknown = BuddyToolRouter.parseStructuredModelToolCall(
            "{\"id\":\"m6\",\"tool\":\"MAGIC\",\"arg\":\"x\"}", 21L, 21L, seen);
        check(unknown.tool == BuddyToolRouter.ToolName.REJECTED_UNKNOWN, "unknown model tool rejected");

        // 10. ToolResult matching (callId + token)
        BuddyToolRouter.ToolCall active = new BuddyToolRouter.ToolCall("launch_7", 7L, BuddyToolRouter.ToolName.OPEN_APP, "com.google.android.youtube", false, "");
        check(BuddyToolRouter.matchResult(active, "launch_7", 7L, true, "Opened YouTube.").nextState
            == BuddyToolRouter.AssistantState.OBSERVED_SUCCESS, "matched observed success");
        check(BuddyToolRouter.matchResult(active, "launch_6", 7L, true, "Opened.").nextState
            == BuddyToolRouter.AssistantState.ERROR_TIMEOUT, "mismatched callId rejected");
        check(BuddyToolRouter.matchResult(active, "launch_7", 8L, true, "Opened.").nextState
            == BuddyToolRouter.AssistantState.STOP_PROTECTED, "stale token result ignored");

        // 11. RMS normalization & animation/battery-saver gating
        check(BuddyToolRouter.normalizeRmsLevel(-5f) == 0f, "rms floor clamp");
        check(BuddyToolRouter.normalizeRmsLevel(20f) == 1f, "rms ceiling clamp");
        check(BuddyToolRouter.normalizeRmsLevel(Float.NaN) == 0f, "rms NaN safe");
        check(BuddyToolRouter.normalizeRmsLevel(4f) == 0.5f, "rms midpoint");
        check(BuddyToolRouter.shouldAnimate(true, false), "animate allowed");
        check(!BuddyToolRouter.shouldAnimate(false, false), "static when animators off");
        check(!BuddyToolRouter.shouldAnimate(true, true), "static in power save");

        System.out.println("BuddyToolRouterTest: " + checks + " checks passed");
    }
}
