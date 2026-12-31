package com.vijay.joyride;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Strict, schema-validated decoder for Buddy structured AI responses and
 * reviewed local tool proposals. Rejects unknown/extra/duplicate fields,
 * multiple payloads, non-allowlisted tools, stale tokens, duplicate IDs,
 * and financial/payment/credential targets. Never executes any action.
 */
final class AiResponseDecoder {
    static final int MAX_RESPONSE_CHARS = 16_384;
    static final int MAX_REPLY_CHARS = 4_000;
    static final int MAX_TOOL_JSON_CHARS = 1_024;
    static final int MAX_ARG_CHARS = 240;

    private static final Pattern VALID_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cntrl}]");

    private static final Set<String> ALLOWED_TOP_KEYS = Set.of("reply", "tool_call");
    private static final Set<String> ALLOWED_TOOL_KEYS = Set.of("id", "tool", "arg");
    private static final Set<String> ALLOWED_TOOLS = Set.of("OPEN_APP", "LOCAL_WORK", "ADD_NOTE", "LIST_NOTES");

    /** Immutable decoded AI response; optional toolCall is ALWAYS a reviewed proposal only. */
    static final class DecodedResponse {
        final boolean ok;
        final String reply;
        final BuddyToolRouter.ToolCall toolCall;
        final String error;
        final boolean synthetic;

        private DecodedResponse(boolean ok, String reply, BuddyToolRouter.ToolCall toolCall, String error, boolean synthetic) {
            this.ok = ok;
            this.reply = reply == null ? "" : reply;
            this.toolCall = toolCall;
            this.error = error == null ? "" : error;
            this.synthetic = synthetic;
        }

        static DecodedResponse success(String reply, BuddyToolRouter.ToolCall toolCall, boolean synthetic) {
            return new DecodedResponse(true, reply, toolCall, "", synthetic);
        }

        static DecodedResponse failure(String error, boolean synthetic) {
            return new DecodedResponse(false, "", null, error, synthetic);
        }
    }

    private AiResponseDecoder() {}

    /**
     * Strictly decodes top-level AI payload:
     * {"reply":"text"} OR {"reply":"text","tool_call":{"id":"c1","tool":"OPEN_APP","arg":"YouTube"}}
     * Any extra, unknown, duplicate, or malformed field rejects the ENTIRE response.
     */
    static DecodedResponse decodeResponse(
        String rawJson,
        long currentToken,
        long callbackToken,
        Set<String> seenCallIds,
        boolean synthetic
    ) {
        if (BuddyToolRouter.isStale(callbackToken, currentToken)) {
            return DecodedResponse.failure("Stale AI response discarded.", synthetic);
        }
        Map<String, Object> root;
        try {
            root = StrictJsonParser.parseObject(
                rawJson, MAX_RESPONSE_CHARS, 4, Math.max(ALLOWED_TOP_KEYS.size(), ALLOWED_TOOL_KEYS.size()));
        } catch (StrictJsonParser.JsonException e) {
            return DecodedResponse.failure("Malformed AI JSON: " + e.getMessage(), synthetic);
        }
        for (String key : root.keySet()) {
            if (!ALLOWED_TOP_KEYS.contains(key)) {
                return DecodedResponse.failure("Unexpected AI response field: " + key, synthetic);
            }
        }
        Object replyObj = root.get("reply");
        if (!(replyObj instanceof String)) {
            return DecodedResponse.failure("AI response missing string 'reply' field.", synthetic);
        }
        String reply = ((String) replyObj).trim();
        if (reply.isEmpty() || reply.length() > MAX_REPLY_CHARS) {
            return DecodedResponse.failure("AI 'reply' is empty or exceeds " + MAX_REPLY_CHARS + " characters.", synthetic);
        }

        BuddyToolRouter.ToolCall validatedTool = null;
        if (root.containsKey("tool_call") && root.get("tool_call") != null) {
            Object tcObj = root.get("tool_call");
            if (!(tcObj instanceof Map)) {
                return DecodedResponse.failure("'tool_call' must be a JSON object or null.", synthetic);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> tcMap = (Map<String, Object>) tcObj;
            BuddyToolRouter.ToolCall parsed = validateToolMap(tcMap, callbackToken, seenCallIds);
            if (parsed.tool == BuddyToolRouter.ToolName.NONE
                || parsed.tool == BuddyToolRouter.ToolName.REJECTED_PROTECTED
                || parsed.tool == BuddyToolRouter.ToolName.REJECTED_UNKNOWN
                || parsed.tool == BuddyToolRouter.ToolName.REQUIRES_CONFIRMATION) {
                return DecodedResponse.failure("Rejected tool_call: " + parsed.reason, synthetic);
            }
            validatedTool = parsed;
        }
        return DecodedResponse.success(reply, validatedTool, synthetic);
    }

    /** Strictly decodes a standalone tool_call JSON object (replaces regex extraction). */
    static BuddyToolRouter.ToolCall decodeToolCall(
        String rawJson,
        long currentToken,
        long callbackToken,
        Set<String> seenCallIds
    ) {
        if (BuddyToolRouter.isStale(callbackToken, currentToken)) {
            return new BuddyToolRouter.ToolCall("", callbackToken, BuddyToolRouter.ToolName.NONE, "", false,
                "Stale callback token discarded.");
        }
        Map<String, Object> map;
        try {
            map = StrictJsonParser.parseObject(rawJson, MAX_TOOL_JSON_CHARS, 2, ALLOWED_TOOL_KEYS.size());
        } catch (StrictJsonParser.JsonException e) {
            return new BuddyToolRouter.ToolCall("", callbackToken, BuddyToolRouter.ToolName.REJECTED_UNKNOWN, "", false,
                "Malformed tool JSON: " + e.getMessage());
        }
        return validateToolMap(map, callbackToken, seenCallIds);
    }

    private static BuddyToolRouter.ToolCall validateToolMap(
        Map<String, Object> map,
        long callbackToken,
        Set<String> seenCallIds
    ) {
        if (map.size() != ALLOWED_TOOL_KEYS.size() || !map.keySet().equals(ALLOWED_TOOL_KEYS)) {
            return new BuddyToolRouter.ToolCall("", callbackToken, BuddyToolRouter.ToolName.REJECTED_UNKNOWN, "", false,
                "tool_call must contain exact fields: id, tool, arg.");
        }
        Object idObj = map.get("id");
        Object toolObj = map.get("tool");
        Object argObj = map.get("arg");
        if (!(idObj instanceof String) || !(toolObj instanceof String) || !(argObj instanceof String)) {
            return new BuddyToolRouter.ToolCall("", callbackToken, BuddyToolRouter.ToolName.REJECTED_UNKNOWN, "", false,
                "tool_call fields id, tool, arg must be strings.");
        }
        String id = (String) idObj;
        String toolRaw = ((String) toolObj).toUpperCase(Locale.ROOT);
        String arg = ((String) argObj).trim();

        if (!VALID_ID.matcher(id).matches()) {
            return new BuddyToolRouter.ToolCall("", callbackToken, BuddyToolRouter.ToolName.REJECTED_UNKNOWN, "", false,
                "Invalid tool_call id.");
        }
        if (BuddyToolRouter.isDuplicate(id, seenCallIds)) {
            return new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.NONE, "", false,
                "Duplicate call ID discarded.");
        }
        if (!ALLOWED_TOOLS.contains(toolRaw)) {
            return new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.REJECTED_UNKNOWN, toolRaw, false,
                "Non-allowlisted model tool rejected: " + toolRaw);
        }
        if (arg.length() > MAX_ARG_CHARS || CONTROL_CHARS.matcher(arg).find()) {
            return new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.REJECTED_UNKNOWN, "", false,
                "Invalid tool argument length or control character.");
        }
        if (AppSafety.financial("", arg) || AppSafety.sensitiveText(arg)
            || PaymentDraft.looksLikePayment(arg) || PrivacyPolicy.credentials(arg)) {
            return new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.REJECTED_PROTECTED, "", false,
                "Model tool argument violates financial/privacy boundary.");
        }

        return switch (toolRaw) {
            case "OPEN_APP" -> {
                if (arg.isEmpty() || arg.equalsIgnoreCase("chrome") || arg.equalsIgnoreCase("browser")
                    || arg.equalsIgnoreCase("buddy") || arg.equalsIgnoreCase("buddy beta")) {
                    yield new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.REJECTED_PROTECTED, arg, false,
                        "Protected or invalid app target.");
                }
                yield new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.OPEN_APP, arg, true,
                    "Model-suggested app launch requires explicit user review.");
            }
            case "LOCAL_WORK" -> {
                if (arg.isEmpty() || BuddyLocalWork.run(arg, new java.util.Date()) == null) {
                    yield new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.REJECTED_UNKNOWN, arg, false,
                        "LOCAL_WORK accepts only deterministic offline skills.");
                }
                yield new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.LOCAL_WORK, arg, true,
                    "Model-suggested local calculation/skill requires explicit user review.");
            }
            case "ADD_NOTE" -> {
                try {
                    String clean = BuddyLocalNotes.validateText(arg);
                    yield new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.ADD_NOTE, clean, true,
                        "Model-suggested note requires explicit user confirmation.");
                } catch (IllegalArgumentException e) {
                    yield new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.REJECTED_PROTECTED, "", false,
                        e.getMessage());
                }
            }
            case "LIST_NOTES" -> new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.LIST_NOTES, "", true,
                "Review before listing local notes.");
            default -> new BuddyToolRouter.ToolCall(id, callbackToken, BuddyToolRouter.ToolName.REJECTED_UNKNOWN, toolRaw, false,
                "Non-allowlisted tool.");
        };
    }
}
