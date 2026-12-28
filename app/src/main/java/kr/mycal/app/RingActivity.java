package kr.mycal.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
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
    private static final int TOP = 0xFF22365C;
    private static final int BOTTOM = 0xFF0F1828;
    private static RingActivity open;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView day;
    private TextView clock;
    private long shownAt;

    /** 울리는 동안 시각이 바뀌면 화면의 시계도 바꾼다. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Date now = new Date();
            day.setText(new SimpleDateFormat("M월 d일 (E)  a", Locale.KOREA).format(now));
            clock.setText(new SimpleDateFormat("h:mm", Locale.KOREA).format(now));
            handler.postDelayed(this, 1000);
        }
    };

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
        handler.removeCallbacksAndMessages(null);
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
        getWindow().setStatusBarColor(TOP);
        getWindow().setNavigationBarColor(BOTTOM);
        LinearLayout root = ui.column();
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{TOP, BOTTOM}));
        root.setPadding(ui.dp(24), ui.dp(28), ui.dp(24), ui.dp(28));

        // 지금 시각
        day = ui.text("", 17, 0xFFB9C8E4, false);
        clock = ui.text("", 68, 0xFFFFFFFF, false);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setLineSpacing(0, 1);
        clock.setIncludeFontPadding(false);
        root.addView(day, Ui.wrap(0, 0));
        root.addView(clock, Ui.wrap(0, ui.dp(4)));
        root.addView(space(1));

        // 어떤 일정인지
        LinearLayout card = ui.column();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(ui.box(0xFF2A3E62, 20, 0));
        card.setPadding(ui.dp(22), ui.dp(20), ui.dp(22), ui.dp(20));
        TextView title = ui.text(a.title, 26, 0xFFFFFFFF, true);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title, Ui.full(0));
        if (!a.info.isEmpty()) {
            TextView info = ui.text(a.info, 17, 0xFFC9D8F3, false);
            info.setGravity(Gravity.CENTER);
            card.addView(info, Ui.full(ui.dp(6)));
        }
        root.addView(card, Ui.full(0));
        root.addView(space(1));

        // 버튼. 작은 휴대폰에서도 화면을 넘지 않게 높이에 맞춘다.
        RingButton ok = new RingButton(this);
        ok.setOnClickListener(v -> press(id, 0));
        int size = Math.min(ui.dp(248), getResources().getDisplayMetrics().heightPixels * 34 / 100);
        root.addView(ok, new LinearLayout.LayoutParams(size, size));
        Button later = ui.button(RingService.SNOOZE_MIN + "분 뒤 다시 울리기", 0xFF3B5380, 0xFFFFFFFF, v -> press(id, RingService.SNOOZE_MIN));
        later.setTextSize(17);
        later.setMinHeight(ui.dp(58));
        later.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), ui.box(0xFF3B5380, 29, 0), null));
        later.setPadding(ui.dp(30), 0, ui.dp(30), 0);
        root.addView(later, Ui.wrap(0, ui.dp(14)));
        TextView hint = ui.text(RingService.isQuiet() ? "휴대폰이 무음 모드라 소리와 진동 없이 화면으로만 알립니다. 화면은 곧 꺼집니다." : "확인을 누르면 워치에서도 함께 멈춥니다. 누르지 않으면 " + a.offMin + "분 뒤 꺼집니다.", 13, 0xFF9FB2D3, false);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, Ui.wrap(0, ui.dp(16)));
        setContentView(root);
        handler.removeCallbacks(tick);
        tick.run();
    }

    private View space(float weight) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, 0, weight));
        return v;
    }

    private void press(int id, int snoozeMin) {
        if (SystemClock.elapsedRealtime() - shownAt < GUARD_MS) return;
        RingService.finish(this, id, "알람 화면", snoozeMin);
    }
}
