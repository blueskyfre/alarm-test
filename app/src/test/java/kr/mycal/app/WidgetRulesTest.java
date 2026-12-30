package kr.mycal.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class WidgetRulesTest {
    private static WidgetEntry day(String id, String first, String last) {
        WidgetEntry e = new WidgetEntry();
        e.id = id;
        e.title = id;
        e.group = "c1";
        e.first = first;
        e.last = last;
        return e;
    }

    private static WidgetEntry timed(String id, String date, String start, String end) {
        WidgetEntry e = day(id, date, date);
        e.start = start;
        e.end = end;
        return e;
    }

    private static ZonedDateTime at(String s) {
        return ZonedDateTime.parse(s + "+09:00[Asia/Seoul]");
    }

    private static String ids(List<WidgetEntry> list) {
        List<String> ids = new ArrayList<>();
        for (WidgetEntry e : list) ids.add(e.id);
        return String.join(",", ids);
    }

    @Test
    public void 달력은_일요일부터_시작한다() {
        assertEquals("2026-12-27", WidgetRules.gridStart(YearMonth.of(2027, 1)).toString());
        assertEquals(6, WidgetRules.weeks(YearMonth.of(2027, 1)));
        assertEquals("2026-02-01", WidgetRules.gridStart(YearMonth.of(2026, 2)).toString());
        assertEquals(4, WidgetRules.weeks(YearMonth.of(2026, 2)));
        assertEquals(5, WidgetRules.weeks(YearMonth.of(2027, 2)));
    }

    @Test
    public void 막대를_겹치지_않게_놓고_넘치는_것은_센다() {
        List<WidgetEntry> list = List.of(day("a", "2027-01-08", "2027-01-11"), day("b", "2027-01-11", "2027-01-11"), day("c", "2027-01-12", "2027-01-20"));
        WidgetRules.Week w = WidgetRules.week(list, LocalDate.parse("2027-01-10"), 1);
        assertEquals(2, w.bars.size());
        assertEquals(0, w.bars.get(0).from);
        assertEquals(1, w.bars.get(0).to);
        assertFalse(w.bars.get(0).opens);
        assertEquals("c", w.bars.get(1).entry.id);
        assertEquals(6, w.bars.get(1).to);
        assertFalse(w.bars.get(1).closes);
        assertArrayEquals(new int[]{0, 1, 0, 0, 0, 0, 0}, w.hidden);
    }

    @Test
    public void 목록은_7일이고_여러_날_일정은_한_번만_넣는다() {
        List<WidgetEntry> list = List.of(day("m", "2027-01-11", "2027-01-13"), day("last", "2027-01-18", "2027-01-18"), day("out", "2027-01-19", "2027-01-19"));
        List<WidgetRules.Day> days = WidgetRules.list(list, LocalDate.parse("2027-01-12"), at("2027-01-12T09:00:00"));
        assertEquals("m", ids(days.get(0).entries));
        assertEquals(1, days.get(1).count);
        assertTrue(days.get(1).entries.isEmpty());
        assertEquals("last", ids(days.get(days.size() - 1).entries));
    }

    @Test
    public void 오늘_끝난_일정만_뺀다() {
        ZonedDateTime now = at("2027-01-12T11:20:00");
        assertTrue(WidgetRules.ended(timed("a", "2027-01-12", "10:30", "11:20"), now));
        assertFalse(WidgetRules.ended(timed("b", "2027-01-12", "11:00", "11:21"), now));
        assertFalse(WidgetRules.ended(timed("c", "2027-01-12", "23:00", "00:00"), now));
        assertFalse(WidgetRules.ended(timed("d", "2027-01-13", "09:00", "10:00"), now));
        assertFalse(WidgetRules.ended(day("e", "2027-01-12", "2027-01-12"), now));
    }

    @Test
    public void 일정이_끝날_때와_자정에_다시_그린다() {
        List<WidgetEntry> list = List.of(timed("a", "2027-01-12", "10:30", "11:20"), timed("b", "2027-01-12", "14:00", "15:30"));
        assertEquals(at("2027-01-12T15:30:01").toInstant().toEpochMilli(), WidgetRules.nextTick(list, at("2027-01-12T11:20:01")));
        assertEquals(at("2027-01-13T00:00:01").toInstant().toEpochMilli(), WidgetRules.nextTick(list, at("2027-01-12T16:00:00")));
    }

    @Test
    public void 시각을_글자로_보인다() {
        assertEquals("10:30 ~ 11:20", WidgetRules.when(timed("a", "2027-01-12", "10:30", "11:20")));
        assertEquals("23:00 ~ 24:00", WidgetRules.when(timed("a", "2027-01-12", "23:00", "00:00")));
        assertEquals("종일 · 1월 13일까지", WidgetRules.when(day("a", "2027-01-11", "2027-01-13")));
        WidgetEntry long_ = timed("a", "2027-01-12", "22:00", "09:00");
        long_.last = "2027-01-13";
        assertEquals("1월 12일 22:00 ~ 1월 13일 09:00", WidgetRules.when(long_));
        WidgetEntry legal = day("legal-2027-01-01", "2027-01-01", "2027-01-01");
        legal.group = "holiday";
        assertEquals("공휴일", WidgetRules.when(legal));
    }

    @Test
    public void 지난_완료_기한을_알린다() {
        WidgetEntry e = day("a", "2027-01-11", "2027-01-11");
        e.due = true;
        assertEquals("지남 · a", WidgetRules.title(e, LocalDate.parse("2027-01-12")));
        assertEquals("a", WidgetRules.title(e, LocalDate.parse("2027-01-11")));
        e.done = true;
        assertEquals("a", WidgetRules.title(e, LocalDate.parse("2027-01-12")));
    }

    @Test
    public void 고르지_않은_캘린더와_휴일을_뺀다() {
        WidgetEntry legal = day("legal-2027-01-12", "2027-01-12", "2027-01-12");
        legal.group = "holiday";
        WidgetEntry own = day("own", "2027-01-12", "2027-01-12");
        own.group = "holiday";
        List<WidgetEntry> all = List.of(legal, own, day("a", "2027-01-12", "2027-01-12"));
        assertEquals("own,a", ids(WidgetRules.shown(all, Set.of("holiday"))));    // 직접 넣은 휴일은 남는다.
        assertEquals("legal-2027-01-12,own", ids(WidgetRules.shown(all, Set.of("c1"))));
        assertEquals(1, WidgetRules.count(all, LocalDate.parse("2027-01-12")));
    }

    @Test
    public void 앱을_여는_주소에_이상한_값을_넣지_않는다() {
        assertEquals("/?date=2027-01-12&open=ab-1_2027-01-12", WidgetRules.path("2027-01-12", "ab-1_2027-01-12", false));
        assertEquals("/?date=2027-01-12&add=1", WidgetRules.path("2027-01-12", null, true));
        assertEquals("/?date=2027-01-12", WidgetRules.path("2027-01-12", null, false));
        assertEquals("", WidgetRules.path("2027-01-12", "a');alert(1)//", false));
        assertEquals("", WidgetRules.path("x", null, false));
        assertEquals("", WidgetRules.path(null, null, false));
    }
}
