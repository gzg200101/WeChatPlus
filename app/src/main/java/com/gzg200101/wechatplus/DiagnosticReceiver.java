package com.gzg200101.wechatplus;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.text.TextUtils;

/** Receives bounded, metadata-only diagnostics from the explicitly targeted WeChat process. */
public final class DiagnosticReceiver extends BroadcastReceiver {
    public static final String ACTION =
            "com.gzg200101.wechatplus.dev.APPEND_DIAGNOSTIC";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;

        int uid = Build.VERSION.SDK_INT >= 34 ? getSentFromUid() : Binder.getCallingUid();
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
        if (!fromWeChat) return;

        String diagnostic = intent.getStringExtra("diagnostic");
        if (diagnostic == null || diagnostic.trim().isEmpty()) return;
        if (diagnostic.length() > 12000) diagnostic = diagnostic.substring(0, 12000);
        LocalLog.appendDiagnostic(context, diagnostic
                + "\\n[诊断通道-显式广播] callingUid=" + uid
                + " packages=" + TextUtils.join(",", packages));
    }
}
