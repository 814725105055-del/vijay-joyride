package com.vijay.joyride;

/**
 * Host tests for mixed Tamil/English/Telugu/Tanglish voice wake, launch allowlist,
 * stop, stale/duplicate tokens, and protected cutoff vs neutral transitions.
 * Text/policy only — NOT acoustic microphone ASR or physical HONOR proof.
 */
public final class BuddyVoicePathTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) {
        // 1. Mixed-script wake + exact launch across English, Tamil, Telugu, Tanglish
        String[][] launches = {
            {"Hey Buddy, YouTube open பண்ணு", "YouTube"},
            {"Buddy open YouTube", "YouTube"},
            {"Buddy WhatsApp open pannu", "WhatsApp"},
            {"ஹே படி கால்குலேட்டர் திற", "Calculator"},
            {"Buddy, YouTube తెరువు", "YouTube"},
            {"Buddy Gmail ஓபன் பண்ணு", "Gmail"}
        };
        for (int i = 0; i < launches.length; i++) {
            String cmd = WakeCommand.extract(launches[i][0], false);
            check(cmd != null, "wake accepted: " + launches[i][0]);
            BuddyToolRouter.ToolCall tc = BuddyToolRouter.classifyCommand(cmd, "vp_" + i, i + 1L, false);
            check(tc.tool == BuddyToolRouter.ToolName.OPEN_APP && tc.argument.equals(launches[i][1]),
                "exact app launch: " + launches[i][0] + " -> " + tc.argument);
        }

        // 2. No-wake negatives
        for (String noWake : new String[]{
            "YouTube open பண்ணு", "open WhatsApp", "YouTube తెరువు", "Hey everybody open YouTube", "Study buddy open Gmail"
        }) {
            check(WakeCommand.extract(noWake, false) == null, "no-wake rejected: " + noWake);
        }

        // 3. Stop variants
        for (String stopUtt : new String[]{
            "Buddy வேண்டாம்", "Hey Buddy stop listening", "Buddy cancel", "Buddy vendam"
        }) {
            String cmd = WakeCommand.extract(stopUtt, false);
            check(BuddyToolRouter.classifyCommand(cmd, "s_" + checks, 99L, false).tool == BuddyToolRouter.ToolName.STOP,
                "stop recognized: " + stopUtt);
        }

        // 4. Stale/mismatched result & protected cutoff vs neutral transition
        BuddyToolRouter.ToolCall active = new BuddyToolRouter.ToolCall("launch_12", 12L, BuddyToolRouter.ToolName.OPEN_APP, "com.google.android.youtube", false, "");
        check(BuddyToolRouter.matchResult(active, "launch_12", 13L, true, "Opened.").nextState == BuddyToolRouter.AssistantState.STOP_PROTECTED,
            "stale launch callback ignored after stop/cutoff");
        check(BuddyToolRouter.matchResult(active, "launch_11", 12L, true, "Opened.").nextState == BuddyToolRouter.AssistantState.ERROR_TIMEOUT,
            "duplicate/mismatched callId ignored");
        check(BuddyToolRouter.matchResult(active, "launch_12", 12L, true, "Opened YouTube.").nextState == BuddyToolRouter.AssistantState.OBSERVED_SUCCESS,
            "observed exact foreground triggers OBSERVED_SUCCESS");

        // 5. Protected cutoff vs neutral transition
        check(LaunchTransitionPolicy.classify(true, true, false, true, true) == LaunchTransitionPolicy.Outcome.NEUTRAL_TRANSITION,
            "neutral transition preserved");
        check(LaunchTransitionPolicy.classify(true, true, true, true, true) == LaunchTransitionPolicy.Outcome.PROTECTED_CUTOFF,
            "protected cutoff overrides receipt");

        System.out.println("BuddyVoicePathTest: " + checks + " checks passed (text/policy, NOT acoustic ASR)");
    }
}
