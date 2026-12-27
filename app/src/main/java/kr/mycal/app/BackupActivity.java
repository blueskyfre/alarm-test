package kr.mycal.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 백업: 자동 백업 설정, 지금 백업, 저장한 파일 보기와 지우기. */
public class BackupActivity extends Activity {
    private static final int PICK_FOLDER = 1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    /** 고른 파일의 주소 */
    private final Set<String> picked = new HashSet<>();
    private List<Backups.Item> items = new ArrayList<>();
    private Ui ui;
    private TextView state;
    private TextView folder;
    private TextView message;
    private Button backup;
    private LinearLayout files;
    private LinearLayout pickedBar;
    private TextView pickedText;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = new Ui(this);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        work.shutdown();
        super.onDestroy();
    }

    // ---------- 화면 ----------

    private void build() {
        LinearLayout page = ui.column();
        page.setBackgroundColor(ui.ground);

        LinearLayout bar = ui.row();
        bar.setBackgroundColor(ui.bar);
        bar.setPadding(ui.dp(18), ui.dp(8), ui.dp(12), ui.dp(8));
        bar.addView(ui.text("백업", 20, 0xFFFFFFFF, true), Ui.grow());
        bar.addView(ui.button("닫기", 0xFF3F5A82, 0xFFFFFFFF, v -> finish()), Ui.wrap(0, 0));
        page.addView(bar, Ui.full(0));

        LinearLayout body = ui.column();
        body.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(28));
        body.addView(settingCard(), Ui.full(ui.dp(14)));
        files = ui.column();
        body.addView(files, Ui.full(0));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        pickedBar = ui.row();
        pickedBar.setBackgroundColor(ui.bar);
        pickedBar.setPadding(ui.dp(18), ui.dp(10), ui.dp(14), ui.dp(10));
        pickedText = ui.text("", 15, 0xFFFFFFFF, true);
        pickedBar.addView(pickedText, Ui.grow());
        pickedBar.addView(ui.button("취소", 0xFF3F5A82, 0xFFFFFFFF, v -> {
            picked.clear();
            drawFiles();
        }), Ui.wrap(0, 0));
        pickedBar.addView(ui.button("삭제", ui.danger, ui.onDanger, v -> askDelete(pickedItems())), Ui.wrap(ui.dp(8), 0));
        pickedBar.setVisibility(View.GONE);
        page.addView(pickedBar, Ui.full(0));
        setContentView(page);
    }

    private LinearLayout settingCard() {
        LinearLayout card = ui.column();
        card.setBackground(ui.box(ui.card, 12, ui.line));
        card.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(16));

        LinearLayout head = ui.row();
        LinearLayout name = ui.column();
        name.addView(ui.text("자동 백업", 17, ui.ink, true));
        name.addView(ui.text("일주일에 한 번, 최근 " + BackupRules.KEEP + "개를 남깁니다", 14, ui.sub, false), Ui.full(ui.dp(2)));
        head.addView(name, Ui.grow());
        Switch on = new Switch(this);
        on.setContentDescription("자동 백업");
        on.setMinimumHeight(ui.dp(48));
        int[][] states = {{android.R.attr.state_checked}, {}};
        on.setThumbTintList(new ColorStateList(states, new int[]{ui.primary, ui.sub}));
        on.setTrackTintList(new ColorStateList(states, new int[]{ui.primary, ui.sub}));
        on.setChecked(Backups.isOn(this));
        on.setOnCheckedChangeListener((v, checked) -> {
            Backups.setOn(this, checked);
            drawState();
            if (checked) Sync.request(this, "자동 백업 켜기", problem -> refresh());
        });
        head.addView(on, Ui.wrap(ui.dp(10), 0));
        card.addView(head, Ui.full(0));

        state = ui.text("", 15, ui.ink, false);
        card.addView(state, Ui.full(ui.dp(10)));

        LinearLayout where = ui.column();
        where.setBackground(ui.box(ui.ground, 10, 0));
        where.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(12));
        where.addView(ui.text("저장하는 폴더", 13, ui.sub, false));
        folder = ui.text("", 15, ui.ink, true);
        where.addView(folder, Ui.full(ui.dp(2)));
        card.addView(where, Ui.full(ui.dp(12)));

        LinearLayout row = ui.row();
        backup = ui.button("지금 백업", ui.primary, 0xFFFFFFFF, v -> backupNow());
        row.addView(backup, Ui.wrap(0, 0));
        row.addView(ui.button("폴더 변경", ui.tint, ui.onTint, v -> changeFolder()), Ui.wrap(ui.dp(8), 0));
        card.addView(row, Ui.full(ui.dp(12)));

        message = ui.text("", 14, ui.sub, false);
        message.setVisibility(View.GONE);
        card.addView(message, Ui.full(ui.dp(10)));
        return card;
    }

    private void say(String text) {
        message.setText(text);
        message.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void drawState() {
        long last = Backups.lastAuto(this);
        String problem = Backups.problem(this);
        String text;
        boolean bad = false;
        if (!Backups.isOn(this)) {
            text = "꺼져 있습니다. 직접 백업해야 합니다.";
            bad = true;
        } else if (Store.deviceKey(this).isEmpty()) {
            text = "'알람 점검'에서 이 휴대폰을 연결하면 자동으로 백업합니다.";
            bad = true;
        } else {
            text = "마지막 자동 백업: " + (last == 0 ? "아직 없음" : whenText(last));
            if (!problem.isEmpty()) {
                text += "\n백업하지 못했습니다: " + problem;
                bad = true;
            }
        }
        state.setText(text);
        state.setTextColor(bad ? ui.warn : ui.ink);
        folder.setText(Backups.folderText(this));
    }

    private static String whenText(long at) {
        return new SimpleDateFormat("yyyy년 M월 d일 (E) HH:mm", Locale.KOREA).format(new Date(at));
    }

    /** 파일 목록을 새로 읽어 그린다. */
    private void refresh() {
        drawState();
        if (work.isShutdown()) return;
        work.execute(() -> {
            List<Backups.Item> found = Backups.list(this);
            handler.post(() -> {
                if (isDestroyed()) return;
                items = found;
                Set<String> left = new HashSet<>();
                for (Backups.Item i : items) left.add(i.uri.toString());
                picked.retainAll(left);
                drawState();
                drawFiles();
            });
        });
    }

    private void drawFiles() {
        files.removeAllViews();
        List<Backups.Item> auto = new ArrayList<>();
        List<Backups.Item> manual = new ArrayList<>();
        for (Backups.Item i : items) (i.auto ? auto : manual).add(i);
        files.addView(listCard("자동 백업 파일", auto, "아직 없습니다. 달력과 맞출 때 저절로 만들어집니다."), Ui.full(ui.dp(14)));
        files.addView(listCard("직접 받은 백업 파일", manual, "아직 없습니다. '지금 백업'을 누르면 여기에 나옵니다."), Ui.full(ui.dp(14)));
        files.addView(ui.text("되살리기는 PC의 LinkCal에서 합니다. 파일을 눌러 '보내기'로 PC에 옮긴 뒤 설정의 '백업 파일 선택'에서 여세요.", 14, ui.sub, false), Ui.full(ui.dp(12)));
        drawPicked();
    }

    private void drawPicked() {
        pickedBar.setVisibility(picked.isEmpty() ? View.GONE : View.VISIBLE);
        pickedText.setText(picked.size() + "개 고름");
    }

    private LinearLayout listCard(String title, List<Backups.Item> list, String empty) {
        LinearLayout card = ui.column();
        card.setBackground(ui.box(ui.card, 12, ui.line));
        card.setPadding(ui.dp(8), ui.dp(12), ui.dp(12), ui.dp(8));
        TextView head = ui.text(title + (list.isEmpty() ? "" : "  " + list.size() + "개"), 17, ui.ink, true);
        head.setPadding(ui.dp(8), 0, 0, ui.dp(4));
        card.addView(head);
        if (list.isEmpty()) {
            TextView none = ui.text(empty, 14, ui.sub, false);
            none.setPadding(ui.dp(8), 0, 0, ui.dp(8));
            card.addView(none);
        }
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                View line = new View(this);
                line.setBackgroundColor(ui.line);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
                p.setMargins(ui.dp(8), 0, 0, 0);
                card.addView(line, p);
            }
            card.addView(fileRow(list.get(i)), Ui.full(0));
        }
        return card;
    }

    private LinearLayout fileRow(Backups.Item item) {
        String key = item.uri.toString();
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(64));
        CheckBox box = new CheckBox(this);
        box.setMinWidth(ui.dp(44));
        box.setMinHeight(ui.dp(48));
        box.setContentDescription(whenText(item.at) + " 고르기");
        box.setButtonTintList(ColorStateList.valueOf(ui.primary));
        box.setChecked(picked.contains(key));
        box.setOnCheckedChangeListener((v, checked) -> {
            if (checked) picked.add(key); else picked.remove(key);
            drawPicked();
        });
        row.addView(box, Ui.wrap(0, 0));
        LinearLayout text = ui.column();
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setMinimumHeight(ui.dp(56));
        text.addView(ui.text(whenText(item.at), 15, ui.ink, true));
        text.addView(ui.text(BackupRules.sizeText(item.size) + " · 눌러서 내용 보기", 13, ui.sub, false), Ui.full(ui.dp(1)));
        text.setOnClickListener(v -> open(item));
        row.addView(text, Ui.grow());
        row.addView(ui.button("삭제", ui.danger, ui.onDanger, v -> {
            List<Backups.Item> one = new ArrayList<>();
            one.add(item);
            askDelete(one);
        }), Ui.wrap(ui.dp(8), 0));
        return row;
    }

    // ---------- 동작 ----------

    private void backupNow() {
        backup.setEnabled(false);
        say("백업하고 있습니다…");
        work.execute(() -> {
            String text;
            try {
                text = "저장했습니다: " + Backups.save(this, false);
            } catch (Backups.BackupException e) {
                text = e.getMessage();
            } catch (RuntimeException e) {
                text = "백업하지 못했습니다(" + e.getClass().getSimpleName() + ").";
            }
            String result = text;
            handler.post(() -> {
                if (isDestroyed()) return;
                backup.setEnabled(true);
                say(result);
                refresh();
            });
        });
    }

    private void changeFolder() {
        if (Backups.isDefaultFolder(this)) {
            pickFolder();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("저장하는 폴더")
                .setMessage("지금 폴더: " + Backups.folderText(this))
                .setPositiveButton("다른 폴더 고르기", (d, w) -> pickFolder())
                .setNeutralButton("처음 폴더로", (d, w) -> {
                    Backups.useDownloads(this);
                    refresh();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void pickFolder() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER);
            say("안드로이드는 '다운로드' 폴더 자체를 고르지 못하게 합니다. 그 안에 새 폴더를 만들어 골라 주세요.");
        } catch (ActivityNotFoundException e) {
            say("이 휴대폰에서는 폴더를 고를 수 없습니다.");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FOLDER) return;
        say("");
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            Backups.setTree(this, data.getData());
            say("이제 이 폴더에 백업합니다. 전에 저장한 파일은 그대로 있습니다.");
        } catch (RuntimeException e) {
            say("이 폴더는 쓸 수 없습니다. 다른 폴더를 골라 주세요.");
        }
        refresh();
    }

    /** 백업에 무엇이 들어 있는지 보여 준다. */
    private void open(Backups.Item item) {
        work.execute(() -> {
            String text = Backups.describe(this, item);
            handler.post(() -> {
                if (isDestroyed()) return;
                List<Backups.Item> one = new ArrayList<>();
                one.add(item);
                new AlertDialog.Builder(this)
                        .setTitle(whenText(item.at))
                        .setMessage(text + "\n\n" + (item.auto ? "자동 백업" : "직접 받은 백업") + " · " + BackupRules.sizeText(item.size) + "\n" + item.name)
                        .setPositiveButton("보내기", (d, w) -> share(item))
                        .setNeutralButton("삭제", (d, w) -> askDelete(one))
                        .setNegativeButton("닫기", null)
                        .show();
            });
        });
    }

    private void share(Backups.Item item) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("application/json")
                .putExtra(Intent.EXTRA_STREAM, item.uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri(item.name, item.uri));
        try {
            startActivity(Intent.createChooser(send, "백업 파일 보내기"));
        } catch (RuntimeException e) {
            say("이 파일은 보낼 수 없습니다. '파일' 앱에서 " + item.name + "을 찾아 보내 주세요.");
        }
    }

    private List<Backups.Item> pickedItems() {
        List<Backups.Item> list = new ArrayList<>();
        for (Backups.Item i : items) if (picked.contains(i.uri.toString())) list.add(i);
        return list;
    }

    private void askDelete(List<Backups.Item> list) {
        if (list.isEmpty()) return;
        boolean last = list.size() == items.size();
        new AlertDialog.Builder(this)
                .setTitle(list.size() == 1 ? "이 백업을 삭제할까요?" : "백업 " + list.size() + "개를 삭제할까요?")
                .setMessage((list.size() == 1 ? whenText(list.get(0).at) + "\n" : "") + "삭제하면 되돌릴 수 없습니다. 달력의 일정은 지워지지 않습니다."
                        + (last ? "\n\n휴대폰에 있는 백업이 하나도 남지 않습니다." : ""))
                .setPositiveButton("삭제", (d, w) -> delete(list))
                .setNegativeButton("취소", null)
                .show();
    }

    private void delete(List<Backups.Item> list) {
        work.execute(() -> {
            int done = 0;
            for (Backups.Item i : list) if (Backups.delete(this, i)) done++;
            int n = done;
            handler.post(() -> {
                if (isDestroyed()) return;
                picked.clear();
                say(n == list.size() ? "백업 " + n + "개를 삭제했습니다." : (list.size() - n) + "개를 삭제하지 못했습니다. '파일' 앱에서 지워 주세요.");
                refresh();
            });
        });
    }
}
