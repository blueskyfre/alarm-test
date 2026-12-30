package kr.mycal.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 위젯에서 날짜를 누르면 홈 화면 위에 뜨는 그날 일정 창. 화면 위에서 1/5 자리에 띄우고 바탕은 어둡게 하지 않는다.
 * 창 바깥은 어디를 눌러도 창만 닫힌다. 일정을 누르면 앱에서 그 일정을 연다.
 */
public class DayActivity extends Activity {
    private Ui ui;
    private WidgetLook look;
    private WidgetStore.Config config;
    private int widget;
    private LocalDate date;

    /** date가 없으면 오늘. entry가 있으면 창을 띄우지 않고 앱에서 그 일정을, add이면 새 일정 입력 창을 연다. */
    static Intent open(Context c, int widget, LocalDate date, String entry, boolean add) {
        Intent i = new Intent(c, DayActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("widget", widget);
        if (date != null) i.putExtra("date", date.toString());
        if (entry != null) i.putExtra("open", entry);
        if (add) i.putExtra("add", true);
        return i;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String saved = state == null ? null : state.getString("date");
        begin(getIntent(), saved);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        begin(intent, null);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (date != null) out.putString("date", date.toString());
    }

    /** 다른 화면으로 넘어가면 홈 화면에 창이 남아 있지 않게 닫는다. */
    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations()) finish();
    }

    private void begin(Intent intent, String saved) {
        widget = intent.getIntExtra("widget", 0);
        date = parse(saved != null ? saved : intent.getStringExtra("date"));
        String entry = intent.getStringExtra("open");
        boolean add = intent.getBooleanExtra("add", false);
        if (entry != null || add) {
            go(entry, add);
            return;
        }
        ui = new Ui(this);
        config = WidgetStore.config(this, widget);
        look = WidgetLook.of(this, config);
        build();
    }

    private static LocalDate parse(String s) {
        try {
            return s == null ? CalendarWidget.now().toLocalDate() : LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            return CalendarWidget.now().toLocalDate();
        }
    }

    private void go(String entry, boolean add) {
        startActivity(MainActivity.open(this, date.toString(), entry, add));
        finish();
    }

    // ---------- 화면 ----------

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setContentDescription("창 닫기");
        root.setOnClickListener(v -> finish());

        LinearLayout card = ui.column();
        card.setBackground(ui.box(look.card, 20, look.primary));
        card.setClipToOutline(true);
        card.setElevation(ui.dp(12));
        card.setClickable(true);    // 창 안의 빈 곳을 눌러도 닫히지 않게 한다.
        card.addView(head(), Ui.full(0));
        card.addView(body(), Ui.full(0));

        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(ui.dp(12), getResources().getDisplayMetrics().heightPixels / 5, ui.dp(12), 0);
        root.addView(card, p);
        setContentView(root);
    }

    private LinearLayout head() {
        LinearLayout row = ui.row();
        row.setBackgroundColor(look.head);
        row.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        row.addView(icon(R.drawable.w_prev, "전날", v -> move(-1)), square(0));
        TextView title = ui.text(WidgetRules.day(date.toString()) + " (" + WidgetRules.weekday(date) + ")", 16, look.ink, true);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        row.addView(title, Ui.grow());
        row.addView(icon(R.drawable.w_next, "다음 날", v -> move(1)), square(0));
        TextView add = ui.button("+ 일정", look.primary, 0xFFFFFFFF, v -> go(null, true));
        add.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        add.setPadding(ui.dp(11), 0, ui.dp(11), 0);
        row.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(44)));
        ((LinearLayout.LayoutParams) add.getLayoutParams()).setMarginStart(ui.dp(6));
        row.addView(icon(R.drawable.w_close, "닫기", v -> finish()), square(ui.dp(4)));
        return row;
    }

    private ImageView icon(int drawable, String name, View.OnClickListener onClick) {
        ImageView v = new ImageView(this);
        v.setImageResource(drawable);
        v.setColorFilter(look.onButton);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setBackground(ui.box(look.button, 11, 0));
        v.setContentDescription(name);
        v.setOnClickListener(onClick);
        return v;
    }

    private LinearLayout.LayoutParams square(int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        p.setMarginStart(left);
        return p;
    }

    private void move(int days) {
        date = date.plusDays(days);
        build();
    }

    private View body() {
        LinearLayout list = ui.column();
        list.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(14));
        WidgetStore.Data data = WidgetStore.data(this);
        if (data == null || !data.has(date)) {
            list.addView(note(data == null ? "받아 둔 일정이 없습니다." : "이 날짜는 앱에서 봐 주세요."));
        } else {
            List<WidgetEntry> entries = WidgetRules.on(data.shown(config), date);
            if (entries.isEmpty()) list.addView(note("일정이 없습니다."));
            for (WidgetEntry e : entries) list.addView(item(e), Ui.full(list.getChildCount() == 0 ? 0 : ui.dp(7)));
        }
        // 일정이 많아도 아래쪽 기본 버튼을 가리지 않게 높이를 정해 두고 안에서 밀어 본다.
        int most = Math.min(ui.dp(330), getResources().getDisplayMetrics().heightPixels / 2 - ui.dp(60));
        ScrollView scroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int width, int height) {
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST));
            }
        };
        scroll.addView(list);
        return scroll;
    }

    private TextView note(String s) {
        TextView t = ui.text(s, 15, look.sub, false);
        t.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(10));
        return t;
    }

    private View item(WidgetEntry e) {
        int fore = look.text(e);
        LinearLayout row = ui.row();
        row.setBackground(ui.box(look.back(e), 10, 0));
        row.setPadding(ui.dp(11), ui.dp(5), ui.dp(11), ui.dp(5));
        row.setMinimumHeight(ui.dp(48));
        LinearLayout text = ui.column();
        TextView title = ui.text(WidgetRules.title(e, CalendarWidget.now().toLocalDate()), 15, fore, true);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, config.big ? 18 : 15);
        title.setMaxLines(2);    // 위젯에서 잘린 제목을 여기서는 볼 수 있게 두 줄까지 보인다.
        title.setEllipsize(TextUtils.TruncateAt.END);
        if (e.done) title.setPaintFlags(title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        TextView when = ui.text(WidgetRules.when(e), 12.5f, fore, false);
        when.setTextSize(TypedValue.COMPLEX_UNIT_DIP, config.big ? 15 : 12.5f);
        text.addView(title, Ui.full(0));
        text.addView(when, Ui.full(0));
        row.addView(text, Ui.grow());
        if (e.alarm && !e.done) {
            ImageView bell = new ImageView(this);
            bell.setImageResource(R.drawable.w_bell);
            bell.setColorFilter(fore);
            bell.setContentDescription("알람 켜짐");
            row.addView(bell, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        }
        row.setOnClickListener(v -> go(e.id, false));
        return row;
    }
}
