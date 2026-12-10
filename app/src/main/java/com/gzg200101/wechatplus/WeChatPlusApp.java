package com.gzg200101.wechatplus;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** Publishes module settings to LSPosed Remote Preferences for hooked processes. */
public final class WeChatPlusApp extends Application implements XposedServiceHelper.OnServiceListener {
    private static final String TAG = "WeChatPlus";
    private static final String GROUP = "wechatplus_settings";
    private static final String[] BOOLEAN_KEYS = {
            "exact_time", "time_seconds", "module_enabled",
            "text_recall", "image_recall", "moments_recall", "moments_ads",
            "recall_log", "local_record"
    };

    private static volatile WeChatPlusApp instance;
    private static volatile XposedService xposedService;

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        XposedServiceHelper.registerListener(this);
    }

    @Override public void onServiceBind(XposedService service) {
        xposedService = service;
        Log.i(TAG, "LSPosed service connected; API=" + service.getApiVersion()
                + " properties=" + service.getFrameworkProperties());
        publishLocalSettings();
    }

    @Override public void onServiceDied(XposedService service) {
        if (xposedService == service) xposedService = null;
        Log.w(TAG, "LSPosed service disconnected");
    }

    public static void setRemoteBoolean(Context context, String key, boolean value) {
        context.getSharedPreferences(GROUP, Context.MODE_PRIVATE).edit().putBoolean(key, value).apply();
        XposedService service = xposedService;
        if (service == null) return;
        try {
            service.getRemotePreferences(GROUP).edit().putBoolean(key, value).apply();
            Log.i(TAG, "Remote setting updated: " + key + "=" + value);
        } catch (Throwable error) {
            Log.e(TAG, "Failed to update remote setting: " + key, error);
        }
    }

    private void publishLocalSettings() {
        XposedService service = xposedService;
        if (service == null) return;
        try {
            SharedPreferences local = getSharedPreferences(GROUP, MODE_PRIVATE);
            SharedPreferences remote = service.getRemotePreferences(GROUP);
            SharedPreferences.Editor editor = remote.edit();
            for (String key : BOOLEAN_KEYS) {
                boolean defaultValue = "module_enabled".equals(key) || "time_seconds".equals(key)
                        || "recall_log".equals(key) || "local_record".equals(key)
                        || "text_recall".equals(key) || "image_recall".equals(key)
                        || "moments_recall".equals(key);
                editor.putBoolean(key, local.getBoolean(key, defaultValue));
            }
            editor.apply();
            Log.i(TAG, "Local settings published to LSPosed Remote Preferences");
        } catch (Throwable error) {
            Log.e(TAG, "Failed to publish local settings", error);
        }
    }
}
