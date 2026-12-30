package kr.mycal.app;

import org.json.JSONException;
import org.json.JSONObject;

/** 위젯에 그리는 것 하나(일정, 휴일, 기념일). 서버가 달력 화면과 같은 순서로 보낸다. */
final class WidgetEntry {
    String id = "";       // 달력 화면에서 그대로 열 수 있는 번호
    String title = "";
    String color = "blue";
    String group = "";    // 캘린더 번호. 휴일은 holiday, 기념일은 anniv
    String first = "";    // 2027-01-12. 글자 순서가 날짜 순서와 같다
    String last = "";
    String start = "";    // 시간이 있는 일정이면 10:30, 종일이면 비어 있다
    String end = "";
    boolean alarm, repeat, done, due;

    static WidgetEntry fromJson(JSONObject o) throws JSONException {
        WidgetEntry e = new WidgetEntry();
        e.id = o.getString("id");
        e.title = o.getString("title");
        e.color = o.getString("color");
        e.group = o.getString("group");
        e.first = o.getString("first");
        e.last = o.getString("last");
        e.start = o.optString("start");
        e.end = o.optString("end");
        e.alarm = o.optBoolean("alarm");
        e.repeat = o.optBoolean("repeat");
        e.done = o.optBoolean("done");
        e.due = o.optBoolean("due");
        return e;
    }

    boolean holiday() {
        return "holiday".equals(group);
    }

    /** 법정 공휴일. 직접 넣은 휴일이면 false */
    boolean legal() {
        return holiday() && id.startsWith("legal-");
    }

    boolean on(String day) {
        return first.compareTo(day) <= 0 && day.compareTo(last) <= 0;
    }
}
