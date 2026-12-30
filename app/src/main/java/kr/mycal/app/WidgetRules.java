package kr.mycal.app;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 위젯에 무엇을 어디에 보일지 정한다. 안드로이드 기능을 쓰지 않아 자동 검사할 수 있다. */
final class WidgetRules {
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final int LIST_DAYS = 7;
    /** 이만큼 맞추지 못하면 언제 기준인지 알린다. 알람의 안내와 같은 기준이다. */
    static final long STALE_MS = 86_400_000L;

    private WidgetRules() { }

    static final class Bar {
        WidgetEntry entry;
        int from, to, lane;        // 그 주의 몇 번째 칸부터 몇 번째 칸까지(0~6), 몇 번째 줄
        boolean opens, closes;     // 이 주에서 시작하고 끝나는지
    }

    static final class Week {
        final List<Bar> bars = new ArrayList<>();
        final int[] hidden = new int[7];    // 자리가 없어 그리지 못한 수
    }

    static final class Day {
        LocalDate date;
        final List<WidgetEntry> entries = new ArrayList<>();
        int count;    // 휴일을 뺀 일정 수. 제목을 숨길 때 쓴다
    }

    static LocalDate gridStart(YearMonth month) {
        LocalDate first = month.atDay(1);
        return first.minusDays(first.getDayOfWeek().getValue() % 7);
    }

    static int weeks(YearMonth month) {
        return (int) (ChronoUnit.DAYS.between(gridStart(month), month.atEndOfMonth()) / 7) + 1;
    }

    /** 고르지 않은 캘린더를 뺀다. 공휴일을 꺼도 직접 넣은 휴일은 달력 화면처럼 남긴다. */
    static List<WidgetEntry> shown(List<WidgetEntry> all, Collection<String> off) {
        List<WidgetEntry> list = new ArrayList<>();
        for (WidgetEntry e : all) if (!off.contains(e.group) || (e.holiday() && !e.legal())) list.add(e);
        return list;
    }

    static List<WidgetEntry> on(List<WidgetEntry> entries, LocalDate date) {
        List<WidgetEntry> list = new ArrayList<>();
        for (WidgetEntry e : entries) if (e.on(date.toString())) list.add(e);
        return list;
    }

    static int count(List<WidgetEntry> entries, LocalDate date) {
        int n = 0;
        for (WidgetEntry e : on(entries, date)) if (!e.holiday()) n++;
        return n;
    }

    /** 한 주의 막대를 겹치지 않게 줄마다 놓는다. max줄을 넘는 것은 날짜별 개수만 센다. */
    static Week week(List<WidgetEntry> entries, LocalDate start, int max) {
        Week w = new Week();
        String first = start.toString();
        String last = start.plusDays(6).toString();
        List<boolean[]> used = new ArrayList<>();
        for (WidgetEntry e : entries) {
            if (e.first.compareTo(last) > 0 || e.last.compareTo(first) < 0) continue;
            Bar b = new Bar();
            b.entry = e;
            b.opens = e.first.compareTo(first) >= 0;
            b.closes = e.last.compareTo(last) <= 0;
            b.from = b.opens ? (int) ChronoUnit.DAYS.between(start, LocalDate.parse(e.first)) : 0;
            b.to = b.closes ? (int) ChronoUnit.DAYS.between(start, LocalDate.parse(e.last)) : 6;
            while (b.lane < used.size() && taken(used.get(b.lane), b.from, b.to)) b.lane++;
            if (b.lane == used.size()) used.add(new boolean[7]);
            for (int i = b.from; i <= b.to; i++) {
                used.get(b.lane)[i] = true;
                if (b.lane >= max) w.hidden[i]++;
            }
            if (b.lane < max) w.bars.add(b);
        }
        return w;
    }

    private static boolean taken(boolean[] lane, int from, int to) {
        for (int i = from; i <= to; i++) if (lane[i]) return true;
        return false;
    }

    /**
     * 목록 보기. from부터 7일 가운데 일정이 있는 날만 준다. 여러 날 일정은 처음 보이는 날에만 넣는다.
     * 오늘 이미 끝난 일정은 뺀다.
     */
    static List<Day> list(List<WidgetEntry> entries, LocalDate from, ZonedDateTime now) {
        List<Day> days = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < LIST_DAYS; i++) {
            Day d = new Day();
            d.date = from.plusDays(i);
            for (WidgetEntry e : on(entries, d.date)) {
                if (ended(e, now)) continue;
                if (!e.holiday()) d.count++;
                if (seen.add(e.id)) d.entries.add(e);
            }
            if (!d.entries.isEmpty() || d.count > 0) days.add(d);
        }
        return days;
    }

    /** 오늘 끝나는 시간 일정이 이미 끝났는지. 자정에 끝나는 것은 오늘이 끝날 때까지 둔다. */
    static boolean ended(WidgetEntry e, ZonedDateTime now) {
        return !e.end.isEmpty() && !"00:00".equals(e.end) && e.last.equals(now.toLocalDate().toString())
                && !LocalTime.parse(e.end).isAfter(now.toLocalTime());
    }

    /** 위젯을 다시 그려야 할 때. 오늘 일정이 끝나는 때와 자정 가운데 빠른 것 */
    static long nextTick(List<WidgetEntry> entries, ZonedDateTime now) {
        ZonedDateTime next = now.toLocalDate().plusDays(1).atStartOfDay(SEOUL);
        for (WidgetEntry e : on(entries, now.toLocalDate())) {
            if (e.end.isEmpty() || "00:00".equals(e.end) || !e.last.equals(now.toLocalDate().toString()) || ended(e, now)) continue;
            ZonedDateTime end = now.toLocalDate().atTime(LocalTime.parse(e.end)).atZone(SEOUL);
            if (end.isBefore(next)) next = end;
        }
        return next.toInstant().toEpochMilli() + 1000;
    }

    /** 끝내지 않고 지난 완료 기한이면 달력 화면처럼 알려 준다. */
    static String title(WidgetEntry e, LocalDate today) {
        return e.due && !e.done && e.last.compareTo(today.toString()) < 0 ? "지남 · " + e.title : e.title;
    }

    static String when(WidgetEntry e) {
        String s;
        if (e.holiday()) s = e.legal() ? "공휴일" : "휴일";
        else if ("anniv".equals(e.group)) return "기념일";
        else if (!e.start.isEmpty()) {
            // 자정에 끝나는 일정은 last가 전날이다.
            s = e.first.equals(e.last) ? e.start + " ~ " + ("00:00".equals(e.end) ? "24:00" : e.end)
                    : day(e.first) + " " + e.start + " ~ " + day(e.last) + " " + ("00:00".equals(e.end) ? "24:00" : e.end);
        } else s = e.due ? "완료 기한" : "종일";
        if (e.start.isEmpty() && !e.first.equals(e.last)) s += " · " + day(e.last) + "까지";
        if (e.repeat) s += " · 반복";
        if (e.done) s += " · 완료";
        return s;
    }

    /** 1월 12일 */
    static String day(String date) {
        return Integer.parseInt(date.substring(5, 7)) + "월 " + Integer.parseInt(date.substring(8)) + "일";
    }

    static String weekday(LocalDate d) {
        return "월화수목금토일".substring(d.getDayOfWeek().getValue() - 1, d.getDayOfWeek().getValue());
    }

    static boolean sunday(LocalDate d) {
        return d.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    /** 위젯에서 앱을 열 때 달력 화면의 주소. 맞지 않는 값이면 빈 글자를 준다. */
    static String path(String date, String open, boolean add) {
        if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) return "";
        if (add) return "/?date=" + date + "&add=1";
        if (open == null) return "/?date=" + date;
        return open.matches("[A-Za-z0-9_-]{1,80}") ? "/?date=" + date + "&open=" + open : "";
    }
}
