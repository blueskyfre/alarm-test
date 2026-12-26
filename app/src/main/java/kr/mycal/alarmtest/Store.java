package kr.mycal.alarmtest;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 알람과 기록을 휴대폰에 저장한다.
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
        save(c, list);
    }

    static synchronized void remove(Context c, int id) {
        List<Alarm> list = all(c);
        if (list.removeIf(a -> a.id == id)) save(c, list);
    }

    private static void save(Context c, List<Alarm> list) {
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
