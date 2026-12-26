package kr.mycal.alarmtest;

import org.json.JSONException;
import org.json.JSONObject;

/** 예약된 알람 하나. */
final class Alarm {
    int id;
    long at;            // 울릴 시각
    String title;
    boolean ring;       // true: 끌 때까지 울리는 알람, false: 한 번 오는 알림
    boolean sound;      // false면 진동만
    boolean ringing;    // 울리는 중. 확인하기 전에 휴대폰이 꺼져도 다시 울리기 위해 저장한다
    int watchSec = 5;   // 워치를 다시 진동시키는 간격(초)
    int offMin = 3;     // 확인하지 않으면 저절로 꺼지는 시간(분)

    JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("id", id).put("at", at).put("title", title).put("ring", ring)
                .put("sound", sound).put("ringing", ringing)
                .put("watchSec", watchSec).put("offMin", offMin);
    }

    static Alarm fromJson(JSONObject o) throws JSONException {
        Alarm a = new Alarm();
        a.id = o.getInt("id");
        a.at = o.getLong("at");
        a.title = o.getString("title");
        a.ring = o.getBoolean("ring");
        a.sound = o.getBoolean("sound");
        a.ringing = o.optBoolean("ringing");
        a.watchSec = o.optInt("watchSec", a.watchSec);
        a.offMin = o.optInt("offMin", a.offMin);
        return a;
    }
}
