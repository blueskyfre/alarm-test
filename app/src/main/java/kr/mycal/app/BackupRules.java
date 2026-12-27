package kr.mycal.app;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 백업 파일의 이름과 때를 정한다. 안드로이드 기능을 쓰지 않아 자동으로 검사할 수 있다. */
final class BackupRules {
    static final long DAY_MS = 86_400_000L;
    static final int KEEP = 8;                          // 자동 백업을 남겨 두는 수
    private static final long EVERY_MS = 7 * DAY_MS;
    private static final long RETRY_MS = 3_600_000L;    // 실패하면 이만큼 지난 뒤 다시 한다
    private static final long LATE_MS = 10 * DAY_MS;    // 이만큼 백업하지 못하면 알린다
    private static final long WARN_MS = 3 * DAY_MS;
    private static final String AUTO = "_자동";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Pattern NAME = Pattern.compile("^(?:LinkCal|내달력)_백업_(\\d{4}-\\d{2}-\\d{2}_\\d{4}).*\\.json$");

    private BackupRules() { }

    /** 이 앱이 저장한 백업 파일인지 */
    static boolean isBackup(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    /** 자동 백업인지. 같은 이름이 있으면 안드로이드가 끝에 (1)을 붙이기도 한다. */
    static boolean isAuto(String name) {
        return isBackup(name) && name.contains(AUTO);
    }

    static String autoName(String name) {
        return name.endsWith(".json") ? name.substring(0, name.length() - 5) + AUTO + ".json" : name + AUTO + ".json";
    }

    /** 이름에 적힌 백업한 때. 읽을 수 없으면 other */
    static long timeOf(String name, long other) {
        Matcher m = NAME.matcher(name == null ? "" : name);
        if (!m.matches()) return other;
        try {
            return LocalDateTime.parse(m.group(1), DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm")).atZone(SEOUL).toInstant().toEpochMilli();
        } catch (DateTimeParseException e) {
            return other;
        }
    }

    /** 자동 백업을 할 때가 됐는지. 휴대폰의 시계를 되돌렸을 때도 멈추지 않게 한다. */
    static boolean due(long lastOk, long lastTry, long now) {
        return passed(lastOk, EVERY_MS, now) && passed(lastTry, RETRY_MS, now);
    }

    /** 너무 오래 백업하지 못했는지. since는 마지막 백업이나 자동 백업을 켠 때 */
    static boolean late(long since, long now) {
        return since != 0 && now - since > LATE_MS;
    }

    static boolean warnAgain(long lastWarn, long now) {
        return passed(lastWarn, WARN_MS, now);
    }

    private static boolean passed(long last, long gap, long now) {
        return last == 0 || now < last || now - last >= gap;
    }

    /** 지울 자동 백업. 새것부터 KEEP개를 남긴다. 직접 받은 백업은 넣지 않는다. */
    static List<String> old(List<String> names) {
        List<String> auto = new ArrayList<>();
        for (String n : names) if (isAuto(n)) auto.add(n);
        auto.sort((a, b) -> Long.compare(timeOf(b, 0), timeOf(a, 0)));
        return auto.size() <= KEEP ? new ArrayList<>() : new ArrayList<>(auto.subList(KEEP, auto.size()));
    }

    static String sizeText(long bytes) {
        if (bytes < 1024) return bytes + "B";
        if (bytes < 1024 * 1024) return Math.round(bytes / 1024.0) + "KB";
        return Math.round(bytes / 1024.0 / 102.4) / 10.0 + "MB";
    }
}
