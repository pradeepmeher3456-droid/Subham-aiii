package com.subham.ai;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashMap;

/** Runs only after the user grants notification access. Keeps the latest 20 in memory, never on disk. */
public class NotificationService extends NotificationListenerService {
    private static final LinkedHashMap<String, JSONObject> recent = new LinkedHashMap<>();

    @Override public void onNotificationPosted(StatusBarNotification n) {
        if (getPackageName().equals(n.getPackageName()) || n.isOngoing()) return;
        CharSequence title = n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT);
        if (title == null && text == null) return;
        String app = n.getPackageName();
        try { app = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app, 0)).toString(); }
        catch (Exception ignored) { }
        synchronized (recent) {
            try {
                recent.remove(n.getKey());
                recent.put(n.getKey(), new JSONObject().put("app", app)
                        .put("title", title == null ? "" : title.toString())
                        .put("text", text == null ? "" : text.toString()));
                if (recent.size() > 20) recent.remove(recent.keySet().iterator().next());
            } catch (Exception ignored) { }
        }
    }

    @Override public void onNotificationRemoved(StatusBarNotification n) {
        synchronized (recent) { recent.remove(n.getKey()); }
    }

    static String list() {
        synchronized (recent) { return new JSONArray(recent.values()).toString(); }
    }
}
