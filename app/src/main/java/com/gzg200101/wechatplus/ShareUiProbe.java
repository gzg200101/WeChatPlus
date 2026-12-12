package com.gzg200101.wechatplus;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Development-only, read-only probe for locating WeChat chat/favorites share UI.
 * It records Activity and View class/resource structure only; never reads message text,
 * contact names, media, or other user content, and never intercepts user actions.
 */
public final class ShareUiProbe {
    private static final String TAG = "WeChatShareProbe";
    private static final int MAX_NODES = 140;
    private static final int MAX_CHANGES_PER_WINDOW = 10;
    private static final Map<View, String> LAST_SIGNATURE =
            Collections.synchronizedMap(new WeakHashMap<View, String>());
    private static final Map<View, Integer> CHANGE_COUNTS =
            Collections.synchronizedMap(new WeakHashMap<View, Integer>());
    private static final Map<View, Boolean> ATTACHED_ROOTS =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());

    public interface Logger {
        void log(String message);
    }

    private ShareUiProbe() {}

    public static void install(Application application) {
        install(application, null);
    }

    public static void install(Application application, Logger logger) {
        if (application == null) return;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                try {
                    String name = activity.getClass().getName();
                    info(logger, "[ShareProbe] resumed Activity=" + name);
                    String lower = name.toLowerCase(java.util.Locale.ROOT);
                    // WeChat 8.0.80 keeps chat pages inside LauncherUI instead of
                    // resuming a dedicated ChattingUI Activity. Track LauncherUI too.
                    boolean targetActivity = name.equals("com.tencent.mm.ui.LauncherUI")
                            || lower.contains("chat") || lower.contains("favorite")
                            || lower.contains("fav") || lower.contains("collect")
                            || lower.contains("sns");
                    if (!targetActivity) return;
                    if (activity.getWindow() == null) return;
                    final View decor = activity.getWindow().getDecorView();
                    if (decor == null) return;
                    // Activity may resume repeatedly; install one listener per decor root.
                    if (ATTACHED_ROOTS.put(decor, Boolean.TRUE) == null) {
                        ViewTreeObserver observer = decor.getViewTreeObserver();
                        if (observer == null || !observer.isAlive()) {
                            ATTACHED_ROOTS.remove(decor);
                            return;
                        }
                        observer.addOnGlobalLayoutListener(
                                new ViewTreeObserver.OnGlobalLayoutListener() {
                            @Override public void onGlobalLayout() {
                                inspect(activity, decor, logger);
                            }
                        });
                        info(logger, "[ShareProbe] layout listener attached Activity=" + name);
                    }
                    decor.post(() -> inspect(activity, decor, logger));
                } catch (Throwable error) {
                    warn(logger, "[ShareProbe] lifecycle probe failed", error);
                }
            }

            @Override public void onActivityCreated(Activity activity, Bundle state) {}
            @Override public void onActivityStarted(Activity activity) {}
            @Override public void onActivityPaused(Activity activity) {}
            @Override public void onActivityStopped(Activity activity) {}
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
            @Override public void onActivityDestroyed(Activity activity) {}
        });
        info(logger, "[ShareProbe] read-only probe installed");
    }

    private static void inspect(Activity activity, View decor, Logger logger) {
        try {
            StringBuilder tree = new StringBuilder();
            int[] count = new int[] {0};
            appendTree(activity, decor, tree, count, 0);
            String signature = tree.toString();
            String previous = LAST_SIGNATURE.put(decor, signature);
            if (signature.equals(previous)) return;
            Integer oldCount = CHANGE_COUNTS.get(decor);
            int changes = oldCount == null ? 0 : oldCount.intValue();
            if (changes >= MAX_CHANGES_PER_WINDOW) return;
            CHANGE_COUNTS.put(decor, Integer.valueOf(changes + 1));
            info(logger, "[ShareProbe] view-tree change #" + (changes + 1)
                    + " Activity=" + activity.getClass().getName() + " nodes=" + count[0]
                    + " structure=" + signature);
        } catch (Throwable error) {
            warn(logger, "[ShareProbe] view scan failed", error);
        }
    }

    private static void info(Logger logger, String message) {
        Log.i(TAG, message);
        if (logger != null) {
            try { logger.log(message); } catch (Throwable ignored) {}
        }
    }

    private static void warn(Logger logger, String message, Throwable error) {
        Log.w(TAG, message, error);
        if (logger != null) {
            try {
                logger.log(message + ": " + error.getClass().getName()
                        + (error.getMessage() == null ? "" : " - " + error.getMessage()));
            } catch (Throwable ignored) {}
        }
    }

    private static void appendTree(Activity activity, View view, StringBuilder out,
                                   int[] count, int depth) {
        if (view == null || count[0] >= MAX_NODES || depth > 18) return;
        count[0]++;
        if (out.length() > 0) out.append('|');
        out.append(view.getClass().getName());
        int id = view.getId();
        if (id != View.NO_ID) {
            try {
                out.append("#").append(activity.getResources().getResourceEntryName(id));
            } catch (Throwable ignored) {
                out.append("#id").append(id);
            }
        }
        if (view.isClickable()) out.append("[C]");
        if (view.isLongClickable()) out.append("[L]");
        if (view.getVisibility() != View.VISIBLE) out.append("[hidden]");
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            int children = Math.min(group.getChildCount(), 30);
            out.append("{");
            for (int i = 0; i < children && count[0] < MAX_NODES; i++) {
                appendTree(activity, group.getChildAt(i), out, count, depth + 1);
            }
            out.append("}");
        }
    }
}
