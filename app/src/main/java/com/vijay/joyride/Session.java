package com.vijay.joyride;

import android.graphics.Bitmap;
import android.os.SystemClock;
import org.json.JSONObject;

final class Session {
    private static String voiceToken;
    static String requestVoice(){voiceToken=java.util.UUID.randomUUID().toString();return voiceToken;}
    static boolean consumeVoice(String token){
        boolean match=token!=null&&token.equals(voiceToken);if(match)voiceToken=null;return match;
    }
    static Bitmap screenshot;
    static String packageName = "";
    static long capturedAt;
    static Action pending;
    static long expiresAt;
    static void clearCapture() { screenshot = null; packageName = ""; capturedAt = 0; }
    static void clearAction() { pending = null; expiresAt = 0; }
    static boolean fresh() { return screenshot != null && SystemClock.elapsedRealtime() - capturedAt < 300000; }
    static final class Action {
        final String kind, target, value, pkg;
        Action(String kind, String target, String value, String pkg) {
            this.kind = kind; this.target = target; this.value = value; this.pkg = pkg;
        }
        static Action parse(JSONObject o, String pkg) {
            if (o == null || pkg.isEmpty()) return null;
            String k = o.optString("kind"), t = o.optString("target").trim(), v = o.optString("value");
            if (t.length() > 150 || v.length() > 500) return null;
            switch (k) {
                case "click": if (t.isEmpty()) return null; break;
                case "type": if (v.isEmpty()) return null; break;
                case "scroll_up": case "scroll_down": case "back": case "home": break;
                default: return null;
            }
            return new Action(k, t, v, pkg);
        }
        String description() {
            return kind + (kind.equals("click") ? ": " + target : kind.equals("type") ? ": " + value : "") + "\nApp: " + pkg;
        }
    }
}
