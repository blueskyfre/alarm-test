package kr.mycal.app;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 달력 전체를 휴대폰에 백업하고, 백업 파일을 찾고 지운다. 모두 화면과 다른 스레드에서 부른다.
 * 따로 고르지 않으면 다운로드/LinkCal_백업에 저장한다. 달력 화면에 로그인한 상태를 쓰므로 로그인이 풀리면 백업할 수 없다.
 */
final class Backups {
    static final class Item {
        Uri uri;
        String name;
        long at;
        long size;
        boolean auto;
        boolean inTree;     // 유저가 고른 폴더에 있는 것
    }

    /** 이유를 화면에 그대로 보여 준다. */
    static final class BackupException extends IOException {
        BackupException(String message) {
            super(message);
        }
    }

    private static final String FOLDER = "LinkCal_백업";
    private static final String TYPE = "application/json";

    private Backups() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("backup", Context.MODE_PRIVATE);
    }

    // ---------- 자동 백업 ----------

    static boolean isOn(Context c) {
        return prefs(c).getBoolean("on", true);
    }

    static void setOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).putLong("since", System.currentTimeMillis()).remove("tried").remove("problem").commit();
        Store.log(c, on ? "자동 백업을 켬" : "자동 백업을 끔");
    }

    static long lastAuto(Context c) {
        return prefs(c).getLong("auto", 0);
    }

    /** 자동 백업이 안 된 이유. 잘 됐으면 빈 글자 */
    static String problem(Context c) {
        return prefs(c).getString("problem", "");
    }

    /** 달력과 맞춘 뒤에 부른다. 일주일이 지났으면 백업하고 오래된 자동 백업을 지운다. */
    static void autoIfDue(Context c) {
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(c);
        if (p.getLong("since", 0) == 0) p.edit().putLong("since", now).commit();
        if (!isOn(c) || !BackupRules.due(lastAuto(c), p.getLong("tried", 0), now)) return;
        p.edit().putLong("tried", now).commit();
        String problem;
        try {
            String name = save(c, true);
            p.edit().putLong("auto", now).remove("problem").remove("warned").commit();
            Store.log(c, "자동 백업함: " + name);
            return;
        } catch (BackupException e) {
            problem = e.getMessage();
        } catch (RuntimeException e) {
            problem = "백업하지 못했습니다(" + e.getClass().getSimpleName() + ").";
        }
        p.edit().putString("problem", problem).commit();
        Store.log(c, "자동 백업 못 함 - " + problem);
        if (BackupRules.late(Math.max(lastAuto(c), p.getLong("since", 0)), now) && BackupRules.warnAgain(p.getLong("warned", 0), now)) {
            p.edit().putLong("warned", now).commit();
            Notis.backupLate(c, problem);
        }
    }

    // ---------- 저장 ----------

    /** 백업 파일을 받아 저장하고 파일 이름을 돌려준다. */
    static synchronized String save(Context c, boolean auto) throws BackupException {
        Api.Reply r;
        try {
            r = Api.backup();
            // 도중에 잘린 파일을 백업으로 남기지 않게 끝까지 읽어 본다.
            JSONObject o = new JSONObject(new String(r.body, StandardCharsets.UTF_8));
            if (!"my-calendar-backup".equals(o.optString("format")) || o.optJSONArray("items") == null) throw new JSONException("format");
        } catch (Api.ApiException e) {
            throw new BackupException(e.status == 401 ? "로그인이 풀렸습니다. 달력을 열어 다시 로그인해 주세요." : e.getMessage());
        } catch (IOException e) {
            throw new BackupException("인터넷에 연결되지 않았거나 서버가 응답하지 않습니다.");
        } catch (JSONException e) {
            throw new BackupException("받은 백업 내용이 완전하지 않습니다. 잠시 뒤 다시 해 주세요.");
        }
        String name = nameOf(r.disposition);
        if (auto) name = BackupRules.autoName(name);
        Uri tree = tree(c);
        if (tree == null) saveToDownloads(c, name, r.body); else saveToTree(c, tree, name, r.body);
        if (auto) prune(c);
        return name;
    }

    private static String nameOf(String disposition) {
        int at = disposition == null ? -1 : disposition.indexOf("filename*=UTF-8''");
        try {
            if (at >= 0) {
                String name = URLDecoder.decode(disposition.substring(at + 17), "UTF-8");
                if (BackupRules.isBackup(name)) return name;
            }
        } catch (IOException | IllegalArgumentException e) {
            // 아래에서 이름을 정한다.
        }
        return "LinkCal_백업_" + new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", java.util.Locale.US).format(new java.util.Date()) + ".json";
    }

    private static void saveToDownloads(Context c, String name, byte[] body) throws BackupException {
        ContentResolver cr = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, TYPE);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = null;
        try {
            uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("insert");
            write(cr, uri, body);
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, done, null, null);
        } catch (IOException | RuntimeException e) {
            if (uri != null) {
                Uri half = uri;
                quietly(() -> cr.delete(half, null, null));    // 쓰다 만 파일은 남기지 않는다.
            }
            throw new BackupException("백업 파일을 저장하지 못했습니다. 휴대폰의 저장 공간이 남아 있는지 확인해 주세요.");
        }
    }

    private static void saveToTree(Context c, Uri tree, String name, byte[] body) throws BackupException {
        ContentResolver cr = c.getContentResolver();
        try {
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            Uri uri = DocumentsContract.createDocument(cr, parent, TYPE, name);
            if (uri == null) throw new IOException("create");
            write(cr, uri, body);
        } catch (IOException | RuntimeException e) {
            throw new BackupException("백업 폴더에 저장하지 못했습니다. '폴더 변경'으로 폴더를 다시 골라 주세요.");
        }
    }

    private static void write(ContentResolver cr, Uri uri, byte[] body) throws IOException {
        try (OutputStream out = cr.openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("open");
            out.write(body);
        }
    }

    private static void prune(Context c) {
        List<Item> items = list(c);
        List<String> names = new ArrayList<>();
        for (Item i : items) names.add(i.name);
        List<String> old = BackupRules.old(names);
        for (Item i : items) if (old.contains(i.name)) delete(c, i);
    }

    // ---------- 폴더 ----------

    /** 유저가 고른 폴더. 고르지 않았으면 null */
    private static Uri tree(Context c) {
        String s = prefs(c).getString("tree", "");
        return s.isEmpty() ? null : Uri.parse(s);
    }

    static void setTree(Context c, Uri tree) {
        c.getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        prefs(c).edit().putString("tree", tree.toString()).remove("problem").remove("tried").commit();
        Store.log(c, "백업 폴더를 바꿈: " + folderText(c));
    }

    static void useDownloads(Context c) {
        prefs(c).edit().remove("tree").remove("problem").remove("tried").commit();
        Store.log(c, "백업 폴더를 바꿈: " + folderText(c));
    }

    static boolean isDefaultFolder(Context c) {
        return tree(c) == null;
    }

    /** 화면에 보일 폴더의 위치 */
    static String folderText(Context c) {
        Uri tree = tree(c);
        if (tree == null) return "다운로드/" + FOLDER;
        String id = DocumentsContract.getTreeDocumentId(tree);
        int at = id.indexOf(':');
        if (at < 0) return id;
        String path = id.substring(at + 1).replaceFirst("^Download(?=/|$)", "다운로드");
        String where = "primary".equals(id.substring(0, at)) ? "내장 저장 공간" : "SD 카드";
        return path.isEmpty() ? where : where + "/" + path;
    }

    // ---------- 찾기, 읽기, 지우기 ----------

    /** 저장해 둔 백업. 새것이 먼저 나온다. 폴더를 바꾸기 전에 저장한 것도 함께 보여 준다. */
    static List<Item> list(Context c) {
        List<Item> list = new ArrayList<>();
        Uri tree = tree(c);
        if (tree != null) quietly(() -> fromTree(c, tree, list));
        quietly(() -> fromDownloads(c, list));
        list.sort((a, b) -> Long.compare(b.at, a.at));
        return list;
    }

    private static void fromTree(Context c, Uri tree, List<Item> list) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED};
        try (Cursor q = c.getContentResolver().query(children, cols, null, null, null)) {
            while (q != null && q.moveToNext()) {
                add(list, DocumentsContract.buildDocumentUriUsingTree(tree, q.getString(0)), q.getString(1), q.getLong(2), q.getLong(3), true);
            }
        }
    }

    /** 안드로이드는 이 앱이 저장한 파일만 보여 준다. 앱을 지웠다 다시 설치하면 전의 파일은 '파일' 앱에서만 보인다. */
    private static void fromDownloads(Context c, List<Item> list) {
        String[] cols = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED};
        try (Cursor q = c.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cols,
                MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?", new String[]{"%.json"}, null)) {
            while (q != null && q.moveToNext()) {
                add(list, ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, q.getLong(0)), q.getString(1), q.getLong(2), q.getLong(3) * 1000, false);
            }
        }
    }

    private static void add(List<Item> list, Uri uri, String name, long size, long modified, boolean inTree) {
        if (!BackupRules.isBackup(name)) return;
        for (Item i : list) if (i.name.equals(name) && i.size == size) return;    // 고른 폴더가 다운로드 안이면 같은 파일이 두 번 나온다.
        Item i = new Item();
        i.uri = uri;
        i.name = name;
        i.size = size;
        i.at = BackupRules.timeOf(name, modified);
        i.auto = BackupRules.isAuto(name);
        i.inTree = inTree;
        list.add(i);
    }

    static boolean delete(Context c, Item i) {
        try {
            return i.inTree ? DocumentsContract.deleteDocument(c.getContentResolver(), i.uri)
                    : c.getContentResolver().delete(i.uri, null, null) > 0;
        } catch (IOException | RuntimeException e) {
            Store.log(c, "오류: 백업 파일을 지우지 못함 (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    /** 백업에 무엇이 들어 있는지. 읽을 수 없으면 그 이유 */
    static String describe(Context c, Item i) {
        try (InputStream in = c.getContentResolver().openInputStream(i.uri)) {
            JSONObject o = new JSONObject(new String(Api.read(in), StandardCharsets.UTF_8));
            return "일정 " + live(o, "items") + "개\n메모 " + live(o, "memos") + "개\n캘린더 " + live(o, "calendars") + "개\n기념일 " + live(o, "anniversaries")
                    + "개\n직접 넣은 휴일 " + live(o, "holidays") + "개";
        } catch (IOException | JSONException | RuntimeException e) {
            return "파일을 읽을 수 없습니다. 지워졌거나 손상된 파일입니다.";
        }
    }

    /** 휴지통에 있던 것은 세지 않는다. */
    private static int live(JSONObject o, String field) {
        JSONArray list = o.optJSONArray(field);
        int n = 0;
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject x = list.optJSONObject(i);
            if (x != null && x.isNull("deleted_at")) n++;
        }
        return n;
    }

    /** 폴더가 없어졌거나 권한이 사라졌으면 빈 목록으로 본다. */
    private static void quietly(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            // 볼 수 없는 곳은 건너뛴다.
        }
    }
}
