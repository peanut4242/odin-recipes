package com.lucidnights.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#0b0d1f"));
        getWindow().setNavigationBarColor(Color.parseColor("#0e1130"));
        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#0b0d1f"));
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new Bridge(), "Android");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/site/index.html");
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) webView.goBack(); else super.onBackPressed();
    }

    class Bridge {
        @JavascriptInterface
        public void requestNotifications() {
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1));
            }
        }

        @JavascriptInterface
        public void setReminders(boolean on, int perDay, int startHour, int endHour) {
            SharedPreferences.Editor e = getSharedPreferences("ld", Context.MODE_PRIVATE).edit();
            e.putBoolean("on", on).putInt("per", perDay).putInt("start", startHour).putInt("end", endHour).apply();
            Sched.scheduleNext(MainActivity.this, false);
        }

        @JavascriptInterface
        public void scheduleWbtb(String epochMs) {
            Sched.scheduleWbtb(MainActivity.this, Long.parseLong(epochMs));
        }

        @JavascriptInterface
        public void cancelWbtb() {
            Sched.cancelWbtb(MainActivity.this);
        }
    }
}
