package kr.mycal.alarmtest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/** 예약 시각이 되었을 때와, 알림의 버튼을 눌렀을 때 실행된다. */
public class AlarmReceiver extends BroadcastReceiver {
    static final String FIRE = "kr.mycal.alarmtest.FIRE";
    static final String CONFIRM = "kr.mycal.alarmtest.CONFIRM";
    static final String SNOOZE = "kr.mycal.alarmtest.SNOOZE";
    static final String SWIPED = "kr.mycal.alarmtest.SWIPED";

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        int id = intent.getIntExtra("id", 0);
        String where = intent.getStringExtra("where");
        if (action == null) return;
        switch (action) {
            case FIRE:
                fire(c, id);
                break;
            case CONFIRM:
                RingService.finish(c, id, where, 0);
                break;
            case SNOOZE:
                RingService.finish(c, id, where, RingService.SNOOZE_MIN);
                break;
            case SWIPED:
                if (RingService.isRinging(id)) {
                    Store.log(c, where + "을 밀어서 지움 (알람은 계속 울림)");
                }
                break;
            default:
                break;
        }
    }

    private void fire(Context c, int id) {
        Alarm a = Store.get(c, id);
        if (a == null) return;
        long lateSec = Math.max(0, System.currentTimeMillis() - a.at) / 1000;
        Store.log(c, "'" + a.title + "' 시각이 됨 (" + lateSec + "초 늦음)");
        if (!a.ring) {
            Notis.once(c, a);
            Store.remove(c, id);
            return;
        }
        a.ringing = true;
        Store.put(c, a);
        // 서비스가 시작되기 전에 휴대폰이 다시 잠들지 않게 잠깐 깨워 둔다.
        c.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alarmtest:start")
                .acquire(10_000);
        try {
            c.startForegroundService(new Intent(c, RingService.class).putExtra("id", id));
        } catch (RuntimeException e) {
            Store.log(c, "오류: 알람을 울리지 못함 (" + e.getClass().getSimpleName() + ")");
            Notis.watch(c, a, 1);
        }
    }
}
