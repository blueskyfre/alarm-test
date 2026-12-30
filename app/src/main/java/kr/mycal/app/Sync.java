package kr.mycal.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** 달력에서 알람을 받아 예약을 맞춘다. */
final class Sync {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long DAY_MS = 86_400_000L;
    /** 한 번에 하나씩만 맞춘다. */
    private static final ExecutorService LINE = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Sync() { }

    /** 맞춘 뒤 done을 부른다. 문제가 없으면 빈 글자, 있으면 이유를 준다. done은 화면 스레드에서 불린다. */
    static void request(Context context, String why, Consumer<String> done) {
        Context c = context.getApplicationContext();
        LINE.execute(() -> {
            String problem = run(c, why);
            CalendarWidget.refresh(c, problem.isEmpty());    // 알람을 맞춘 뒤에 한다. 위젯에서 문제가 생겨도 알람은 그대로다.
            if (problem.isEmpty()) Backups.autoIfDue(c);    // 인터넷이 되는 것을 확인했으므로 이어서 백업한다.
            if (done != null) MAIN.post(() -> done.accept(problem));
        });
    }

    private static String run(Context c, String why) {
        String key = Store.deviceKey(c);
        if (key.isEmpty()) return "휴대폰이 달력에 연결되어 있지 않습니다.";
        String problem;
        try {
            // 하루에 한 번은 전부 다시 받아, 혹시 어긋난 것이 있으면 바로잡는다.
            boolean fresh = System.currentTimeMillis() - Store.lastFull(c) > DAY_MS;
            JSONObject r = Api.sync(key, fresh ? "" : Store.cursor(c));
            String result;
            synchronized (Store.class) {
                merge(c, r);
                result = reschedule(c);
            }
            Store.synced(c, r.getBoolean("full"));
            if (!result.isEmpty()) Store.log(c, why + ": " + result);
            Push.update(c, r.optJSONObject("push"), r.optBoolean("push_on"));
            return "";
        } catch (Api.ApiException e) {
            if (e.status == 401 && "device_unauthorized".equals(e.code)) {
                disconnected(c);
                return e.getMessage();
            }
            problem = e.getMessage();
        } catch (IOException e) {
            problem = "인터넷에 연결되지 않았거나 서버가 응답하지 않습니다.";
        } catch (JSONException | RuntimeException e) {
            problem = "받은 알람을 읽지 못했습니다(" + e.getClass().getSimpleName() + ").";
        }
        Store.log(c, why + ": 맞추지 못함 - " + problem);
        long now = System.currentTimeMillis();
        if (now - Store.lastSync(c) > DAY_MS && Store.warnOncePerDay(c, now)) {
            Notis.notice(c, "달력과 하루 넘게 맞추지 못했습니다", "그 뒤에 바뀐 알람은 울리지 않을 수 있습니다. 눌러서 확인해 주세요.");
        }
        return problem;
    }

    /** 받은 일정으로 저장해 둔 것을 바꾼다. 알람이 비어 오면 삭제됐거나 울릴 알람이 없는 일정이다. */
    private static void merge(Context c, JSONObject r) throws JSONException {
        JSONObject items = r.getBoolean("full") ? new JSONObject() : Store.items(c);
        JSONArray list = r.getJSONArray("items");
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            if (item.getJSONArray("alarms").length() == 0) items.remove(item.getString("id"));
            else items.put(item.getString("id"), item);
        }
        long until = r.isNull("alarm_off_until") ? 0 : Instant.parse(r.getString("alarm_off_until")).toEpochMilli();
        Store.saveCalendar(c, items, r.getString("cursor"), r.getBoolean("alarm_off"), until);
    }

    /** 저장해 둔 일정으로 예약을 맞춘다. 인터넷 없이도 된다. 달라진 것을 글로 돌려준다. */
    static String reschedule(Context c) throws JSONException {
        synchronized (Store.class) {
            long now = System.currentTimeMillis();
            Planner p = Planner.plan(alarms(c, now), Store.all(c), Store.done(c), now);
            List<Alarm> list = new ArrayList<>(p.keep);
            for (Alarm a : p.set) {
                if (a.id == 0) a.id = Store.nextId(c);
                list.add(a);
            }
            for (Alarm a : p.cancel) Scheduler.unbook(c, a.id);
            Store.saveAll(c, list);
            for (Alarm a : p.set) Scheduler.book(c, a);
            boolean off = Store.isOff(c, now);
            for (Alarm a : list) {
                boolean gone = p.stop.contains(a);
                if (gone || (off && a.ringing && !a.isTest())) {
                    MAIN.post(() -> RingService.finish(c, a.id, gone ? "달력에서 바뀌거나 삭제됨" : "알람 끄기", 0));
                }
            }
            if (p.set.isEmpty() && p.cancel.isEmpty()) return "";
            return "예약 " + p.set.size() + "개, 취소 " + p.cancel.size() + "개";
        }
    }

    private static List<Alarm> alarms(Context c, long now) throws JSONException {
        JSONObject items = Store.items(c);
        List<Alarm> list = new ArrayList<>();
        for (Iterator<String> it = items.keys(); it.hasNext(); ) {
            JSONObject item = items.getJSONObject(it.next());
            JSONArray arr = item.getJSONArray("alarms");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Alarm a = new Alarm();
                a.at = Instant.parse(o.getString("ring_at")).toEpochMilli();
                if (a.at < now - DAY_MS) continue;
                a.key = item.getString("id") + "|" + o.getString("ring_at") + "|" + o.getString("kind");
                a.title = item.getString("title");
                a.info = when(item);
                a.ring = "alarm".equals(o.getString("kind"));
                a.sound = "sound_vibrate".equals(o.getString("sound"));
                a.watchSec = o.getInt("watch_interval_sec");
                a.offMin = o.getInt("auto_stop_min");
                list.add(a);
            }
        }
        return list;
    }

    private static String when(JSONObject item) throws JSONException {
        if (item.getBoolean("all_day")) {
            return LocalDate.parse(item.getString("start_date")).format(DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)) + " 종일";
        }
        return java.time.OffsetDateTime.parse(item.getString("starts_at")).atZoneSameInstant(SEOUL)
                .format(DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm", Locale.KOREAN)) + " 시작";
    }

    /** PC에서 연결을 끊었다. 잃어버린 휴대폰일 수 있으므로 받아 둔 일정도 지운다. */
    private static void disconnected(Context c) {
        synchronized (Store.class) {
            Store.forget(c);
            try {
                reschedule(c);
            } catch (JSONException e) {
                Store.log(c, "오류: 예약을 지우지 못함");
            }
        }
        SyncJob.stop(c);
        Store.log(c, "달력에서 이 휴대폰의 연결을 끊음 → 알람을 모두 취소함");
        Notis.notice(c, "달력 연결이 끊겨 알람이 울리지 않습니다", "앱을 열어 이 휴대폰을 다시 연결해 주세요.");
    }
}
