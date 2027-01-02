package kr.mycal.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SoundRulesTest {
    private static final List<String> NONE = Collections.emptyList();

    @Test
    public void 이름을_정한다() {
        assertEquals("학교 종소리", SoundRules.name("학교 종소리.mp3", NONE));
        assertEquals("종.v2", SoundRules.name(" 종.v2.M4A ", NONE));
        assertEquals("Morning 3.0", SoundRules.name("Morning 3.0", NONE));
        assertEquals("내 소리", SoundRules.name(null, NONE));
        assertEquals("내 소리", SoundRules.name(".mp3", NONE));
        assertEquals(60, SoundRules.name("가".repeat(80) + ".mp3", NONE).length());
    }

    @Test
    public void 같은_이름이면_번호를_붙인다() {
        assertEquals("종 (2)", SoundRules.name("종.mp3", Arrays.asList("종")));
        assertEquals("종 (3)", SoundRules.name("종.ogg", Arrays.asList("종", "종 (2)")));
    }
}
