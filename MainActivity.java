package com.subham.ai;

import android.Manifest;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.location.Location;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.provider.Settings;
import android.view.View;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.OpenableColumns;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_FILE = 10, SAVE_FILE = 11, OPEN_BACKUP = 12, UNLOCK = 13;
    private String pendingSave, backupPassword, route = "";
    private boolean locked = true, unlocking, awaitingResult;
    private WebView web;
    private SecureStore store;
    private TextToSpeech tts;
    private boolean ttsReady;
    private SpeechRecognizer recognizer;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService net = Executors.newFixedThreadPool(2);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new SecureStore(this);
        readRoute(getIntent());
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowContentAccess(false);
        web.setBackgroundColor(0xFF141033);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebChromeClient(new WebChromeClient()); // needed for confirm() dialogs
        web.setWebViewClient(new WebViewClient() {
            // Only the bundled page may ever run here, because it can call the native bridge.
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
        tts = new TextToSpeech(this, status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (!ttsReady) return;
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { send("spoken", ""); }
                @Override public void onError(String id) { send("spoken", ""); }
            });
        });
    }

    private void send(String event, Object data) {
        String payload;
        try { payload = new JSONObject().put("data", data).toString(); } catch (Exception e) { return; }
        runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript("window.onNative&&onNative(" + JSONObject.quote(event) + "," + JSONObject.quote(payload) + ")", null);
        });
    }

    private boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private void launch(Intent i, String failure) {
        runOnUiThread(() -> {
            try { startActivity(i); } catch (Exception e) { send("toast", failure); }
        });
    }

    private void stopRecognizer() {
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
    }

    private void listen(String lang) {
        if (!has(Manifest.permission.RECORD_AUDIO)) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            send("sttError", "Allow the microphone, then tap the orb again.");
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            send("sttError", "No speech recognition service found. Install or enable the Google app.");
            return;
        }
        if (tts != null) tts.stop();
        stopRecognizer();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) { send("listening", ""); }
            @Override public void onResults(Bundle r) {
                ArrayList<String> list = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                send("speech", list == null || list.isEmpty() ? "" : list.get(0));
            }
            @Override public void onError(int code) {
                if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) send("speech", "");
                else send("sttError", code == SpeechRecognizer.ERROR_NETWORK ? "Voice recognition needs internet." : "Voice recognition stopped (code " + code + ").");
            }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float v) { }
            @Override public void onBufferReceived(byte[] v) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onPartialResults(Bundle p) { }
            @Override public void onEvent(int t, Bundle p) { }
        });
        String tag = "hi".equals(lang) ? "hi-IN" : "en-IN";
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
        // Language detection is only honoured by some recognisers on Android 14+.
        if ("auto".equals(lang) && Build.VERSION.SDK_INT >= 34) {
            ArrayList<String> langs = new ArrayList<>();
            langs.add("en-IN");
            langs.add("hi-IN");
            i.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true);
            i.putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, langs);
            i.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED);
            i.putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, langs);
        }
        recognizer.startListening(i);
    }

    private void readRoute(Intent i) {
        if (i != null && i.getData() != null && "subham".equals(i.getData().getScheme())) route = i.getData().getLastPathSegment();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        readRoute(i);
        send("resumed", "");
    }

    private void pick(Intent i, int code) {
        runOnUiThread(() -> {
            awaitingResult = true;
            try { startActivityForResult(i, code); }
            catch (Exception e) { awaitingResult = false; send("toast", "No app on this phone can do that."); }
        });
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { send("permissions", ""); }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        awaitingResult = false;
        if (code == UNLOCK) {
            unlocking = false;
            if (result == RESULT_OK) { locked = false; web.setVisibility(View.VISIBLE); }
            else finish();
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String save = pendingSave, password = backupPassword;
        pendingSave = null;
        backupPassword = null;
        io.execute(() -> {
            try {
                if (code == SAVE_FILE && save != null) {
                    try (OutputStream os = getContentResolver().openOutputStream(uri, "wt")) { os.write(save.getBytes(StandardCharsets.UTF_8)); }
                    send("toast", "Saved.");
                } else if (code == OPEN_BACKUP && password != null) {
                    send("restore", BackupCrypto.open(AiClient.readText(getContentResolver().openInputStream(uri), 3_000_000), password));
                } else if (code == PICK_FILE) {
                    String name = "file";
                    try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                        if (c != null && c.moveToFirst()) name = c.getString(0);
                    }
                    send("file", new JSONObject().put("name", name).put("text", AiClient.readText(getContentResolver().openInputStream(uri), 20000)));
                }
            } catch (Exception e) {
                send("toast", code == OPEN_BACKUP ? "Wrong password or not a Subham backup." : "Could not access that file.");
            }
        });
    }

    private boolean lockWanted() { return "1".equals(store.get("applock")); }

    @Override protected void onStop() {
        super.onStop();
        if (!awaitingResult && !unlocking) locked = true;
    }

    @Override protected void onPause() {
        super.onPause();
        stopRecognizer();
        if (tts != null) tts.stop();
        send("paused", "");
        web.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        web.onResume();
        if (lockWanted() && locked) {
            web.setVisibility(View.INVISIBLE);
            if (!unlocking) {
                Intent i = getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent("Subham AI", "Unlock to continue");
                // If the phone's screen lock was removed there is nothing to check against.
                if (i == null) { locked = false; web.setVisibility(View.VISIBLE); }
                else { unlocking = true; startActivityForResult(i, UNLOCK); }
            }
        } else web.setVisibility(View.VISIBLE);
        send("resumed", "");
    }

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.goBack&&goBack()", v -> { if (!"true".equals(v)) finish(); });
    }

    @Override protected void onDestroy() {
        stopRecognizer();
        if (tts != null) tts.shutdown();
        io.shutdownNow();
        net.shutdownNow();
        web.destroy();
        web = null;
        super.onDestroy();
    }

    /** Methods callable from the bundled page. */
    private class Bridge {
        @JavascriptInterface public String load() { return store.get("state"); }
        @JavascriptInterface public boolean save(String json) { return store.put("state", json); }
        @JavascriptInterface public void setKey(String provider, String key, String url) {
            if (!provider.matches("gemini|claude|custom")) return;
            if ("custom".equals(provider)) {
                if (!url.startsWith("https://")) { send("toast", "The address must start with https://"); return; }
                store.put("custom_url", url.trim());
            }
            store.put("key_" + provider, key.trim());
            send("toast", "Key saved securely.");
        }
        @JavascriptInterface public boolean hasKey(String provider) { return !AiClient.key(store, provider).isEmpty(); }
        @JavascriptInterface public void wipe() { Reminders.clearAll(MainActivity.this); store.clear(); }
        @JavascriptInterface public void ask(String id, String provider, String model, String body) {
            net.execute(() -> send("ai", AiClient.ask(store, id, provider, model, body)));
        }
        @JavascriptInterface public void weather(double lat, double lon) {
            net.execute(() -> {
                try { send("weather", new JSONObject(AiClient.weather(lat, lon)).getJSONObject("current")); }
                catch (Exception e) { send("weather", JSONObject.NULL); }
            });
        }
        @JavascriptInterface public String takeRoute() { String r = route; route = ""; return r == null ? "" : r; }
        @JavascriptInterface public void syncReminders(String json) { Reminders.sync(MainActivity.this, json); }
        @JavascriptInterface public void askNotifications() {
            if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS))
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
        }
        @JavascriptInterface public String permissions() {
            try {
                return new JSONObject()
                        .put("Microphone", has(Manifest.permission.RECORD_AUDIO))
                        .put("Location", has(Manifest.permission.ACCESS_COARSE_LOCATION))
                        .put("Calendar", has(Manifest.permission.READ_CALENDAR))
                        .put("Reminders", Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS))
                        .put("Read notifications", notificationAccess()).toString();
            } catch (Exception e) { return "{}"; }
        }
        @JavascriptInterface public boolean notificationAccess() {
            String on = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return on != null && on.contains(getPackageName() + "/");
        }
        @JavascriptInterface public String notifications() { return notificationAccess() ? NotificationService.list() : "[]"; }
        @JavascriptInterface public void openSettings(String which) {
            String action = "wifi".equals(which) ? Settings.ACTION_WIFI_SETTINGS
                    : "bluetooth".equals(which) ? Settings.ACTION_BLUETOOTH_SETTINGS
                    : "display".equals(which) ? Settings.ACTION_DISPLAY_SETTINGS
                    : "battery".equals(which) ? Settings.ACTION_BATTERY_SAVER_SETTINGS
                    : "notificationAccess".equals(which) ? Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
                    : Settings.ACTION_APPLICATION_DETAILS_SETTINGS;
            Intent i = new Intent(action);
            if (Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(action)) i.setData(Uri.parse("package:" + getPackageName()));
            launch(i, "Could not open settings.");
        }
        @JavascriptInterface public boolean appLock() { return lockWanted(); }
        @JavascriptInterface public boolean setAppLock(boolean on) {
            if (on && !getSystemService(KeyguardManager.class).isDeviceSecure()) return false;
            store.put("applock", on ? "1" : "0");
            locked = false;
            return true;
        }
        @JavascriptInterface public void exportText(String name, String content) {
            pendingSave = content;
            pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name), SAVE_FILE);
        }
        @JavascriptInterface public void backup(String password) {
            try { exportText("subham-backup.sbk", BackupCrypto.seal(store.get("state"), password)); }
            catch (Exception e) { send("toast", "Backup failed."); }
        }
        @JavascriptInterface public void restoreBackup(String password) {
            backupPassword = password;
            pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), OPEN_BACKUP);
        }
        @JavascriptInterface public String voices() {
            JSONArray out = new JSONArray();
            try {
                for (Voice v : tts.getVoices()) {
                    String l = v.getLocale().getLanguage();
                    if (l.equals("en") && v.getLocale().getCountry().equals("IN") || l.equals("hi")) out.put(v.getName());
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        @JavascriptInterface public void listen(String lang) { runOnUiThread(() -> MainActivity.this.listen(lang)); }
        @JavascriptInterface public void stopListening() { runOnUiThread(MainActivity.this::stopRecognizer); }
        @JavascriptInterface public void stopSpeaking() { if (tts != null) tts.stop(); }

        @JavascriptInterface public void speak(String text, String voice, double rate) {
            if (!ttsReady) { send("spoken", ""); return; }
            Locale locale = text.matches("(?s).*[\\u0900-\\u097F].*") ? new Locale("hi", "IN") : new Locale("en", "IN");
            tts.setLanguage(locale);
            // Android does not label voices by gender. These Google voice codes are male on most phones.
            try {
                String wanted = "hi".equals(locale.getLanguage()) ? "hi-in-x-hid" : "en-in-x-end";
                Voice best = null;
                for (Voice v : tts.getVoices()) {
                    if (v.getName().equals(voice) && v.getLocale().getLanguage().equals(locale.getLanguage())) { best = v; break; }
                    if (best == null && v.getName().startsWith(wanted)) best = v;
                }
                if (best != null) tts.setVoice(best);
            } catch (Exception ignored) { }
            tts.setPitch(0.9f);
            tts.setSpeechRate((float) Math.max(0.5, Math.min(2.0, rate)));
            String clean = text.replaceAll("[*#`_]", "");
            if (clean.length() > 3900) clean = clean.substring(0, 3900);
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "reply");
        }

        @JavascriptInterface public String deviceInfo() {
            try {
                Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                ConnectivityManager cm = getSystemService(ConnectivityManager.class);
                NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
                String net = n == null || !n.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ? "Offline"
                        : n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                        : n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "Mobile data" : "Connected";
                return new JSONObject().put("battery", level)
                        .put("charging", bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
                        .put("network", net)
                        .put("freeGb", Math.round(new StatFs(getFilesDir().getPath()).getAvailableBytes() / 1e8) / 10.0)
                        .put("totalGb", Math.round(new StatFs(getFilesDir().getPath()).getTotalBytes() / 1e8) / 10.0)
                        .put("device", Build.MANUFACTURER + " " + Build.MODEL)
                        .put("android", Build.VERSION.RELEASE).toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface public boolean openApp(String name) {
            String want = name.trim().toLowerCase(Locale.ROOT);
            if (want.isEmpty()) return false;
            PackageManager pm = getPackageManager();
            String found = null;
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                String label = r.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
                if (label.equals(want)) { found = r.activityInfo.packageName; break; }
                if (found == null && label.contains(want)) found = r.activityInfo.packageName;
            }
            Intent i = found == null ? null : pm.getLaunchIntentForPackage(found);
            if (i == null) return false;
            launch(i, "Could not open that app.");
            return true;
        }

        @JavascriptInterface public void alarm(int hour, int minute, String label) {
            launch(new Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, label), "No clock app accepted the alarm.");
        }

        @JavascriptInterface public void calendarAdd(String title, String startMillis) {
            long start = Long.parseLong(startMillis);
            launch(new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, title)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000L), "No calendar app found.");
        }

        @JavascriptInterface public String todayEvents() {
            if (!has(Manifest.permission.READ_CALENDAR)) {
                requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 2);
                return "[]";
            }
            Calendar day = Calendar.getInstance();
            day.set(Calendar.HOUR_OF_DAY, 0);
            day.set(Calendar.MINUTE, 0);
            day.set(Calendar.SECOND, 0);
            long from = day.getTimeInMillis(), to = from + 86_400_000L;
            Uri.Builder u = CalendarContract.Instances.CONTENT_URI.buildUpon();
            u.appendPath(Long.toString(from));
            u.appendPath(Long.toString(to));
            JSONArray out = new JSONArray();
            try (Cursor c = getContentResolver().query(u.build(),
                    new String[]{CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY},
                    null, null, CalendarContract.Instances.BEGIN)) {
                while (c != null && c.moveToNext()) {
                    if (c.getInt(3) == 0) out.put(new JSONObject().put("title", c.getString(0)).put("start", c.getLong(1)).put("end", c.getLong(2)));
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        @JavascriptInterface public void remind(String id, String title, String atMillis) {
            if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS))
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
            Reminders.set(MainActivity.this, id, title, Long.parseLong(atMillis));
        }
        @JavascriptInterface public void cancelReminder(String id) { Reminders.remove(MainActivity.this, id); }

        @JavascriptInterface public void location() {
            if (!has(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 4);
                send("toast", "Allow location, then tap the button again.");
                return;
            }
            try {
                LocationManager lm = getSystemService(LocationManager.class);
                for (String p : lm.getProviders(true)) {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null) { send("location", new JSONObject().put("lat", Math.round(l.getLatitude())).put("lon", Math.round(l.getLongitude()))); return; }
                }
                if (Build.VERSION.SDK_INT >= 30 && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, getMainExecutor(), l -> {
                        try {
                            if (l != null) send("location", new JSONObject().put("lat", Math.round(l.getLatitude())).put("lon", Math.round(l.getLongitude())));
                        } catch (Exception ignored) { }
                    });
                    return;
                }
            } catch (Exception ignored) { }
            send("toast", "No location yet. Turn location on, open Maps once, then retry.");
        }

        @JavascriptInterface public void pickFile() {
            pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/*"), PICK_FILE);
        }
    }
}
