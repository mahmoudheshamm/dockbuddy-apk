package com.dockbuddy.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.core.app.NotificationCompat;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DockBuddyKeepAliveService extends Service {
    public static final String CHANNEL_ID = "dockbuddy_always_on";
    private static final int NOTIFICATION_ID = 1001;
    private static final long POLL_INTERVAL_MS = 1000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private WebView overlayWebView;
    private WindowManager.LayoutParams overlayParams;
    private boolean isOverlayAdded = false;
    private boolean isOverlayVisible = false;
    private Set<String> launcherPackages = new HashSet<>();

    private float initialX;
    private float initialY;
    private float initialTouchX;
    private float initialTouchY;

    private final Runnable foregroundWatcher = new Runnable() {
        @Override
        public void run() {
            updateOverlayVisibilityForCurrentApp();
            handler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        launcherPackages = getLauncherPackages();

        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());
        setupOverlayView();
        handler.post(foregroundWatcher);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIFICATION_ID, buildNotification());
        if (!isOverlayAdded && canDrawOverlay()) {
            attachOverlay();
        }
        updateOverlayVisibilityForCurrentApp();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(foregroundWatcher);
        removeOverlay();
        super.onDestroy();
    }

    private boolean canDrawOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(this);
        }
        return true;
    }

    private void setupOverlayView() {
        if (windowManager == null || overlayWebView != null) return;

        int buddySizePx = dpToPx(120);
        int layoutType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        overlayParams = new WindowManager.LayoutParams(
                buddySizePx,
                buddySizePx,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        overlayParams.gravity = Gravity.TOP | Gravity.START;
        overlayParams.x = dpToPx(24);
        overlayParams.y = dpToPx(360);

        overlayWebView = new WebView(this);
        overlayWebView.setBackgroundColor(Color.TRANSPARENT);
        overlayWebView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);

        WebSettings webSettings = overlayWebView.getSettings();
        webSettings.setJavaScriptEnabled(true);
        webSettings.setDomStorageEnabled(true);
        webSettings.setAllowFileAccess(true);

        overlayWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                view.setBackgroundColor(Color.TRANSPARENT);
            }
        });

        overlayWebView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (!isOverlayAdded || overlayParams == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = overlayParams.x;
                        initialY = overlayParams.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        overlayParams.x = Math.max(0, (int) (initialX + (event.getRawX() - initialTouchX)));
                        overlayParams.y = Math.max(0, (int) (initialY + (event.getRawY() - initialTouchY)));
                        try {
                            windowManager.updateViewLayout(overlayWebView, overlayParams);
                        } catch (Exception ignored) {
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });

        overlayWebView.loadUrl("file:///android_asset/www/index.html");
    }

    private void attachOverlay() {
        if (windowManager == null || overlayWebView == null || isOverlayAdded) return;
        if (!canDrawOverlay()) return;
        try {
            windowManager.addView(overlayWebView, overlayParams);
            overlayWebView.setVisibility(View.VISIBLE);
            isOverlayAdded = true;
            isOverlayVisible = true;
        } catch (Exception ignored) {
        }
    }

    private void setOverlayVisible(boolean visible) {
        if (!canDrawOverlay()) {
            removeOverlay();
            return;
        }
        if (!isOverlayAdded) {
            if (visible) attachOverlay();
            return;
        }
        if (isOverlayVisible == visible) return;
        try {
            overlayWebView.setVisibility(visible ? View.VISIBLE : View.GONE);
            isOverlayVisible = visible;
        } catch (Exception ignored) {
        }
    }

    private void removeOverlay() {
        if (windowManager != null && overlayWebView != null && isOverlayAdded) {
            try {
                windowManager.removeView(overlayWebView);
            } catch (Exception ignored) {
            }
        }
        isOverlayAdded = false;
        isOverlayVisible = false;
    }

    private void updateOverlayVisibilityForCurrentApp() {
        if (!canDrawOverlay()) {
            removeOverlay();
            return;
        }
        String topPackage = getForegroundPackageName();
        if (topPackage == null || topPackage.isEmpty()) {
            return;
        }
        boolean isHomeOrSelf = launcherPackages.contains(topPackage) || topPackage.equals(getPackageName());
        setOverlayVisible(isHomeOrSelf);
    }

    private String getForegroundPackageName() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            UsageStatsManager usm = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm != null) {
                long endTime = System.currentTimeMillis();
                long beginTime = endTime - 10_000L;
                UsageEvents events = usm.queryEvents(beginTime, endTime);
                UsageEvents.Event event = new UsageEvents.Event();
                String lastPackage = null;
                while (events.hasNextEvent()) {
                    events.getNextEvent(event);
                    if (event.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                        lastPackage = event.getPackageName();
                    }
                }
                if (lastPackage != null) {
                    return lastPackage;
                }
            }
        }
        return null;
    }

    private Set<String> getLauncherPackages() {
        Set<String> packages = new HashSet<>();
        Intent homeIntent = new Intent(Intent.ACTION_MAIN);
        homeIntent.addCategory(Intent.CATEGORY_HOME);
        PackageManager pm = getPackageManager();
        List<ResolveInfo> resolveInfos = pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
        for (ResolveInfo info : resolveInfos) {
            if (info.activityInfo != null && info.activityInfo.packageName != null) {
                packages.add(info.activityInfo.packageName);
            }
        }
        return packages;
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "DockBuddy Overlay Service",
                    NotificationManager.IMPORTANCE_LOW
            );
            ch.setDescription("Shows DockBuddy on home screen and hides when opening other apps.");
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("DockBuddy")
                .setContentText("تعمل على الشاشة الرئيسية وتختفي عند فتح التطبيقات")
                .setSmallIcon(R.drawable.ic_dockbuddy_notification)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }
}
