package kr.mycal.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 알람, 달력에서 받은 일정, 기록을 휴대폰에 저장한다.
 * 재시작 직후 잠금을 풀기 전에도 읽을 수 있는 저장 공간(device protected)을 쓴다.
 */
final class Store {
    private static final int MAX_LOG_LINES = 200;

    private Store() { }

    private static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("alarm", Context.MODE_PRIVATE);
    }

    static synchronized List<Alarm> all(Context c) {
        List<Alarm> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("list", "[]"));
            for (int i = 0; i < arr.length(); i++) list.add(Alarm.fromJson(arr.getJSONObject(i)));
        } catch (JSONException e) {
            log(c, "오류: 저장된 알람을 읽지 못함 (" + e.getMessage() + ")");
        }
        list.sort((a, b) -> Long.compare(a.at, b.at));
        return list;
    }

    static synchronized Alarm get(Context c, int id) {
        for (Alarm a : all(c)) if (a.id == id) return a;
        return null;
    }

    static synchronized void put(Context c, Alarm alarm) {
        List<Alarm> list = all(c);
        list.removeIf(a -> a.id == alarm.id);
        list.add(alarm);
        saveAll(c, list);
    }

    static synchronized void remove(Context c, int id) {
        List<Alarm> list = all(c);
        if (list.removeIf(a -> a.id == id)) saveAll(c, list);
    }

    static synchronized void saveAll(Context c, List<Alarm> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Alarm a : list) arr.put(a.toJson());
        } catch (JSONException e) {
            log(c, "오류: 알람을 저장하지 못함 (" + e.getMessage() + ")");
            return;
        }
        // 바로 꺼져도 남도록 commit을 쓴다.
        prefs(c).edit().putString("list", arr.toString()).commit();
    }

    static synchronized int nextId(Context c) {
        int id = prefs(c).getInt("seq", 1000) + 1;
        prefs(c).edit().putInt("seq", id).commit();
        return id;
    }

    // ---------- 달력과 연결 ----------

    /** 연결 키는 휴대폰 잠금을 한 번 푼 뒤에만 읽을 수 있는 곳에 둔다. */
    private static SharedPreferences secret(Context c) {
        return c.getSharedPreferences("device", Context.MODE_PRIVATE);
    }

    static String deviceKey(Context c) {
        return secret(c).getString("key", "");
    }

    static void saveDeviceKey(Context c, String key) {
        secret(c).edit().putString("key", key).commit();
    }

    /** 달력에서 받은 일정(일정 번호 → 일정) */
    static JSONObject items(Context c) throws JSONException {
        return new JSONObject(prefs(c).getString("items", "{}"));
    }

    static String cursor(Context c) {
        return prefs(c).getString("cursor", "");
    }

    static void saveCalendar(Context c, JSONObject items, String cursor, boolean off, long offUntil) {
        prefs(c).edit().putString("items", items.toString()).putString("cursor", cursor)
                .putBoolean("off", off).putLong("offUntil", offUntil).commit();
    }

    /** 달력의 '알람 끄기' 상태. offUntil이 0이면 다시 켤 때까지 끈 것이다. */
    static boolean isOff(Context c, long now) {
        long until = prefs(c).getLong("offUntil", 0);
        return prefs(c).getBoolean("off", false) && (until == 0 || until > now);
    }

    static long offUntil(Context c) {
        return prefs(c).getLong("offUntil", 0);
    }

    static void synced(Context c, boolean full) {
        long now = System.currentTimeMillis();
        SharedPreferences.Editor e = prefs(c).edit().putLong("lastSync", now);
        if (full) e.putLong("lastFull", now);
        e.commit();
    }

    static long lastFull(Context c) {
        return prefs(c).getLong("lastFull", 0);
    }

    static long lastSync(Context c) {
        return prefs(c).getLong("lastSync", 0);
    }

    static boolean warnOncePerDay(Context c, long now) {
        if (now - prefs(c).getLong("lastWarn", 0) < 86_400_000L) return false;
        prefs(c).edit().putLong("lastWarn", now).commit();
        return true;
    }

    /** 연결이 끊기면 키와 받아 둔 일정을 지운다. */
    static synchronized void forget(Context c) {
        secret(c).edit().clear().commit();
        prefs(c).edit().remove("items").remove("cursor").remove("off").remove("offUntil").remove("lastSync").remove("lastFull").commit();
    }

    /** 이미 울린 달력 알람. 다시 맞출 때 또 울리지 않게 한다. */
    static synchronized Set<String> done(Context c) {
        Set<String> keys = new HashSet<>();
        for (Iterator<String> it = doneTimes(c).keys(); it.hasNext(); ) keys.add(it.next());
        return keys;
    }

    static synchronized void addDone(Context c, Alarm a) {
        if (a.isTest()) return;
        long now = System.currentTimeMillis();
        JSONObject old = doneTimes(c);
        JSONObject next = new JSONObject();
        try {
            for (Iterator<String> it = old.keys(); it.hasNext(); ) {
                String key = it.next();
                if (now - old.getLong(key) < 2 * 86_400_000L) next.put(key, old.getLong(key));
            }
            next.put(a.key, now);
        } catch (JSONException e) {
            log(c, "오류: 울린 알람을 적지 못함");
        }
        prefs(c).edit().putString("done", next.toString()).commit();
    }

    private static JSONObject doneTimes(Context c) {
        try {
            return new JSONObject(prefs(c).getString("done", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    // ---------- 기록 ----------

    static synchronized void log(Context c, String text) {
        String line = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.KOREA).format(new Date()) + "  " + text;
        String[] old = prefs(c).getString("log", "").split("\n");
        StringBuilder sb = new StringBuilder(line);
        for (int i = 0; i < old.length && i < MAX_LOG_LINES - 1; i++) {
            if (!old[i].isEmpty()) sb.append('\n').append(old[i]);
        }
        prefs(c).edit().putString("log", sb.toString()).commit();
    }

    static String logText(Context c) {
        return prefs(c).getString("log", "");
    }

    static void clearLog(Context c) {
        prefs(c).edit().remove("log").commit();
    }
}
