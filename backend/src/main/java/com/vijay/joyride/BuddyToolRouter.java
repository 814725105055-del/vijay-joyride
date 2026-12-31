package com.vijay.joyride;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Structured, deterministic tool routing and assistant UI state model.
 * Adapts the three-layer architecture (mic -> interpreter -> permitted tool)
 * with explicit tool names, matching call IDs, cancellation generation tokens,
 * and strict confirmation boundaries. Zero Android dependencies.
 */
final class BuddyToolRouter {
    enum AssistantState {
        IDLE,
        LISTENING,
        THINKING,
        ACTION_REQUESTED,
        OBSERVED_SUCCESS,
        SPEAKING,
        ERROR_TIMEOUT,
        STOP_PROTECTED
    }

    enum ToolName {
        NONE,
        STOP,
        OPEN_APP,
        LOCAL_WORK,
        ADD_NOTE,
        LIST_NOTES,
        RETURN_HOME,
        REQUIRES_CONFIRMATION,
        REJECTED_PROTECTED,
        REJECTED_UNKNOWN
    }

    /** Immutable structured tool call with explicit callId and cancellation token. */
    static final class ToolCall {
        final String callId;
        final long generationToken;
        final ToolName tool;
        final String argument;
        final boolean requiresConfirmation;
        final String reason;

        ToolCall(String callId, long generationToken, ToolName tool, String argument, boolean requiresConfirmation, String reason) {
            this.callId = callId == null ? "" : callId;
            this.generationToken = generationToken;
            this.tool = tool;
            this.argument = argument == null ? "" : argument;
            this.requiresConfirmation = requiresConfirmation;
            this.reason = reason == null ? "" : reason;
        }
    }

    /** Matching tool response tied to exact callId and observed state (never assumed from speech). */
    static final class ToolResult {
        final String callId;
        final long generationToken;
        final boolean observedOk;
        final AssistantState nextState;
        final String message;

        ToolResult(String callId, long generationToken, boolean observedOk, AssistantState nextState, String message) {
            this.callId = callId == null ? "" : callId;
            this.generationToken = generationToken;
            this.observedOk = observedOk;
            this.nextState = nextState;
            this.message = message == null ? "" : message;
        }
    }

    private static final Pattern EXTERNAL_MUTATION = Pattern.compile(
        "(?iu)^(?:send|message|email|mail|post|share|upload|delete|remove|erase|uninstall|call|dial|pay|transfer)\\b.*");

    private BuddyToolRouter() {}

    static boolean isStale(long callbackToken, long currentToken) {
        return callbackToken != currentToken;
    }

    static boolean isDuplicate(String callId, Set<String> seenCallIds) {
        if (callId == null || callId.isEmpty() || seenCallIds == null) return true;
        return !seenCallIds.add(callId);
    }

    static boolean shouldAnimate(boolean animatorsEnabled, boolean powerSaveMode) {
        return animatorsEnabled && !powerSaveMode;
    }

    /** Maps Android SpeechRecognizer onRmsChanged dB values (~ -2..10 dB) into [0..1]. */
    static float normalizeRmsLevel(float rmsDb) {
        if (Float.isNaN(rmsDb) || Float.isInfinite(rmsDb)) return 0f;
        float clamped = Math.max(-2f, Math.min(10f, rmsDb));
        return (clamped + 2f) / 12f;
    }

    /** Return home is permitted only after an authorized task actually completed. */
    static boolean canReturnHome(boolean hasAuthorizedCompletedTask) {
        return hasAuthorizedCompletedTask;
    }

    /**
     * Classifies a wake-stripped command into a typed local ToolCall.
     * Never executes external sends, deletes, banking/payment, or credentials.
     */
    static ToolCall classifyCommand(
        String wakeStrippedCommand,
        String callId,
        long generationToken,
        boolean hasAuthorizedCompletedTask
    ) {
        if (wakeStrippedCommand == null || wakeStrippedCommand.trim().isEmpty()) {
            return new ToolCall(callId, generationToken, ToolName.NONE, "", false, "Wake only; listening for command.");
        }
        String cmd = wakeStrippedCommand.trim();
        if (WakeCommand.stop(cmd)) {
            return new ToolCall(callId, generationToken, ToolName.STOP, "", false, "Stop requested.");
        }
        if (AppSafety.financial("", cmd) || AppSafety.sensitiveText(cmd) || PaymentDraft.looksLikePayment(cmd) || PrivacyPolicy.credentials(cmd)) {
            return new ToolCall(callId, generationToken, ToolName.REJECTED_PROTECTED, "", false,
                "Banking, payments, and credentials are excluded.");
        }

        String lower = cmd.toLowerCase(Locale.ROOT);
        if (lower.equals("go home") || lower.equals("home screen") || lower.equals("return home")) {
            if (canReturnHome(hasAuthorizedCompletedTask)) {
                return new ToolCall(callId, generationToken, ToolName.RETURN_HOME, "", false,
                    "Returning home after authorized task completed.");
            }
            return new ToolCall(callId, generationToken, ToolName.REJECTED_UNKNOWN, "", false,
                "Return home only runs after an authorized completed task.");
        }

        if (lower.equals("list notes") || lower.equals("show notes")) {
            return new ToolCall(callId, generationToken, ToolName.LIST_NOTES, "", false, "List local notes.");
        }
        if (lower.startsWith("note:") || lower.startsWith("add note:") || lower.startsWith("remember:")) {
            int colon = cmd.indexOf(':');
            String body = cmd.substring(colon + 1).trim();
            if (body.isEmpty()) {
                return new ToolCall(callId, generationToken, ToolName.REJECTED_UNKNOWN, "", false, "Note text is blank.");
            }
            if (AppSafety.sensitiveText(body) || PrivacyPolicy.credentials(body)) {
                return new ToolCall(callId, generationToken, ToolName.REJECTED_PROTECTED, "", false,
                    "Sensitive or credential content cannot be saved in local notes.");
            }
            return new ToolCall(callId, generationToken, ToolName.ADD_NOTE, body, true,
                "Review before saving local note.");
        }

        if (EXTERNAL_MUTATION.matcher(cmd).matches()) {
            return new ToolCall(callId, generationToken, ToolName.REQUIRES_CONFIRMATION, cmd, true,
                "External sends, deletes, calls, and irreversible actions require explicit confirmation.");
        }

        // Check deterministic offline local skills (time, date, calculate, python help/example).
        if (BuddyLocalWork.run(cmd, new java.util.Date()) != null) {
            return new ToolCall(callId, generationToken, ToolName.LOCAL_WORK, cmd, false, "Local deterministic skill.");
        }

        String app = WakeCommand.explicitApp(cmd);
        if (app != null) {
            if (AppSafety.financial("", app) || app.equalsIgnoreCase("chrome") || app.equalsIgnoreCase("browser")) {
                return new ToolCall(callId, generationToken, ToolName.REJECTED_PROTECTED, app, false,
                    "Protected financial or browser surface excluded.");
            }
            return new ToolCall(callId, generationToken, ToolName.OPEN_APP, app, false, "Explicit ordinary app launch.");
        }

        return new ToolCall(callId, generationToken, ToolName.REJECTED_UNKNOWN, cmd, false,
            "Not a permitted local hands-free command. Open Buddy to review or ask optional AI.");
    }

    /**
     * Delegates to strict RFC 8259 AiResponseDecoder (no regex JSON extraction).
     */
    static ToolCall parseStructuredModelToolCall(
        String rawJson,
        long currentToken,
        long callbackToken,
        Set<String> seenCallIds
    ) {
        return AiResponseDecoder.decodeToolCall(rawJson, currentToken, callbackToken, seenCallIds);
    }

    /** Produces a truthful ToolResult only when callId & token match active state. */
    static ToolResult matchResult(
        ToolCall activeCall,
        String responseCallId,
        long currentToken,
        boolean observedOk,
        String message
    ) {
        if (activeCall == null || isStale(activeCall.generationToken, currentToken)) {
            return new ToolResult(responseCallId, currentToken, false, AssistantState.STOP_PROTECTED,
                "Stale tool result ignored.");
        }
        if (responseCallId == null || !responseCallId.equals(activeCall.callId)) {
            return new ToolResult(responseCallId, currentToken, false, AssistantState.ERROR_TIMEOUT,
                "Mismatched tool call ID rejected.");
        }
        return new ToolResult(
            responseCallId,
            currentToken,
            observedOk,
            observedOk ? AssistantState.OBSERVED_SUCCESS : AssistantState.ERROR_TIMEOUT,
            message
        );
    }
}
