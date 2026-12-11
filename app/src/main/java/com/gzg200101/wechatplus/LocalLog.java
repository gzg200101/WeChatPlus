package com.gzg200101.wechatplus;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class LocalLog {
    private LocalLog() {}

    public static void append(Context context, String message) {
        if (context == null) return;
        SharedPreferences settings = context.getSharedPreferences("wechatplus_settings", Context.MODE_PRIVATE);
        if (!settings.getBoolean("local_record", true)) return;
        appendInternal(context, message);
    }

    /** Diagnostics are operational feedback, not recall records; do not hide them when recall logging is off. */
    public static void appendDiagnostic(Context context, String message) {
        if (context == null) return;
        appendInternal(context, message);
    }

    private static void appendInternal(Context context, String message) {
        SharedPreferences logs = context.getSharedPreferences("wechatplus_logs", Context.MODE_PRIVATE);
        String old = logs.getString("entries", "");
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        String next = old + (old.isEmpty() ? "" : "\n") + "[" + time + "] " + message;
        if (next.length() > 20000) next = next.substring(next.length() - 20000);
        logs.edit().putString("entries", next).apply();
    }
}
