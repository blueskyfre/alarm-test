package kr.mycal.app;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** 달력이 바뀌었다는 신호를 받으면 바로 맞춘다. 신호에는 일정 내용이 들어 있지 않다. */
public class PushService extends FirebaseMessagingService {
    @Override
    public void onMessageReceived(RemoteMessage message) {
        // 맞추기가 끝날 때까지 기다려야 안드로이드가 도중에 앱을 재우지 않는다.
        CountDownLatch done = new CountDownLatch(1);
        Sync.request(this, "바로 전달", problem -> {
            // 인터넷이 막 켜지는 중일 수 있으므로 되는 대로 다시 맞춘다.
            if (!problem.isEmpty()) SyncJob.once(getApplicationContext());
            done.countDown();
        });
        try {
            if (!done.await(18, TimeUnit.SECONDS)) SyncJob.once(getApplicationContext());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void onNewToken(String token) {
        Push.register(this, token);
    }
}
