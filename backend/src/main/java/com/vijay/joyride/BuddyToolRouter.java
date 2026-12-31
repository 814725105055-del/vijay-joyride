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

    private static final Pattern JSON_ID = Pattern.compile("\"id\"\\s*:\\s*\"([A-Za-z0-9._-]{1,64})\"");
    private static final Pattern JSON_TOOL = Pattern.compile("\"tool\"\\s*:\\s*\"([A-Za-z0-9_]{1,40})\"");
    private static final Pattern JSON_ARG = Pattern.compile("\"arg\"\\s*:\\s*\"([^\"\\\\]{0,240})\"");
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
     * Parses a strict JSON tool call from an optional configured AI model:
     * {"id":"call_1","tool":"OPEN_APP","arg":"YouTube"}
     * Rejects stale tokens, duplicate IDs, unknown tools, free-form code, or unsafe targets.
     * Never auto-executes external mutations.
     */
    static ToolCall parseStructuredModelToolCall(
        String rawJson,
        long currentToken,
        long callbackToken,
        Set<String> seenCallIds
    ) {
        if (isStale(callbackToken, currentToken)) {
            return new ToolCall("", callbackToken, ToolName.NONE, "", false, "Stale callback token discarded.");
        }
        if (rawJson == null || rawJson.length() > 1024) {
            return new ToolCall("", callbackToken, ToolName.REJECTED_UNKNOWN, "", false, "Invalid tool payload.");
        }
        Matcher mId = JSON_ID.matcher(rawJson);
        Matcher mTool = JSON_TOOL.matcher(rawJson);
        if (!mId.find() || !mTool.find()) {
            return new ToolCall("", callbackToken, ToolName.REJECTED_UNKNOWN, "", false, "Missing structured id or tool.");
        }
        String id = mId.group(1);
        if (isDuplicate(id, seenCallIds)) {
            return new ToolCall(id, callbackToken, ToolName.NONE, "", false, "Duplicate call ID discarded.");
        }
        String toolRaw = mTool.group(1).toUpperCase(Locale.ROOT);
        Matcher mArg = JSON_ARG.matcher(rawJson);
        String arg = mArg.find() ? mArg.group(1).trim() : "";

        if (AppSafety.sensitiveText(arg) || PaymentDraft.looksLikePayment(arg) || PrivacyPolicy.credentials(arg)) {
            return new ToolCall(id, callbackToken, ToolName.REJECTED_PROTECTED, "", false,
                "Model tool argument violates financial/privacy boundary.");
        }

        return switch (toolRaw) {
            case "OPEN_APP" -> {
                if (arg.isEmpty() || AppSafety.financial("", arg) || arg.equalsIgnoreCase("chrome") || arg.equalsIgnoreCase("browser")) {
                    yield new ToolCall(id, callbackToken, ToolName.REJECTED_PROTECTED, arg, false,
                        "Protected or invalid app target.");
                }
                yield new ToolCall(id, callbackToken, ToolName.OPEN_APP, arg, true,
                    "Model-suggested app launch requires user review.");
            }
            case "LOCAL_WORK" -> new ToolCall(id, callbackToken, ToolName.LOCAL_WORK, arg, false,
                "Deterministic offline skill.");
            case "ADD_NOTE" -> arg.isEmpty()
                ? new ToolCall(id, callbackToken, ToolName.REJECTED_UNKNOWN, "", false, "Empty note rejected.")
                : new ToolCall(id, callbackToken, ToolName.ADD_NOTE, arg, true, "Note save requires confirmation.");
            case "LIST_NOTES" -> new ToolCall(id, callbackToken, ToolName.LIST_NOTES, "", false, "List local notes.");
            case "SEND_MESSAGE", "DELETE_NOTE", "SEND_EMAIL", "RUN_CODE", "SHELL" ->
                new ToolCall(id, callbackToken, ToolName.REQUIRES_CONFIRMATION, toolRaw, true,
                    "Unsafe/external model tool cannot run automatically.");
            default -> new ToolCall(id, callbackToken, ToolName.REJECTED_UNKNOWN, toolRaw, false,
                "Unknown model tool name rejected.");
        };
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
