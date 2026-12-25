package com.subham.ai;

import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** AI and weather requests. API keys stay on the native side and only go to their own host. */
final class AiClient {
    static String readText(InputStream in, int max) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        try (InputStream s = in) {
            while (out.size() < max && (n = s.read(buf)) > 0) out.write(buf, 0, Math.min(n, max - out.size()));
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    static String key(SecureStore store, String provider) {
        String k = store.get("key_" + provider);
        // Version 1 stored the Gemini key under "apikey".
        return k.isEmpty() && "gemini".equals(provider) ? store.get("apikey") : k;
    }

    static JSONObject ask(SecureStore store, String id, String provider, String model, String body) {
        JSONObject result = new JSONObject();
        try {
            result.put("id", id);
            String key = key(store, provider);
            if (key.isEmpty()) return result.put("status", 0).put("body", "NO_KEY");
            if (!model.matches("[A-Za-z0-9._:/-]+") || model.contains("..")) return result.put("status", 400).put("body", "BAD_MODEL");
            String url;
            if ("gemini".equals(provider)) url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";
            else if ("claude".equals(provider)) url = "https://api.anthropic.com/v1/messages";
            else url = store.get("custom_url");
            if (!url.startsWith("https://")) return result.put("status", 400).put("body", "HTTPS_ONLY");
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setRequestMethod("POST");
                c.setConnectTimeout(15000);
                c.setReadTimeout(60000);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                if ("gemini".equals(provider)) c.setRequestProperty("x-goog-api-key", key);
                else if ("claude".equals(provider)) {
                    c.setRequestProperty("x-api-key", key);
                    c.setRequestProperty("anthropic-version", "2023-06-01");
                } else c.setRequestProperty("Authorization", "Bearer " + key);
                try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
                int status = c.getResponseCode();
                result.put("status", status).put("body", readText(status < 400 ? c.getInputStream() : c.getErrorStream(), 1_000_000));
            } finally { c.disconnect(); }
        } catch (Exception e) {
            try { result.put("status", -1).put("body", e.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
        return result;
    }

    static String weather(double lat, double lon) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.open-meteo.com/v1/forecast?latitude=" + lat
                + "&longitude=" + lon + "&current=temperature_2m,weather_code").openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        try { return readText(c.getInputStream(), 100_000); } finally { c.disconnect(); }
    }
}
