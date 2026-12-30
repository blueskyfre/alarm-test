package kr.mycal.app;

import android.webkit.CookieManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 달력 서버와 주고받는다. 모두 화면과 다른 스레드에서 부른다. */
final class Api {
    static final String BASE = "https://link-cal.vercel.app";

    /** 서버가 거절했을 때. message는 화면에 그대로 보여 준다. */
    static final class ApiException extends IOException {
        final int status;
        final String code;

        ApiException(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }
    }

    static final class Reply {
        byte[] body;
        String disposition;
    }

    private Api() { }

    /** 앱에서 로그인한 상태로 이 휴대폰을 연결하고 연결 키를 받는다. */
    static String connect(String name) throws IOException, JSONException {
        Reply r = send("POST", "/api/v1/devices", null, new JSONObject().put("name", name).toString());
        return json(r).getString("key");
    }

    /** 연결 키로 알람을 받는다. cursor가 비었으면 전부, 있으면 그 뒤에 바뀐 것만 온다. */
    static JSONObject sync(String key, String cursor) throws IOException, JSONException {
        return json(send("GET", "/api/v1/device-sync" + (cursor.isEmpty() ? "" : "?since=" + cursor), key, null));
    }

    /** 연결 키로 위젯에 보일 일정을 받는다. sign이 그대로이면 바뀐 것이 없다는 답만 온다. */
    static JSONObject calendar(String key, String sign) throws IOException, JSONException {
        return json(send("GET", "/api/v1/device-calendar" + (sign.isEmpty() ? "" : "?sign=" + sign), key, null));
    }

    /** 바로 전달을 받을 주소를 알린다. */
    static void push(String key, String token) throws IOException, JSONException {
        send("POST", "/api/v1/device-push", key, new JSONObject().put("token", token).toString());
    }

    /** 알람이 울리는 중이거나 멈췄음을 알린다. PC에서 누른 것이 있으면 confirm이나 snooze를 준다. */
    static String ring(String key, String alarm, String title, String info, boolean ringing) throws IOException, JSONException {
        JSONObject o = new JSONObject().put("alarm_key", alarm).put("title", title).put("info", info).put("ringing", ringing);
        JSONObject r = json(send("POST", "/api/v1/device-ring", key, o.toString()));
        return r.isNull("command") ? null : r.getString("command");
    }

    static Reply backup() throws IOException, JSONException {
        return send("GET", "/api/v1/backup", null, null);
    }

    private static JSONObject json(Reply r) throws JSONException {
        return new JSONObject(new String(r.body, StandardCharsets.UTF_8));
    }

    /** key가 있으면 연결 키로, 없으면 앱 안의 달력 화면에 로그인한 쿠키로 확인받는다. */
    private static Reply send(String method, String path, String key, String body) throws IOException, JSONException {
        HttpURLConnection h = (HttpURLConnection) new URL(BASE + path).openConnection();
        try {
            h.setRequestMethod(method);
            h.setConnectTimeout(15_000);
            h.setReadTimeout(30_000);
            h.setInstanceFollowRedirects(false);
            h.setUseCaches(false);
            if (key != null) {
                h.setRequestProperty("Authorization", "Bearer " + key);
            } else {
                String cookie = CookieManager.getInstance().getCookie(BASE);
                if (cookie != null) h.setRequestProperty("Cookie", cookie);
            }
            if (body != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                h.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
            }
            int status = h.getResponseCode();
            if (key == null) keepCookies(h.getHeaderFields());
            Reply r = new Reply();
            r.disposition = h.getHeaderField("Content-Disposition");
            r.body = read(status >= 400 ? h.getErrorStream() : h.getInputStream());
            if (status / 100 != 2) throw error(status, r.body);
            return r;
        } finally {
            h.disconnect();
        }
    }

    /** 서버가 로그인을 갱신했으면 달력 화면도 새 쿠키를 쓰게 한다. 그러지 않으면 로그인이 풀릴 수 있다. */
    private static void keepCookies(Map<String, List<String>> headers) {
        CookieManager cm = CookieManager.getInstance();
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            if ("set-cookie".equalsIgnoreCase(e.getKey())) {
                for (String v : e.getValue()) cm.setCookie(BASE, v);
            }
        }
        cm.flush();
    }

    private static ApiException error(int status, byte[] body) {
        try {
            JSONObject e = new JSONObject(new String(body, StandardCharsets.UTF_8)).getJSONObject("error");
            return new ApiException(status, e.getString("code"), e.getString("message"));
        } catch (JSONException x) {
            return new ApiException(status, "", "달력 서버가 응답하지 않습니다(" + status + "). 잠시 뒤 다시 해 주세요.");
        }
    }

    static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in == null) return out.toByteArray();
        try (InputStream s = in) {
            byte[] buf = new byte[16_384];
            for (int n; (n = s.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
