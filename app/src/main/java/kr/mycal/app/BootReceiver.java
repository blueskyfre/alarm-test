package kr.mycal.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            Scheduler.restore(c, "휴대폰 재시작(잠금 풀기 전)");
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            Scheduler.restore(c, "휴대폰 재시작(잠금 푼 뒤)");
            SyncJob.start(c);
            SyncJob.once(c);
        } else if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            Scheduler.restore(c, "앱 업데이트");
            SyncJob.start(c);
            SyncJob.once(c);
        }
    }
}
