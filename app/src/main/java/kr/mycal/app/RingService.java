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

/**
 * 소리와 진동을 내고 정한 간격마다 워치를 다시 진동시킨다. 정한 시간 동안 확인하지 않으면 꺼진다.
 * 휴대폰이 진동이나 무음이면 알람 설정이 '소리+진동'이어도 진동만 울린다.
 */
public class RingService extends Service {
    static final int SNOOZE_MIN = 5;

    private static RingService running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Alarm current;
    private int watchCount;
    private MediaPlayer player;
    private Vibrator vibrator;
    private PowerManager.WakeLock wakeLock;
    private boolean watchingMode;

    /** 울리는 도중에 휴대폰을 진동이나 무음으로 바꾸면 소리를 끈다. */
    private final BroadcastReceiver modeChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            if (player == null || soundAllowed()) return;
            stopSound();
            Store.log(c, "휴대폰이 " + modeName() + " 모드로 바뀜 → 소리를 끄고 진동만 울림");
        }
    };

    static boolean isRinging(int id) {
        return running != null && running.current != null && running.current.id == id;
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
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        boolean sound = a.sound && soundAllowed();
        if (sound) {
            startSound(attrs);
            registerReceiver(modeChanged, new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION));
            watchingMode = true;
        }
        vibrator = getSystemService(Vibrator.class);
        if (vibrator != null) {
            vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 900, 500}, 0), attrs);
        }
        Store.log(this, "'" + a.title + "' 울리기 시작 (" + (sound ? "소리+진동" : a.sound ? "휴대폰이 " + modeName() + " 모드라 진동만" : "진동만")
                + ", 워치 " + a.watchSec + "초마다, " + a.offMin + "분 뒤 꺼짐)");
        handler.post(() -> RingActivity.show(this));
        handler.post(watchTick);
        if (getSystemService(UserManager.class).isUserUnlocked()) Remote.start(this, a);
        handler.postDelayed(giveUp, a.offMin * 60_000L);
    }

    /** 휴대폰이 소리 모드일 때만 소리를 낸다. */
    private boolean soundAllowed() {
        return getSystemService(AudioManager.class).getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
    }

    private String modeName() {
        return getSystemService(AudioManager.class).getRingerMode() == AudioManager.RINGER_MODE_VIBRATE ? "진동" : "무음";
    }

    private void stopSound() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    private void startSound(AudioAttributes attrs) {
        AudioManager audio = getSystemService(AudioManager.class);
        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            Store.log(this, "주의: 휴대폰의 알람 음량이 0");
        }
        try {
            player = MediaPlayer.create(this, R.raw.alarm, attrs, audio.generateAudioSessionId());
            if (player == null) throw new IllegalStateException("player");
            player.setLooping(true);
            player.start();
        } catch (RuntimeException e) {
            Store.log(this, "오류: 소리를 내지 못함 (" + e.getMessage() + ")");
        }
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
        Alarm a = current;
        if (a == null) return;
        stopRinging();
        Notis.cancelWatch(this);
        Store.remove(this, a.id);
        Notis.missed(this, a);
        Store.log(this, "'" + a.title + "' 확인 안 함 → " + a.offMin + "분이 지나 꺼짐");
    };

    private void stopRinging() {
        Store.log(this, "워치용 알림을 모두 " + watchCount + "번 보냄");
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
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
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
