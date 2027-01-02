package kr.mycal.app;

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

import org.json.JSONException;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** 알람 점검: 달력 연결, 휴대폰 설정, 알람 소리, 다음 알람, 시험, 업데이트, 기록. */
public class AlarmActivity extends Activity {
    private static final int MAX_SHOWN = 10;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Runnable> checks = new ArrayList<>();
    private Ui ui;
    private RadioButton withSound;
    private TextView booked;
    private TextView sound;
    private TextView log;
    private Button cancelTests;
    private TextView link;
    private TextView linkMessage;
    private Button connect;
    private Button syncNow;
    private TextView updateMessage;
    private Button update;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        Notis.createChannels(this);
        build(state == null || state.getBoolean("sound", true));
        if (state == null && getIntent().getBooleanExtra("connect", false)) connect();
        if (state == null && getIntent().getBooleanExtra("bigScreen", false)) askBigScreen();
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

        LinearLayout bar = ui.row();
        bar.setBackgroundColor(ui.bar);
        bar.setPadding(ui.dp(18), ui.dp(8), ui.dp(12), ui.dp(8));
        bar.addView(ui.text("알람 점검", 20, 0xFFFFFFFF, true), Ui.grow());
        bar.addView(ui.button("달력으로", 0xFF3F5A82, 0xFFFFFFFF, v -> finish()), Ui.wrap(0, 0));
        page.addView(bar, Ui.full(0));

        LinearLayout body = ui.column();
        body.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(28));
        body.addView(linkCard(), Ui.full(ui.dp(14)));
        body.addView(settingsCard(), Ui.full(ui.dp(14)));
        body.addView(soundCard(), Ui.full(ui.dp(14)));
        body.addView(bookedCard(), Ui.full(ui.dp(14)));
        body.addView(testCard(sound), Ui.full(ui.dp(14)));
        body.addView(backupCard(), Ui.full(ui.dp(14)));
        body.addView(updateCard(), Ui.full(ui.dp(14)));
        body.addView(logCard(), Ui.full(ui.dp(14)));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(page);
    }

    private LinearLayout linkCard() {
        LinearLayout card = ui.card("달력 연결");
        link = ui.text("", 15, ui.ink, false);
        card.addView(link, Ui.full(ui.dp(6)));
        LinearLayout row = ui.row();
        connect = ui.button("이 휴대폰 연결", ui.primary, 0xFFFFFFFF, v -> connect());
        syncNow = ui.button("지금 맞추기", ui.primary, 0xFFFFFFFF, v -> sync("직접 맞추기"));
        row.addView(connect, Ui.wrap(0, 0));
        row.addView(syncNow, Ui.wrap(0, 0));
        card.addView(row, Ui.full(ui.dp(10)));
        linkMessage = message(card);
        return card;
    }

    private TextView message(LinearLayout card) {
        TextView t = ui.text("", 14, ui.sub, false);
        t.setVisibility(View.GONE);
        card.addView(t, Ui.full(ui.dp(10)));
        return t;
    }

    private static void show(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private LinearLayout settingsCard() {
        LinearLayout card = ui.card("휴대폰 설정 점검");
        addCheck(card, "알림 허용", this::notificationsOn, v -> askNotifications());
        addCheck(card, "정확한 시각에 울리기", () -> Scheduler.canExact(this),
                v -> openSetting(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true));
        addCheck(card, "잠금 화면에 알람 띄우기", this::fullScreenOn,
                v -> openSetting(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, true));
        addCheck(card, "쓰는 중에도 큰 화면으로 띄우기", () -> Settings.canDrawOverlays(this), v -> askBigScreen());
        addCheck(card, "배터리 절약에서 제외", this::batteryFree,
                v -> openSetting(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, true));
        addCheck(card, "알람 음량이 0이 아님", this::volumeOn,
                v -> openSetting(Settings.ACTION_SOUND_SETTINGS, false));
        card.addView(ui.text("워치에서도 울리려면 Galaxy Wearable 앱의 알림 설정에서 'LinkCal'을 켜 주세요.", 14, ui.sub, false), Ui.full(ui.dp(8)));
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
        LinearLayout card = ui.card("시험하기");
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

        LinearLayout row = ui.row();
        row.addView(ui.button("10초 뒤", ui.primary, 0xFFFFFFFF, v -> book("10초 시험", 10, true)), Ui.wrap(0, 0));
        row.addView(ui.button("1분 뒤", ui.primary, 0xFFFFFFFF, v -> book("1분 시험", 60, true)), Ui.wrap(ui.dp(8), 0));
        row.addView(ui.button("5분 뒤", ui.primary, 0xFFFFFFFF, v -> book("5분 시험", 300, true)), Ui.wrap(ui.dp(8), 0));
        card.addView(row, Ui.full(ui.dp(8)));

        LinearLayout row2 = ui.row();
        row2.addView(ui.button("30분 뒤", ui.primary, 0xFFFFFFFF, v -> book("30분 시험", 1800, true)), Ui.wrap(0, 0));
        card.addView(row2, Ui.full(ui.dp(8)));
        cancelTests = ui.button("시험 취소", ui.danger, ui.onDanger, v -> cancelTests());
        card.addView(cancelTests, Ui.wrap(0, ui.dp(8)));
        return card;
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
        LinearLayout card = ui.card("다음 알람");
        booked = ui.text("", 15, ui.ink, false);
        card.addView(booked, Ui.full(ui.dp(6)));
        return card;
    }

    private LinearLayout soundCard() {
        LinearLayout card = ui.card("알람 소리");
        sound = ui.text("", 15, ui.ink, false);
        card.addView(sound, Ui.full(ui.dp(6)));
        card.addView(ui.button("소리 고르기", ui.primary, 0xFFFFFFFF, v -> startActivity(new Intent(this, SoundActivity.class))), Ui.wrap(0, ui.dp(10)));
        return card;
    }

    private LinearLayout backupCard() {
        LinearLayout card = ui.card("백업");
        card.addView(ui.text("자동 백업을 설정하고, 저장한 백업 파일을 보거나 지웁니다.", 14, ui.sub, false), Ui.full(ui.dp(4)));
        card.addView(ui.button("백업 열기", ui.primary, 0xFFFFFFFF, v -> startActivity(new Intent(this, BackupActivity.class))), Ui.wrap(0, ui.dp(10)));
        return card;
    }

    private LinearLayout updateCard() {
        LinearLayout card = ui.card("앱 업데이트");
        card.addView(ui.text("지금 버전 " + BuildConfig.VERSION_NAME, 15, ui.ink, false), Ui.full(ui.dp(6)));
        update = ui.button("업데이트", ui.primary, 0xFFFFFFFF, v -> update());
        card.addView(update, Ui.wrap(0, ui.dp(10)));
        updateMessage = message(card);
        return card;
    }

    private LinearLayout logCard() {
        LinearLayout card = ui.card("기록 (최근 것이 위)");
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
        refreshLink();
        setIfChanged(sound, Sounds.picked(this).name);
        long now = System.currentTimeMillis();
        SimpleDateFormat f = new SimpleDateFormat("M월 d일 (E) HH:mm", Locale.KOREA);
        StringBuilder sb = new StringBuilder();
        List<Alarm> all = Store.all(this);
        boolean tests = false;
        int shown = 0;
        for (Alarm a : all) {
            tests |= a.isTest();
            if (++shown > MAX_SHOWN) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(f.format(new Date(a.at))).append(a.ring ? "  알람  " : "  알림  ").append(a.title);
            if (a.ringing) sb.append("  (울리는 중)");
            else if (a.at - now < 3_600_000L) {
                long left = Math.max(0, a.at - now) / 1000;
                sb.append("  (").append(left / 60).append("분 ").append(left % 60).append("초 남음)");
            }
        }
        if (all.size() > MAX_SHOWN) sb.append("\n그 밖에 ").append(all.size() - MAX_SHOWN).append("개");
        cancelTests.setVisibility(tests ? View.VISIBLE : View.GONE);
        setIfChanged(booked, sb.length() == 0 ? "앞으로 30일 안에 울릴 알람이 없습니다." : sb.toString());
        String text = Store.logText(this);
        setIfChanged(log, text.isEmpty() ? "아직 기록이 없습니다." : text);
    }

    private void refreshLink() {
        boolean on = !Store.deviceKey(this).isEmpty();
        connect.setVisibility(on ? View.GONE : View.VISIBLE);
        syncNow.setVisibility(on ? View.VISIBLE : View.GONE);
        SimpleDateFormat f = new SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA);
        long last = Store.lastSync(this);
        String text = !on ? "아직 연결하지 않았습니다. 연결해야 달력의 알람이 울립니다."
                : "연결됨 · 마지막으로 맞춘 시각: " + (last == 0 ? "없음" : f.format(new Date(last)));
        long now = System.currentTimeMillis();
        if (on) text += Push.ready(this) ? "\n바로 전달: 켜짐" : "\n바로 전달: 꺼짐 (약 15분마다 맞춥니다)";
        boolean off = on && Store.isOff(this, now);
        if (off) {
            long until = Store.offUntil(this);
            text += "\n알람 꺼짐: " + (until == 0 ? "다시 켤 때까지" : f.format(new Date(until)) + "까지") + ". 달력의 '알람 꺼짐'을 누르면 다시 켜집니다.";
        }
        setIfChanged(link, text);
        link.setTextColor(!on || off ? ui.warn : ui.ink);
    }

    private static void setIfChanged(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    // ---------- 동작 ----------

    /** 앱에서 로그인한 상태로 연결 키를 받아 저장하고, 앞으로 울릴 알람을 모두 받는다. */
    private void connect() {
        connect.setEnabled(false);
        show(linkMessage, "연결하고 있습니다…");
        new Thread(() -> {
            String problem = "";
            try {
                if (Store.deviceKey(this).isEmpty()) Store.saveDeviceKey(this, Api.connect(MainActivity.deviceName()));
            } catch (Api.ApiException e) {
                problem = e.status == 401 ? "먼저 달력 화면에서 로그인해 주세요." : e.getMessage();
            } catch (IOException | JSONException e) {
                problem = "인터넷 연결을 확인하고 다시 해 주세요.";
            }
            String text = problem;
            handler.post(() -> {
                connect.setEnabled(true);
                if (!text.isEmpty()) {
                    show(linkMessage, text);
                    return;
                }
                Store.log(this, "이 휴대폰을 달력에 연결함");
                SyncJob.start(this);
                sync("연결한 뒤 처음 맞추기");
                if (!notificationsOn()) askNotifications();
            });
        }).start();
    }

    private void sync(String why) {
        syncNow.setEnabled(false);
        show(linkMessage, "맞추고 있습니다…");
        Sync.request(this, why, problem -> {
            syncNow.setEnabled(true);
            show(linkMessage, problem.isEmpty() ? "달력과 맞췄습니다." : problem);
            refresh();
        });
    }

    private void update() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            show(updateMessage, "'이 출처 허용'을 켜고 돌아와 다시 눌러 주세요.");
            openSetting(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, true);
            return;
        }
        update.setEnabled(false);
        show(updateMessage, "새 버전을 확인하고 있습니다…");
        Consumer<String> say = text -> {
            update.setEnabled(true);
            show(updateMessage, text);
        };
        Updater.check(r -> {
            show(updateMessage, "새 버전 1." + r.code + "을 내려받고 있습니다…");
            Updater.install(this, r, say);
        }, say);
    }

    private void book(String title, int seconds, boolean ring) {
        Alarm a = new Alarm();
        a.id = Store.nextId(this);
        a.at = System.currentTimeMillis() + seconds * 1000L;
        a.title = title;
        a.ring = ring;
        a.sound = withSound.isChecked();
        Scheduler.set(this, a);
        Store.log(this, "'" + title + "' 예약함" + (ring ? (a.sound ? " (소리+진동)" : " (진동만)") : ""));
        Toast.makeText(this, title + " 예약함", Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void cancelTests() {
        for (Alarm a : Store.all(this)) {
            if (!a.isTest()) continue;
            if (a.ringing) RingService.finish(this, a.id, "알람 점검 화면", 0);
            else Scheduler.cancel(this, a.id);
        }
        Store.log(this, "시험 알람을 취소함");
        refresh();
    }

    private void copyLog() {
        String text = "LinkCal 앱 " + BuildConfig.VERSION_NAME + " / " + Build.MANUFACTURER + " " + Build.MODEL
                + " / Android " + Build.VERSION.RELEASE
                + "\n알림 " + mark(notificationsOn()) + ", 정확한 시각 " + mark(Scheduler.canExact(this))
                + ", 잠금 화면 " + mark(fullScreenOn()) + ", 큰 화면 " + mark(Settings.canDrawOverlays(this)) + ", 배터리 제외 " + mark(batteryFree())
                + ", 알람 음량 " + mark(volumeOn())
                + "\n" + link.getText()
                + "\n\n[예약]\n" + booked.getText()
                + "\n\n[기록]\n" + Store.logText(this);
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("LinkCal 앱 기록", text));
        Toast.makeText(this, "기록을 복사했습니다", Toast.LENGTH_SHORT).show();
    }

    private static String mark(boolean ok) {
        return ok ? "정상" : "필요";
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

    private void askBigScreen() {
        openSetting(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true);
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
