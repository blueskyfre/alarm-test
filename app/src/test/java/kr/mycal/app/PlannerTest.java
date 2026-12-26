package kr.mycal.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class PlannerTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long MIN = 60_000L;
    private static final long DAY = 1440 * MIN;
    private static final Set<String> NONE = Collections.emptySet();

    private static Alarm alarm(String key, long at) {
        Alarm a = new Alarm();
        a.key = key;
        a.at = at;
        a.title = "회의";
        a.ring = true;
        a.sound = true;
        return a;
    }

    private static Alarm booked(int id, String key, long at) {
        Alarm a = alarm(key, at);
        a.id = id;
        return a;
    }

    private static String keys(List<Alarm> list) {
        return list.stream().map(a -> a.key).collect(Collectors.joining(","));
    }

    private static Planner plan(List<Alarm> calendar, List<Alarm> booked, Set<String> done) {
        return Planner.plan(calendar, booked, done, NOW);
    }

    @Test
    public void 서른날_안의_것만_가까운_것부터_예약한다() {
        Planner p = plan(Arrays.asList(alarm("c", NOW + 31 * DAY), alarm("b", NOW + 29 * DAY), alarm("a", NOW + MIN)), new ArrayList<>(), NONE);
        assertEquals("a,b", keys(p.set));
    }

    @Test
    public void 이미_예약한_것은_그대로_둔다() {
        Planner p = plan(Arrays.asList(alarm("a", NOW + MIN)), Arrays.asList(booked(1, "a", NOW + MIN)), NONE);
        assertEquals("a", keys(p.keep));
        assertTrue(p.set.isEmpty() && p.cancel.isEmpty());
    }

    @Test
    public void 달력에서_없어지면_취소하고_시험_알람은_둔다() {
        Planner p = plan(new ArrayList<>(), Arrays.asList(booked(1, "a", NOW + MIN), booked(2, "", NOW + MIN)), NONE);
        assertEquals("a", keys(p.cancel));
        assertEquals(1, p.keep.size());
        assertEquals(2, p.keep.get(0).id);
    }

    @Test
    public void 제목이_바뀌면_같은_번호로_고친다() {
        Alarm changed = alarm("a", NOW + MIN);
        changed.title = "면담";
        Planner p = plan(Arrays.asList(changed), Arrays.asList(booked(7, "a", NOW + MIN)), NONE);
        assertEquals(7, p.set.get(0).id);
        assertEquals("면담", p.set.get(0).title);
    }

    @Test
    public void 늦게_받은_알람은_10분_안이면_바로_울리고_알림은_넘긴다() {
        Alarm noti = alarm("n", NOW - MIN);
        noti.ring = false;
        Planner p = plan(Arrays.asList(alarm("late", NOW - 9 * MIN), alarm("old", NOW - 11 * MIN), noti), new ArrayList<>(), NONE);
        assertEquals("late", keys(p.set));
        assertTrue(p.set.get(0).at > NOW);
    }

    @Test
    public void 이미_울린_알람은_다시_울리지_않는다() {
        Planner p = plan(Arrays.asList(alarm("a", NOW - MIN)), new ArrayList<>(), new HashSet<>(Arrays.asList("a")));
        assertTrue(p.set.isEmpty());
    }

    @Test
    public void 다시_울리기를_기다리는_알람은_둔다() {
        Alarm again = booked(1, "a", NOW + 4 * MIN);
        again.again = true;
        Set<String> done = new HashSet<>(Arrays.asList("a"));
        assertEquals("a", keys(plan(Arrays.asList(alarm("a", NOW - MIN)), Arrays.asList(again), done).keep));
        assertEquals("a", keys(plan(new ArrayList<>(), Arrays.asList(again), done).cancel));
    }

    @Test
    public void 울리는_중에_일정이_없어지면_멈춘다() {
        Alarm ringing = booked(1, "a", NOW - MIN);
        ringing.ringing = true;
        Set<String> done = new HashSet<>(Arrays.asList("a"));
        assertEquals("a", keys(plan(new ArrayList<>(), Arrays.asList(ringing), done).stop));
        Planner still = plan(Arrays.asList(alarm("a", NOW - MIN)), Arrays.asList(ringing), done);
        assertEquals("a", keys(still.keep));
        assertTrue(still.stop.isEmpty());
    }

    @Test
    public void 막_울리려는_알람을_취소하지_않는다() {
        Planner p = plan(Arrays.asList(alarm("a", NOW - 1)), Arrays.asList(booked(1, "a", NOW - 1)), NONE);
        assertEquals("a", keys(p.keep));
        assertTrue(p.cancel.isEmpty() && p.set.isEmpty());
    }

    @Test
    public void 예약은_300개까지만_한다() {
        List<Alarm> many = new ArrayList<>();
        for (int i = 0; i < 400; i++) many.add(alarm("k" + i, NOW + (i + 1) * MIN));
        assertEquals(Planner.MAX, plan(many, new ArrayList<>(), NONE).set.size());
    }
}
