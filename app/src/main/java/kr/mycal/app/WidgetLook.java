package kr.mycal.app;

import android.content.Context;
import android.content.res.Configuration;

/** 위젯의 색. 달력 화면(globals.css, calendar.css)의 색과 같다. */
final class WidgetLook {
    final boolean dark;
    final int card, head, ink, sub, line, button, onButton, primary, today, red, blue, dim;

    private WidgetLook(boolean dark) {
        this.dark = dark;
        card = dark ? 0xFF1F2A3C : 0xFFFFFFFF;
        head = dark ? 0xFF2A384F : 0xFFDCE4F0;
        ink = dark ? 0xFFE8EDF5 : 0xFF1E293B;
        sub = dark ? 0xFFB4C0D2 : 0xFF475569;
        line = dark ? 0xFF3A4A63 : 0xFFE3E8F0;
        button = dark ? 0xFF3F5C8C : 0xFFC3D2EC;
        onButton = dark ? 0xFFDCE8FD : 0xFF1B3C78;
        primary = dark ? 0xFF3D6CC6 : 0xFF2A55A3;
        today = dark ? 0xFF2B3D5E : 0xFFEDF3FE;
        red = dark ? 0xFFFF9C94 : 0xFFB3261E;
        blue = dark ? 0xFF9DBDF5 : 0xFF2A55A3;
        dim = dark ? 0xFF94A3B8 : 0xFF64748B;
    }

    static WidgetLook of(Context c, WidgetStore.Config config) {
        boolean night = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return new WidgetLook(config.mode == WidgetStore.Config.DARK || (config.mode == WidgetStore.Config.AUTO && night));
    }

    int back(String color) {
        switch (color) {
            case "sky": return dark ? 0xFF1D5670 : 0xFFCBE7F5;
            case "purple": return dark ? 0xFF4F3D78 : 0xFFE5DBF5;
            case "magenta": return dark ? 0xFF682F62 : 0xFFF0D3EC;
            case "orange": return dark ? 0xFF6B431C : 0xFFFBE1C8;
            case "yellow": return dark ? 0xFF5F4E12 : 0xFFF6E5A6;
            case "brown": return dark ? 0xFF56402C : 0xFFE6D6C6;
            case "gray": return dark ? 0xFF465366 : 0xFFD7DDE6;
            case "holiday": return dark ? 0xFF6B2E2B : 0xFFF9DAD7;
            case "anniv": return dark ? 0xFF7A2450 : 0xFFFFCCE0;
            default: return dark ? 0xFF2C4A7E : 0xFFD3E0F6;
        }
    }

    /** 끝내지 않은 완료 기한의 바탕. 글자는 흰색이다. */
    int deep(String color) {
        switch (color) {
            case "sky": return 0xFF1B7FA8;
            case "purple": return 0xFF6B4BA3;
            case "magenta": return 0xFF9C3190;
            case "orange": return 0xFFC2620E;
            case "yellow": return 0xFF8A6900;
            case "brown": return 0xFF8A5A33;
            case "gray": return 0xFF64748B;
            default: return 0xFF2A55A3;
        }
    }

    int back(WidgetEntry e) {
        return e.due && !e.done ? deep(e.color) : back(e.color);
    }

    int text(WidgetEntry e) {
        return e.due && !e.done ? 0xFFFFFFFF : text(e.color);
    }

    int text(String color) {
        switch (color) {
            case "sky": return dark ? 0xFFD6F0FC : 0xFF0B4560;
            case "purple": return dark ? 0xFFEADFFC : 0xFF4A2F7C;
            case "magenta": return dark ? 0xFFFBDDF7 : 0xFF6B1D63;
            case "orange": return dark ? 0xFFFBE1C8 : 0xFF7A3A05;
            case "yellow": return dark ? 0xFFFBEDB8 : 0xFF574100;
            case "brown": return dark ? 0xFFF2E3D5 : 0xFF533417;
            case "gray": return dark ? 0xFFE5EAF1 : 0xFF334155;
            case "holiday": return dark ? 0xFFFFD5D1 : 0xFF8C1D18;
            case "anniv": return dark ? 0xFFFFE0EC : 0xFF80154A;
            default: return dark ? 0xFFDCE8FD : 0xFF1B3C78;
        }
    }
}
