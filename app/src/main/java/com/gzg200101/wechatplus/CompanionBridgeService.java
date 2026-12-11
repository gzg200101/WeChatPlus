package com.gzg200101.wechatplus;

import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Explicit, narrow Messenger bridge for the injected WeChat process. */
public final class CompanionBridgeService extends Service {
    private static final int MSG_GET_TIME_SETTINGS = 1;
    private static final int MSG_TIME_SETTINGS = 2;
    private static final int MSG_APPEND_RECALL = 3;
    private static final int MSG_APPEND_DIAGNOSTIC = 4;

    private final Messenger messenger = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message message) {
            if (!isWeChatCaller(message.sendingUid)) return;
            Bundle data = message.getData();
            if (message.what == MSG_GET_TIME_SETTINGS) {
                SharedPreferences prefs = getSharedPreferences("wechatplus_settings", MODE_PRIVATE);
                Bundle result = new Bundle();
                result.putBoolean("exact_time", prefs.getBoolean("exact_time", false));
                result.putBoolean("time_seconds", prefs.getBoolean("time_seconds", true));
                result.putBoolean("module_enabled", prefs.getBoolean("module_enabled", true));
                result.putBoolean("text_recall", prefs.getBoolean("text_recall", true));
                result.putBoolean("image_recall", prefs.getBoolean("image_recall", true));
                result.putBoolean("moments_recall", prefs.getBoolean("moments_recall", true));
                result.putBoolean("moments_ads", prefs.getBoolean("moments_ads", false));
                if (message.replyTo != null) {
                    Message reply = Message.obtain(null, MSG_TIME_SETTINGS);
                    reply.setData(result);
                    try {
                        message.replyTo.send(reply);
                    } catch (RemoteException ignored) {
                    }
                }
                return;
            }
            if (message.what == MSG_APPEND_RECALL && data != null) {
                appendRecall(data);
                return;
            }
            if (message.what == MSG_APPEND_DIAGNOSTIC && data != null) {
                String diagnostic = safe(data.getString("diagnostic"));
                if (!diagnostic.isEmpty()) {
                    if (diagnostic.length() > 12000) diagnostic = diagnostic.substring(0, 12000);
                    LocalLog.appendDiagnostic(CompanionBridgeService.this, diagnostic);
                }
                return;
            }
            super.handleMessage(message);
        }
    });

    private boolean isWeChatCaller(int uid) {
        if (uid <= 0) return false;
        String[] packages = getPackageManager().getPackagesForUid(uid);
        if (packages == null) return false;
        for (String name : packages) {
            if ("com.tencent.mm".equals(name)) return true;
        }
        return false;
    }

    @Override public IBinder onBind(Intent intent) {
        return messenger.getBinder();
    }

    private void appendRecall(Bundle data) {
        SharedPreferences settings = getSharedPreferences("wechatplus_settings", MODE_PRIVATE);
        if (!settings.getBoolean("recall_log", true)
                || !settings.getBoolean("local_record", true)) return;

        String talker = safe(data.getString("talker"));
        long serverId = data.getLong("server_id");
        long localId = data.getLong("local_id");
        int type = data.getInt("message_type");
        long createTime = data.getLong("create_time");
        String content = safe(data.getString("content"));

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
        LocalLog.append(this, record);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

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
}
