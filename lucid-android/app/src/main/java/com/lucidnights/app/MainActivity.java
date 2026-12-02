package com.lucidnights.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;

public class MainActivity extends Activity {
    private WebView webView;
    private ValueCallback<Uri[]> chooser;
    private String pendingTab;
    private boolean loaded;
    private String pendingBackup;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#1A1611"));
        getWindow().setNavigationBarColor(Color.parseColor("#1A1611"));
        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#1A1611"));
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                loaded = true;
                routePendingTab();
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsConfirm(WebView v, String url, String msg, final JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton("OK", (d, w) -> r.confirm())
                    .setNegativeButton("Cancel", (d, w) -> r.cancel())
                    .setOnCancelListener(d -> r.cancel()).show();
                return true;
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = cb;
                try {
                    startActivityForResult(params.createIntent(), 42);
                } catch (Exception e) {
                    chooser = null;
                    return false;
                }
                return true;
            }
        });
        webView.addJavascriptInterface(new Bridge(), "Android");
        setContentView(webView);
        pendingTab = getIntent().getStringExtra("tab");
        webView.loadUrl("file:///android_asset/site/index.html");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pendingTab = intent.getStringExtra("tab");
        if (loaded) routePendingTab();
    }

    private void routePendingTab() {
        if (pendingTab == null) return;
        String t = pendingTab.replaceAll("[^a-z]", "");
        pendingTab = null;
        webView.evaluateJavascript("window.routeTo&&routeTo('" + t + "')", null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (loaded) webView.evaluateJavascript("window.onResumeApp&&onResumeApp()", null);
    }

    @Override
    public void onBackPressed() {
        webView.evaluateJavascript("window.onBack?onBack():false", v -> {
            if (!"true".equals(v)) finish();
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 42 && chooser != null) {
            chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            chooser = null;
        } else if (req == 43) {
            if (res == RESULT_OK && data != null) {
                ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (r != null && !r.isEmpty()) {
                    webView.evaluateJavascript("window.onDictation&&onDictation(" + JSONObject.quote(r.get(0)) + ")", null);
                }
            }
        } else if (req == 44) {
            final String json = pendingBackup;
            pendingBackup = null;
            if (res == RESULT_OK && data != null && data.getData() != null && json != null) {
                final Uri uri = data.getData();
                new Thread(() -> {
                    boolean ok = false;
                    try (java.io.OutputStream os = getContentResolver().openOutputStream(uri, "wt")) {
                        os.write(json.getBytes("UTF-8"));
                        ok = true;
                    } catch (Exception ignored) { }
                    final boolean result = ok;
                    runOnUiThread(() -> webView.evaluateJavascript("window.onBackupSaved&&onBackupSaved(" + result + ")", null));
                }).start();
            }
        } else if (req == 45) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                final Uri uri = data.getData();
                new Thread(() -> {
                    String text = null;
                    try (java.io.InputStream is = getContentResolver().openInputStream(uri)) {
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        long total = 0;
                        while ((n = is.read(buf)) > 0) {
                            total += n;
                            if (total > 20000000L) throw new Exception("too big");
                            bo.write(buf, 0, n);
                        }
                        text = bo.toString("UTF-8");
                    } catch (Exception ignored) { }
                    final String t = text;
                    runOnUiThread(() -> webView.evaluateJavascript(t == null
                        ? "window.onBackupError&&onBackupError()"
                        : "window.onBackupRead&&onBackupRead(" + JSONObject.quote(t) + ")", null));
                }).start();
            }
        }
    }

    class Bridge {
        @JavascriptInterface
        public void requestNotifications() {
            try {
                if (Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1));
                }
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public boolean notificationsEnabled() {
            try {
                return ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).areNotificationsEnabled();
            } catch (Exception e) {
                return true;
            }
        }

        @JavascriptInterface
        public void openNotificationSettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void setReminders(boolean on, int perDay, int startHour, int endHour, boolean force) {
            try {
                Sched.prefs(MainActivity.this).edit().putBoolean("on", on).putInt("per", perDay)
                    .putInt("start", startHour).putInt("end", endHour).apply();
                Sched.scheduleNext(MainActivity.this, force);
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void setTopSigns(String csv) {
            Sched.prefs(MainActivity.this).edit().putString("signs", csv == null ? "" : csv).apply();
        }

        @JavascriptInterface
        public boolean scheduleWbtb(String epochMs) {
            try {
                return Sched.scheduleWbtb(MainActivity.this, Long.parseLong(epochMs));
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void cancelWbtb() {
            try {
                Sched.cancelWbtb(MainActivity.this);
            } catch (Exception ignored) { }
        }

        /** Reality checks tapped from notifications: {"yyyy-mm-dd": count}. Clears them. */
        @JavascriptInterface
        public String drainChecks() {
            try {
                SharedPreferences p = Sched.prefs(MainActivity.this);
                JSONObject o = new JSONObject();
                SharedPreferences.Editor e = p.edit();
                for (Map.Entry<String, ?> en : p.getAll().entrySet()) {
                    if (en.getKey().startsWith("rc_") && en.getValue() instanceof Integer) {
                        o.put(en.getKey().substring(3), en.getValue());
                        e.remove(en.getKey());
                    }
                }
                e.apply();
                return o.toString();
            } catch (Exception ex) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void share(String text) {
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Lucid Nights backup")
                        .putExtra(Intent.EXTRA_TEXT, text);
                    startActivity(Intent.createChooser(i, "Save backup"));
                } catch (Exception ignored) { }
            });
        }

        /** Opens the system "save as" picker; Google Drive appears as a location. */
        @JavascriptInterface
        public void saveBackup(String json) {
            runOnUiThread(() -> {
                try {
                    pendingBackup = json;
                    String name = "lucid-nights-backup-"
                        + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date()) + ".json";
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, name), 44);
                } catch (Exception e) {
                    webView.evaluateJavascript("window.onBackupSaved&&onBackupSaved(false)", null);
                }
            });
        }

        /** Opens the system file picker to choose a backup (Drive, Downloads, ...). */
        @JavascriptInterface
        public void pickBackup() {
            runOnUiThread(() -> {
                try {
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                        .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"}), 45);
                } catch (Exception e) {
                    webView.evaluateJavascript("window.onBackupError&&onBackupError()", null);
                }
            });
        }

        /**
         * Small HTTPS client for the community server. Only https://*.supabase.co is allowed,
         * so nothing else can be reached through this bridge. Result goes to window.__httpDone.
         */
        @JavascriptInterface
        public void http(final String id, final String method, final String url, final String headersJson, final String body) {
            new Thread(() -> {
                int status = 0;
                String resp = "";
                try {
                    Uri u = Uri.parse(url);
                    String host = u.getHost();
                    if (!"https".equals(u.getScheme()) || host == null || !host.endsWith(".supabase.co")) {
                        throw new Exception("blocked host");
                    }
                    if (!"GET".equals(method) && !"POST".equals(method)) throw new Exception("blocked method");
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setRequestMethod(method);
                    c.setConnectTimeout(12000);
                    c.setReadTimeout(15000);
                    JSONObject h = new JSONObject(headersJson == null ? "{}" : headersJson);
                    Iterator<String> it = h.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        c.setRequestProperty(k, h.getString(k));
                    }
                    if (body != null && !body.isEmpty()) {
                        c.setDoOutput(true);
                        c.getOutputStream().write(body.getBytes("UTF-8"));
                    }
                    status = c.getResponseCode();
                    InputStream is = status >= 400 ? c.getErrorStream() : c.getInputStream();
                    if (is != null) {
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        long total = 0;
                        while ((n = is.read(buf)) > 0) {
                            total += n;
                            if (total > 2000000L) break;
                            bo.write(buf, 0, n);
                        }
                        resp = bo.toString("UTF-8");
                        is.close();
                    }
                } catch (Exception e) {
                    status = 0;
                    resp = String.valueOf(e.getMessage());
                }
                final int st = status;
                final String rs = resp;
                runOnUiThread(() -> webView.evaluateJavascript("window.__httpDone&&__httpDone("
                    + JSONObject.quote(id) + "," + st + "," + JSONObject.quote(rs) + ")", null));
            }).start();
        }

        @JavascriptInterface
        public void dictate() {
            runOnUiThread(() -> {
                try {
                    startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say what you remember"), 43);
                } catch (ActivityNotFoundException e) {
                    webView.evaluateJavascript("window.onDictationError&&onDictationError()", null);
                }
            });
        }
    }
}
