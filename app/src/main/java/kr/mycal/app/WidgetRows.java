package kr.mycal.app;

import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 위젯 목록 보기의 줄. 홈 화면이 필요할 때 불러 간다. */
public class WidgetRows extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Rows(getApplicationContext(), intent.getIntExtra("widget", 0));
    }

    private static final class Row {
        LocalDate date;
        boolean first;         // 그날의 첫 줄이면 날짜를 보인다
        WidgetEntry entry;     // 없으면 '일정 n개' 줄
        int count;
    }

    private static final class Rows implements RemoteViewsFactory {
        private final Context c;
        private final int id;
        private List<Row> rows = new ArrayList<>();
        private WidgetStore.Config config = new WidgetStore.Config();
        private WidgetLook look;
        private LocalDate today;

        Rows(Context c, int id) {
            this.c = c;
            this.id = id;
        }

        @Override
        public void onCreate() { }

        @Override
        public void onDataSetChanged() {
            config = WidgetStore.config(c, id);
            look = WidgetLook.of(c, config);
            today = CalendarWidget.now().toLocalDate();
            List<Row> next = new ArrayList<>();
            WidgetStore.Data data = WidgetStore.data(c);
            if (data != null) {
                LocalDate from = today.plusDays((long) WidgetStore.step(c, id, today) * WidgetRules.LIST_DAYS);
                for (WidgetRules.Day d : WidgetRules.list(data.shown(config), from, CalendarWidget.now())) {
                    boolean first = true;
                    for (WidgetEntry e : d.entries) {
                        if (config.hide && !e.holiday()) continue;
                        next.add(row(d, first, e));
                        first = false;
                    }
                    if (config.hide && d.count > 0) next.add(row(d, first, null));
                }
            }
            rows = next;
        }

        private static Row row(WidgetRules.Day d, boolean first, WidgetEntry e) {
            Row r = new Row();
            r.date = d.date;
            r.first = first;
            r.entry = e;
            r.count = d.count;
            return r;
        }

        @Override
        public RemoteViews getViewAt(int position) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_row);
            if (position >= rows.size()) return v;
            Row r = rows.get(position);
            WidgetEntry e = r.entry;
            boolean now = r.date.equals(today);
            boolean done = e != null && e.done;
            int back = e == null ? look.button : look.back(e);
            int fore = e == null ? look.onButton : look.text(e);

            v.setViewVisibility(R.id.row_line, r.first && position > 0 ? View.VISIBLE : View.GONE);
            v.setInt(R.id.row_line, "setColorFilter", look.line);
            v.setViewVisibility(R.id.row_date, r.first ? View.VISIBLE : View.INVISIBLE);
            v.setTextViewText(R.id.row_week, now ? "오늘" : WidgetRules.weekday(r.date));
            v.setTextViewText(R.id.row_day, String.valueOf(r.date.getDayOfMonth()));
            int color = now ? look.blue : WidgetRules.sunday(r.date) ? look.red : look.sub;
            v.setTextColor(R.id.row_week, color);
            v.setTextColor(R.id.row_day, color);

            v.setInt(R.id.row_back, "setColorFilter", back);
            v.setTextViewText(R.id.row_title, e == null ? "일정 " + r.count + "개" : WidgetRules.title(e, today));
            v.setTextViewText(R.id.row_when, e == null ? "누르면 제목이 보입니다" : WidgetRules.when(e));
            v.setTextColor(R.id.row_title, fore);
            v.setTextColor(R.id.row_when, fore);
            v.setInt(R.id.row_title, "setPaintFlags", Paint.ANTI_ALIAS_FLAG | (done ? Paint.STRIKE_THRU_TEXT_FLAG : 0));
            v.setTextViewTextSize(R.id.row_title, TypedValue.COMPLEX_UNIT_DIP, config.big ? 18 : 15);
            v.setTextViewTextSize(R.id.row_when, TypedValue.COMPLEX_UNIT_DIP, config.big ? 15 : 12.5f);
            v.setViewVisibility(R.id.row_bell, e != null && e.alarm && !done ? View.VISIBLE : View.GONE);
            v.setInt(R.id.row_bell, "setColorFilter", fore);
            // 일정을 누르면 앱에서 그 일정을, '일정 n개'를 누르면 그날 창을 연다.
            v.setOnClickFillInIntent(R.id.row_item, new Intent().putExtra("date", r.date.toString()).putExtra("open", e == null ? null : e.id));
            return v;
        }

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public RemoteViews getLoadingView() {
            // 줄을 채우기 전에 잠깐 보이는 것. 자리만 차지하게 한다.
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_row);
            v.setViewVisibility(R.id.row_date, View.INVISIBLE);
            v.setViewVisibility(R.id.row_item, View.INVISIBLE);
            return v;
        }

        @Override
        public int getViewTypeCount() {
            return 1;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public boolean hasStableIds() {
            return false;
        }

        @Override
        public void onDestroy() { }
    }
}
