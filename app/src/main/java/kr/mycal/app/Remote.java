package kr.mycal.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;

import java.io.IOException;

/** 울리는 동안 3초마다 서버에 알리고, PC에서 '확인'이나 '5분 뒤 다시'를 누르면 따른다. 인터넷이 없어도 알람은 그대로 울린다. */
final class Remote {
    private static final long EVERY_MS = 3000;
    private static volatile Thread running;

    private Remote() { }

    static void start(Context context, Alarm a) {
        Context c = context.getApplicationContext();
        String key = Store.deviceKey(c);
        if (key.isEmpty()) return;
        String name = a.isTest() ? "test|" + a.id : a.key;
        int id = a.id;
        String title = a.title;
        String info = a.info;
        Thread t = new Thread(() -> {
            Thread me = Thread.currentThread();
            while (running == me) {
                try {
                    String command = Api.ring(key, name, title, info, true);
                    if (command != null && running == me) {
                        int again = "snooze".equals(command) ? RingService.SNOOZE_MIN : 0;
                        new Handler(Looper.getMainLooper()).post(() -> RingService.finish(c, id, "PC 화면", again));
                        break;
                    }
                } catch (IOException | JSONException e) {
                    // 다음 차례에 다시 해 본다.
                }
                try {
                    Thread.sleep(EVERY_MS);
                } catch (InterruptedException e) {
                    break;
                }
            }
            Thread.interrupted();   // 멈추라는 신호가 남아 있으면 아래 전송이 끊긴다
            try {
                Api.ring(key, name, title, info, false);
            } catch (IOException | JSONException e) {
                // 서버는 소식이 끊긴 알람을 저절로 감춘다.
            }
        });
        running = t;
        t.start();
    }

    static void stop() {
        Thread t = running;
        running = null;
        if (t != null) t.interrupt();
    }
}
