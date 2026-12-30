package kr.mycal.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 위젯에 보일 일정과 위젯마다의 설정을 휴대폰에 저장한다. 알람(Store)과 섞이지 않게 따로 둔다.
 * 일정 제목이 들어 있으므로, 재시작 뒤 잠금을 풀기 전에는 읽을 수 없는 곳을 쓴다.
 */
final class WidgetStore {
    /** 위젯 하나의 설정 */
    static final class Config {
        static final int AUTO = 0, LIGHT = 1, DARK = 2;
        Set<String> off;      // 보이지 않을 캘린더. null이면 달력에서 숨긴 것을 따른다
        boolean hide;         // 제목 숨기기
        int mode = AUTO;
        boolean big;
        int clear = 15;       // 투명도(%)
    }

    static final class Calendar {
        String id, name, color;
        boolean visible;
    }

    /** 받아 둔 일정 */
    static final class Data {
        String from = "", to = "";
        final List<Calendar> calendars = new ArrayList<>();
        final List<WidgetEntry> entries = new ArrayList<>();

        /** 설정에서 고르지 않은 것 */
        Set<String> off(Config config) {
            if (config.off != null) return config.off;
            Set<String> off = new HashSet<>();
            for (Calendar c : calendars) if (!c.visible) off.add(c.id);
            return off;
        }

        List<WidgetEntry> shown(Config config) {
            return WidgetRules.shown(entries, off(config));
        }

        boolean has(LocalDate d) {
            return from.compareTo(d.toString()) <= 0 && d.toString().compareTo(to) <= 0;
        }
    }

    private static String cachedText;
    private static Data cached;

    private WidgetStore() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }

    // ---------- 일정 ----------

    /** 받아 둔 일정. 아직 없으면 null */
    static synchronized Data data(Context c) {
        String text = prefs(c).getString("data", "");
        if (text.isEmpty()) return null;
        if (text.equals(cachedText)) return cached;
        try {
            JSONObject o = new JSONObject(text);
            Data d = new Data();
            d.from = o.getString("from");
            d.to = o.getString("to");
            JSONArray calendars = o.getJSONArray("calendars");
            for (int i = 0; i < calendars.length(); i++) {
                JSONObject x = calendars.getJSONObject(i);
                Calendar k = new Calendar();
                k.id = x.getString("id");
                k.name = x.getString("name");
                k.color = x.getString("color");
                k.visible = x.getBoolean("visible");
                d.calendars.add(k);
            }
            JSONArray entries = o.getJSONArray("entries");
            for (int i = 0; i < entries.length(); i++) d.entries.add(WidgetEntry.fromJson(entries.getJSONObject(i)));
            cachedText = text;
            cached = d;
            return d;
        } catch (JSONException e) {
            // 읽을 수 없으면 없는 것으로 보고 다음에 전부 다시 받는다.
            prefs(c).edit().remove("data").remove("sign").apply();
            return null;
        }
    }

    static String sign(Context c) {
        return prefs(c).getString("sign", "");
    }

    /** 서버의 답을 적는다. 바뀐 것이 없다는 답이면 맞춘 시각만 적는다. */
    static synchronized void save(Context c, JSONObject reply, long now) throws JSONException {
        SharedPreferences.Editor e = prefs(c).edit().putLong("ok", now).remove("problem");
        if (!reply.getBoolean("same")) e.putString("data", reply.toString()).putString("sign", reply.getString("sign"));
        e.commit();
    }

    static long lastOk(Context c) {
        return prefs(c).getLong("ok", 0);
    }

    /** 받지 못한 까닭. 전과 달라졌으면 true */
    static boolean setProblem(Context c, String problem) {
        if (problem.equals(problem(c))) return false;
        prefs(c).edit().putString("problem", problem).apply();
        return true;
    }

    static String problem(Context c) {
        return prefs(c).getString("problem", "");
    }

    /** 연결이 끊겼거나 위젯을 모두 없앴을 때. 위젯의 설정은 둔다. */
    static synchronized void forget(Context c) {
        cachedText = null;
        cached = null;
        if (prefs(c).contains("data") || prefs(c).contains("sign")) {
            prefs(c).edit().remove("data").remove("sign").remove("ok").remove("problem").commit();
        }
    }

    // ---------- 위젯마다의 상태 ----------

    static boolean isList(Context c, int id) {
        return prefs(c).getBoolean(id + ".list", false);
    }

    static void setList(Context c, int id, boolean list) {
        prefs(c).edit().putBoolean(id + ".list", list).putInt(id + ".step", 0).commit();
    }

    /** 이번 달(목록이면 오늘)에서 몇 번 넘겼는지. 날짜가 바뀌면 처음으로 돌아온다. */
    static int step(Context c, int id, LocalDate today) {
        return today.toString().equals(prefs(c).getString(id + ".day", "")) ? prefs(c).getInt(id + ".step", 0) : 0;
    }

    static void setStep(Context c, int id, int step, LocalDate today) {
        prefs(c).edit().putInt(id + ".step", step).putString(id + ".day", today.toString()).commit();
    }

    static Config config(Context c, int id) {
        SharedPreferences p = prefs(c);
        Config k = new Config();
        Set<String> off = p.getStringSet(id + ".off", null);
        k.off = off == null ? null : new HashSet<>(off);
        k.hide = p.getBoolean(id + ".hide", k.hide);
        k.mode = p.getInt(id + ".mode", k.mode);
        k.big = p.getBoolean(id + ".big", k.big);
        k.clear = p.getInt(id + ".clear", k.clear);
        return k;
    }

    static void setConfig(Context c, int id, Config k) {
        SharedPreferences.Editor e = prefs(c).edit().putBoolean(id + ".hide", k.hide).putInt(id + ".mode", k.mode)
                .putBoolean(id + ".big", k.big).putInt(id + ".clear", k.clear);
        if (k.off == null) e.remove(id + ".off");
        else e.putStringSet(id + ".off", new HashSet<>(k.off));
        e.commit();
    }

    static void delete(Context c, int id) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (String key : new String[]{"list", "step", "day", "off", "hide", "mode", "big", "clear"}) e.remove(id + "." + key);
        e.apply();
    }
}
