package kr.mycal.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 알람 소리. 기본 소리는 앱 안에 있고, 유저가 더한 소리는 앱의 저장 공간에 복사해 둔다.
 * 재시작한 뒤 잠금을 풀기 전에도 울려야 하므로 알람(Store)처럼 device protected 저장 공간을 쓴다.
 */
final class Sounds {
    /** 소리 하나. 기본 소리는 raw가 있고, 더한 소리는 파일 이름이 id다. */
    static final class Item {
        final String id;
        final String name;
        final int raw;
        final long size;

        Item(String id, String name, int raw, long size) {
            this.id = id;
            this.name = name;
            this.raw = raw;
            this.size = size;
        }
    }

    /** 화면에 그대로 보여 줄 까닭 */
    static final class SoundException extends Exception {
        SoundException(String message) {
            super(message);
        }
    }

    /** 맨 앞의 것이 처음 설정이고, 고른 소리를 재생할 수 없을 때도 이것으로 울린다. */
    private static final Item[] BASIC = {
            new Item("beep", "또렷한 전자음", R.raw.alarm_beep, 0),
            new Item("marimba", "경쾌한 마림바", R.raw.alarm_marimba, 0),
            new Item("bell", "맑은 종", R.raw.alarm_bell, 0),
    };

    private Sounds() { }

    static AudioAttributes attributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
    }

    private static Context safe(Context c) {
        return c.createDeviceProtectedStorageContext();
    }

    private static SharedPreferences prefs(Context c) {
        return safe(c).getSharedPreferences("sounds", Context.MODE_PRIVATE);
    }

    private static File dir(Context c) {
        return new File(safe(c).getFilesDir(), "sounds");
    }

    static Item spare() {
        return BASIC[0];
    }

    static Item[] basic() {
        return BASIC.clone();
    }

    /** 유저가 더한 소리. 파일이 없어진 것은 뺀다. */
    static synchronized List<Item> mine(Context c) {
        List<Item> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("list", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                File f = new File(dir(c), o.getString("id"));
                if (f.isFile()) list.add(new Item(o.getString("id"), o.getString("name"), 0, f.length()));
            }
        } catch (JSONException e) {
            Store.log(c, "오류: 알람 소리 목록을 읽지 못함 (" + e.getMessage() + ")");
        }
        return list;
    }

    private static void save(Context c, List<Item> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Item i : list) arr.put(new JSONObject().put("id", i.id).put("name", i.name));
        } catch (JSONException e) {
            return;
        }
        prefs(c).edit().putString("list", arr.toString()).commit();
    }

    /** 지금 고른 소리. 없어졌으면 기본 소리 */
    static Item picked(Context c) {
        String id = prefs(c).getString("picked", "");
        for (Item i : BASIC) if (i.id.equals(id)) return i;
        for (Item i : mine(c)) if (i.id.equals(id)) return i;
        return spare();
    }

    static void pick(Context c, Item item) {
        prefs(c).edit().putString("picked", item.id).commit();
    }

    /** 재생할 준비를 한다. 재생할 수 없는 소리이면 null */
    static MediaPlayer open(Context c, Item item) {
        MediaPlayer p = new MediaPlayer();
        try {
            p.setAudioAttributes(attributes());
            if (item.raw != 0) {
                try (AssetFileDescriptor fd = c.getResources().openRawResourceFd(item.raw)) {
                    p.setDataSource(fd);
                }
            } else {
                p.setDataSource(new File(dir(c), item.id).getPath());
            }
            p.prepare();
            return p;
        } catch (IOException | RuntimeException e) {
            p.release();
            return null;
        }
    }

    /** 소리를 앱 안에 복사하고 고른다. 오래 걸릴 수 있으므로 화면 스레드에서 부르지 않는다. */
    static Item add(Context c, Uri from, String rawName) throws SoundException {
        if (mine(c).size() >= SoundRules.MAX_COUNT) {
            throw new SoundException("내 소리는 " + SoundRules.MAX_COUNT + "개까지 둘 수 있습니다. 쓰지 않는 소리를 지우고 다시 해 주세요.");
        }
        File folder = dir(c);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new SoundException("소리를 저장할 곳을 만들지 못했습니다.");
        File file = new File(folder, "s" + System.currentTimeMillis());
        boolean ok = false;
        try {
            copy(c, from, file);
            Item item = new Item(file.getName(), "", 0, file.length());
            MediaPlayer test = open(c, item);
            boolean good = test != null && hasAudio(test);
            if (test != null) test.release();
            if (!good) throw new SoundException("재생할 수 없는 파일입니다. mp3로 바꿔서 다시 추가해 주세요.");
            synchronized (Sounds.class) {
                List<Item> list = mine(c);
                List<String> used = new ArrayList<>();
                for (Item i : BASIC) used.add(i.name);
                for (Item i : list) used.add(i.name);
                item = new Item(item.id, SoundRules.name(rawName, used), 0, item.size);
                list.add(item);
                save(c, list);
                pick(c, item);
            }
            ok = true;
            return item;
        } finally {
            if (!ok) file.delete();
        }
    }

    private static void copy(Context c, Uri from, File to) throws SoundException {
        try (InputStream in = c.getContentResolver().openInputStream(from);
             OutputStream out = new FileOutputStream(to)) {
            if (in == null) throw new IOException("빈 파일");
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            for (int n; (n = in.read(buf)) > 0; ) {
                total += n;
                if (total > SoundRules.MAX_BYTES) throw new SoundException("20MB가 넘는 파일은 쓸 수 없습니다. 더 짧은 소리를 골라 주세요.");
                out.write(buf, 0, n);
            }
        } catch (IOException | RuntimeException e) {
            // 휴대폰의 알람음 가운데 이 앱에 읽기를 허용하지 않는 것도 여기로 온다.
            throw new SoundException("이 소리를 읽지 못했습니다. '+ 내 파일'에서 파일을 직접 골라 주세요.");
        }
    }

    private static boolean hasAudio(MediaPlayer p) {
        if (p.getDuration() <= 0) return false;
        for (MediaPlayer.TrackInfo t : p.getTrackInfo()) {
            if (t.getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) return true;
        }
        return false;
    }

    /** 더한 소리를 지운다. 쓰던 소리이면 기본 소리로 바뀐다. */
    static synchronized void remove(Context c, Item item) {
        boolean using = picked(c).id.equals(item.id);
        List<Item> list = mine(c);
        list.removeIf(i -> i.id.equals(item.id));
        if (using) pick(c, spare());
        save(c, list);
        new File(dir(c), item.id).delete();
    }
}
