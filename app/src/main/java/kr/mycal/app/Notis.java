package kr.mycal.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** 휴대폰과 워치에 보내는 알림. */
final class Notis {
    static final int RING_ID = 1;
    private static final int NOTICE_ID = 2;
    private static final int BACKUP_ID = 3;
    private static final int QUIET_ID = 4;
    private static final int MISSED_BASE = 100_000;
    private static final int WATCH_A = 11;
    private static final int WATCH_B = 12;

    private static final String CH_RING = "ring";
    private static final String CH_WATCH = "watch";
    private static final String CH_NOTICE = "notice";
    private static final String CH_VIBRATE = "vibrate";
    private static final String CH_MISSED = "missed";
    private static final String CH_BACKUP = "backup";

    private Notis() { }

    static void createChannels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);

        // 소리와 진동은 RingService가 직접 낸다.
        NotificationChannel ring = new NotificationChannel(CH_RING, "알람 화면", NotificationManager.IMPORTANCE_HIGH);
        ring.setSound(null, null);
        ring.enableVibration(false);
        ring.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

        // 수업·회의 중에 휴대폰 소리가 나지 않도록 진동만 켠다.
        NotificationChannel watch = new NotificationChannel(CH_WATCH, "워치 반복 알림", NotificationManager.IMPORTANCE_HIGH);
        watch.setSound(null, null);
        watch.enableVibration(true);
        watch.setVibrationPattern(new long[]{0, 500, 200, 500});
        watch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

        NotificationChannel notice = new NotificationChannel(CH_NOTICE, "알림(소리+진동)", NotificationManager.IMPORTANCE_HIGH);
        notice.enableVibration(true);

        NotificationChannel vibrate = new NotificationChannel(CH_VIBRATE, "알림(진동만)", NotificationManager.IMPORTANCE_HIGH);
        vibrate.setSound(null, null);
        vibrate.enableVibration(true);

        // 소리도 진동도 없이 알림 목록에만 남긴다.
        NotificationChannel missed = new NotificationChannel(CH_MISSED, "확인하지 않은 알람", NotificationManager.IMPORTANCE_LOW);

        nm.createNotificationChannel(ring);
        nm.createNotificationChannel(watch);
        nm.createNotificationChannel(notice);
        nm.createNotificationChannel(vibrate);
        nm.createNotificationChannel(missed);
        nm.createNotificationChannel(new NotificationChannel(CH_BACKUP, "백업 안내", NotificationManager.IMPORTANCE_LOW));
    }

    private static Notification.Builder base(Context c, String channel) {
        createChannels(c);
        return new Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_alarm)
                .setColor(0xFF2A55A3);
    }

    private static PendingIntent open(Context c, Class<?> screen) {
        return PendingIntent.getActivity(c, 2, new Intent(c, screen),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent action(Context c, String action, int id, String where) {
        Intent i = new Intent(c, AlarmReceiver.class)
                .setAction(action)
                .setData(Uri.parse("alarm:" + id + "/" + Uri.encode(where)))
                .putExtra("id", id)
                .putExtra("where", where);
        return PendingIntent.getBroadcast(c, id, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Notification.Action button(Context c, String label, PendingIntent pi) {
        return new Notification.Action.Builder(null, label, pi).build();
    }

    /** 알림의 어디를 눌러도 끄기 버튼이 있는 큰 화면이 열리게 한다. */
    private static PendingIntent ringScreen(Context c) {
        return PendingIntent.getActivity(c, 1,
                new Intent(c, RingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** 알람이 울리는 동안 떠 있는 알림. 잠금 화면에 알람 화면을 띄운다. 워치에는 가지 않는다. */
    static Notification ringing(Context c, Alarm a) {
        int id = a == null ? 0 : a.id;
        PendingIntent open = ringScreen(c);
        return base(c, CH_RING)
                .setContentTitle(a == null ? "알람" : a.title)
                .setContentText(a == null || a.info.isEmpty() ? "알람 시각입니다" : a.info)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setColor(0xFF22365C)
                .setColorized(true)    // 울리는 동안의 메시지를 남색 바탕으로 칠해 눈에 띄게 한다
                .setLocalOnly(true)
                .setContentIntent(open)
                .setFullScreenIntent(open, true)
                .addAction(button(c, "확인", action(c, AlarmReceiver.CONFIRM, id, "휴대폰 알림")))
                .addAction(button(c, "5분 뒤 다시", action(c, AlarmReceiver.SNOOZE, id, "휴대폰 알림")))
                .build();
    }

    /** 무음 모드에서 화면을 다시 켜려고 띄우는 알림. 화면이 꺼질 때 함께 지운다. */
    static void quietAgain(Context c, Alarm a) {
        c.getSystemService(NotificationManager.class).notify(QUIET_ID, ringing(c, a));
    }

    static void cancelQuiet(Context c) {
        c.getSystemService(NotificationManager.class).cancel(QUIET_ID);
    }

    /**
     * 워치를 다시 진동시키는 알림. 같은 알림을 고치면 진동이 안 올 수 있어
     * 앞의 것을 지우고 매번 새 번호로 보낸다.
     */
    static void watch(Context c, Alarm a, int count) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        int now = count % 2 == 0 ? WATCH_A : WATCH_B;
        nm.cancel(now == WATCH_A ? WATCH_B : WATCH_A);
        nm.notify(now, base(c, CH_WATCH)
                .setContentTitle(a.title)
                .setContentText((a.info.isEmpty() ? "" : a.info + " · ") + "확인을 누르면 멈춥니다")
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(ringScreen(c))
                .setDeleteIntent(action(c, AlarmReceiver.SWIPED, a.id, "워치용 알림"))
                .addAction(button(c, "확인", action(c, AlarmReceiver.CONFIRM, a.id, "워치용 알림")))
                .addAction(button(c, "5분 뒤 다시", action(c, AlarmReceiver.SNOOZE, a.id, "워치용 알림")))
                .build());
    }

    static void cancelWatch(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.cancel(WATCH_A);
        nm.cancel(WATCH_B);
    }

    static void once(Context c, Alarm a) {
        c.getSystemService(NotificationManager.class).notify(a.id, base(c, a.sound ? CH_NOTICE : CH_VIBRATE)
                .setContentTitle(a.title)
                .setContentText(a.info.isEmpty() ? "한 번만 오는 알림입니다" : a.info)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(open(c, MainActivity.class))
                .setAutoCancel(true)
                .build());
    }

    static void missed(Context c, Alarm a) {
        c.getSystemService(NotificationManager.class).notify(MISSED_BASE + a.id, base(c, CH_MISSED)
                .setContentTitle("확인 안 함: " + a.title)
                .setContentText(a.info.isEmpty() ? "알람을 확인하지 못했습니다" : a.info)
                .setContentIntent(open(c, MainActivity.class))
                .setAutoCancel(true)
                .build());
    }

    /** 오랫동안 자동 백업을 하지 못했을 때. 급한 일이 아니므로 소리 없이 남긴다. */
    static void backupLate(Context c, String why) {
        c.getSystemService(NotificationManager.class).notify(BACKUP_ID, base(c, CH_BACKUP)
                .setContentTitle("열흘 넘게 백업하지 못했습니다")
                .setContentText(why)
                .setStyle(new Notification.BigTextStyle().bigText(why))
                .setContentIntent(open(c, BackupActivity.class))
                .setAutoCancel(true)
                .build());
    }

    /** 앱 자체에 문제가 있어 사용자가 확인해야 할 때 */
    static void notice(Context c, String title, String text) {
        c.getSystemService(NotificationManager.class).notify(NOTICE_ID, base(c, CH_NOTICE)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open(c, AlarmActivity.class))
                .setAutoCancel(true)
                .build());
    }
}
