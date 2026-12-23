package com.vijay.joyride;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

final class AiClient {
    private static final String RULES =
        "You are Buddy, a concise friendly assistant. Reply in the selected language. " +
        "Do not request credentials or offer to execute actions. Return only JSON: {\"reply\":\"answer\"}.";
    static JSONObject ask(boolean gemini, String key, String model, String prompt, String replyLanguage) throws Exception {
        if (!PrivacyPolicy.cloudTextAllowed(prompt)) throw new IOException("Private or invalid cloud request");
        if (!model.matches("[A-Za-z0-9._-]{1,100}")) throw new IOException("Invalid model ID");
        String rules=RULES+" Reply language: "+replyLanguage+".";
        JSONObject payload;
        String endpoint;
        if (gemini) {
            JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
            payload = new JSONObject().put("system_instruction", new JSONObject().put("parts",new JSONArray().put(new JSONObject().put("text", rules))))
                .put("contents", new JSONArray().put(new JSONObject().put("parts",parts)))
                .put("generationConfig",new JSONObject().put("responseMimeType","application/json"));
            endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";
        } else {
            JSONArray content = new JSONArray().put(new JSONObject().put("type","input_text").put("text",prompt));
            payload = new JSONObject().put("model",model).put("instructions", rules)
                .put("input",new JSONArray().put(new JSONObject().put("role","user").put("content",content)))
                .put("store",false).put("max_output_tokens",1000)
                .put("text",new JSONObject().put("format",new JSONObject().put("type","json_object")));
            endpoint = "https://api.openai.com/v1/responses";
        }
        HttpsURLConnection c = (HttpsURLConnection) new URL(endpoint).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000); c.setReadTimeout(60000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json");
            if (gemini) c.setRequestProperty("x-goog-api-key",key); else c.setRequestProperty("Authorization","Bearer "+key);
            try (OutputStream out = c.getOutputStream()) { out.write(payload.toString().getBytes(StandardCharsets.UTF_8)); }
            int status = c.getResponseCode();
            if (status != 200) throw new IOException("Provider HTTP " + status + " — check key, billing, model and quota.");
            String response;
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) != -1) { if (out.size()+n > 2000000) throw new IOException("Response too large"); out.write(buf,0,n); }
                response = out.toString("UTF-8");
            }
            JSONObject root = new JSONObject(response);
            StringBuilder result = new StringBuilder();
            if (gemini) {
                JSONArray parts = root.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts");
                for (int i=0;i<parts.length();i++) { JSONObject p=parts.getJSONObject(i); if (!p.optBoolean("thought")) result.append(p.optString("text")); }
            } else {
                JSONArray output = root.getJSONArray("output");
                for (int i=0;i<output.length();i++) {
                    JSONArray content = output.getJSONObject(i).optJSONArray("content");
                    if (content != null) for(int j=0;j<content.length();j++) {
                        JSONObject p=content.getJSONObject(j);
                        if ("output_text".equals(p.optString("type"))) result.append(p.optString("text"));
                    }
                }
            }
            return new JSONObject(result.toString().trim());
        } finally { c.disconnect(); }
    }
}

