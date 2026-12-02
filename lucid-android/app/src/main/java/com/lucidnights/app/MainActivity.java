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
import java.util.ArrayList;
import java.util.Map;

public class MainActivity extends Activity {
    private WebView webView;
    private ValueCallback<Uri[]> chooser;
    private String pendingTab;
    private boolean loaded;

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
