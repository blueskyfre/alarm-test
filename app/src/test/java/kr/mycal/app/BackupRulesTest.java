package kr.mycal.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class BackupRulesTest {
    private static final long DAY = 86_400_000L;
    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void 이름을_알아본다() {
        String auto = BackupRules.autoName("LinkCal_백업_2026-12-27_2246.json");
        assertEquals("LinkCal_백업_2026-12-27_2246_자동.json", auto);
        assertTrue(BackupRules.isAuto(auto));
        assertTrue(BackupRules.isAuto("LinkCal_백업_2026-12-27_2246_자동 (1).json"));
        assertFalse(BackupRules.isAuto("LinkCal_백업_2026-12-27_2246.json"));
        assertTrue(BackupRules.isBackup("내달력_백업_2026-12-26_0901.json"));
        assertFalse(BackupRules.isBackup("LinkCal_일정사본.json"));
        assertFalse(BackupRules.isBackup("자료_자동.json"));
        assertFalse(BackupRules.isBackup(null));
    }

    @Test
    public void 백업한_때를_한국_시각으로_읽는다() {
        assertEquals(java.time.Instant.parse("2026-12-27T13:46:00Z").toEpochMilli(), BackupRules.timeOf("LinkCal_백업_2026-12-27_2246_자동.json", 0));
        assertEquals(5, BackupRules.timeOf("LinkCal_백업_2026-13-40_9999.json", 5));
        assertEquals(5, BackupRules.timeOf("x.json", 5));
    }

    @Test
    public void 일주일마다_하고_실패하면_한_시간_뒤에_다시_한다() {
        assertTrue(BackupRules.due(0, 0, NOW));
        assertFalse(BackupRules.due(0, NOW - 60_000, NOW));
        assertTrue(BackupRules.due(0, NOW - 3_600_000, NOW));
        assertFalse(BackupRules.due(NOW - 6 * DAY, NOW - 6 * DAY, NOW));
        assertTrue(BackupRules.due(NOW - 7 * DAY, NOW - 7 * DAY, NOW));
        assertTrue(BackupRules.due(NOW + 30 * DAY, NOW + 30 * DAY, NOW));
    }

    @Test
    public void 열흘_넘게_못_하면_알린다() {
        assertFalse(BackupRules.late(0, NOW));
        assertFalse(BackupRules.late(NOW - 9 * DAY, NOW));
        assertTrue(BackupRules.late(NOW - 11 * DAY, NOW));
        assertFalse(BackupRules.warnAgain(NOW - DAY, NOW));
        assertTrue(BackupRules.warnAgain(0, NOW));
    }

    @Test
    public void 오래된_자동_백업만_지운다() {
        List<String> names = new ArrayList<>(Arrays.asList("LinkCal_백업_2025-01-01_0900.json", "다른파일.json"));
        for (int d = 10; d < 20; d++) names.add("LinkCal_백업_2026-12-" + d + "_0900_자동.json");
        assertEquals(Arrays.asList("LinkCal_백업_2026-12-11_0900_자동.json", "LinkCal_백업_2026-12-10_0900_자동.json"), BackupRules.old(names));
        assertTrue(BackupRules.old(names.subList(0, 5)).isEmpty());
    }

    @Test
    public void 크기를_적는다() {
        assertEquals("512B", BackupRules.sizeText(512));
        assertEquals("128KB", BackupRules.sizeText(131_072));
        assertEquals("1.5MB", BackupRules.sizeText(1_572_864));
    }
}
