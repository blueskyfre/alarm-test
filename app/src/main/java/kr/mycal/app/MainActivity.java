package kr.mycal.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** 달력 화면. 달력 사이트를 그대로 띄우고, 달력이 바뀌면 알람을 다시 맞춘다. */
public class MainActivity extends Activity {
    /** 뒤로 가기: 열려 있는 메뉴나 창을 먼저 닫는다. 닫았으면 1, 첫 화면이면 2, 그 밖에는 0. */
    private static final String BACK = "(function(){"
            + "if(document.querySelector('.off-menu')){document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape'}));return 1}"
            + "var x=document.querySelector('dialog[open] .modal-close');if(x){setTimeout(function(){x.click()},0);return 1}"
            + "var m=document.querySelector('.memo-back');if(m&&m.offsetParent){setTimeout(function(){m.click()},0);return 1}"
            // 달력 화면의 '알람'이나 '더보기'를 보고 있으면 달력으로 돌아간다.
            + "var n=document.querySelector('.phone-nav button');"
            + "if(location.pathname==='/'&&n&&n.textContent==='달력'&&n.getAttribute('aria-pressed')==='false'){n.click();return 1}"
            + "return location.pathname==='/'||location.pathname==='/login'?2:0})()";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable syncSoon = () -> Sync.request(this, "달력이 바뀜", null);
    private WebView web;
    private View problem;
    private boolean failed;
    private boolean asked;
    private String wanted = "";    // 위젯에서 누른 것을 여는 주소

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Notis.createChannels(this);
        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        s.setUserAgentString(s.getUserAgentString() + " LinkCalApp/" + BuildConfig.VERSION_CODE);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new WebChromeClient());
        web.setDownloadListener((url, agent, disposition, type, length) -> {
            if (url.startsWith("blob:" + Api.BASE) || url.startsWith(Api.BASE + "/api/v1/backup")) saveBackup();
        });
        root.addView(web);
        problem = problemView();
        problem.setVisibility(View.GONE);
        root.addView(problem);
        setContentView(root);
        // 최근 앱 목록에서 다시 열었을 때는 전에 위젯에서 누른 것을 또 열지 않는다.
        String path = state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0 ? path(getIntent()) : "";
        if (state == null || web.restoreState(state) == null) web.loadUrl(Api.BASE + (path.isEmpty() ? "/" : path));
        SyncJob.start(this);
    }

    /** 위젯에서 일정이나 '+'를 눌러 앱을 열 때 쓴다. */
    static Intent open(Context c, String date, String entry, boolean add) {
        return new Intent(c, MainActivity.class).setAction(Intent.ACTION_VIEW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("date", date).putExtra("open", entry).putExtra("add", add);
    }

    private static String path(Intent i) {
        return WidgetRules.path(i.getStringExtra("date"), i.getStringExtra("open"), i.getBooleanExtra("add", false));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        wanted = path(intent);    // 화면이 다시 켜진 뒤(onResume)에 연다.
    }

    /** 달력 화면이 떠 있으면 달력에 맡긴다(쓰던 일정이 있으면 먼저 묻는다). 다른 화면이면 바로 연다. */
    private void openWanted() {
        String path = wanted;
        wanted = "";
        if (path.isEmpty()) return;
        if (failed) {
            web.loadUrl(Api.BASE + path);
            return;
        }
        web.evaluateJavascript("(function(){if(!window.linkcalGo)return 0;window.linkcalGo('" + path + "');return 1})()", result -> {
            if (!"1".equals(result)) web.loadUrl(Api.BASE + path);
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        openWanted();
        if (RingService.currentAlarm() != null) RingActivity.show(this);
        if (!Store.deviceKey(this).isEmpty()) {
            Sync.request(this, "앱 열기", null);
            offerBigScreen();
        }
    }

    @Override
    protected void onPause() {
        // 방금 바꾼 것이 있으면 앱을 나가기 전에 맞춘다.
        if (handler.hasCallbacks(syncSoon)) {
            handler.removeCallbacks(syncSoon);
            SyncJob.once(this);
        }
        CookieManager.getInstance().flush();
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        web.destroy();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (failed) {
            moveTaskToBack(true);
            return;
        }
        web.evaluateJavascript(BACK, result -> {
            if ("1".equals(result)) return;
            if ("2".equals(result)) moveTaskToBack(true);
            else web.loadUrl(Api.BASE + "/");
        });
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if ("linkcal".equals(uri.getScheme())) {
                boolean backup = "linkcal:backup".equals(uri.toString());
                startActivity(new Intent(MainActivity.this, backup ? BackupActivity.class : AlarmActivity.class));
                return true;
            }
            if (Api.BASE.equals(uri.getScheme() + "://" + uri.getAuthority())) return false;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (ActivityNotFoundException e) {
                toast("열 수 있는 앱이 없습니다");
            }
            return true;
        }

        /** 달력에서 무언가를 저장하면 잠시 뒤 알람을 다시 맞춘다. 화면과 다른 스레드에서 불린다. */
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            String path = request.getUrl().getPath();
            if (path != null && path.startsWith("/api/v1/") && !"GET".equals(request.getMethod())
                    && !"OPTIONS".equals(request.getMethod())) {
                handler.post(() -> {
                    handler.removeCallbacks(syncSoon);
                    handler.postDelayed(syncSoon, 3000);
                });
            }
            return null;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            failed = false;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) failed = true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            problem.setVisibility(failed ? View.VISIBLE : View.GONE);
            offerConnect(url);
        }

        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean reload) {
            offerConnect(url);
        }

        /** 화면을 그리는 부분이 멈추면 앱을 끄지 않고 화면만 다시 연다. */
        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            finish();
            startActivity(new Intent(MainActivity.this, MainActivity.class));
            return true;
        }
    }

    /** 로그인해서 달력이 열렸는데 아직 연결하지 않았으면 물어본다. */
    private void offerConnect(String url) {
        if (asked || failed || isFinishing() || !(Api.BASE + "/").equals(url) || !Store.deviceKey(this).isEmpty()) return;
        asked = true;
        new AlertDialog.Builder(this)
                .setTitle("이 휴대폰을 연결할까요?")
                .setMessage("연결하면 달력의 알람이 이 휴대폰에서 울립니다.")
                .setPositiveButton("연결", (d, w) -> startActivity(new Intent(this, AlarmActivity.class).putExtra("connect", true)))
                .setNegativeButton("나중에", null)
                .show();
    }

    /** 휴대폰을 쓰는 중에도 알람을 큰 화면으로 띄우려면 허용이 필요하다. 한 번만 물어본다. */
    private void offerBigScreen() {
        if (Settings.canDrawOverlays(this) || getPreferences(MODE_PRIVATE).getBoolean("askedBigScreen", false)) return;
        getPreferences(MODE_PRIVATE).edit().putBoolean("askedBigScreen", true).apply();
        new AlertDialog.Builder(this)
                .setTitle("알람을 큰 화면으로 띄울까요?")
                .setMessage("지금은 휴대폰을 쓰는 중에 알람이 울리면 위쪽에 작은 메시지만 잠깐 나옵니다.\n\n다음 화면의 목록에서 LinkCal을 찾아 '다른 앱 위에 표시'를 켜면, 언제든 큰 '확인' 버튼이 나옵니다.")
                .setPositiveButton("설정하기", (d, w) -> startActivity(new Intent(this, AlarmActivity.class).putExtra("bigScreen", true)))
                .setNegativeButton("나중에", null)
                .show();
    }

    private View problemView() {
        Ui ui = new Ui(this);
        LinearLayout box = ui.column();
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(ui.ground);
        box.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(24));
        TextView title = ui.text("달력을 열지 못했습니다", 20, ui.ink, true);
        TextView text = ui.text("인터넷 연결을 확인해 주세요. 이미 받아 둔 알람은 그대로 울립니다.", 15, ui.sub, false);
        text.setGravity(Gravity.CENTER);
        box.addView(title, Ui.wrap(0, 0));
        box.addView(text, Ui.wrap(0, ui.dp(8)));
        LinearLayout row = ui.row();
        row.addView(ui.button("다시 열기", ui.primary, 0xFFFFFFFF, v -> web.loadUrl(Api.BASE + "/")), Ui.wrap(0, 0));
        row.addView(ui.button("알람 점검", ui.tint, ui.onTint, v -> startActivity(new Intent(this, AlarmActivity.class))), Ui.wrap(ui.dp(8), 0));
        box.addView(row, Ui.wrap(0, ui.dp(20)));
        return box;
    }

    /** 설정 화면의 '지금 백업'을 누르면 백업 폴더에 저장한다. */
    private void saveBackup() {
        new Thread(() -> {
            String message;
            try {
                message = "저장했습니다: " + Backups.save(this, false);
            } catch (Backups.BackupException e) {
                message = e.getMessage();
            } catch (RuntimeException e) {
                message = "백업 파일을 저장하지 못했습니다";
            }
            String text = message;
            handler.post(() -> toast(text));
        }).start();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    static String deviceName() {
        String maker = Build.MANUFACTURER;
        String name = Build.MODEL.toLowerCase().startsWith(maker.toLowerCase()) ? Build.MODEL : maker + " " + Build.MODEL;
        return name.length() > 50 ? name.substring(0, 50) : name;
    }
}
