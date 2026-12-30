package kr.mycal.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/** 달력 보기의 날짜 칸과 일정 막대를 그린다. 여러 날 일정이 이어져 보이도록 그림 한 장으로 만든다. 길이의 단위는 dp다. */
final class WidgetArt {
    /** 위쪽 요일 줄의 높이와 가장자리. widget.xml의 누르는 칸과 같아야 한다. */
    static final int TOP = 24, EDGE = 4;

    private WidgetArt() { }

    static void month(Canvas canvas, float width, float height, YearMonth month, List<WidgetEntry> entries, LocalDate today,
                      WidgetLook look, boolean hide, boolean big) {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        int weeks = WidgetRules.weeks(month);
        float cell = (width - EDGE * 2) / 7;
        float row = (height - TOP - EDGE) / weeks;
        float numbers = big ? 23 : 20;    // 날짜 숫자가 차지하는 높이
        int lanes = Math.max(0, (int) ((row - numbers) / (big ? 18 : 15)));
        float lane = lanes == 0 ? 0 : Math.min(big ? 20 : 17, (row - numbers) / lanes);    // 막대 한 줄. 자리가 남으면 조금 높인다

        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(big ? 13 : 12);
        for (int i = 0; i < 7; i++) {
            text.setColor(i == 0 ? look.red : i == 6 ? look.blue : look.sub);
            canvas.drawText("일월화수목금토".substring(i, i + 1), EDGE + cell * (i + 0.5f), 16, text);
        }
        LocalDate start = WidgetRules.gridStart(month);
        for (int w = 0; w < weeks; w++) {
            float top = TOP + row * w;
            fill.setColor(look.line);
            canvas.drawRect(EDGE, top, width - EDGE, top + 0.8f, fill);
            LocalDate first = start.plusDays(w * 7L);
            WidgetRules.Week week = WidgetRules.week(entries, first, lanes);
            for (int i = 0; i < 7; i++) {
                LocalDate d = first.plusDays(i);
                float left = EDGE + cell * i;
                boolean now = d.equals(today);
                if (now) round(canvas, fill, look.today, left + 1, top + 1, left + cell - 1, top + row, 6);
                boolean more = !hide && lanes > 0 && week.hidden[i] > 0;
                float mid = left + cell / 2 - (more ? 3 : 0);    // '+2'와 겹치지 않게 조금 비킨다.
                float line = top + (big ? 17 : 15);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(big ? 14.5f : 12.5f);
                if (now) {
                    fill.setColor(look.primary);
                    canvas.drawCircle(mid, line - (big ? 5 : 4.4f), big ? 10.5f : 9.3f, fill);
                }
                boolean off = i == 0 || holiday(entries, d);
                text.setColor(now ? 0xFFFFFFFF : !YearMonth.from(d).equals(month) ? look.dim : off ? look.red : i == 6 ? look.blue : look.ink);
                canvas.drawText(String.valueOf(d.getDayOfMonth()), mid, line, text);
                if (hide && lanes > 0) {
                    counts(canvas, fill, text, look, entries, d, left, top + numbers, cell, lane, lanes, big);
                } else if (lanes == 0) {
                    if (row >= 27) dots(canvas, fill, look, WidgetRules.on(entries, d), mid, line + 7);
                } else if (more) {
                    text.setTextAlign(Paint.Align.RIGHT);
                    text.setTextSize(big ? 11 : 10);
                    text.setColor(look.sub);
                    canvas.drawText("+" + week.hidden[i], left + cell - 1, line - 0.5f, text);
                }
            }
            if (hide) continue;
            for (WidgetRules.Bar b : week.bars) {
                WidgetEntry e = b.entry;
                bar(canvas, fill, text, look.back(e), look.text(e), WidgetRules.title(e, today), e.done,
                        EDGE + cell * b.from + 1, top + numbers + lane * b.lane, cell * (b.to - b.from + 1) - 2, lane - 1, big);
            }
        }
    }

    private static boolean holiday(List<WidgetEntry> entries, LocalDate d) {
        for (WidgetEntry e : entries) if (e.holiday() && e.on(d.toString())) return true;
        return false;
    }

    /** 제목을 숨길 때. 공휴일 이름은 그대로 두고, 일정은 개수만 보인다. */
    private static void counts(Canvas canvas, Paint fill, Paint text, WidgetLook look, List<WidgetEntry> entries, LocalDate d,
                               float left, float top, float cell, float lane, int lanes, boolean big) {
        int used = 0;
        for (WidgetEntry e : WidgetRules.on(entries, d)) {
            if (!e.holiday() || used >= lanes - 1) continue;
            bar(canvas, fill, text, look.back(e.color), look.text(e.color), e.title, false, left + 1, top + lane * used++, cell - 2, lane - 1, big);
        }
        int n = WidgetRules.count(entries, d);
        if (n > 0 && used < lanes) bar(canvas, fill, text, look.button, look.onButton, "일정 " + n + "개", false, left + 1, top + lane * used, cell - 2, lane - 1, big);
    }

    /** 칸이 낮아 제목을 쓸 수 없을 때는 색 점으로 알린다. */
    private static void dots(Canvas canvas, Paint fill, WidgetLook look, List<WidgetEntry> list, float mid, float y) {
        int n = Math.min(3, list.size());
        for (int i = 0; i < n; i++) {
            fill.setColor(look.text(list.get(i).color));
            canvas.drawCircle(mid + (i - (n - 1) / 2f) * 7, y, 2.2f, fill);
        }
    }

    private static void bar(Canvas canvas, Paint fill, Paint text, int back, int fore, String title, boolean done,
                            float left, float top, float width, float height, boolean big) {
        round(canvas, fill, back, left, top, left + width, top + height, 4);
        text.setTextAlign(Paint.Align.LEFT);
        text.setTextSize(big ? 13 : 11);
        text.setColor(fore);
        text.setStrikeThruText(done);
        canvas.save();
        canvas.clipRect(left, top, left + width - 1, top + height);
        canvas.drawText(title, left + 3, top + height / 2 + (big ? 4.6f : 3.9f), text);
        canvas.restore();
        text.setStrikeThruText(false);
    }

    private static void round(Canvas canvas, Paint fill, int color, float left, float top, float right, float bottom, float radius) {
        fill.setColor(color);
        canvas.drawRoundRect(new RectF(left, top, right, bottom), radius, radius, fill);
    }
}
