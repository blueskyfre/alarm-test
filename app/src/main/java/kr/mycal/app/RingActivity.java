package kr.mycal.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 알람이 울릴 때 뜨는 큰 화면. */
public class RingActivity extends Activity {
    /** 다른 것을 누르려던 손가락에 알람이 꺼지지 않게, 화면이 뜬 직후의 누름은 무시한다. */
    private static final long GUARD_MS = 600;
    private static RingActivity open;
    private long shownAt;

    /**
     * 휴대폰을 쓰는 중이면 안드로이드는 알람 화면 대신 위쪽에 작은 메시지만 띄운다.
     * '다른 앱 위에 표시'를 허용했거나 이 앱을 보고 있으면 큰 화면을 직접 연다.
     */
    static void show(Context c) {
        try {
            c.startActivity(new Intent(c, RingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Store.log(c, "알람 화면을 직접 열지 못함 (" + e.getClass().getSimpleName() + ")");
        }
    }

    static void closeIfOpen() {
        if (open != null) open.finishAndRemoveTask();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        open = this;
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        draw();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        draw();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (RingService.currentAlarm() == null) finishAndRemoveTask();
    }

    @Override
    protected void onDestroy() {
        if (open == this) open = null;
        super.onDestroy();
    }

    private void draw() {
        Alarm a = RingService.currentAlarm();
        if (a == null) {
            finishAndRemoveTask();
            return;
        }
        int id = a.id;
        shownAt = SystemClock.elapsedRealtime();
        Ui ui = new Ui(this);
        LinearLayout root = ui.column();
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF22344F);
        root.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(24));

        TextView time = ui.text(new SimpleDateFormat("a h:mm", Locale.KOREA).format(new Date()), 40, 0xFFFFFFFF, true);
        TextView title = ui.text(a.title, 28, 0xFFFFFFFF, true);
        title.setGravity(Gravity.CENTER);
        TextView info = ui.text(a.info.isEmpty() ? "확인을 누를 때까지 울립니다" : a.info, 18, 0xFFD5E0F2, false);

        Button ok = ui.button("확인", 0xFF4A7BD6, 0xFFFFFFFF,
                v -> press(id, 0));
        ok.setTextSize(32);
        ok.setMinWidth(ui.dp(280));
        ok.setMinHeight(ui.dp(150));
        Button later = ui.button("5분 뒤 다시", 0xFFF5DDB0, 0xFF5C3A05,
                v -> press(id, RingService.SNOOZE_MIN));
        later.setTextSize(20);
        later.setMinWidth(ui.dp(280));
        later.setMinHeight(ui.dp(76));

        root.addView(time, Ui.wrap(0, 0));
        root.addView(title, Ui.wrap(0, ui.dp(16)));
        root.addView(info, Ui.wrap(0, ui.dp(8)));
        root.addView(ok, Ui.wrap(0, ui.dp(56)));
        root.addView(later, Ui.wrap(0, ui.dp(20)));
        setContentView(root);
    }

    private void press(int id, int snoozeMin) {
        if (SystemClock.elapsedRealtime() - shownAt < GUARD_MS) return;
        RingService.finish(this, id, "알람 화면", snoozeMin);
    }
}
