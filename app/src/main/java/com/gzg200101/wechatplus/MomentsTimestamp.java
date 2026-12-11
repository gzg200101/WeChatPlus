package com.gzg200101.wechatplus;

import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Displays the real second-resolution Moments CreateTime on its bound footer.
 * Reads numeric timestamp metadata only; never reads post text or user identity.
 */
public final class MomentsTimestamp {
    private static final String MODEL_CLASS = "hm4.p";
    private static final String WRAPPER_CLASS = "jm4.b";
    private static final String TIMELINE_CLASS =
            "com.tencent.mm.protocal.protobuf.TimeLineObject";
    private static final String LABEL_TAG = "wechatplus.moments.timestamp";
    private static final Map<View, WeakReference<TextView>> LABELS = new WeakHashMap<>();

    private MomentsTimestamp() {}

    public static void bind(Object footerObject, Object modelOrWrapper, ClassLoader loader) {
        if (!(footerObject instanceof ViewGroup) || modelOrWrapper == null || loader == null) return;
        ViewGroup footer = (ViewGroup) footerObject;
        Object model = resolveModel(modelOrWrapper, loader);
        if (model == null || !MODEL_CLASS.equals(model.getClass().getName())) return;

        try {
            Method accessor = model.getClass().getDeclaredMethod("i1");
            accessor.setAccessible(true);
            Object timeline = accessor.invoke(model);
            if (timeline == null || !TIMELINE_CLASS.equals(timeline.getClass().getName())) return;

            Field createTime = timeline.getClass().getDeclaredField("CreateTime");
            createTime.setAccessible(true);
            Object raw = createTime.get(timeline);
            if (!(raw instanceof Number)) return;
            long seconds = ((Number) raw).longValue();
            // Accept only plausible Unix seconds, never T0()'s unrelated counter.
            if (seconds < 946684800L || seconds > 4102444800L) return;

            String label = format(seconds);
            TextView text = findOrCreateLabel(footer);
            if (text == null) return;
            text.setText(label);
            text.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) {
            // A single incompatible row must never affect WeChat's own binding path.
        }
    }

    private static Object resolveModel(Object value, ClassLoader loader) {
        if (MODEL_CLASS.equals(value.getClass().getName())) return value;
        if (!WRAPPER_CLASS.equals(value.getClass().getName())) return null;
        try {
            Method getter = value.getClass().getDeclaredMethod("o");
            getter.setAccessible(true);
            Object result = getter.invoke(value);
            if (result != null && MODEL_CLASS.equals(result.getClass().getName())) return result;
        } catch (Throwable ignored) {}
        try {
            Field field = value.getClass().getDeclaredField("d");
            field.setAccessible(true);
            Object result = field.get(value);
            if (result != null && MODEL_CLASS.equals(result.getClass().getName())) return result;
        } catch (Throwable ignored) {}
        return null;
    }

    private static TextView findOrCreateLabel(ViewGroup footer) {
        synchronized (LABELS) {
            WeakReference<TextView> reference = LABELS.get(footer);
            TextView existing = reference == null ? null : reference.get();
            if (existing != null && existing.getParent() == footer) return existing;

            TextView label = new TextView(footer.getContext());
            label.setTextSize(11);
            label.setTextColor(Color.rgb(135, 135, 135));
            label.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            int horizontal = dp(footer, 2);
            label.setPadding(horizontal, dp(footer, 2), horizontal, dp(footer, 3));
            label.setSingleLine(true);
            label.setTag(LABEL_TAG);
            ViewGroup.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            try {
                footer.addView(label, params);
            } catch (Throwable incompatibleLayout) {
                return null;
            }
            LABELS.put(footer, new WeakReference<>(label));
            return label;
        }
    }

    private static int dp(View view, int value) {
        return Math.round(value * view.getResources().getDisplayMetrics().density);
    }

    private static String format(long epochSeconds) {
        Date date = new Date(epochSeconds * 1000L);
        java.util.Calendar item = java.util.Calendar.getInstance();
        java.util.Calendar now = java.util.Calendar.getInstance();
        item.setTime(date);
        boolean sameDay = item.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
                && item.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR);
        String pattern = sameDay ? "HH:mm:ss" : "yyyy-MM-dd HH:mm:ss";
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(date);
    }
}
