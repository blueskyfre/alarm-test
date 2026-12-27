package kr.mycal.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

/** 안드로이드에 알람을 예약하고 취소한다. */
final class Scheduler {
    private Scheduler() { }

    private static PendingIntent fireIntent(Context c, int id) {
        Intent i = new Intent(c, AlarmReceiver.class)
                .setAction(AlarmReceiver.FIRE)
                .setData(Uri.parse("alarm:" + id))
                .putExtra("id", id);
        return PendingIntent.getBroadcast(c, id, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean canExact(Context c) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    static void set(Context c, Alarm a) {
        Store.put(c, a);
        book(c, a);
    }

    /** 안드로이드에만 예약한다. 저장은 부르는 쪽에서 한다. */
    static void book(Context c, Alarm a) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent fire = fireIntent(c, a.id);
        if (!canExact(c)) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.at, fire);
            Store.log(c, "주의: 정확한 시각 권한이 없어 늦게 울릴 수 있음");
        } else if (a.ring) {
            PendingIntent show = PendingIntent.getActivity(c, 0, new Intent(c, AlarmActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(a.at, show), fire);
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.at, fire);
        }
    }

    static void cancel(Context c, int id) {
        unbook(c, id);
        Store.remove(c, id);
    }

    static void unbook(Context c, int id) {
        c.getSystemService(AlarmManager.class).cancel(fireIntent(c, id));
    }

    /** 재시작·업데이트로 사라진 예약을 되살린다. */
    static void restore(Context c, String reason) {
        long now = System.currentTimeMillis();
        int restored = 0;
        for (Alarm a : Store.all(c)) {
            if (RingService.isRinging(a.id)) continue;
            if (a.at <= now) {
                if (a.ring && now - a.at <= Planner.LATE_MS) {
                    Store.log(c, "'" + a.title + "' 꺼져 있는 동안 지남 → 바로 울림");
                    a.at = now + 3000;
                    a.again = true;
                } else {
                    Store.log(c, "'" + a.title + "' 꺼져 있는 동안 놓침");
                    if (!Store.isOff(c, now) || a.isTest()) Notis.missed(c, a);
                    Store.addDone(c, a);
                    Store.remove(c, a.id);
                    continue;
                }
            }
            a.ringing = false;
            set(c, a);
            restored++;
        }
        Store.log(c, reason + ": 알람 " + restored + "개 다시 예약");
    }
}
