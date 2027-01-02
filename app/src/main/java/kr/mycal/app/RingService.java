package kr.mycal.app;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.UserManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;

/**
 * 소리와 진동을 내고 정한 간격마다 워치를 다시 진동시킨다. 정한 시간 동안 확인하지 않으면 꺼진다.
 * 휴대폰 상태가 알람 설정보다 먼저다. 진동 모드이면 '소리+진동' 알람도 진동만 울리고,
 * 무음 모드이면 소리도 진동도 없이(워치 포함) 화면만 잠깐씩 켜서 알린다.
 */
public class RingService extends Service {
    static final int SNOOZE_MIN = 5;
    /** 무음 모드에서 화면을 켜는 횟수, 한 번에 켜 두는 시간, 켜는 간격. 계속 켜 두면 배터리를 많이 쓴다. */
    private static final int QUIET_SHOWS = 2;
    private static final long QUIET_ON_MS = 10_000;
    private static final long QUIET_EVERY_MS = 60_000;

    private static RingService running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Alarm current;
    private int watchCount;
    private MediaPlayer player;
    private Vibrator vibrator;
    private PowerManager.WakeLock wakeLock;
    private boolean watchingMode;
    private boolean quiet;
    private int quietCount;

    /** 울리는 도중에 휴대폰을 진동이나 무음으로 바꾸면 바로 따른다. */
    private final BroadcastReceiver modeChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            if (current == null || quiet) return;
            if (mode() == AudioManager.RINGER_MODE_SILENT) {
                Store.log(c, "휴대폰이 무음 모드로 바뀜 → 소리와 진동을 끄고 화면으로만 알림");
                goQuiet();
            } else if (player != null && mode() == AudioManager.RINGER_MODE_VIBRATE) {
                stopSound();
                Store.log(c, "휴대폰이 진동 모드로 바뀜 → 소리를 끄고 진동만 울림");
            }
        }
    };

    static boolean isRinging(int id) {
        return running != null && running.current != null && running.current.id == id;
    }

    /** 휴대폰이 무음 모드라 화면으로만 알리는 중인지 */
    static boolean isQuiet() {
        return running != null && running.quiet;
    }

    static Alarm currentAlarm() {
        return running == null ? null : running.current;
    }

    /** 확인(snoozeMin=0) 또는 다시 울림. 알람 화면, 휴대폰 알림, 워치에서 모두 여기로 온다. */
    static void finish(Context c, int id, String where, int snoozeMin) {
        synchronized (Store.class) {
            finishLocked(c, id, where, snoozeMin);
        }
    }

    private static void finishLocked(Context c, int id, String where, int snoozeMin) {
        Alarm a = Store.get(c, id);
        if (a == null || !a.ringing) return;   // 이미 처리된 알람의 버튼
        if (isRinging(id)) running.stopRinging();
        Notis.cancelWatch(c);
        if (snoozeMin > 0) {
            a.ringing = false;
            a.again = true;
            a.at = System.currentTimeMillis() + snoozeMin * 60_000L;
            Scheduler.set(c, a);
            Store.log(c, where + "에서 '" + snoozeMin + "분 뒤 다시' 누름");
        } else {
            Store.remove(c, id);
            Store.log(c, "'" + a.title + "' 멈춤 (" + where + ")");
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Alarm a = intent == null ? null : Store.get(this, intent.getIntExtra("id", 0));

        // 서비스가 시작되면 5초 안에 반드시 알림을 띄워야 한다.
        android.app.Notification n = Notis.ringing(this, current != null ? current : a);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(Notis.RING_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED);
        } else {
            startForeground(Notis.RING_ID, n);
        }

        if (current != null) {
            if (a != null && a.id != current.id) {
                a.ringing = false;
                a.again = true;
                a.at = System.currentTimeMillis() + 60_000;
                Scheduler.set(this, a);
                Store.log(this, "'" + a.title + "' 다른 알람이 울리는 중 → 1분 뒤 울림");
            }
        } else if (a == null || !a.ringing) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        } else {
            begin(a);
        }
        return START_REDELIVER_INTENT;
    }

    private void begin(Alarm a) {
        current = a;
        running = this;
        watchCount = 0;
        wakeLock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "linkcal:ring");
        wakeLock.acquire((a.offMin + 1) * 60_000L);
        registerReceiver(modeChanged, new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION));
        watchingMode = true;
        if (getSystemService(UserManager.class).isUserUnlocked()) Remote.start(this, a);
        if (mode() == AudioManager.RINGER_MODE_SILENT) {
            Store.log(this, "'" + a.title + "' 휴대폰이 무음 모드라 화면으로만 알림");
            goQuiet();
            return;
        }
        AudioAttributes attrs = Sounds.attributes();
        boolean sound = a.sound && mode() == AudioManager.RINGER_MODE_NORMAL;
        if (sound) startSound();
        vibrator = getSystemService(Vibrator.class);
        if (vibrator != null) {
            vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 900, 500}, 0), attrs);
        }
        Store.log(this, "'" + a.title + "' 울리기 시작 (" + (sound ? "소리+진동" : a.sound ? "휴대폰이 진동 모드라 진동만" : "진동만")
                + ", 워치 " + a.watchSec + "초마다, " + a.offMin + "분 뒤 꺼짐)");
        handler.post(() -> RingActivity.show(this));
        handler.post(watchTick);
        handler.postDelayed(giveUp, a.offMin * 60_000L);
    }

    private int mode() {
        return getSystemService(AudioManager.class).getRingerMode();
    }

    /** 소리와 진동을 모두 끄고, 화면만 정한 횟수만큼 잠깐씩 켠다. */
    private void goQuiet() {
        handler.removeCallbacksAndMessages(null);
        quiet = true;
        quietCount = 0;
        stopSound();
        stopVibration();
        Notis.cancelWatch(this);
        handler.post(quietShow);
    }

    private final Runnable quietShow = new Runnable() {
        @Override
        public void run() {
            if (current == null) return;
            quietCount++;
            // 첫 번째는 알람을 시작할 때 띄운 알림이 화면을 켠다. 두 번째는 화면을 직접 열 수 없는 휴대폰이면 알림을 한 번 더 띄운다.
            if (quietCount > 1 && !Settings.canDrawOverlays(RingService.this)) Notis.quietAgain(RingService.this, current);
            RingActivity.show(RingService.this);
            handler.postDelayed(quietHide, QUIET_ON_MS);
        }
    };

    private final Runnable quietHide = () -> {
        Notis.cancelQuiet(this);
        RingActivity.closeIfOpen();
        if (quietCount < QUIET_SHOWS) handler.postDelayed(quietShow, QUIET_EVERY_MS - QUIET_ON_MS);
        else end("무음 모드라 화면만 " + quietCount + "번 켬");
    };

    private void stopSound() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    private void stopVibration() {
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
    }

    private void startSound() {
        AudioManager audio = getSystemService(AudioManager.class);
        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            Store.log(this, "주의: 휴대폰의 알람 음량이 0");
        }
        Sounds.Item item = Sounds.picked(this);
        if (!play(item) && !play(Sounds.spare())) Store.log(this, "오류: 소리를 내지 못함");
    }

    /** 고른 소리를 되풀이한다. 재생할 수 없으면 false. 울리는 도중에 문제가 생기면 기본 소리로 바꾼다. */
    private boolean play(Sounds.Item item) {
        MediaPlayer p = Sounds.open(this, item);
        if (p == null) {
            Store.log(this, "'" + item.name + "' 소리를 재생할 수 없음");
            return false;
        }
        p.setLooping(true);
        p.setOnErrorListener((failed, what, extra) -> {
            if (failed != player) return true;
            Store.log(this, "'" + item.name + "' 소리가 도중에 멈춤 (" + what + ")");
            stopSound();
            if (item != Sounds.spare()) play(Sounds.spare());
            return true;
        });
        player = p;
        p.start();
        return true;
    }

    private final Runnable watchTick = new Runnable() {
        @Override
        public void run() {
            if (current == null) return;
            watchCount++;
            Notis.watch(RingService.this, current, watchCount);
            handler.postDelayed(this, current.watchSec * 1000L);
        }
    };

    private final Runnable giveUp = () -> {
        if (current != null) end(current.offMin + "분이 지나 꺼짐");
    };

    /** 확인하지 않은 채로 끝낸다. 알림 목록에 소리 없이 남긴다. */
    private void end(String why) {
        Alarm a = current;
        if (a == null) return;
        stopRinging();
        Notis.cancelWatch(this);
        Store.remove(this, a.id);
        Notis.missed(this, a);
        Store.log(this, "'" + a.title + "' 확인 안 함 → " + why);
    }

    private void stopRinging() {
        if (watchCount > 0) Store.log(this, "워치용 알림을 모두 " + watchCount + "번 보냄");
        release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        RingActivity.closeIfOpen();
    }

    private void release() {
        Remote.stop();
        handler.removeCallbacksAndMessages(null);
        if (watchingMode) {
            unregisterReceiver(modeChanged);
            watchingMode = false;
        }
        stopSound();
        stopVibration();
        if (quiet) Notis.cancelQuiet(this);
        quiet = false;
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        current = null;
        if (running == this) running = null;
    }

    @Override
    public void onDestroy() {
        release();
        super.onDestroy();
    }
}
