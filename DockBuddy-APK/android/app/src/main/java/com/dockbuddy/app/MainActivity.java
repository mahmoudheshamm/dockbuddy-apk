package com.dockbuddy.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        );
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.dockbuddyWebView);
        webView.setBackgroundColor(Color.TRANSPARENT);
        webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    boolean canDraw = Settings.canDrawOverlays(MainActivity.this);
                    view.evaluateJavascript("if (window.onOverlayPermStatus) window.onOverlayPermStatus(" + canDraw + ");", null);
                }
            }
        });

        webView.addJavascriptInterface(new DockBridge(), "DockBridge");
        webView.loadUrl("file:///android_asset/www/index.html");

        startKeepAliveService();
    }

    private void startKeepAliveService() {
        Intent svc = new Intent(this, DockBuddyKeepAliveService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        startKeepAliveService();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && webView != null) {
            boolean canDraw = Settings.canDrawOverlays(this);
            webView.evaluateJavascript("if (window.onOverlayPermStatus) window.onOverlayPermStatus(" + canDraw + ");", null);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Keep foreground service running even if activity is backgrounded
        startKeepAliveService();
    }

    public class DockBridge {
        @JavascriptInterface
        public void requestOverlayPermission() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (!Settings.canDrawOverlays(MainActivity.this)) {
                    Intent intent = new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())
                    );
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                }
            }
        }

        @JavascriptInterface
        public void setPassthrough(boolean ignore) {
            runOnUiThread(() -> {
                if (webView != null) {
                    webView.setAlpha(ignore ? 0.99f : 1.0f);
                }
            });
        }

        @JavascriptInterface
        public String getDeviceStats() {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            if (am != null) am.getMemoryInfo(mi);
            long freeMb = mi.availMem / (1024 * 1024);
            long totalMb = mi.totalMem / (1024 * 1024);
            return "{\"freeMb\":" + freeMb + ",\"totalMb\":" + totalMb + ",\"alwaysOn\":true}";
        }
    }
}
