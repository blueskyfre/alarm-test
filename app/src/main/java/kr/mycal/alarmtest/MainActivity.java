package kr.mycal.alarmtest;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** 설정 점검, 시험 알람 예약, 기록 보기. */
public class MainActivity extends Activity {
    private static final int[] WATCH_SEC = {3, 5, 10, 30};
    private static final int[] OFF_MIN = {1, 3, 5, 10};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Runnable> checks = new ArrayList<>();
    private Ui ui;
    private RadioButton withSound;
    private TextView booked;
    private TextView log;
    private Button cancelAll;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        Notis.createChannels(this);
        build(state == null || state.getBoolean("sound", true));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("sound", withSound.isChecked());
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        super.onPause();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    // ---------- 화면 ----------

    private void build(boolean sound) {
        LinearLayout page = ui.column();
        page.setBackgroundColor(ui.ground);

        TextView bar = ui.text("알람 시험  " + version(), 20, 0xFFFFFFFF, true);
        bar.setBackgroundColor(ui.bar);
        bar.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
        page.addView(bar, Ui.full(0));

        LinearLayout body = ui.column();
        body.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(28));
        body.addView(settingsCard(), Ui.full(ui.dp(14)));
        body.addView(testCard(sound), Ui.full(ui.dp(14)));
        body.addView(bookedCard(), Ui.full(ui.dp(14)));
        body.addView(logCard(), Ui.full(ui.dp(14)));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(page);
    }

    private LinearLayout settingsCard() {
        LinearLayout card = ui.card("1. 휴대폰 설정 점검");
        addCheck(card, "알림 허용", this::notificationsOn, v -> askNotifications());
        addCheck(card, "정확한 시각에 울리기", () -> Scheduler.canExact(this),
                v -> openSetting(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true));
        addCheck(card, "잠금 화면에 알람 띄우기", this::fullScreenOn,
                v -> openSetting(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, true));
        addCheck(card, "배터리 절약에서 제외", this::batteryFree,
                v -> openSetting(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, true));
        addCheck(card, "알람 음량이 0이 아님", this::volumeOn,
                v -> openSetting(Settings.ACTION_SOUND_SETTINGS, false));
        return card;
    }

    private void addCheck(LinearLayout card, String name, BooleanSupplier ok, View.OnClickListener fix) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(50));
        TextView state = ui.text("", 15, ui.ink, true);
        Button button = ui.button("설정하기", ui.primary, 0xFFFFFFFF, fix);
        row.addView(ui.text(name, 15, ui.ink, false), Ui.grow());
        row.addView(state, Ui.wrap(ui.dp(8), 0));
        row.addView(button, Ui.wrap(ui.dp(10), 0));
        card.addView(row, Ui.full(ui.dp(4)));
        checks.add(() -> {
            boolean good = ok.getAsBoolean();
            state.setText(good ? "정상" : "필요");
            state.setTextColor(good ? ui.ok : ui.warn);
            button.setVisibility(good ? View.GONE : View.VISIBLE);
        });
    }

    private LinearLayout testCard(boolean sound) {
        LinearLayout card = ui.card("2. 시험하기");
        card.addView(ui.text("확인을 누르면 휴대폰과 워치가 함께 멈춥니다. 누르지 않으면 정한 시간 뒤에 저절로 꺼집니다.", 14, ui.sub, false),
                Ui.full(ui.dp(4)));

        RadioGroup mode = new RadioGroup(this);
        mode.setOrientation(LinearLayout.HORIZONTAL);
        withSound = radio("소리+진동");
        RadioButton vibrateOnly = radio("진동만");
        mode.addView(withSound);
        mode.addView(vibrateOnly);
        mode.check(sound ? withSound.getId() : vibrateOnly.getId());
        card.addView(mode, Ui.full(ui.dp(6)));
        addChoice(card, "워치 진동 간격", WATCH_SEC, "초", "watchSec", 5);
        addChoice(card, "자동 꺼짐", OFF_MIN, "분", "offMin", 3);

        LinearLayout row = ui.row();
        row.addView(ui.button("10초 뒤", ui.primary, 0xFFFFFFFF, v -> book("10초 시험", 10, true)), Ui.wrap(0, 0));
        row.addView(ui.button("1분 뒤", ui.primary, 0xFFFFFFFF, v -> book("1분 시험", 60, true)), Ui.wrap(ui.dp(8), 0));
        row.addView(ui.button("5분 뒤", ui.primary, 0xFFFFFFFF, v -> book("5분 시험", 300, true)), Ui.wrap(ui.dp(8), 0));
        card.addView(row, Ui.full(ui.dp(8)));

        LinearLayout row2 = ui.row();
        row2.addView(ui.button("30분 뒤", ui.primary, 0xFFFFFFFF, v -> book("30분 시험", 1800, true)), Ui.wrap(0, 0));
        row2.addView(ui.button("일반 알림 10초 뒤", ui.tint, ui.onTint, v -> book("일반 알림 시험", 10, false)),
                Ui.wrap(ui.dp(8), 0));
        card.addView(row2, Ui.full(ui.dp(8)));
        return card;
    }

    /** 숫자 하나를 고르는 줄. 고른 값은 앱을 다시 열어도 남는다. */
    private void addChoice(LinearLayout card, String name, int[] values, String unit, String key, int def) {
        card.addView(ui.text(name, 15, ui.ink, true), Ui.full(ui.dp(8)));
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        int saved = getPreferences(MODE_PRIVATE).getInt(key, def);
        for (int value : values) {
            RadioButton r = radio(value + unit);
            r.setPadding(ui.dp(2), 0, 0, 0);
            r.setOnClickListener(v -> getPreferences(MODE_PRIVATE).edit().putInt(key, value).apply());
            group.addView(r, new RadioGroup.LayoutParams(0, RadioGroup.LayoutParams.WRAP_CONTENT, 1));
            if (value == saved) group.check(r.getId());
        }
        card.addView(group, Ui.full(0));
    }

    private RadioButton radio(String s) {
        RadioButton r = new RadioButton(this);
        r.setId(View.generateViewId());
        r.setText(s);
        r.setTextSize(15);
        r.setTextColor(ui.ink);
        r.setMinHeight(ui.dp(46));
        r.setPadding(ui.dp(4), 0, ui.dp(20), 0);
        return r;
    }

    private LinearLayout bookedCard() {
        LinearLayout card = ui.card("3. 예약된 알람");
        booked = ui.text("", 15, ui.ink, false);
        card.addView(booked, Ui.full(ui.dp(6)));
        cancelAll = ui.button("모두 취소", ui.danger, ui.onDanger, v -> cancelAll());
        card.addView(cancelAll, Ui.wrap(0, ui.dp(10)));
        return card;
    }

    private LinearLayout logCard() {
        LinearLayout card = ui.card("4. 기록 (최근 것이 위)");
        LinearLayout row = ui.row();
        row.addView(ui.button("기록 복사", ui.primary, 0xFFFFFFFF, v -> copyLog()), Ui.wrap(0, 0));
        row.addView(ui.button("지우기", ui.danger, ui.onDanger, v -> {
            Store.clearLog(this);
            refresh();
        }), Ui.wrap(ui.dp(8), 0));
        card.addView(row, Ui.full(ui.dp(8)));
        log = ui.text("", 13, ui.sub, false);
        card.addView(log, Ui.full(ui.dp(10)));
        return card;
    }

    private void refresh() {
        for (Runnable r : checks) r.run();
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat f = new SimpleDateFormat("HH:mm:ss", Locale.KOREA);
        for (Alarm a : Store.all(this)) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(f.format(new Date(a.at))).append("  ").append(a.title);
            if (a.ringing) {
                sb.append("  (울리는 중)");
            } else {
                long left = Math.max(0, a.at - System.currentTimeMillis()) / 1000;
                sb.append("  (").append(left / 60).append("분 ").append(left % 60).append("초 남음)");
            }
        }
        cancelAll.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
        setIfChanged(booked, sb.length() == 0 ? "예약된 알람이 없습니다." : sb.toString());
        String text = Store.logText(this);
        setIfChanged(log, text.isEmpty() ? "아직 기록이 없습니다." : text);
    }

    private static void setIfChanged(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    // ---------- 동작 ----------

    private void book(String title, int seconds, boolean ring) {
        Alarm a = new Alarm();
        a.id = Store.nextId(this);
        a.at = System.currentTimeMillis() + seconds * 1000L;
        a.title = title;
        a.ring = ring;
        a.sound = withSound.isChecked();
        a.watchSec = getPreferences(MODE_PRIVATE).getInt("watchSec", a.watchSec);
        a.offMin = getPreferences(MODE_PRIVATE).getInt("offMin", a.offMin);
        Scheduler.set(this, a);
        Store.log(this, "'" + title + "' 예약함" + (ring ? (a.sound ? " (소리+진동)" : " (진동만)") : ""));
        Toast.makeText(this, title + " 예약함", Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void cancelAll() {
        for (Alarm a : Store.all(this)) {
            if (a.ringing) RingService.finish(this, a.id, "앱 화면", 0);
            else Scheduler.cancel(this, a.id);
        }
        Store.log(this, "예약을 모두 취소함");
        refresh();
    }

    private void copyLog() {
        String text = "알람 시험 " + version() + " / " + Build.MANUFACTURER + " " + Build.MODEL
                + " / Android " + Build.VERSION.RELEASE
                + "\n알림 " + mark(notificationsOn()) + ", 정확한 시각 " + mark(Scheduler.canExact(this))
                + ", 잠금 화면 " + mark(fullScreenOn()) + ", 배터리 제외 " + mark(batteryFree())
                + ", 알람 음량 " + mark(volumeOn())
                + "\n\n" + Store.logText(this);
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("알람 시험 기록", text));
        Toast.makeText(this, "기록을 복사했습니다", Toast.LENGTH_SHORT).show();
    }

    private static String mark(boolean ok) {
        return ok ? "정상" : "필요";
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    // ---------- 설정 점검 ----------

    private boolean notificationsOn() {
        return getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    private boolean fullScreenOn() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                || getSystemService(NotificationManager.class).canUseFullScreenIntent();
    }

    private boolean batteryFree() {
        return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    }

    private boolean volumeOn() {
        return getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM) > 0;
    }

    private void askNotifications() {
        boolean asked = getPreferences(MODE_PRIVATE).getBoolean("asked", false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && (!asked || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        } else {
            try {
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            } catch (ActivityNotFoundException e) {
                openAppInfo();
            }
        }
    }

    private void openSetting(String action, boolean forThisApp) {
        Intent i = new Intent(action);
        if (forThisApp) i.setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            openAppInfo();
        }
    }

    private void openAppInfo() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
    }
}
