package com.taimo.timeflow7;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

/**
 * 타이모 안드로이드 앱의 메인 화면.
 * - WebView로 https://myungwon705.github.io/time-flow-7/ 를 앱처럼 연다.
 * - 페이지의 localStorage(tf7_*)를 주입 스크립트로 읽어 SharedPreferences에 요약을 저장하고
 *   홈 화면 위젯(2×2, 4×1)을 즉시 갱신한다.
 * - index.html / widget.html / sw.js 는 전혀 수정하지 않는다(주입 스크립트만 사용).
 */
public class MainActivity extends Activity {

    static final String HOME_URL = "https://myungwon705.github.io/time-flow-7/";
    static final String EXTRA_QUICK_ADD = "quick_add";

    private static final String HOME_PREFIX = "https://myungwon705.github.io/time-flow-7";
    private static final long SYNC_INTERVAL_MS = 15000L;
    private static final int REQ_IMPORT = 4101;

    private FrameLayout root;
    private WebView webView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean pageReady = false;
    private boolean pendingQuickAdd = false;

    private final Runnable syncRunnable = new Runnable() {
        @Override
        public void run() {
            syncNow();
            handler.postDelayed(this, SYNC_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int bg = getColor(R.color.app_bg);
        root = new FrameLayout(this);
        root.setBackgroundColor(bg);
        webView = new WebView(this);
        webView.setBackgroundColor(bg);
        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        Window window = getWindow();
        window.setStatusBarColor(0x00000000);
        window.setNavigationBarColor(0x00000000);
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        }
        applyInsets(root);
        configureWebView();

        handleIntent(getIntent());

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(HOME_URL);
        }
    }

    private void applyInsets(View view) {
        view.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int l, t, r, b;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars()
                                    | WindowInsets.Type.displayCutout()
                                    | WindowInsets.Type.ime());
                    l = bars.left;
                    t = bars.top;
                    r = bars.right;
                    b = bars.bottom;
                } else {
                    l = insets.getSystemWindowInsetLeft();
                    t = insets.getSystemWindowInsetTop();
                    r = insets.getSystemWindowInsetRight();
                    b = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(l, t, r, b);
                return insets;
            }
        });
    }

    private void configureWebView() {
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " TaimoAndroid/2.2.4.1");

        webView.addJavascriptInterface(new Bridge(), "TaimoWidgetBridge");

        webView.setWebChromeClient(new WebChromeClient());

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String u = uri == null ? "" : uri.toString();
                if (isHomeUrl(u)) return false;
                openExternally(u);
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                view.evaluateJavascript(HELPER_JS, null);
                syncNow();
                if (pendingQuickAdd) {
                    pendingQuickAdd = false;
                    runQuickAdd();
                }
            }
        });
    }

    private static boolean isHomeUrl(String url) {
        return url != null && url.startsWith(HOME_PREFIX);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        boolean quick = intent.getBooleanExtra(EXTRA_QUICK_ADD, false);
        if (quick) {
            intent.removeExtra(EXTRA_QUICK_ADD);
            runQuickAdd();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(syncRunnable);
        handler.postDelayed(syncRunnable, 800L);
    }

    @Override
    protected void onPause() {
        syncNow();
        handler.removeCallbacks(syncRunnable);
        Widgets.updateAll(getApplicationContext());
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(syncRunnable);
        if (webView != null) {
            if (root != null) root.removeView(webView);
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    private void syncNow() {
        if (!pageReady || webView == null) return;
        webView.evaluateJavascript(
                "(function(){try{return window.__taimoSync?window.__taimoSync():'';}catch(e){return 'ERR:'+e;}})()",
                null);
    }

    private void runQuickAdd() {
        if (!pageReady || webView == null) {
            pendingQuickAdd = true;
            return;
        }
        webView.evaluateJavascript(
                "(function(){try{return window.__taimoQuickAdd?window.__taimoQuickAdd():false;}catch(e){return false;}})()",
                null);
        webView.requestFocus();
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (webView == null) return;
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(webView, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 500L);
    }

    private void openExternally(String url) {
        if (url == null) return;
        String u = url.trim();
        if (u.isEmpty()) return;
        if (u.startsWith("/")) u = "https://myungwon705.github.io" + u;
        if (isHomeUrl(u)) return;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "이동할 앱이 설치되어 있지 않아요", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "링크를 열 수 없어요", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------- JS bridge ----------------

    private final class Bridge {
        @JavascriptInterface
        public void syncSnapshot(final String json) {
            if (json == null || json.isEmpty()) return;
            handler.post(new Runnable() {
                @Override
                public void run() {
                    SnapshotStore.save(getApplicationContext(), json);
                }
            });
        }

        @JavascriptInterface
        public void saveFile(final String name, final String mime, final String base64) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    saveDownload(name, mime, base64);
                }
            });
        }

        @JavascriptInterface
        public void openExternal(final String url) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    openExternally(url);
                }
            });
        }

        @JavascriptInterface
        public void importBackup() {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    startImportPicker();
                }
            });
        }

        @JavascriptInterface
        public void toast(final String message) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(MainActivity.this, message == null ? "" : message, Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    // ---------------- 저장(다운로드 폴더) ----------------

    private void saveDownload(String name, String mime, String base64) {
        String safe = sanitizeName(name);
        try {
            byte[] bytes = Base64.decode(base64 == null ? "" : base64, Base64.DEFAULT);
            String m = (mime == null || mime.trim().isEmpty()) ? "application/octet-stream" : mime;
            int semi = m.indexOf(';');
            if (semi >= 0) m = m.substring(0, semi).trim();
            String where;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, m);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/타이모");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new java.io.IOException("insert failed");
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os == null) throw new java.io.IOException("no stream");
                try {
                    os.write(bytes);
                } finally {
                    os.close();
                }
                where = "다운로드/타이모";
            } else {
                File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir == null) dir = getFilesDir();
                if (!dir.exists()) dir.mkdirs();
                File f = uniqueFile(dir, safe);
                FileOutputStream fos = new FileOutputStream(f);
                try {
                    fos.write(bytes);
                } finally {
                    fos.close();
                }
                where = f.getAbsolutePath();
            }
            Toast.makeText(this, "저장했어요 · " + where + " · " + safe, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "파일 저장에 실패했어요", Toast.LENGTH_LONG).show();
        }
    }

    private static String sanitizeName(String name) {
        String s = name == null ? "" : name;
        s = s.replace('/', '_').replace('\\', '_').replace(':', '_').replace('*', '_')
                .replace('?', '_').replace('"', '_').replace('<', '_').replace('>', '_').replace('|', '_');
        s = s.replace('\r', ' ').replace('\n', ' ').trim();
        if (s.isEmpty()) s = "taimo.txt";
        if (s.length() > 120) s = s.substring(0, 120);
        return s;
    }

    private static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 1000; i++) {
            File g = new File(dir, base + " (" + i + ")" + ext);
            if (!g.exists()) return g;
        }
        return f;
    }

    // ---------------- 백업 JSON 가져오기 ----------------

    private void startImportPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
            startActivityForResult(i, REQ_IMPORT);
        } catch (Exception e) {
            Toast.makeText(this, "파일 선택 창을 열 수 없어요", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) throw new java.io.IOException("no stream");
            StringBuilder sb = new StringBuilder();
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            try {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append('\n');
                    if (sb.length() > 8 * 1024 * 1024) break;
                }
            } finally {
                br.close();
            }
            JSONObject rootObj = new JSONObject(sb.toString());
            JSONObject storage = rootObj.optJSONObject("storage");
            if (storage == null) storage = rootObj;
            JSONObject clean = new JSONObject();
            Iterator<String> it = storage.keys();
            int count = 0;
            while (it.hasNext()) {
                String k = it.next();
                if (k == null || !k.startsWith("tf7_")) continue;
                Object v = storage.opt(k);
                if (!(v instanceof String)) continue;
                clean.put(k, v);
                count++;
            }
            if (count == 0) {
                Toast.makeText(this, "타이모 백업 데이터를 찾지 못했어요", Toast.LENGTH_LONG).show();
                return;
            }
            String script = "(function(){var d=" + clean.toString()
                    + ";for(var k in d){try{localStorage.setItem(k,String(d[k]));}catch(e){}}"
                    + "location.replace('" + HOME_URL + "');})()";
            pageReady = false;
            webView.evaluateJavascript(script, null);
            Toast.makeText(this, "타이모 데이터 " + count + "개를 가져왔어요", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "백업 파일을 읽지 못했어요", Toast.LENGTH_LONG).show();
        }
    }

    // ---------------- 페이지에 주입하는 스크립트 (index.html은 수정하지 않음) ----------------

    private static final String HELPER_JS = """
    (function () {
      'use strict';
      if (window.__taimoNativeReady) { return; }
      window.__taimoNativeReady = true;

      var SEED_TASKS = [
        { id: 'seed_1', text: '안 읽은 알림·영수증 메일 2분 만에 정리', done: false, core: false, twoMin: true, delegate: false, reviewDate: '', subs: [] },
        { id: 'seed_2', text: '이번 달 핵심 프로젝트 1차 초안 완성', done: false, core: true, twoMin: false, delegate: false, reviewDate: '', subs: [ { id: 's1', text: '목차와 핵심 숫자 3개 정리', done: false }, { id: 's2', text: '초안 1페이지 먼저 써 보기', done: false } ] },
        { id: 'seed_3', text: '자주 쓰는 생필품 정기배송으로 묶기', done: false, core: false, twoMin: false, delegate: true, reviewDate: '', subs: [ { id: 's1', text: '매달 사는 품목 3가지 적기', done: false } ] },
        { id: 'seed_4', text: '다음 분기 강의·스터디 신청 여부 결정', done: false, core: false, twoMin: false, delegate: false, reviewDate: '', subs: [] },
        { id: 'seed_5', text: '거래처 미팅 일정 조율 메시지 보내기', done: false, core: false, twoMin: true, delegate: true, reviewDate: '', subs: [] }
      ];
      var SEED_BLOCKS = [
        { id: 'bseed_1', day: 2, start: '09:30', end: '11:00', type: 'core', title: '핵심 업무 집중 (원씽)', done: false },
        { id: 'bseed_2', day: 2, start: '11:00', end: '11:30', type: 'batch', title: '메일·메시지·정산 한 번에 처리', done: false },
        { id: 'bseed_3', day: 2, start: '16:30', end: '17:00', type: 'delegate', title: '위임·AI 결과 확인 & 내일 정리', done: false },
        { id: 'bseed_4', day: 2, start: '17:00', end: '17:30', type: 'buffer', title: '여유 버퍼 (돌발 일정 흡수)', done: false },
        { id: 'bseed_5', day: 3, start: '09:30', end: '11:30', type: 'core', title: '주간 핵심 프로젝트 집중', done: false },
        { id: 'bseed_6', day: 3, start: '14:00', end: '15:00', type: 'batch', title: '행정·관리 업무 배칭 처리', done: false },
        { id: 'bseed_7', day: 1, start: '09:30', end: '11:00', type: 'core', title: '주간 핵심 목표 세우기', done: false }
      ];

      function pad2(n) { return (n < 10 ? '0' : '') + n; }
      function dateKey(d) { return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate()); }
      function readJSON(ls, key) {
        try { var raw = ls.getItem(key); return raw ? JSON.parse(raw) : null; } catch (e) { return null; }
      }
      function isRemoved(ls, prefix, id) { return ls.getItem(prefix + '_del_' + id) === '1'; }

      // Same storage contract as index.html / widget.html:
      // tf7_task_<id>, tf7_task_order, tf7_task_del_<id>, tf7_block_<id>, tf7_block_del_<id>, tf7_p_<date>_<1..7>
      function buildSnapshot(ls, now) {
        var i, k;

        var ids = [], seen = {};
        var order = readJSON(ls, 'tf7_task_order');
        if (Object.prototype.toString.call(order) === '[object Array]') {
          for (i = 0; i < order.length; i++) {
            var oid = order[i];
            if (!seen[oid]) { seen[oid] = 1; ids.push(oid); }
          }
        }
        var len = 0;
        try { len = ls.length; } catch (e) { len = 0; }
        for (i = 0; i < len; i++) {
          k = ls.key(i);
          if (k && k.indexOf('tf7_task_') === 0 && k.indexOf('tf7_task_del_') !== 0 && k !== 'tf7_task_order') {
            var tid = k.slice(9);
            if (!seen[tid]) { seen[tid] = 1; ids.unshift(tid); }
          }
        }
        var tasks = [], loaded = {};
        for (i = 0; i < ids.length; i++) {
          var id = ids[i];
          if (isRemoved(ls, 'tf7_task', id)) continue;
          var saved = readJSON(ls, 'tf7_task_' + id);
          if (saved && typeof saved === 'object') { tasks.push(saved); loaded[id] = 1; }
        }
        for (i = 0; i < SEED_TASKS.length; i++) {
          var sd = SEED_TASKS[i];
          if (loaded[sd.id] || isRemoved(ls, 'tf7_task', sd.id)) continue;
          tasks.push(sd);
        }
        var open = [];
        for (i = 0; i < tasks.length; i++) { if (!tasks[i].done) open.push(tasks[i]); }
        var coreCount = 0;
        for (i = 0; i < open.length; i++) { if (open[i].core) { coreCount++; } }
        open.sort(function (a, b) {
          if (!!a.core !== !!b.core) return a.core ? -1 : 1;
          if (!!a.twoMin !== !!b.twoMin) return a.twoMin ? -1 : 1;
          return 0;
        });
        var topTasks = [];
        for (i = 0; i < open.length && i < 3; i++) {
          topTasks.push({ text: String(open[i].text == null ? '' : open[i].text), core: !!open[i].core });
        }

        var blocks = [], blockSeen = {};
        for (i = 0; i < len; i++) {
          k = ls.key(i);
          if (k && k.indexOf('tf7_block_') === 0 && k.indexOf('tf7_block_del_') !== 0) {
            var bid = k.slice(10);
            if (isRemoved(ls, 'tf7_block', bid)) continue;
            var sb = readJSON(ls, k);
            if (sb && typeof sb === 'object') { blockSeen[bid] = 1; blocks.push(sb); }
          }
        }
        for (i = 0; i < SEED_BLOCKS.length; i++) {
          var sbd = SEED_BLOCKS[i];
          if (blockSeen[sbd.id] || isRemoved(ls, 'tf7_block', sbd.id)) continue;
          blocks.push(sbd);
        }
        var outBlocks = [];
        for (i = 0; i < blocks.length; i++) {
          var b = blocks[i];
          if (!b || b.done) continue;
          outBlocks.push({
            day: Number(b.day) || 0,
            start: String(b.start || ''),
            end: String(b.end || ''),
            type: String(b.type || 'core'),
            title: String(b.title || '')
          });
        }
        outBlocks.sort(function (a, b2) { return String(a.start).localeCompare(String(b2.start)); });

        var prefix = 'tf7_p_' + dateKey(now) + '_';
        var pDone = 0;
        for (i = 1; i <= 7; i++) { if (ls.getItem(prefix + i) === '1') { pDone++; } }

        return {
          v: 1,
          date: dateKey(now),
          pDone: pDone,
          openCount: open.length,
          coreCount: coreCount,
          tasks: topTasks,
          blocks: outBlocks,
          syncedAt: now.getTime()
        };
      }

      window.__taimoBuildSnapshot = buildSnapshot;

      window.__taimoSync = function () {
        try {
          var json = JSON.stringify(buildSnapshot(localStorage, new Date()));
          if (window.TaimoWidgetBridge && window.TaimoWidgetBridge.syncSnapshot) {
            window.TaimoWidgetBridge.syncSnapshot(json);
          }
          return json;
        } catch (e) {
          return 'ERR:' + e;
        }
      };

      // 1) blob: 다운로드(.ics · 백업 JSON)를 안드로이드 저장소(다운로드 폴더)에 저장
      try {
        var origClick = HTMLAnchorElement.prototype.click;
        HTMLAnchorElement.prototype.click = function () {
          try {
            if (this.hasAttribute && this.hasAttribute('download') && this.href && this.href.indexOf('blob:') === 0) {
              var a = this;
              var name = a.getAttribute('download') || 'taimo-download';
              fetch(a.href).then(function (r) { return r.blob(); }).then(function (blob) {
                var fr = new FileReader();
                fr.onload = function () {
                  var s = String(fr.result || '');
                  var i = s.indexOf(',');
                  try {
                    window.TaimoWidgetBridge.saveFile(name, blob.type || 'application/octet-stream', i >= 0 ? s.slice(i + 1) : '');
                  } catch (e) {}
                };
                fr.readAsDataURL(blob);
              }).catch(function () { origClick.call(a); });
              return;
            }
          } catch (e) {}
          return origClick.call(this);
        };
      } catch (e) {}

      // 2) window.open(지도 검색 등)은 외부 앱/브라우저로 열기
      window.open = function (url) {
        try { window.TaimoWidgetBridge.openExternal(String(url || '')); } catch (e) {}
        return null;
      };

      // 3) 4×1 위젯의 + 버튼 → 수집함 입력칸으로 빠른 추가
      window.__taimoQuickAdd = function () {
        try {
          var tab = document.querySelector('.tab[data-tab="inbox"]');
          if (tab) { tab.click(); }
          var inp = document.getElementById('taskInput');
          if (inp) {
            try { inp.scrollIntoView({ block: 'center', behavior: 'auto' }); } catch (e) {}
            try { inp.focus(); } catch (e) {}
            setTimeout(function () { try { inp.focus(); } catch (e) {} }, 150);
          }
          return true;
        } catch (e) {
          return false;
        }
      };

      // 4) 앱 저장소가 비어 있으면, 브라우저에서 쓰던 타이모 백업(JSON) 가져오기 배너
      try {
        var hasData = false;
        for (var i = 0; i < localStorage.length; i++) {
          var k = localStorage.key(i);
          if (k && (k.indexOf('tf7_task_') === 0 || k.indexOf('tf7_block_') === 0 || k.indexOf('tf7_p_') === 0)) { hasData = true; break; }
        }
        if (!hasData && document.body && !document.getElementById('taimoImportBar')) {
          var bar = document.createElement('div');
          bar.id = 'taimoImportBar';
          bar.style.cssText = 'position:fixed;left:10px;right:10px;bottom:12px;z-index:99999;background:#2B2A28;color:#FFFFFF;border-radius:16px;padding:12px 12px 12px 14px;font-size:13px;line-height:1.45;box-shadow:0 6px 24px rgba(0,0,0,0.28);display:flex;align-items:center;gap:10px;font-family:inherit;';
          var msg = document.createElement('div');
          msg.style.cssText = 'flex:1;min-width:0;';
          msg.innerHTML = '<b>브라우저에서 쓰던 타이모 데이터가 있나요?</b><br><span style="opacity:0.75;font-size:12px;">수집함 맨 아래 <b>내 데이터 백업(JSON 저장)</b> 파일을 가져와요</span>';
          var btn = document.createElement('button');
          btn.type = 'button';
          btn.textContent = '가져오기';
          btn.style.cssText = 'border:0;border-radius:10px;padding:9px 12px;background:#F3D36B;color:#2B2A28;font-weight:700;font-size:13px;white-space:nowrap;flex:none;';
          btn.onclick = function () { try { window.TaimoWidgetBridge.importBackup(); } catch (e) {} };
          var x = document.createElement('button');
          x.type = 'button';
          x.textContent = '✕';
          x.setAttribute('aria-label', '닫기');
          x.style.cssText = 'border:0;background:transparent;color:#FFFFFF;opacity:0.65;font-size:15px;padding:4px 2px;flex:none;';
          x.onclick = function () { if (bar.parentNode) { bar.parentNode.removeChild(bar); } };
          bar.appendChild(msg);
          bar.appendChild(btn);
          bar.appendChild(x);
          document.body.appendChild(bar);
        }
      } catch (e) {}
    })();
    """;
}
