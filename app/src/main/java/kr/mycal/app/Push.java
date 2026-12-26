package kr.mycal.app;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/** 바로 전달(Firebase). 연결 정보는 달력 서버에서 받아 저장해 두므로 앱을 다시 만들지 않고 바꿀 수 있다. */
final class Push {
    private Push() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("push", Context.MODE_PRIVATE);
    }

    static boolean ready(Context c) {
        return !prefs(c).getString("config", "").isEmpty() && prefs(c).getBoolean("registered", false);
    }

    /** 저장해 둔 연결 정보로 Firebase를 켠다. */
    static synchronized boolean start(Context c) {
        String saved = prefs(c).getString("config", "");
        if (saved.isEmpty()) return false;
        if (!FirebaseApp.getApps(c).isEmpty()) return true;
        try {
            JSONObject o = new JSONObject(saved);
            FirebaseApp.initializeApp(c, new FirebaseOptions.Builder()
                    .setProjectId(o.getString("project_id"))
                    .setApplicationId(o.getString("app_id"))
                    .setApiKey(o.getString("api_key"))
                    .setGcmSenderId(o.getString("sender_id"))
                    .build());
            return true;
        } catch (JSONException | RuntimeException e) {
            Store.log(c, "오류: 바로 전달을 켜지 못함 (" + e.getMessage() + ")");
            return false;
        }
    }

    /**
     * 달력과 맞출 때마다 부른다. 서버에 이 휴대폰의 주소가 없으면 알린다.
     * @param config 서버가 준 연결 정보. 서버에 Firebase 설정이 없으면 null
     */
    static void update(Context c, JSONObject config, boolean registered) {
        if (config == null) {
            prefs(c).edit().clear().apply();
            return;
        }
        String now = config.toString();
        String old = prefs(c).getString("config", "");
        if (!now.equals(old)) {
            prefs(c).edit().putString("config", now).putBoolean("registered", false).commit();
            // 이미 다른 Firebase로 켜져 있으면 앱을 다시 켤 때 새것으로 바뀐다.
            if (!old.isEmpty() && !FirebaseApp.getApps(c).isEmpty()) {
                Store.log(c, "바로 전달 설정이 바뀜 → 앱을 완전히 닫았다 열어 주세요");
                return;
            }
        } else if (registered) {
            prefs(c).edit().putBoolean("registered", true).apply();
            return;
        }
        if (!start(c)) return;
        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
            if (task.isSuccessful()) register(c, task.getResult());
            else Store.log(c, "바로 전달 준비 안 됨 (" + (task.getException() == null ? "" : task.getException().getMessage()) + ")");
        });
    }

    /** 신호를 받을 주소를 서버에 알린다. */
    static void register(Context context, String token) {
        Context c = context.getApplicationContext();
        String key = Store.deviceKey(c);
        if (key.isEmpty() || token == null) return;
        new Thread(() -> {
            try {
                Api.push(key, token);
                prefs(c).edit().putBoolean("registered", true).apply();
                Store.log(c, "바로 전달 켜짐");
            } catch (IOException | JSONException e) {
                Store.log(c, "바로 전달 주소를 알리지 못함 → 다음에 맞출 때 다시 함");
            }
        }).start();
    }
}
