package kr.mycal.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 알람 소리: 고르기, 들어 보기, 더하기, 지우기. */
public class SoundActivity extends Activity {
    private static final int FROM_PHONE = 1;
    private static final int FROM_FILE = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private Ui ui;
    private LinearLayout basic;
    private LinearLayout mine;
    private TextView total;
    private TextView message;
    private Button addPhone;
    private Button addFile;
    private MediaPlayer player;
    private String playing = "";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = new Ui(this);
        setVolumeControlStream(AudioManager.STREAM_ALARM);    // 이 화면의 음량 버튼은 알람 음량을 바꾼다
        build();
        draw();
    }

    @Override
    protected void onPause() {
        stop();
        super.onPause();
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
        bar.addView(ui.text("알람 소리", 20, 0xFFFFFFFF, true), Ui.grow());
        bar.addView(ui.button("닫기", 0xFF3F5A82, 0xFFFFFFFF, v -> finish()), Ui.wrap(0, 0));
        page.addView(bar, Ui.full(0));

        LinearLayout body = ui.column();
        body.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(28));

        LinearLayout first = ui.card("기본 소리");
        basic = ui.column();
        first.addView(basic, Ui.full(ui.dp(4)));
        body.addView(first, Ui.full(ui.dp(14)));

        LinearLayout second = ui.card("내 소리");
        mine = ui.column();
        second.addView(mine, Ui.full(ui.dp(4)));
        total = ui.text("", 14, ui.sub, false);
        second.addView(total, Ui.full(ui.dp(4)));
        LinearLayout row = ui.row();
        addPhone = ui.button("+ 휴대폰 알람음", ui.primary, 0xFFFFFFFF, v -> fromPhone());
        addFile = ui.button("+ 내 파일", ui.primary, 0xFFFFFFFF, v -> fromFile());
        row.addView(addPhone, Ui.wrap(0, 0));
        row.addView(addFile, Ui.wrap(ui.dp(8), 0));
        second.addView(row, Ui.full(ui.dp(12)));
        message = ui.text("", 14, ui.warn, false);
        message.setVisibility(View.GONE);
        second.addView(message, Ui.full(ui.dp(10)));
        body.addView(second, Ui.full(ui.dp(14)));

        body.addView(ui.text("고른 소리는 모든 알람에 적용됩니다. 진동 모드에서는 진동만 울리고, 무음 모드에서는 화면만 켜집니다.", 14, ui.sub, false), Ui.full(ui.dp(14)));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(page);
    }

    private void draw() {
        String now = Sounds.picked(this).id;
        basic.removeAllViews();
        for (Sounds.Item i : Sounds.basic()) basic.addView(line(i, now), Ui.full(0));
        List<Sounds.Item> list = Sounds.mine(this);
        mine.removeAllViews();
        long bytes = 0;
        for (Sounds.Item i : list) {
            bytes += i.size;
            mine.addView(line(i, now), Ui.full(0));
        }
        total.setText(list.isEmpty() ? "휴대폰의 알람음이나 mp3 같은 소리 파일을 추가할 수 있습니다." : "내 소리 " + list.size() + "개 · " + BackupRules.sizeText(bytes));
    }

    private LinearLayout line(Sounds.Item item, String now) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(56));
        RadioButton name = new RadioButton(this);
        name.setText(item.name);
        name.setTextSize(16);
        name.setTextColor(ui.ink);
        name.setButtonTintList(ColorStateList.valueOf(ui.primary));
        name.setMinHeight(ui.dp(48));
        name.setMaxLines(2);
        name.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        name.setChecked(item.id.equals(now));
        name.setOnClickListener(v -> {
            Sounds.pick(this, item);
            say("");
            draw();
        });
        row.addView(name, Ui.grow());
        boolean on = item.id.equals(playing);
        Button listen = ui.button(on ? "멈추기" : "듣기", ui.tint, ui.onTint, v -> listen(item));
        listen.setContentDescription(item.name + (on ? " 멈추기" : " 듣기"));
        listen.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        row.addView(listen, Ui.wrap(0, 0));
        if (item.raw == 0) {
            Button wipe = ui.button("지우기", ui.danger, ui.onDanger, v -> askRemove(item));
            wipe.setContentDescription(item.name + " 지우기");
            wipe.setPadding(ui.dp(14), 0, ui.dp(14), 0);
            row.addView(wipe, Ui.wrap(ui.dp(8), 0));
        }
        return row;
    }

    private void say(String text) {
        message.setText(text);
        message.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---------- 듣기 ----------

    private void listen(Sounds.Item item) {
        boolean again = item.id.equals(playing);
        stop();
        if (again) return;
        say("");
        if (getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            say("휴대폰의 알람 음량이 0이라 들리지 않습니다. 음량 버튼을 눌러 키워 주세요.");
        }
        player = Sounds.open(this, item);
        if (player == null) {
            say("'" + item.name + "'을(를) 재생할 수 없습니다. 알람은 '" + Sounds.spare().name + "'으로 울립니다.");
            return;
        }
        playing = item.id;
        player.setOnCompletionListener(p -> stop());
        player.setOnErrorListener((p, what, extra) -> {
            stop();
            return true;
        });
        player.start();
        draw();
    }

    private void stop() {
        if (player == null) return;
        player.release();
        player = null;
        playing = "";
        draw();
    }

    // ---------- 더하기와 지우기 ----------

    private void fromPhone() {
        open(new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "추가할 알람음")
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false), FROM_PHONE);
    }

    private void fromFile() {
        open(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "application/ogg"})
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                        DocumentsContract.buildDocumentUri("com.android.providers.downloads.documents", "downloads")), FROM_FILE);
    }

    private void open(Intent intent, int code) {
        say("");
        try {
            startActivityForResult(intent, code);
        } catch (ActivityNotFoundException e) {
            say("이 휴대폰에서 소리를 고르는 화면을 열 수 없습니다.");
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK || data == null) return;
        Uri uri = code == FROM_PHONE ? data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) : data.getData();
        if (uri == null) return;
        busy(true);
        work.execute(() -> {
            String problem = "";
            try {
                Sounds.add(this, uri, code == FROM_PHONE ? ringtoneName(uri) : fileName(uri));
            } catch (Sounds.SoundException e) {
                problem = e.getMessage();
            }
            String text = problem;
            handler.post(() -> {
                if (isDestroyed()) return;
                busy(false);
                say(text);
                draw();
            });
        });
    }

    private void busy(boolean on) {
        addPhone.setEnabled(!on);
        addFile.setEnabled(!on);
        if (on) total.setText("추가하고 있습니다…");
    }

    private String ringtoneName(Uri uri) {
        try {
            Ringtone r = RingtoneManager.getRingtone(this, uri);
            return r == null ? "" : r.getTitle(this);
        } catch (RuntimeException e) {
            return "";
        }
    }

    private String fileName(Uri uri) {
        try (Cursor q = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            return q != null && q.moveToFirst() ? q.getString(0) : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    private void askRemove(Sounds.Item item) {
        stop();
        new AlertDialog.Builder(this)
                .setTitle("이 소리를 지울까요?")
                .setMessage(item.name + "\n\n이 앱에서만 지우며, 처음에 고른 원본은 그대로 있습니다."
                        + (Sounds.picked(this).id.equals(item.id) ? " 알람 소리는 '" + Sounds.spare().name + "'으로 바뀝니다." : ""))
                .setNegativeButton("취소", null)
                .setPositiveButton("지우기", (d, w) -> {
                    Sounds.remove(this, item);
                    say("");
                    draw();
                })
                .show();
    }
}
