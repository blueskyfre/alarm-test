package kr.mycal.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** GitHub Releases에서 새 버전을 찾아 설치 화면을 띄운다. 저장소가 공개일 때만 된다. */
final class Updater {
    static final class Release {
        int code;
        String url;
        long size;
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Updater() { }

    /** 새 버전이 있으면 found, 없거나 확인하지 못하면 이유를 message로 준다. */
    static void check(Consumer<Release> found, Consumer<String> message) {
        new Thread(() -> {
            try {
                HttpURLConnection h = open("https://api.github.com/repos/" + BuildConfig.REPO + "/releases/latest");
                int status = h.getResponseCode();
                if (status == 404) {
                    say(message, "새 버전을 볼 수 없습니다. GitHub에서 " + BuildConfig.REPO + " 저장소를 공개(Public)로 바꾼 뒤 다시 눌러 주세요.");
                    return;
                }
                if (status != 200) {
                    say(message, "GitHub가 응답하지 않습니다(" + status + "). 잠시 뒤 다시 해 주세요.");
                    return;
                }
                Release r = parse(new String(Api.read(h.getInputStream()), StandardCharsets.UTF_8));
                if (r == null) say(message, "GitHub에 설치 파일이 없습니다. APK를 만드는 작업이 끝났는지 확인해 주세요.");
                else if (r.code <= BuildConfig.VERSION_CODE) say(message, "지금 버전이 가장 새 버전입니다.");
                else MAIN.post(() -> found.accept(r));
            } catch (IOException e) {
                say(message, "인터넷 연결을 확인하고 다시 해 주세요.");
            } catch (JSONException | NumberFormatException e) {
                say(message, "GitHub에서 받은 내용을 읽지 못했습니다.");
            }
        }).start();
    }

    private static Release parse(String text) throws JSONException {
        JSONObject o = new JSONObject(text);
        JSONArray files = o.getJSONArray("assets");
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            if (!f.getString("name").endsWith(".apk")) continue;
            Release r = new Release();
            r.code = Integer.parseInt(o.getString("tag_name").replaceFirst("^v1\\.", ""));
            r.url = f.getString("browser_download_url");
            r.size = f.getLong("size");
            return r;
        }
        return null;
    }

    /** 내려받아 안드로이드의 설치 확인 화면을 띄운다. 서명이 다른 파일은 안드로이드가 막는다. */
    static void install(Context context, Release r, Consumer<String> message) {
        Context c = context.getApplicationContext();
        new Thread(() -> {
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            p.setAppPackageName(c.getPackageName());
            int id = -1;
            try {
                id = pi.createSession(p);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    HttpURLConnection h = open(r.url);
                    if (h.getResponseCode() != 200) throw new IOException("status " + h.getResponseCode());
                    long total = 0;
                    try (InputStream in = h.getInputStream(); OutputStream out = s.openWrite("app.apk", 0, r.size)) {
                        byte[] buf = new byte[65_536];
                        for (int n; (n = in.read(buf)) > 0; total += n) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    if (total != r.size) throw new IOException("size");
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, InstallReceiver.class), flags).getIntentSender());
                }
                say(message, "설치 화면에서 '업데이트'를 눌러 주세요.");
            } catch (IOException | RuntimeException e) {
                if (id != -1) {
                    try {
                        pi.abandonSession(id);
                    } catch (RuntimeException ignored) {
                        // 이미 끝난 설치다.
                    }
                }
                Store.log(c, "오류: 업데이트를 받지 못함 (" + e.getMessage() + ")");
                say(message, "새 버전을 내려받지 못했습니다. 인터넷 연결을 확인하고 다시 해 주세요.");
            }
        }).start();
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15_000);
        h.setReadTimeout(30_000);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "LinkCalApp");
        return h;
    }

    private static void say(Consumer<String> message, String text) {
        MAIN.post(() -> message.accept(text));
    }
}
