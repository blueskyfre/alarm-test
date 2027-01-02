package kr.mycal.app;

import java.util.Collection;

/** 알람 소리의 이름과 제한. 안드로이드 기능을 쓰지 않아 자동으로 검사할 수 있다. */
final class SoundRules {
    static final int MAX_COUNT = 20;
    static final long MAX_BYTES = 20L * 1024 * 1024;
    private static final int MAX_NAME = 60;

    private SoundRules() { }

    /** 목록에 보일 이름. 파일이면 확장자를 빼고, 같은 이름이 있으면 번호를 붙인다. */
    static String name(String raw, Collection<String> used) {
        String s = raw == null ? "" : raw.replaceAll("\\p{Cntrl}", " ").trim();
        s = s.replaceFirst("(?i)\\.(mp3|wav|m4a|aac|ogg|oga|opus|flac|amr|3gp|mid)$", "").trim();
        if (s.codePointCount(0, s.length()) > MAX_NAME) s = s.substring(0, s.offsetByCodePoints(0, MAX_NAME)).trim();
        if (s.isEmpty()) s = "내 소리";
        String out = s;
        for (int n = 2; used.contains(out); n++) out = s + " (" + n + ")";
        return out;
    }
}
