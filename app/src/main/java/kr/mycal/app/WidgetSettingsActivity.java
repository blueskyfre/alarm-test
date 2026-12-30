package kr.mycal.app;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.IntConsumer;

/** 위젯 설정. 홈 화면에서 위젯을 길게 눌러 연다. 위젯마다 따로 정한다. */
public class WidgetSettingsActivity extends Activity {
    private static final int WALL = 0xFF7F93B5;    // 미리보기 뒤의 바탕. 투명도를 알아볼 수 있게 한다.

    private int id;
    private Ui ui;
    private WidgetStore.Config config;
    private WidgetStore.Data data;
    private LinearLayout preview;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        // 저장하지 않고 나가도 위젯은 그대로 둔다.
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        if (id == 0) {
            finish();
            return;
        }
        ui = new Ui(this);
        config = WidgetStore.config(this, id);
        data = WidgetStore.data(this);
        if (state != null) {
            if (state.containsKey("off")) config.off = new HashSet<>(state.getStringArrayList("off"));
            config.hide = state.getBoolean("hide");
            config.mode = state.getInt("mode");
            config.big = state.getBoolean("big");
            config.clear = state.getInt("clear");
        }
        build();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (config == null) return;
        if (config.off != null) out.putStringArrayList("off", new ArrayList<>(config.off));
        out.putBoolean("hide", config.hide);
        out.putInt("mode", config.mode);
        out.putBoolean("big", config.big);
        out.putInt("clear", config.clear);
    }

    private void build() {
        LinearLayout page = ui.column();
        page.setBackgroundColor(ui.ground);
        TextView bar = ui.text("위젯 설정", 20, 0xFFFFFFFF, true);
        bar.setBackgroundColor(ui.bar);
        bar.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
        page.addView(bar, Ui.full(0));

        preview = ui.column();
        preview.setBackgroundColor(WALL);
        preview.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        page.addView(preview, Ui.full(0));

        LinearLayout body = ui.column();
        body.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(24));
        body.addView(calendars(), Ui.full(ui.dp(14)));
        LinearLayout card = ui.card("모양");
        choice(card, "일정 제목", new String[]{"보이기", "숨기기"}, config.hide ? 1 : 0, i -> config.hide = i == 1);
        choice(card, "화면 모드", new String[]{"자동", "밝게", "어둡게"}, config.mode, i -> config.mode = i);
        choice(card, "글자 크기", new String[]{"보통", "크게"}, config.big ? 1 : 0, i -> config.big = i == 1);
        clearness(card);
        card.addView(ui.text("제목을 숨기면 '일정 3개'처럼 개수만 보이고, 날짜를 누르면 뜨는 창에는 제목이 나옵니다. '자동'은 휴대폰의 다크 모드를 따르며, 바꾼 뒤 최대 15분쯤 늦을 수 있습니다.", 13, ui.sub, false), Ui.full(ui.dp(10)));
        body.addView(card, Ui.full(ui.dp(14)));

        LinearLayout buttons = ui.row();
        buttons.setGravity(Gravity.END);
        buttons.addView(ui.button("취소", ui.tint, ui.onTint, v -> finish()), Ui.wrap(0, 0));
        buttons.addView(ui.button("저장", ui.primary, 0xFFFFFFFF, v -> save()), Ui.wrap(ui.dp(8), 0));
        body.addView(buttons, Ui.full(ui.dp(14)));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(page);
        show();
    }

    private void save() {
        WidgetStore.setConfig(this, id, config);
        CalendarWidget.renderAll(this);
        finish();
    }

    // ---------- 보일 캘린더 ----------

    private LinearLayout calendars() {
        LinearLayout card = ui.card("보일 캘린더");
        if (data == null) {
            card.addView(ui.text("일정을 받은 뒤에 고를 수 있습니다.", 14, ui.sub, false), Ui.full(ui.dp(8)));
            return card;
        }
        LinearLayout row = null;
        List<String[]> all = new ArrayList<>();
        for (WidgetStore.Calendar k : data.calendars) all.add(new String[]{k.id, k.name, k.color});
        all.add(new String[]{"holiday", "공휴일", "holiday"});
        all.add(new String[]{"anniv", "기념일", "anniv"});
        for (int i = 0; i < all.size(); i++) {
            if (i % 2 == 0) card.addView(row = ui.row(), Ui.full(ui.dp(8)));
            LinearLayout.LayoutParams p = Ui.grow();
            if (i % 2 == 1) p.setMarginStart(ui.dp(8));
            row.addView(calendar(all.get(i)), p);
        }
        if (all.size() % 2 == 1) {
            LinearLayout.LayoutParams p = Ui.grow();
            p.setMarginStart(ui.dp(8));
            row.addView(new View(this), p);
        }
        return card;
    }

    private Button calendar(String[] k) {
        Button b = ui.button("", ui.tint, ui.onTint, null);
        b.setSingleLine(true);
        b.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        WidgetStore.Config follow = new WidgetStore.Config();
        follow.mode = WidgetStore.Config.AUTO;
        WidgetLook look = WidgetLook.of(this, follow);
        Runnable paint = () -> {
            boolean on = !data.off(config).contains(k[0]);
            b.setText((on ? "✓  " : "    ") + k[1]);
            b.setBackground(ui.box(on ? look.back(k[2]) : ui.ground, 9, on ? 0 : ui.line));
            b.setTextColor(on ? look.text(k[2]) : ui.sub);
            b.setContentDescription(k[1] + (on ? " 보임" : " 숨김"));
        };
        b.setOnClickListener(v -> {
            HashSet<String> off = new HashSet<>(data.off(config));
            if (!off.remove(k[0])) off.add(k[0]);
            config.off = off;
            paint.run();
            show();
        });
        paint.run();
        return b;
    }

    // ---------- 모양 ----------

    private void choice(LinearLayout card, String name, String[] options, int chosen, IntConsumer pick) {
        LinearLayout row = ui.row();
        row.addView(ui.text(name, 15, ui.ink, true), new LinearLayout.LayoutParams(ui.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT));
        Button[] buttons = new Button[options.length];
        for (int i = 0; i < options.length; i++) {
            int n = i;
            buttons[i] = ui.button(options[i], ui.tint, ui.onTint, v -> {
                pick.accept(n);
                mark(buttons, n);
                show();
            });
            buttons[i].setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams p = Ui.grow();
            if (i > 0) p.setMarginStart(ui.dp(6));
            row.addView(buttons[i], p);
        }
        mark(buttons, chosen);
        card.addView(row, Ui.full(ui.dp(10)));
    }

    private void mark(Button[] buttons, int chosen) {
        for (int i = 0; i < buttons.length; i++) {
            buttons[i].setBackground(ui.box(i == chosen ? ui.primary : ui.tint, 9, 0));
            buttons[i].setTextColor(i == chosen ? 0xFFFFFFFF : ui.onTint);
            buttons[i].setSelected(i == chosen);
        }
    }

    private void clearness(LinearLayout card) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(48));
        row.addView(ui.text("투명도", 15, ui.ink, true), new LinearLayout.LayoutParams(ui.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView value = ui.text(config.clear + "%", 15, ui.ink, true);
        value.setGravity(Gravity.END);
        SeekBar bar = new SeekBar(this);
        bar.setMax(20);
        bar.setProgress(config.clear / 5);
        bar.setContentDescription("투명도");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean byUser) {
                config.clear = progress * 5;
                value.setText(config.clear + "%");
                show();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) { }
        });
        row.addView(bar, Ui.grow());
        row.addView(value, new LinearLayout.LayoutParams(ui.dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(row, Ui.full(ui.dp(8)));
    }

    // ---------- 미리보기 ----------

    /** 다가오는 일정 두 개로 색, 글자 크기, 투명도를 보여 준다. */
    private void show() {
        WidgetLook look = WidgetLook.of(this, config);
        int alpha = Math.round(255 * (100 - config.clear) / 100f) << 24;
        LocalDate today = CalendarWidget.now().toLocalDate();
        preview.removeAllViews();
        LinearLayout box = ui.column();
        box.setBackground(ui.box(look.card & 0xFFFFFF | alpha, 20, 0));
        box.setClipToOutline(true);
        TextView head = ui.text(WidgetRules.day(today.toString()) + " (" + WidgetRules.weekday(today) + ")", 17, look.ink, true);
        head.setBackgroundColor(look.head & 0xFFFFFF | alpha);
        head.setPadding(ui.dp(16), ui.dp(9), ui.dp(16), ui.dp(9));
        box.addView(head, Ui.full(0));
        LinearLayout list = ui.column();
        list.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(12));
        int n = 0;
        if (data != null) {
            for (WidgetRules.Day d : WidgetRules.list(data.shown(config), today, CalendarWidget.now())) {
                for (WidgetEntry e : d.entries) {
                    if (n >= 2 || (config.hide && !e.holiday())) continue;
                    list.addView(line(WidgetRules.title(e, today), WidgetRules.when(e), look.back(e), look.text(e)), Ui.full(ui.dp(6)));
                    n++;
                }
                if (config.hide && d.count > 0 && n < 2) {
                    list.addView(line("일정 " + d.count + "개", "누르면 제목이 보입니다", look.button, look.onButton), Ui.full(ui.dp(6)));
                    n++;
                }
            }
        }
        if (n == 0) list.addView(ui.text(data == null ? "아직 받은 일정이 없습니다." : "7일 안에 보일 일정이 없습니다.", 14, look.sub, false), Ui.full(ui.dp(10)));
        box.addView(list, Ui.full(0));
        preview.addView(box, Ui.full(0));
    }

    private LinearLayout line(String title, String when, int back, int fore) {
        LinearLayout l = ui.column();
        l.setBackground(ui.box(back, 10, 0));
        l.setPadding(ui.dp(11), ui.dp(4), ui.dp(11), ui.dp(4));
        TextView t = ui.text(title, 15, fore, true);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, config.big ? 18 : 15);
        t.setSingleLine(true);
        TextView w = ui.text(when, 12.5f, fore, false);
        w.setTextSize(TypedValue.COMPLEX_UNIT_DIP, config.big ? 15 : 12.5f);
        l.addView(t, Ui.full(0));
        l.addView(w, Ui.full(0));
        return l;
    }
}
