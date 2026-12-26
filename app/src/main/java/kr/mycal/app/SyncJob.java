package kr.mycal.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** 앱을 열지 않아도 약 15분마다 달력과 맞춘다. 휴대폰이 쉬는 중이면 안드로이드가 더 늦출 수 있다. */
public class SyncJob extends JobService {
    private static final int EVERY = 1;
    private static final int ONCE = 2;
    private static final long EVERY_MS = 15 * 60_000L;    // 안드로이드가 허용하는 가장 짧은 간격

    static void start(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        JobInfo now = js.getPendingJob(EVERY);
        if (Store.deviceKey(c).isEmpty() || (now != null && now.getIntervalMillis() == EVERY_MS)) return;
        js.schedule(job(c, EVERY).setPeriodic(EVERY_MS).setPersisted(true).build());
    }

    /** 인터넷이 되는 대로 한 번 맞춘다. */
    static void once(Context c) {
        if (!Store.deviceKey(c).isEmpty()) c.getSystemService(JobScheduler.class).schedule(job(c, ONCE).build());
    }

    static void stop(Context c) {
        c.getSystemService(JobScheduler.class).cancelAll();
    }

    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, SyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Sync.request(this, "자동으로 맞추기", problem -> jobFinished(params, false));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return params.getJobId() == ONCE;
    }
}
