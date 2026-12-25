package com.subham.ai;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reminders are persisted so they can be restored after a reboot. */
final class Reminders {
    private static PendingIntent pending(Context c, String id, String title) {
        Intent i = new Intent(c, ReminderReceiver.class)
                .setData(Uri.parse("subham://reminder/" + Uri.encode(id)))
                .putExtra("id", id).putExtra("title", title);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void arm(Context c, String id, String title, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = pending(c, id, title);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }

    private static JSONArray load(SecureStore s) {
        try { return new JSONArray(s.get("reminders")); } catch (Exception e) { return new JSONArray(); }
    }

    /** Replaces the whole schedule with the list the app computed. */
    static synchronized void sync(Context c, String json) {
        try {
            JSONArray wanted = new JSONArray(json), old = load(new SecureStore(c)), keep = new JSONArray();
            java.util.HashSet<String> had = new java.util.HashSet<>();
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.getJSONObject(i);
                had.add(o.getString("id"));
                ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pending(c, o.getString("id"), ""));
            }
            long now = System.currentTimeMillis();
            for (int i = 0; i < wanted.length() && keep.length() < 200; i++) {
                JSONObject o = wanted.getJSONObject(i);
                // A past time is kept only if it was already scheduled (a late, inexact alarm).
                if (o.getLong("at") > now || had.contains(o.getString("id"))) keep.put(o);
            }
            new SecureStore(c).put("reminders", keep.toString());
            restore(c);
        } catch (Exception ignored) { }
    }

    /** Called when one fires: daily items move to tomorrow, others are removed. */
    static synchronized void fired(Context c, String id) {
        JSONArray a = load(new SecureStore(c));
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(o.optString("id")) && o.optBoolean("daily")) {
                try {
                    long at = o.getLong("at");
                    while (at <= System.currentTimeMillis()) at += 86_400_000L;
                    o.put("at", at);
                    new SecureStore(c).put("reminders", a.toString());
                    arm(c, id, o.optString("title"), at);
                } catch (Exception ignored) { }
                return;
            }
        }
        remove(c, id);
    }

    static synchronized void set(Context c, String id, String title, long at) {
        remove(c, id);
        if (at <= System.currentTimeMillis()) return;
        try {
            SecureStore s = new SecureStore(c);
            JSONArray a = load(s);
            a.put(new JSONObject().put("id", id).put("title", title).put("at", at));
            s.put("reminders", a.toString());
            arm(c, id, title, at);
        } catch (Exception ignored) { }
    }

    static synchronized void remove(Context c, String id) {
        SecureStore s = new SecureStore(c);
        JSONArray a = load(s), keep = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) keep.put(o);
        }
        s.put("reminders", keep.toString());
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pending(c, id, ""));
    }

    static synchronized void clearAll(Context c) {
        JSONArray a = load(new SecureStore(c));
        for (int i = 0; i < a.length(); i++) remove(c, a.optJSONObject(i).optString("id"));
    }

    static synchronized void restore(Context c) {
        JSONArray a = load(new SecureStore(c));
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) arm(c, o.optString("id"), o.optString("title"),
                    Math.max(o.optLong("at"), System.currentTimeMillis() + 5000));
        }
    }
}
