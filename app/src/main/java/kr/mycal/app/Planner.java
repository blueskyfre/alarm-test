package kr.mycal.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 달력에서 받은 알람과 지금 예약을 견주어 무엇을 예약하고 취소할지 정한다. 안드로이드 기능을 쓰지 않아 자동으로 검사할 수 있다. */
final class Planner {
    static final long AHEAD_MS = 30L * 86_400_000L;
    /** 늦게 받았거나 꺼져 있는 동안 지난 알람도 이 시간 안이면 바로 울린다. */
    static final long LATE_MS = 10 * 60_000L;
    /** 안드로이드가 앱 하나에 허용하는 예약은 500개다. 가까운 것부터 이만큼만 예약한다. */
    static final int MAX = 300;

    final List<Alarm> keep = new ArrayList<>();     // 그대로 둘 예약
    final List<Alarm> set = new ArrayList<>();      // 새로 예약하거나 고칠 것. 새것은 id가 0이다
    final List<Alarm> cancel = new ArrayList<>();   // 취소할 예약
    final List<Alarm> stop = new ArrayList<>();     // 울리는 중이지만 달력에서 없어진 것

    /**
     * @param calendar 달력에서 받은 알람 전부
     * @param booked   지금 휴대폰에 예약된 것(시험 알람 포함)
     * @param done     이미 울린 알람의 key
     */
    static Planner plan(List<Alarm> calendar, List<Alarm> booked, Set<String> done, long now) {
        Planner p = new Planner();
        Map<String, Alarm> all = new LinkedHashMap<>();
        Map<String, Alarm> want = new LinkedHashMap<>();
        List<Alarm> sorted = new ArrayList<>(calendar);
        sorted.sort((a, b) -> Long.compare(a.at, b.at));
        for (Alarm a : sorted) {
            all.put(a.key, a);
            if (done.contains(a.key) || a.at > now + AHEAD_MS || want.size() >= MAX) continue;
            if (a.at > now || (a.ring && now - a.at <= LATE_MS)) want.put(a.key, a);
        }
        Set<String> seen = new HashSet<>();
        for (Alarm b : booked) {
            if (b.isTest()) {
                p.keep.add(b);
                continue;
            }
            seen.add(b.key);
            Alarm current = all.get(b.key);
            boolean waiting = b.again || b.at <= now;   // 다시 울리려고 기다리거나, 막 울리려는 것
            if (current == null) {
                (b.ringing ? p.stop : p.cancel).add(b);
                if (b.ringing) p.keep.add(b);
            } else if (b.ringing) {
                p.keep.add(b);
            } else if (!waiting && !want.containsKey(b.key)) {
                p.cancel.add(b);
            } else if (b.sameContent(current)) {
                p.keep.add(b);
            } else {
                b.copyContent(current);
                p.set.add(b);
            }
        }
        for (Alarm a : want.values()) {
            if (seen.contains(a.key)) continue;
            if (a.at <= now) a.at = now + 2000;
            p.set.add(a);
        }
        return p;
    }

    private Planner() { }
}
