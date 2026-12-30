package kr.mycal.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.List;

/** 홈 화면의 달력 위젯. 받아 둔 일정으로 그리므로 인터넷이 없어도 보인다. */
public class CalendarWidget extends AppWidgetProvider {
    private static final String PREV = "kr.mycal.app.widget.PREV";
    private static final String NEXT = "kr.mycal.app.widget.NEXT";
    private static final String NOW = "kr.mycal.app.widget.NOW";
    private static final String MONTH = "kr.mycal.app.widget.MONTH";
    private static final String LIST = "kr.mycal.app.widget.LIST";
    /** 날짜가 바뀌거나 오늘 일정이 끝났을 때 */
    private static final String TICK = "kr.mycal.app.widget.TICK";
    /** 이보다 좁으면 넘기는 버튼과 '오늘'을 뺀다. */
    private static final int NARROW_DP = 300;

    private static final int[] ROWS = {R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5};
    private static final int[] CELLS = {
            R.id.c0, R.id.c1, R.id.c2, R.id.c3, R.id.c4, R.id.c5, R.id.c6,
            R.id.c7, R.id.c8, R.id.c9, R.id.c10, R.id.c11, R.id.c12, R.id.c13,
            R.id.c14, R.id.c15, R.id.c16, R.id.c17, R.id.c18, R.id.c19, R.id.c20,
            R.id.c21, R.id.c22, R.id.c23, R.id.c24, R.id.c25, R.id.c26, R.id.c27,
            R.id.c28, R.id.c29, R.id.c30, R.id.c31, R.id.c32, R.id.c33, R.id.c34,
            R.id.c35, R.id.c36, R.id.c37, R.id.c38, R.id.c39, R.id.c40, R.id.c41};

    static ZonedDateTime now() {
        return ZonedDateTime.now(WidgetRules.SEOUL);
    }

    private static int[] ids(Context c) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, CalendarWidget.class));
    }

    /**
     * 달력과 맞춘 뒤 부른다. 바뀐 일정을 받아 위젯을 다시 그린다. 화면과 다른 스레드에서 부른다.
     * 여기서 생긴 문제가 알람에 번지지 않게 모두 이 안에서 끝낸다.
     */
    static void refresh(Context c, boolean online) {
        try {
            if (ids(c).length == 0) return;
            String key = Store.deviceKey(c);
            if (key.isEmpty()) WidgetStore.forget(c);
            else if (online) fetch(c, key);
            renderAll(c);
        } catch (RuntimeException | OutOfMemoryError e) {
            report(c, "위젯을 새로 고치지 못함(" + e.getClass().getSimpleName() + ")");
        }
    }

    private static void fetch(Context c, String key) {
        try {
            JSONObject r = Api.calendar(key, WidgetStore.sign(c));
            WidgetStore.save(c, r, System.currentTimeMillis());
        } catch (Api.ApiException e) {
            report(c, e.status == 404 ? "웹 업데이트가 필요합니다." : e.getMessage());
        } catch (IOException e) {
            report(c, "인터넷에 연결되지 않았거나 서버가 응답하지 않습니다.");
        } catch (JSONException e) {
            report(c, "받은 일정을 읽지 못했습니다.");
        }
    }

    /** 같은 문제가 이어지면 한 번만 적는다. 알람의 기록이 밀려나지 않게 한다. */
    private static void report(Context c, String problem) {
        if (WidgetStore.setProblem(c, problem)) Store.log(c, "위젯: " + problem);
    }

    static void renderAll(Context c) {
        for (int id : ids(c)) render(c, id);
        tick(c);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction() == null ? "" : intent.getAction();
        int id = intent.getIntExtra("widget", 0);
        LocalDate today = now().toLocalDate();
        switch (action) {
            case PREV: WidgetStore.setStep(c, id, WidgetStore.step(c, id, today) - 1, today); break;
            case NEXT: WidgetStore.setStep(c, id, WidgetStore.step(c, id, today) + 1, today); break;
            case NOW: WidgetStore.setStep(c, id, 0, today); break;
            case MONTH: WidgetStore.setList(c, id, false); break;
            case LIST: WidgetStore.setList(c, id, true); break;
            case TICK:
            case Intent.ACTION_TIME_CHANGED:
            case Intent.ACTION_TIMEZONE_CHANGED: renderAll(c); return;
            default: super.onReceive(c, intent); return;
        }
        render(c, id);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        for (int id : ids) render(c, id);
        tick(c);
        SyncJob.once(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle options) {
        render(c, id);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        for (int id : ids) WidgetStore.delete(c, id);
    }

    @Override
    public void onDisabled(Context c) {
        c.getSystemService(AlarmManager.class).cancel(tickIntent(c));
        WidgetStore.forget(c);
    }

    // ---------- 다시 그릴 때 ----------

    private static PendingIntent tickIntent(Context c) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, CalendarWidget.class).setAction(TICK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** 자정이나 오늘 일정이 끝나는 때에 다시 그린다. 화면이 꺼져 있으면 깨우지 않고, 켜질 때 그린다. */
    private static void tick(Context c) {
        if (ids(c).length == 0) return;
        WidgetStore.Data data = WidgetStore.data(c);
        long at = WidgetRules.nextTick(data == null ? List.of() : data.entries, now());
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (Scheduler.canExact(c)) am.setExact(AlarmManager.RTC, at, tickIntent(c));
        else am.set(AlarmManager.RTC, at, tickIntent(c));
    }

    // ---------- 그리기 ----------

    static void render(Context c, int id) {
        if (id == 0) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        ZonedDateTime now = now();
        LocalDate today = now.toLocalDate();
        WidgetStore.Config config = WidgetStore.config(c, id);
        WidgetLook look = WidgetLook.of(c, config);
        WidgetStore.Data data = WidgetStore.data(c);
        boolean list = WidgetStore.isList(c, id);
        int step = WidgetStore.step(c, id, today);
        YearMonth month = YearMonth.from(today).plusMonths(step);
        LocalDate from = today.plusDays((long) step * WidgetRules.LIST_DAYS);

        Bundle o = manager.getAppWidgetOptions(id);
        boolean upright = c.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
        int width = o.getInt(upright ? AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH : AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
        int height = o.getInt(upright ? AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT : AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        if (width <= 0) width = 340;
        if (height <= 0) height = 480;

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        header(c, v, id, look, config, list, step != 0, width, YearMonth.from(list ? from : month.atDay(1)), today);

        long ok = WidgetStore.lastOk(c);
        boolean stale = data != null && ok > 0 && System.currentTimeMillis() - ok > WidgetRules.STALE_MS;
        v.setViewVisibility(R.id.stale, stale ? View.VISIBLE : View.GONE);
        if (stale) v.setTextViewText(R.id.stale, asOf(ok) + " 기준 · 인터넷 연결을 확인해 주세요");

        String message = message(c, data, list ? from : month.atDay(1));
        v.setViewVisibility(R.id.message, message.isEmpty() ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.month_box, message.isEmpty() && !list ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.list_box, message.isEmpty() && list ? View.VISIBLE : View.GONE);
        if (!message.isEmpty()) {
            v.setTextViewText(R.id.message, message);
            v.setTextColor(R.id.message, look.sub);
            v.setOnClickPendingIntent(R.id.message, activity(c, id, "app", new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), false));
        } else if (list) {
            list(c, v, id, look);
        } else {
            month(c, v, id, look, config, data, month, today, width, height - 60 - (stale ? 30 : 0));
        }
        manager.updateAppWidget(id, v);
        if (message.isEmpty() && list) manager.notifyAppWidgetViewDataChanged(id, R.id.rows);
    }

    private static String asOf(long at) {
        ZonedDateTime t = Instant.ofEpochMilli(at).atZone(WidgetRules.SEOUL);
        return String.format(java.util.Locale.KOREA, "%d월 %d일 %02d:%02d", t.getMonthValue(), t.getDayOfMonth(), t.getHour(), t.getMinute());
    }

    /** 일정을 보일 수 없을 때의 안내. 보일 수 있으면 빈 글자 */
    private static String message(Context c, WidgetStore.Data data, LocalDate first) {
        if (Store.deviceKey(c).isEmpty()) return "이 휴대폰이 달력에 연결되어 있지 않습니다.\n눌러서 앱을 열고 연결해 주세요.";
        if (data == null) {
            String problem = WidgetStore.problem(c);
            return problem.isEmpty() ? "일정을 받고 있습니다…" : "일정을 받지 못했습니다.\n" + problem;
        }
        LocalDate last = first.plusDays(6);
        return data.has(first) && data.has(last) ? "" : "위젯에는 지난달부터 12달 뒤까지 보입니다.\n더 먼 날짜는 눌러서 앱에서 봐 주세요.";
    }

    private static void header(Context c, RemoteViews v, int id, WidgetLook look, WidgetStore.Config config, boolean list, boolean away, int width, YearMonth month, LocalDate today) {
        int alpha = Math.round(255 * (100 - config.clear) / 100f);
        tint(v, R.id.card, look.card);
        v.setInt(R.id.card, "setImageAlpha", alpha);
        tint(v, R.id.head, look.head);
        v.setInt(R.id.head, "setImageAlpha", alpha);

        boolean otherYear = month.getYear() != today.getYear();
        v.setViewVisibility(R.id.year, otherYear ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.year, month.getYear() + "년");
        v.setTextColor(R.id.year, look.sub);
        v.setTextViewText(R.id.title, month.getMonthValue() + "월");
        v.setTextColor(R.id.title, look.ink);

        boolean narrow = width < NARROW_DP;
        v.setViewVisibility(R.id.now, away && !narrow ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.prev, narrow ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.next, narrow ? View.GONE : View.VISIBLE);
        for (int back : new int[]{R.id.now_back, R.id.prev_back, R.id.next_back}) tint(v, back, look.button);
        v.setTextColor(R.id.now_text, look.onButton);
        tint(v, R.id.prev_icon, look.onButton);
        tint(v, R.id.next_icon, look.onButton);
        tint(v, R.id.to_month_back, list ? look.button : look.primary);
        v.setTextColor(R.id.to_month_text, list ? look.onButton : 0xFFFFFFFF);
        tint(v, R.id.to_list_back, list ? look.primary : look.button);
        v.setTextColor(R.id.to_list_text, list ? 0xFFFFFFFF : look.onButton);
        tint(v, R.id.add_back, look.primary);
        v.setContentDescription(R.id.prev, list ? "이전 7일" : "이전 달");
        v.setContentDescription(R.id.next, list ? "다음 7일" : "다음 달");

        v.setOnClickPendingIntent(R.id.prev, broadcast(c, id, PREV));
        v.setOnClickPendingIntent(R.id.next, broadcast(c, id, NEXT));
        v.setOnClickPendingIntent(R.id.now, broadcast(c, id, NOW));
        v.setOnClickPendingIntent(R.id.to_month, broadcast(c, id, MONTH));
        v.setOnClickPendingIntent(R.id.to_list, broadcast(c, id, LIST));
        v.setOnClickPendingIntent(R.id.add, activity(c, id, "add", DayActivity.open(c, id, null, null, true), false));
    }

    private static void tint(RemoteViews v, int view, int color) {
        v.setInt(view, "setColorFilter", color);
    }

    private static void month(Context c, RemoteViews v, int id, WidgetLook look, WidgetStore.Config config, WidgetStore.Data data, YearMonth month, LocalDate today, int width, int height) {
        List<WidgetEntry> entries = data.shown(config);
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        // 위젯에 넣을 수 있는 그림의 크기에는 한도(화면의 1.5배)가 있어, 화면보다 크지 않게 한다.
        float scale = m.density * (float) Math.min(1, Math.sqrt((double) m.widthPixels * m.heightPixels / (width * m.density * Math.max(1, height) * m.density)));
        Bitmap art = Bitmap.createBitmap(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        canvas.scale(scale, scale);
        WidgetArt.month(canvas, width, height, month, entries, today, look, config.hide, config.big);
        v.setImageViewBitmap(R.id.art, art);

        LocalDate start = WidgetRules.gridStart(month);
        int weeks = WidgetRules.weeks(month);
        for (int w = 0; w < ROWS.length; w++) v.setViewVisibility(ROWS[w], w < weeks ? View.VISIBLE : View.GONE);
        for (int i = 0; i < weeks * 7; i++) {
            LocalDate d = start.plusDays(i);
            v.setContentDescription(CELLS[i], WidgetRules.day(d.toString()) + ", 일정 " + WidgetRules.count(entries, d) + "개");
            v.setOnClickPendingIntent(CELLS[i], activity(c, id, "day" + i, DayActivity.open(c, id, d, null, false), false));
        }
    }

    private static void list(Context c, RemoteViews v, int id, WidgetLook look) {
        v.setRemoteAdapter(R.id.rows, new Intent(c, WidgetRows.class).putExtra("widget", id).setData(Uri.parse("linkcal-widget:rows/" + id)));
        v.setEmptyView(R.id.rows, R.id.empty);
        v.setTextColor(R.id.empty, look.sub);
        // 줄마다의 날짜와 일정은 WidgetRows가 채우므로 바꿀 수 있는 것으로 만든다. 여는 화면은 DayActivity로 정해져 있다.
        v.setPendingIntentTemplate(R.id.rows, activity(c, id, "row", DayActivity.open(c, id, null, null, false), true));
    }

    // ---------- 눌렀을 때 ----------

    private static PendingIntent broadcast(Context c, int id, String action) {
        Intent i = new Intent(c, CalendarWidget.class).setAction(action).putExtra("widget", id).setData(Uri.parse("linkcal-widget:" + id));
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** name이 다르면 서로 다른 버튼이다. */
    private static PendingIntent activity(Context c, int id, String name, Intent i, boolean fill) {
        i.setData(Uri.parse("linkcal-widget:" + id + "/" + name));
        int change = fill && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : fill ? 0 : PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | change);
    }
}
