package kr.mycal.app;

import android.app.Application;
import android.os.UserManager;

/** 앱의 어떤 부분이 먼저 켜지든, 바로 전달을 받을 준비부터 한다. */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // 다시 켠 뒤 잠금을 풀기 전에는 바로 전달 설정을 읽을 수 없다. 알람은 이미 예약돼 있어 그대로 울린다.
        if (getSystemService(UserManager.class).isUserUnlocked()) Push.start(this);
    }
}
