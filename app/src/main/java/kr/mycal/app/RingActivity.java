package kr.mycal.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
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
    private static RingActivity open;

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
                v -> RingService.finish(this, id, "알람 화면", 0));
        ok.setTextSize(24);
        ok.setMinWidth(ui.dp(200));
        ok.setMinHeight(ui.dp(84));
        Button later = ui.button("5분 뒤 다시", 0xFFF5DDB0, 0xFF5C3A05,
                v -> RingService.finish(this, id, "알람 화면", RingService.SNOOZE_MIN));
        later.setTextSize(18);
        later.setMinWidth(ui.dp(200));
        later.setMinHeight(ui.dp(60));

        root.addView(time, Ui.wrap(0, 0));
        root.addView(title, Ui.wrap(0, ui.dp(16)));
        root.addView(info, Ui.wrap(0, ui.dp(8)));
        root.addView(ok, Ui.wrap(0, ui.dp(56)));
        root.addView(later, Ui.wrap(0, ui.dp(20)));
        setContentView(root);
    }
}
