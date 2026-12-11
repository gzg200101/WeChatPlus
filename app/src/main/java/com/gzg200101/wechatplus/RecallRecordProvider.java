package com.gzg200101.wechatplus;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Binder;
import android.content.pm.PackageManager;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Narrow write-only bridge from the injected WeChat process to this app's private log. */
public final class RecallRecordProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Bundle result = new Bundle();
        if (getContext() == null) {
            result.putBoolean("saved", false);
            result.putString("error", "provider_context_unavailable");
            return result;
        }
        // Diagnostics contain only view class/resource metadata. Accept this one
        // bounded, non-sensitive method before the recall-record UID gate so
        // cloned/work-profile WeChat UIDs cannot silently block probe feedback.
        if ("append_moments_diagnostic".equals(method) && extras != null) {
            String diagnostic = safe(extras.getString("diagnostic"));
            if (diagnostic.length() > 12000) diagnostic = diagnostic.substring(0, 12000);
            if (diagnostic.isEmpty()) {
                result.putBoolean("saved", false);
                result.putString("error", "empty_diagnostic");
                return result;
            }
            int callingUid = Binder.getCallingUid();
            String[] callerPackages = getContext().getPackageManager().getPackagesForUid(callingUid);
            String caller = callerPackages == null ? "unknown"
                    : android.text.TextUtils.join(",", callerPackages);
            LocalLog.appendDiagnostic(getContext(), diagnostic
                    + "\\n[诊断通道] callingUid=" + callingUid + " packages=" + caller);
            result.putBoolean("saved", true);
            result.putString("caller_packages", caller);
            return result;
        }
        if (!isWeChatCaller()) {
            result.putBoolean("saved", false);
            result.putString("error", "unauthorized_caller");
            return result;
        }
        if ("get_time_settings".equals(method)) {
            android.content.SharedPreferences timeSettings =
                    getContext().getSharedPreferences("wechatplus_settings", 0);
            result.putBoolean("exact_time", timeSettings.getBoolean("exact_time", false));
            result.putBoolean("time_seconds", timeSettings.getBoolean("time_seconds", true));
            result.putBoolean("module_enabled", timeSettings.getBoolean("module_enabled", true));
            return result;
        }
        if (!"append_recall".equals(method) || extras == null) {
            result.putBoolean("saved", false);
            return result;
        }
        android.content.SharedPreferences settings =
                getContext().getSharedPreferences("wechatplus_settings", 0);
        if (!settings.getBoolean("recall_log", true)
                || !settings.getBoolean("local_record", true)) {
            result.putBoolean("saved", false);
            return result;
        }

        String talker = safe(extras.getString("talker"));
        long serverId = extras.getLong("server_id");
        long localId = extras.getLong("local_id");
        int type = extras.getInt("message_type");
        long createTime = extras.getLong("create_time");
        String content = safe(extras.getString("content"));
        String typeName = messageTypeName(type);
        String displayContent;
        if (type == 1) {
            displayContent = content;
        } else if (type == 3) {
            displayContent = "图片消息（原始消息仍保留在微信聊天记录中）";
        } else {
            displayContent = typeName + "（未提取媒体文件）";
        }
        if (displayContent.length() > 1200) {
            displayContent = displayContent.substring(0, 1200) + "…";
        }
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                .format(new Date(createTime > 0 ? createTime * 1000L : System.currentTimeMillis()));
        String record = "[撤回记录] " + time + "\n"
                + "会话：" + talker + "\n"
                + "类型：" + typeName + "\n"
                + "内容：" + (displayContent.isEmpty() ? "（无文本内容）" : displayContent)
                + "\n消息ID：" + localId + " / " + serverId;
        LocalLog.append(getContext(), record);
        result.putBoolean("saved", true);
        return result;
    }

    private boolean isWeChatCaller() {
        if (getContext() == null) return false;
        int uid = Binder.getCallingUid();
        String[] packages = getContext().getPackageManager().getPackagesForUid(uid);
        if (packages == null) return false;
        for (String name : packages) {
            if ("com.tencent.mm".equals(name)) return true;
        }
        return false;
    }

    private static String safe(String value) { return value == null ? "" : value; }

    private static String messageTypeName(int type) {
        switch (type) {
            case 1: return "文字";
            case 3: return "图片";
            case 34: return "语音";
            case 43: return "视频";
            case 47: return "表情";
            case 49: return "文件/链接";
            default: return "其他(" + type + ")";
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection,
            String[] selectionArgs) { return 0; }
}
