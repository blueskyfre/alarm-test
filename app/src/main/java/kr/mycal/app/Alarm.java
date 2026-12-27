package kr.mycal.app;

import org.json.JSONException;
import org.json.JSONObject;

/** 예약된 알림·알람 하나. */
final class Alarm {
    int id;
    String key = "";    // 달력의 어느 알람인지(일정 번호|울릴 시각|종류). 시험 알람은 비어 있다
    long at;            // 울릴 시각. '5분 뒤 다시'를 누르면 바뀐다
    String title = "";
    String info = "";   // 일정이 언제인지
    boolean ring;       // true: 끌 때까지 울리는 알람, false: 한 번 오는 알림
    boolean sound;      // false면 진동만
    boolean ringing;    // 울리는 중. 확인하기 전에 휴대폰이 꺼져도 다시 울리기 위해 저장한다
    boolean again;      // 이미 한 번 울렸고 다시 울리려고 기다리는 중
    int watchSec = 5;   // 워치를 다시 진동시키는 간격(초)
    int offMin = 3;     // 확인하지 않으면 저절로 꺼지는 시간(분)

    boolean isTest() {
        return key.isEmpty();
    }

    /** 울릴 때 보이거나 쓰이는 내용이 같은지 */
    boolean sameContent(Alarm o) {
        return title.equals(o.title) && info.equals(o.info) && sound == o.sound
                && watchSec == o.watchSec && offMin == o.offMin;
    }

    void copyContent(Alarm o) {
        title = o.title;
        info = o.info;
        sound = o.sound;
        watchSec = o.watchSec;
        offMin = o.offMin;
    }

    JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("id", id).put("key", key).put("at", at).put("title", title).put("info", info)
                .put("ring", ring).put("sound", sound).put("ringing", ringing).put("again", again)
                .put("watchSec", watchSec).put("offMin", offMin);
    }

    static Alarm fromJson(JSONObject o) throws JSONException {
        Alarm a = new Alarm();
        a.id = o.getInt("id");
        a.key = o.optString("key");
        a.at = o.getLong("at");
        a.title = o.getString("title");
        a.info = o.optString("info");
        a.ring = o.getBoolean("ring");
        a.sound = o.getBoolean("sound");
        a.ringing = o.optBoolean("ringing");
        a.again = o.optBoolean("again");
        a.watchSec = o.optInt("watchSec", a.watchSec);
        a.offMin = o.optInt("offMin", a.offMin);
        return a;
    }
}
