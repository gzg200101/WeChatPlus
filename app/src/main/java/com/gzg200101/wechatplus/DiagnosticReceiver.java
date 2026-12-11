package com.gzg200101.wechatplus;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;

/** Receives bounded, metadata-only diagnostics from the explicitly targeted WeChat process. */
public final class DiagnosticReceiver extends BroadcastReceiver {
    public static final String ACTION =
            "com.gzg200101.wechatplus.dev.APPEND_DIAGNOSTIC";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;

        int uid = Build.VERSION.SDK_INT >= 34 ? getSentFromUid() : -1;
        String[] packages = uid > 0
                ? context.getPackageManager().getPackagesForUid(uid) : null;
        boolean fromWeChat = false;
        if (packages != null) {
            for (String name : packages) {
                if ("com.tencent.mm".equals(name)) {
                    fromWeChat = true;
                    break;
                }
            }
        }

        String diagnostic = intent.getStringExtra("diagnostic");
        if (diagnostic == null || diagnostic.trim().isEmpty()) {
            diagnostic = "[朋友圈诊断] 接收器已收到广播，但诊断内容为空。";
        }
        if (diagnostic.length() > 12000) diagnostic = diagnostic.substring(0, 12000);

        // Record receiver entry before source validation so a rejected sender
        // is visible in the app instead of being silently discarded.
        String audit = diagnostic
                + "\\n[广播接收检查] received=true"
                + " senderUid=" + uid
                + " senderPackages=" + (packages == null ? "unknown" : TextUtils.join(",", packages))
                + " acceptedWeChat=" + fromWeChat;
        LocalLog.appendDiagnostic(context, audit);

        // Return an explicit acknowledgement through the ordered-broadcast result.
        // The sender can now distinguish successful persistence from mere enqueueing.
        Bundle ack = new Bundle();
        ack.putBoolean("wechatplus_diagnostic_received", true);
        ack.putString("wechatplus_diagnostic_status", "stored");
        setResultCode(android.app.Activity.RESULT_OK);
        setResultData("stored");
        setResultExtras(ack);

        if (!fromWeChat) {
            LocalLog.appendDiagnostic(context,
                    "[广播接收检查] 已收到，但来源未能确认为微信；本条仅作为通道诊断，不作为朋友圈探针结果。");
        }
    }
}
