package com.gzg200101.wechatplus;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.reflect.Method;
import java.lang.reflect.Field;

import java.lang.ref.WeakReference;

/**
 * First functional share action: the user explicitly long-presses a chat text
 * bubble, then chooses the injected menu item. Text is read only on that click
 * and passed to WeChat's native Moments composer. No message DB access or auto-post.
 *
 * Exact mapping: WeChat 8.0.80 Play build 3202.
 */
public final class ChatMomentsShare {
    private static final String TAG = "ChatMomentsShare";
    private static final String POPUP_CONTENT_CLASS = "gl5.d5";
    private static final String ITEM_TAG = "wechatplus_chat_moments_share";
    private static final String BUBBLE_CLASS = "com.tencent.mm.ui.widget.MMNeat7extView";
    // Cache the selected message text itself. The chat row may detach while
    // WeChat opens its popup, so retaining a View reference is unreliable.
    private static volatile String selectedValue;
    private static volatile long selectedAt;

    /** Routes diagnostics into the module's LSPosed log stream for easy collection. */
    public interface Logger {
        void log(String message);
    }
    private static volatile Logger diagnosticLogger;

    public static void setLogger(Logger logger) {
        diagnosticLogger = logger;
    }

    private static void diagnostic(String message) {
        Logger logger = diagnosticLogger;
        if (logger != null) {
            try { logger.log(message); return; }
            catch (Throwable ignored) { }
        }
        android.util.Log.i(TAG, message);
    }

    /** Package-private safe diagnostics for the video path resolver. */
    static void resolverDiagnostic(String message) {
        diagnostic(message);
    }


    /**
     * Read-only diagnostic for the video widget's ancestor views. Logs only
     * class/member signatures and safe view structure metadata, never field
     * values, message content, file paths, or account identifiers.
     */
    public static void logVideoAncestorShapes(View target) {
        if (target == null) return;
        View current = target;
        for (int level = 0; current != null && level < 8; level++) {
            try {
                Class<?> type = current.getClass();
                StringBuilder line = new StringBuilder("[video-ancestor] level=")
                        .append(level).append(" shape=").append(type.getName())
                        .append("{fields=");
                java.lang.reflect.Field[] fields = type.getDeclaredFields();
                int fieldCount = Math.min(fields.length, 18);
                for (int i = 0; i < fieldCount; i++) {
                    if (i > 0) line.append(",");
                    line.append(fields[i].getName()).append(":")
                            .append(fields[i].getType().getName());
                }
                if (fields.length > fieldCount) line.append(",...");
                line.append(";methods=");
                java.lang.reflect.Method[] methods = type.getDeclaredMethods();
                int methodCount = Math.min(methods.length, 22);
                for (int i = 0; i < methodCount; i++) {
                    if (i > 0) line.append(",");
                    java.lang.reflect.Method method = methods[i];
                    line.append(method.getName()).append("(");
                    Class<?>[] params = method.getParameterTypes();
                    for (int p = 0; p < params.length; p++) {
                        if (p > 0) line.append("|");
                        line.append(params[p].getName());
                    }
                    line.append("):").append(method.getReturnType().getName());
                }
                if (methods.length > methodCount) line.append(",...");
                line.append("} viewSize=").append(current.getWidth())
                        .append("x").append(current.getHeight())
                        .append(" children=")
                        .append(current instanceof ViewGroup
                                ? ((ViewGroup) current).getChildCount() : 0);
                Object tag = current.getTag();
                line.append(" tagClass=").append(tag == null ? "null" : tag.getClass().getName());
                if (tag != null && level == 6) {
                    line.append(" tagShape=").append(describeDiagnosticObjectShape(tag));
                    line.append(" tagTypeDeps=").append(describeDiagnosticTypeDependencies(
                            tag.getClass()));
                }
                diagnostic(line.toString());
                if (tag != null && level == 6) {
                    logVideoModelTypeShapes(tag.getClass().getClassLoader());
                }
            } catch (Throwable error) {
                diagnostic("[video-ancestor] level=" + level + " skipped="
                        + error.getClass().getSimpleName());
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
    }

    /**
     * Describes a non-View tag object's declared member signatures only.
     * Never reads field values or invokes methods.
     */
    private static String describeDiagnosticObjectShape(Object value) {
        if (value == null) return "null";
        try {
            Class<?> type = value.getClass();
            StringBuilder out = new StringBuilder(type.getName()).append("{fields=");
            java.lang.reflect.Field[] fields = type.getDeclaredFields();
            int fieldCount = Math.min(fields.length, 24);
            for (int i = 0; i < fieldCount; i++) {
                if (i > 0) out.append(",");
                out.append(fields[i].getName()).append(":")
                        .append(fields[i].getType().getName());
            }
            if (fields.length > fieldCount) out.append(",...");
            out.append(";methods=");
            java.lang.reflect.Method[] methods = type.getDeclaredMethods();
            int methodCount = Math.min(methods.length, 28);
            for (int i = 0; i < methodCount; i++) {
                if (i > 0) out.append(",");
                java.lang.reflect.Method method = methods[i];
                out.append(method.getName()).append("(");
                Class<?>[] params = method.getParameterTypes();
                for (int p = 0; p < params.length; p++) {
                    if (p > 0) out.append("|");
                    out.append(params[p].getName());
                }
                out.append("):").append(method.getReturnType().getName());
            }
            if (methods.length > methodCount) out.append(",...");
            return out.append("}").toString();
        } catch (Throwable error) {
            return value.getClass().getName() + "{shape-error="
                    + error.getClass().getSimpleName() + "}";
        }
    }

    /**
     * Logs signatures of non-platform types referenced by the video row tag.
     * This is class metadata only: no fields are read and no methods are invoked.
     */
    private static String describeDiagnosticTypeDependencies(Class<?> owner) {
        StringBuilder out = new StringBuilder("[");
        java.util.LinkedHashSet<Class<?>> types = new java.util.LinkedHashSet<>();
        try {
            for (java.lang.reflect.Field field : owner.getDeclaredFields()) {
                Class<?> type = field.getType();
                if (!type.isPrimitive() && !type.getName().startsWith("java.")
                        && !type.getName().startsWith("android.")) types.add(type);
            }
            for (java.lang.reflect.Method method : owner.getDeclaredMethods()) {
                Class<?> result = method.getReturnType();
                if (!result.isPrimitive() && result != Void.TYPE
                        && !result.getName().startsWith("java.")
                        && !result.getName().startsWith("android.")) types.add(result);
                for (Class<?> param : method.getParameterTypes()) {
                    if (!param.isPrimitive() && !param.getName().startsWith("java.")
                            && !param.getName().startsWith("android.")) types.add(param);
                }
            }
            int count = 0;
            for (Class<?> type : types) {
                if (count++ >= 12) { out.append("..."); break; }
                if (count > 1) out.append(";");
                out.append(type.getName()).append("{fields=");
                java.lang.reflect.Field[] fields = type.getDeclaredFields();
                int fc = Math.min(fields.length, 18);
                for (int i = 0; i < fc; i++) {
                    if (i > 0) out.append(",");
                    out.append(fields[i].getName()).append(":")
                            .append(fields[i].getType().getName());
                }
                if (fields.length > fc) out.append(",...");
                out.append(";methods=");
                java.lang.reflect.Method[] methods = type.getDeclaredMethods();
                int mc = Math.min(methods.length, 20);
                for (int i = 0; i < mc; i++) {
                    if (i > 0) out.append(",");
                    java.lang.reflect.Method method = methods[i];
                    out.append(method.getName()).append("(");
                    Class<?>[] params = method.getParameterTypes();
                    for (int p = 0; p < params.length; p++) {
                        if (p > 0) out.append("|");
                        out.append(params[p].getName());
                    }
                    out.append("):").append(method.getReturnType().getName());
                }
                if (methods.length > mc) out.append(",...");
                out.append("}");
            }
        } catch (Throwable error) {
            out.append("shape-error=").append(error.getClass().getSimpleName());
        }
        return out.append("]").toString();
    }

    /**
     * Focused read-only signatures for the video row's message/model classes.
     * This records class metadata only; it never reads instance fields or invokes methods.
     */
    private static void logVideoModelTypeShapes(ClassLoader loader) {
        String[] names = {"z61.l0", "ob6.p", "z61.k0", "kk0.r"};
        for (String name : names) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                StringBuilder out = new StringBuilder("[video-model-shape] ")
                        .append(type.getName()).append("{fields=");
                java.lang.reflect.Field[] fields = type.getDeclaredFields();
                int fieldCount = Math.min(fields.length, 64);
                for (int i = 0; i < fieldCount; i++) {
                    if (i > 0) out.append(",");
                    out.append(fields[i].getName()).append(":")
                            .append(fields[i].getType().getName());
                }
                if (fields.length > fieldCount) out.append(",...");
                out.append(";methods=");
                java.lang.reflect.Method[] methods = type.getDeclaredMethods();
                int methodCount = Math.min(methods.length, 64);
                for (int i = 0; i < methodCount; i++) {
                    if (i > 0) out.append(",");
                    java.lang.reflect.Method method = methods[i];
                    out.append(method.getName()).append("(");
                    Class<?>[] params = method.getParameterTypes();
                    for (int p = 0; p < params.length; p++) {
                        if (p > 0) out.append("|");
                        out.append(params[p].getName());
                    }
                    out.append("):").append(method.getReturnType().getName());
                }
                if (methods.length > methodCount) out.append(",...");
                diagnostic(out.append("}").toString());
            } catch (Throwable error) {
                diagnostic("[video-model-shape] " + name + " unavailable="
                        + error.getClass().getSimpleName());
            }
        }
    }

    private static volatile Object selectedNativeMessage;
    private static volatile String selectedNativeKind;
    private static volatile long selectedNativeAt;

    /**
     * Retain the native message model attached to the pressed media row.
     * The object is kept only in memory; no message body or path is logged.
     */
    public static void captureNativeMessage(Object message, String kind) {
        if (message == null) return;
        try {
            Class<?> type = message.getClass();
            selectedNativeMessage = message;
            selectedNativeKind = kind == null ? "unknown" : kind;
            selectedNativeAt = SystemClock.uptimeMillis();
            diagnostic("[native-message] captured kind=" + selectedNativeKind
                    + " model=" + type.getName()
                    + " msgIdGetter=" + hasNoArgMethod(type, "getMsgId")
                    + " typeGetter=" + hasNoArgMethod(type, "getType"));
            // Keep the exact native message object from the pressed image row.
            // Media resolution is performed from this object; do not re-query
            // the message table using the old, mismatched k4(talker, id) route.
        } catch (Throwable error) {
            diagnostic("[native-message] capture failed kind="
                    + error.getClass().getSimpleName());
        }
    }

    private static boolean hasNoArgMethod(Class<?> type, String name) {
        for (Class<?> current = type; current != null && current != Object.class;
                current = current.getSuperclass()) {
            try {
                current.getDeclaredMethod(name);
                return true;
            } catch (NoSuchMethodException ignored) { }
        }
        return false;
    }

    private ChatMomentsShare() { }

    /**
     * Capture the exact message bubble under the user's initial touch. Activity
     * dispatch sees the original screen coordinates before WeChat's custom
     * long-press gesture handler consumes the sequence.
     */
    public static void onChatTouch(Activity activity, MotionEvent event) {
        if (activity == null || event == null || event.getActionMasked() != MotionEvent.ACTION_DOWN) return;
        try {
            View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            if (decor == null) {
                diagnostic("touch ACTION_DOWN decor=null activity=" + activity.getClass().getName());
                return;
            }
            int x = Math.round(event.getRawX());
            int y = Math.round(event.getRawY());
            int[] visited = new int[]{0};
            TextView bubble = findBubbleAtScreenPoint(decor, x, y, visited);
            int[] bubbleCount = new int[]{0};
            countVisibleBubbles(decor, bubbleCount, new int[]{0});
            String hitTarget = "none";
            String hitPath = "none";
            String mediaTree = "none";
            View touched = null;
            if (bubble == null) {
                // A long-press may land on the rounded bubble background or its
                // chat-row container rather than on MMNeat7extView itself.
                // Resolve the deepest view under the finger, then search only
                // its enclosing WeChat chat-item row for the actual text widget.
                touched = findViewAtScreenPoint(decor, x, y, new int[]{0});
                if (touched != null) {
                    hitTarget = touched.getClass().getName();
                    hitPath = describeViewPath(touched, 12);
                    mediaTree = describeChatItemTree(touched);
                    View current = touched;
                    for (int level = 0; current != null && level < 16; level++) {
                        if (current.getClass().getName().startsWith(
                                "com.tencent.mm.ui.chatting.viewitems.")) {
                            bubble = findBubbleInTree(current, new int[]{0});
                            if (bubble != null) break;
                        }
                        ViewParent parent = current.getParent();
                        current = parent instanceof View ? (View) parent : null;
                    }
                }
            }
            if (bubble == null) {
                diagnostic("touch ACTION_DOWN hit=none activity=" + activity.getClass().getName()
                        + " raw=" + x + "," + y + " decor=" + decor.getWidth() + "x"
                        + decor.getHeight() + " visited=" + visited[0]
                        + " visibleBubbleCount=" + bubbleCount[0] + " hitTarget=" + hitTarget
                        + " hitPath=" + hitPath
                        + " mediaTree=" + mediaTree);
                return;
            }
            CharSequence raw = bubble.getText();
            String value = raw == null ? "" : raw.toString().trim();
            if (value.isEmpty()) {
                diagnostic("touch ACTION_DOWN hit=MMNeat7extView textLength=0");
                return;
            }
            selectedNativeMessage = null;
            selectedNativeKind = null;
            selectedNativeAt = 0L;
            selectedValue = value;
            selectedAt = SystemClock.uptimeMillis();
            diagnostic("touch ACTION_DOWN cached=true textLength=" + value.length()
                    + " view=" + bubble.getClass().getName()
                    + " visited=" + visited[0] + " visibleBubbleCount=" + bubbleCount[0]);
        } catch (Throwable error) {
            diagnostic("touch ACTION_DOWN capture skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /** Counts visible message text widgets without reading their text or metadata. */
    private static void countVisibleBubbles(View view, int[] count, int[] visited) {
        if (view == null || visited[0]++ >= 2500 || view.getVisibility() != View.VISIBLE) return;
        if (BUBBLE_CLASS.equals(view.getClass().getName())) count[0]++;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                countVisibleBubbles(group.getChildAt(i), count, visited);
            }
        }
    }

    /** Capture directly from the actual WeChat message text view receiving touch. */
    public static void onBubbleTouch(View target, MotionEvent event) {
        if (target == null || event == null
                || event.getActionMasked() != MotionEvent.ACTION_DOWN
                || !BUBBLE_CLASS.equals(target.getClass().getName())
                || !(target instanceof TextView)) return;
        try {
            CharSequence raw = ((TextView) target).getText();
            String value = raw == null ? "" : raw.toString().trim();
            if (value.isEmpty()) {
                diagnostic("bubble ACTION_DOWN received view=" + target.getClass().getName()
                        + " textLength=0");
                return;
            }
            selectedNativeMessage = null;
            selectedNativeKind = null;
            selectedNativeAt = 0L;
            selectedValue = value;
            selectedAt = SystemClock.uptimeMillis();
            diagnostic("bubble ACTION_DOWN cached=true textLength=" + value.length()
                    + " view=" + target.getClass().getName());
        } catch (Throwable error) {
            diagnostic("exact bubble touch capture skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /** Describes view ancestry and screen bounds without reading message content. */
    private static String describeViewPath(View view, int maxLevels) {
        StringBuilder out = new StringBuilder();
        View current = view;
        for (int level = 0; current != null && level < maxLevels; level++) {
            if (level > 0) out.append(">");
            int[] location = new int[2];
            current.getLocationOnScreen(location);
            out.append(current.getClass().getName())
                    .append("@").append(location[0]).append(",").append(location[1])
                    .append(",").append(current.getWidth()).append("x").append(current.getHeight());
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return out.toString();
    }

    /**
     * Read-only media-row probe for image/video messages. It emits view class names,
     * resource entry names, dimensions and tag class names only; never reads message
     * text, file paths, URLs, account identifiers, or tag values.
     */
    private static String describeChatItemTree(View touched) {
        if (touched == null) return "none";
        // The hit-test can land on a transformed/oversized FrameLayout in
        // LauncherUI. Do not assume WeChat's obfuscated row class package.
        // Walk to this Activity's decor root and describe a bounded view tree.
        View root = touched;
        for (int level = 0; level < 24; level++) {
            ViewParent parent = root.getParent();
            if (!(parent instanceof View)) break;
            root = (View) parent;
        }
        StringBuilder out = new StringBuilder("root=");
        out.append(root.getClass().getName());
        appendMediaTree(root, out, new int[]{0});
        return out.toString();
    }

    private static void appendMediaTree(View view, StringBuilder out, int[] visited) {
        if (view == null || visited[0] >= 180) return;
        visited[0]++;
        if (out.length() > 0) out.append(";");
        out.append(view.getClass().getName());
        int id = view.getId();
        if (id != View.NO_ID) {
            try {
                out.append("#").append(view.getResources().getResourceEntryName(id));
            } catch (Throwable ignored) {
                out.append("#id").append(id);
            }
        }
        int[] location = new int[2];
        try { view.getLocationOnScreen(location); } catch (Throwable ignored) { }
        out.append("@").append(location[0]).append(",").append(location[1])
                .append(":").append(view.getWidth()).append("x").append(view.getHeight())
                .append(view.getVisibility() == View.VISIBLE ? "[V]" : "[H]");
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            out.append("{children=").append(group.getChildCount()).append("}");
            for (int i = 0; i < group.getChildCount() && visited[0] < 180; i++) {
                appendMediaTree(group.getChildAt(i), out, visited);
            }
        }
        // Deliberately omit text, content descriptions, tags and image contents.
    }

    /** Finds the deepest visible view whose on-screen bounds contain the touch. */
    private static View findViewAtScreenPoint(View view, int x, int y, int[] visited) {
        if (view == null || visited[0]++ > 2500 || view.getVisibility() != View.VISIBLE) return null;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        if (x < location[0] || y < location[1]
                || x >= location[0] + view.getWidth()
                || y >= location[1] + view.getHeight()) return null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View found = findViewAtScreenPoint(group.getChildAt(i), x, y, visited);
                if (found != null) return found;
            }
        }
        return view;
    }

    private static TextView findBubbleAtScreenPoint(View view, int x, int y, int[] visited) {
        if (view == null || visited[0]++ > 2500 || view.getVisibility() != View.VISIBLE) return null;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        if (x < location[0] || y < location[1]
                || x >= location[0] + view.getWidth()
                || y >= location[1] + view.getHeight()) return null;
        if (BUBBLE_CLASS.equals(view.getClass().getName()) && view instanceof TextView) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            // Reverse drawing order: the topmost child is the best hit target.
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                TextView found = findBubbleAtScreenPoint(group.getChildAt(i), x, y, visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Remember only the selected message TextView; do not read its contents here. */
    public static void onLongPress(View target) {
        captureFromView(target, "long-press");
    }

    /**
     * Inject beside the native "收藏" item. Menu visibility must not depend on
     * whether the long-press receiver was the actual text view.
     */
    public static void preparePopup(PopupWindow popup) {
        preparePopup(popup, null);
    }

    /**
     * A PopupWindow shown as a dropdown retains the chat view used as its anchor.
     * In WeChat this is a more reliable association with the pressed message than
     * relying on View.performLongClick dispatch through the Android base class.
     */
    public static void preparePopup(PopupWindow popup, View anchor) {
        if (popup == null) return;
        try {
            View root = popup.getContentView();
            diagnostic("PopupWindow show observed anchor="
                    + (anchor == null ? "null" : anchor.getClass().getName())
                    + " content=" + (root == null ? "null" : root.getClass().getName()));
            Object mediaMessage = resolveMediaMessageFromAnchor(anchor);
            if (mediaMessage == null && anchor != null) {
                mediaMessage = resolveNativeMessageObject(
                        anchor.getTag(), 0, new java.util.IdentityHashMap<>());
            }
            if (isSupportedMediaMessage(mediaMessage)) {
                diagnostic("[native-menu] media anchor handled by WCX MenuItem binding; skip popup fallback");
                return;
            }
            if (isMediaAnchor(anchor)) {
                diagnostic("[native-menu] media view detected; skip text popup fallback");
                return;
            }
            captureFromAnchor(anchor);
            if (root != null) prepareMenuRoot(root, popup, anchor, null);
        } catch (Throwable error) {
            diagnostic("popup inspection skipped kind=" + error.getClass().getSimpleName());
        }
    }

    /** Capture the visible text bubble from the actual dropdown anchor, if present. */
    private static void captureFromAnchor(View anchor) {
        captureFromView(anchor, "popup-anchor");
    }

    private static void captureFromView(View source, String via) {
        if (source == null) return;
        try {
            // In WeChat 8.0.80 the long-press callback can pass the message
            // widget itself. MMNeat7extView is not guaranteed to extend
            // android.widget.TextView, so do not search its children first.
            if (BUBBLE_CLASS.equals(source.getClass().getName())) {
                String directValue = readBubbleText(source);
                if (directValue != null && !directValue.trim().isEmpty()) {
                    String value = directValue.trim();
                    selectedNativeMessage = null;
                    selectedNativeKind = null;
                    selectedNativeAt = 0L;
                    selectedValue = value;
                    selectedAt = SystemClock.uptimeMillis();
                    diagnostic("message text cached via=" + via
                            + "-direct-bubble view=" + source.getClass().getName()
                            + " length=" + value.length());
                } else {
                    diagnostic(via + " capture miss: direct message view text unavailable"
                            + " view=" + source.getClass().getName());
                }
                return;
            }
            TextView candidate = findSelectedBubbleText(source);
            if (candidate == null) candidate = findBestTextInTree(source, new TextView[]{null}, new int[]{-1}, new int[]{0});
            if (candidate == null) {
                diagnostic(via + " capture miss: no message text view; root="
                        + source.getClass().getName());
                return;
            }
            CharSequence raw = candidate.getText();
            String value = raw == null ? "" : raw.toString().trim();
            if (value.isEmpty()) {
                diagnostic(via + " capture miss: selected TextView is empty; view="
                        + candidate.getClass().getName());
                return;
            }
            selectedValue = value;
            selectedAt = SystemClock.uptimeMillis();
            diagnostic("message text cached via=" + via
                    + " view=" + candidate.getClass().getName()
                    + " length=" + value.length());
        } catch (Throwable error) {
            android.util.Log.w(TAG, via + " capture skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /** Called from WindowManagerGlobal.addView with the actual PopupDecorView. */
    public static void prepareWindowRoot(View decorRoot) {
        if (decorRoot == null) return;
        try {
            diagnostic("Window root inspection reached root="
                    + decorRoot.getClass().getName()
                    + " children=" + (decorRoot instanceof ViewGroup
                            ? ((ViewGroup) decorRoot).getChildCount() : 0));
            // The WindowManager root has no reliable message identity. WCX binds
            // media at native Menu creation; text uses the anchored PopupWindow hook.
            // Never inject an unbound fallback item into an arbitrary popup.
            if (decorRoot.findViewWithTag(ITEM_TAG) == null) {
                diagnostic("Window root has no anchored share item; skip unbound fallback");
            }
        } catch (Throwable error) {
            diagnostic("window menu inspection skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /**
     * Resolve the native message from the exact popup anchor, following WCX's
     * message-tag -> storage-message binding instead of falling back to text.
     */
    private static Object resolveMediaMessageFromAnchor(View anchor) {
        if (anchor == null) return null;
        View current = anchor;
        for (int level = 0; current != null && level < 12; level++) {
            Object found = resolveNativeMessageObject(
                    current.getTag(), 0, new java.util.IdentityHashMap<>());
            if (isSupportedMediaMessage(found)) return found;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        // Video rows bind their f9 model before the popup is opened. Use that
        // captured model only when the actual popup anchor belongs to a video row.
        if (isMediaAnchor(anchor)) {
            Object captured = selectedNativeMessage;
            long age = selectedNativeAt == 0L ? Long.MAX_VALUE
                    : SystemClock.uptimeMillis() - selectedNativeAt;
            if (captured != null && age >= 0L && age <= 30000L
                    && isSupportedMediaMessage(captured)) {
                String kind = selectedNativeKind;
                if ((isVideoMessage(captured) && "video".equals(kind))
                        || (isImageMessage(captured) && "image".equals(kind))) {
                    return captured;
                }
            }
        }
        return null;
    }

    private static Object resolveNativeMessageObject(
            Object source, int depth, java.util.IdentityHashMap<Object, Boolean> seen) {
        if (source == null || depth > 3 || seen.put(source, Boolean.TRUE) != null) return null;
        String className = source.getClass().getName();
        if (className.startsWith("com.tencent.mm.storage.")
                && isSupportedMediaMessage(source)) return source;
        Class<?> current = source.getClass();
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    Object found = resolveNativeMessageObject(
                            field.get(source), depth + 1, seen);
                    if (found != null) return found;
                } catch (Throwable ignored) { }
            }
            for (Method method : current.getDeclaredMethods()) {
                if (java.lang.reflect.Modifier.isStatic(method.getModifiers())
                        || method.getParameterTypes().length != 0
                        || !method.getReturnType().getName().startsWith("com.tencent.mm.storage.")) {
                    continue;
                }
                try {
                    method.setAccessible(true);
                    Object value = method.invoke(source);
                    if (isSupportedMediaMessage(value)) return value;
                } catch (Throwable ignored) { }
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private static boolean isSupportedMediaMessage(Object message) {
        return isImageMessage(message) || isVideoMessage(message);
    }

    private static boolean isImageMessage(Object message) {
        return readNativeMessageType(message) == 3;
    }

    private static boolean isVideoMessage(Object message) {
        int type = readNativeMessageType(message);
        return type == 43 || type == 62;
    }

    private static int readNativeMessageType(Object message) {
        if (message == null) return -1;
        try {
            Method getter = message.getClass().getMethod("getType");
            Object value = getter.invoke(message);
            if (value instanceof Number) return ((Number) value).intValue();
        } catch (Throwable ignored) { }
        for (String name : new String[]{"field_type", "type"}) {
            for (Class<?> current = message.getClass();
                    current != null && current != Object.class;
                    current = current.getSuperclass()) {
                try {
                    Field field = current.getDeclaredField(name);
                    field.setAccessible(true);
                    Object value = field.get(message);
                    if (value instanceof Number) return ((Number) value).intValue();
                } catch (Throwable ignored) { }
            }
        }
        return -1;
    }

    private static boolean isMediaAnchor(View anchor) {
        View current = anchor;
        for (int level = 0; current != null && level < 12; level++) {
            String name = current.getClass().getName();
            if (name.contains("ChattingImgMvvmView")
                    || name.contains("ChattingVideoMvvmView")) return true;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static void prepareMenuRoot(
            View root, PopupWindow popup, View anchor, Object mediaMessage) {
        final Object boundMediaMessage = mediaMessage;
        View existingItem = root.findViewWithTag(ITEM_TAG);
        if (existingItem != null) {
            // A later WindowManager root probe has no anchor. Never let that
            // anchorless pass overwrite the media-bound popup click handler.
            if (mediaMessage == null && anchor == null) return;
            existingItem.setOnClickListener(v -> {
                try { if (popup != null) popup.dismiss(); } catch (Throwable ignored) { }
                if (boundMediaMessage != null) {
                    shareNativeMessage(root, boundMediaMessage);
                } else if (isMediaAnchor(anchor)) {
                    toast(root, "未能读取这条图片或视频消息，请重新长按媒体消息");
                } else {
                    shareSelected(root);
                }
            });
            return;
        }
        TextView favoriteLabel = findFavoriteLabel(root, new int[]{0});
        if (favoriteLabel == null) {
            diagnostic("menu tree inspected but 收藏 label absent root="
                    + root.getClass().getName()
                    + " candidates=" + describeNewMenuLabels(root));
            return;
        }
        diagnostic("favorite menu label matched view="
                + favoriteLabel.getClass().getName() + " id=" + favoriteLabel.getId());
        ViewGroup nativeItem = clickableAncestor(favoriteLabel);
        if (nativeItem == null || !(nativeItem.getParent() instanceof ViewGroup)) {
            diagnostic("收藏 label found but clickable row/container missing"
                    + " labelParent=" + (favoriteLabel.getParent() == null ? "null"
                            : favoriteLabel.getParent().getClass().getName()));
            return;
        }
        ViewGroup parent = (ViewGroup) nativeItem.getParent();
        android.util.Log.i(TAG, "native favorite item resolved item="
                + nativeItem.getClass().getName() + " parent=" + parent.getClass().getName()
                + " index=" + parent.indexOfChild(nativeItem)
                + " clickable=" + nativeItem.isClickable());

        LinearLayout item = new LinearLayout(root.getContext());
        item.setTag(ITEM_TAG);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setMinimumWidth(nativeItem.getMinimumWidth());
        item.setMinimumHeight(nativeItem.getMinimumHeight());
        copyPadding(nativeItem, item);
        Drawable background = nativeItem.getBackground();
        try {
            if (background != null && background.getConstantState() != null) {
                item.setBackground(background.getConstantState()
                        .newDrawable(root.getResources()).mutate());
            }
        } catch (Throwable ignored) { }
        item.setClickable(true);
        item.setFocusable(true);
        item.setEnabled(true);
        item.setContentDescription("分享到朋友圈");

        ImageView icon = new ImageView(root.getContext());
        icon.setImageResource(android.R.drawable.ic_menu_share);
        icon.setColorFilter(favoriteLabel.getCurrentTextColor());
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconSize = dp(root, 24);
        ImageView nativeIcon = findIcon(nativeItem, new int[]{0});
        LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(iconSize, iconSize);
        if (nativeIcon != null && nativeIcon.getLayoutParams() != null) {
            ViewGroup.LayoutParams lp = nativeIcon.getLayoutParams();
            if (lp.width > 0) iconParams.width = lp.width;
            if (lp.height > 0) iconParams.height = lp.height;
        }
        iconParams.gravity = Gravity.CENTER_HORIZONTAL;
        iconParams.bottomMargin = dp(root, 4);
        item.addView(icon, iconParams);

        TextView title = new TextView(root.getContext());
        title.setText("分享到朋友圈");
        title.setTextColor(favoriteLabel.getTextColors());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, favoriteLabel.getTextSize());
        title.setTypeface(favoriteLabel.getTypeface());
        title.setGravity(favoriteLabel.getGravity());
        title.setIncludeFontPadding(favoriteLabel.getIncludeFontPadding());
        title.setMaxLines(1);
        title.setMinHeight(favoriteLabel.getMinimumHeight());
        title.setMinWidth(favoriteLabel.getMinimumWidth());
        title.setPadding(favoriteLabel.getPaddingLeft(), favoriteLabel.getPaddingTop(),
                favoriteLabel.getPaddingRight(), favoriteLabel.getPaddingBottom());
        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.gravity = Gravity.CENTER_HORIZONTAL;
        item.addView(title, titleParams);

        item.setOnClickListener(v -> {
            try { if (popup != null) popup.dismiss(); }
            catch (Throwable ignored) { }
            if (boundMediaMessage != null) {
                shareNativeMessage(root, boundMediaMessage);
            } else if (isMediaAnchor(anchor)) {
                toast(root, "未能读取这条图片或视频消息，请重新长按媒体消息");
            } else {
                shareSelected(root);
            }
        });

        ViewGroup.LayoutParams original = nativeItem.getLayoutParams();
        ViewGroup.LayoutParams params;
        if (parent instanceof LinearLayout && original instanceof LinearLayout.LayoutParams) {
            params = new LinearLayout.LayoutParams((LinearLayout.LayoutParams) original);
        } else if (original != null) {
            params = new ViewGroup.LayoutParams(original);
        } else {
            params = new ViewGroup.LayoutParams(
                    nativeItem.getWidth() > 0 ? nativeItem.getWidth() : dp(root, 64),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (params.width == ViewGroup.LayoutParams.WRAP_CONTENT && nativeItem.getWidth() > 0) {
            params.width = nativeItem.getWidth();
        }
        int index = Math.max(0, parent.indexOfChild(nativeItem) + 1);
        parent.addView(item, Math.min(index, parent.getChildCount()), params);
        item.bringToFront();
        diagnostic("menu item inserted root=" + root.getClass().getName()
                + " parent=" + parent.getClass().getName());
    }

    /**
     * Logs only action labels inside the new WeChat context-menu container.
     * The scan is limited to gl5.z3 so chat content outside the menu is never read.
     */
    private static String describeNewMenuLabels(View root) {
        View menu = findMenuContainer(root, new int[]{0});
        if (menu == null) return "gl5.z3=absent";
        StringBuilder out = new StringBuilder("gl5.z3[");
        appendMenuLabels(menu, out, new int[]{0});
        return out.append("]").toString();
    }

    private static View findMenuContainer(View view, int[] visited) {
        if (view == null || visited[0]++ >= 120) return null;
        if ("gl5.z3".equals(view.getClass().getName())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findMenuContainer(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void appendMenuLabels(View view, StringBuilder out, int[] visited) {
        if (view == null || visited[0]++ >= 40) return;
        if (view instanceof TextView) {
            CharSequence label = ((TextView) view).getText();
            out.append(view.getClass().getSimpleName()).append("=")
                    .append(label == null ? "<null>" : label.toString().trim())
                    .append(";");
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                appendMenuLabels(group.getChildAt(i), out, visited);
            }
        }
    }

    private static TextView findFavoriteLabel(View view, int[] visited) {
        if (view == null || visited[0]++ >= 260) return null;
        if (view instanceof TextView) {
            CharSequence value = ((TextView) view).getText();
            if (value != null && "收藏".contentEquals(value.toString().trim())) {
                return (TextView) view;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findFavoriteLabel(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }


    /** Direct WCX-style dispatch from the exact native message bound to its menu item. */
    public static void shareNativeMessage(View root, Object nativeMessage) {
        if (root == null || nativeMessage == null) return;
        int type = -1;
        try {
            Method getter = nativeMessage.getClass().getMethod("getType");
            Object value = getter.invoke(nativeMessage);
            if (value instanceof Number) type = ((Number) value).intValue();
        } catch (Throwable ignored) { }
        if (type < 0) {
            for (String name : new String[]{"field_type", "type"}) {
                for (Class<?> c = nativeMessage.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    try {
                        Field field = c.getDeclaredField(name);
                        field.setAccessible(true);
                        Object value = field.get(nativeMessage);
                        if (value instanceof Number) { type = ((Number) value).intValue(); break; }
                    } catch (Throwable ignored) { }
                }
                if (type >= 0) break;
            }
        }
        if (type == 3) {
            shareSelectedImage(root, nativeMessage);
        } else if (type == 43 || type == 62) {
            shareSelectedVideo(root, nativeMessage);
        } else {
            diagnostic("[native-menu] unsupported message type=" + type);
            toast(root, "暂不支持此类消息转发到朋友圈");
        }
    }

    /** Resolve the pressed native image model using the same DexKit/VFS route as wcx. */
    private static void shareSelectedImage(View root, Object nativeMessage) {
        try {
            String path = ChatImagePathResolver.resolve(
                    root.getContext(), nativeMessage.getClass().getClassLoader(), nativeMessage);
            if (path == null || path.isEmpty()) {
                diagnostic("[image-share] native image resolver returned no readable file");
                toast(root, "图片原图尚未准备好，请先打开图片再长按分享");
                return;
            }
            java.io.File image = new java.io.File(path);
            if (!image.isFile() || image.length() <= 0L) {
                diagnostic("[image-share] resolved image file unavailable");
                toast(root, "图片文件暂不可用，请先打开图片再试");
                return;
            }
            Intent intent = new Intent();
            intent.setClassName("com.tencent.mm",
                    "com.tencent.mm.plugin.sns.ui.SnsUploadUI");
            intent.putStringArrayListExtra("sns_kemdia_path_list",
                    new java.util.ArrayList<>(java.util.Collections.singletonList(
                            image.getAbsolutePath())));
            Context context = root.getContext();
            Context launchContext = context;
            while (launchContext instanceof ContextWrapper
                    && !(launchContext instanceof Activity)) {
                Context next = ((ContextWrapper) launchContext).getBaseContext();
                if (next == launchContext) break;
                launchContext = next;
            }
            if (launchContext instanceof Activity) {
                ((Activity) launchContext).startActivity(intent);
            } else {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            diagnostic("[image-share] native Moments editor launch requested bytes="
                    + image.length());
        } catch (Throwable error) {
            diagnostic("[image-share] launch failed kind="
                    + error.getClass().getSimpleName());
            toast(root, "暂时无法打开微信朋友圈编辑页");
        }
    }

    /** Resolve the selected chat video through WeChat's native path API, then open its native Moments video editor. */
    private static void shareSelectedVideo(View root, Object nativeMessage) {
        try {
            ChatVideoPathResolver.ResolvedVideo video = ChatVideoPathResolver.resolve(
                    root.getContext(), nativeMessage.getClass().getClassLoader(), nativeMessage);
            if (video == null || video.path == null || video.path.isEmpty()) {
                diagnostic("[video-share] native video resolver returned no readable file");
                toast(root, "视频文件尚未准备好，请先播放完整视频再长按分享");
                return;
            }
            java.io.File source = new java.io.File(video.path);
            java.io.File thumb = new java.io.File(video.thumbPath);
            if (!source.isFile() || source.length() <= 0L
                    || !thumb.isFile() || thumb.length() <= 0L) {
                diagnostic("[video-share] resolved video or thumbnail unavailable");
                toast(root, "视频文件暂不可用，请先播放视频再试");
                return;
            }
            Intent intent = new Intent();
            intent.setClassName("com.tencent.mm",
                    "com.tencent.mm.plugin.sns.ui.SnsUploadUI");
            // WCX's verified Moments video editor contract: type 14 + sight path + thumb path.
            intent.putExtra("Ksnsupload_type", 14);
            intent.putExtra("KSightPath", source.getAbsolutePath());
            intent.putExtra("KSightThumbPath", thumb.getAbsolutePath());
            intent.putExtra("Kdescription", "");
            Context context = root.getContext();
            Context launchContext = context;
            while (launchContext instanceof ContextWrapper
                    && !(launchContext instanceof Activity)) {
                Context next = ((ContextWrapper) launchContext).getBaseContext();
                if (next == launchContext) break;
                launchContext = next;
            }
            if (launchContext instanceof Activity) {
                ((Activity) launchContext).startActivity(intent);
            } else {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            diagnostic("[video-share] native Moments video editor launch requested bytes="
                    + source.length());
        } catch (Throwable error) {
            diagnostic("[video-share] launch failed kind="
                    + error.getClass().getSimpleName());
            toast(root, "暂时无法打开微信朋友圈视频编辑页");
        }
    }

    /** Read the chosen bubble text only after the user taps our menu item. */
    private static void shareSelected(View root) {
        Object nativeMessage = selectedNativeMessage;
        long mediaAgeMs = selectedNativeAt == 0L
                ? -1L : SystemClock.uptimeMillis() - selectedNativeAt;
        if ("image".equals(selectedNativeKind) && nativeMessage != null
                && mediaAgeMs >= 0L && mediaAgeMs <= 30000L) {
            shareSelectedImage(root, nativeMessage);
            return;
        }
        if ("video".equals(selectedNativeKind) && nativeMessage != null
                && mediaAgeMs >= 0L && mediaAgeMs <= 30000L) {
            shareSelectedVideo(root, nativeMessage);
            return;
        }
        String text = selectedValue;
        long ageMs = selectedAt == 0L ? -1L : SystemClock.uptimeMillis() - selectedAt;
        if (text == null || text.trim().isEmpty() || ageMs < 0L || ageMs > 30000L) {
            diagnostic("share click rejected: cached=" + (text != null && !text.trim().isEmpty())
                    + " ageMs=" + ageMs + " reason="
                    + (text == null || text.trim().isEmpty() ? "empty" : "expired"));
            toast(root, "请重新长按一条文字消息");
            return;
        }
        diagnostic("share click accepted: textLength=" + text.length() + " ageMs=" + ageMs);
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setComponent(new ComponentName("com.tencent.mm",
                    "com.tencent.mm.ui.tools.ShareToTimeLineUI"));
            // WeChat's Moments receiver expects image/* even for a text-only post.
            // Kdescription carries the caption; Ksnsupload_empty_img marks the
            // intentional no-image case. Keep EXTRA_TEXT for compatibility.
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_TEXT, text);
            intent.putExtra("Kdescription", text);
            intent.putExtra("Ksnsupload_empty_img", true);
            Context context = root.getContext();
            Context launchContext = context;
            while (launchContext instanceof ContextWrapper
                    && !(launchContext instanceof Activity)) {
                Context next = ((ContextWrapper) launchContext).getBaseContext();
                if (next == launchContext) break;
                launchContext = next;
            }
            if (launchContext instanceof Activity) {
                ((Activity) launchContext).startActivity(intent);
            } else {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            android.util.Log.i(TAG, "native Moments composer launch requested textLength="
                    + text.length());
        } catch (Throwable error) {
            android.util.Log.w(TAG, "native Moments composer launch failed kind="
                    + error.getClass().getSimpleName());
            toast(root, "暂时无法打开微信朋友圈编辑页");
        }
    }

    /** Reads the message widget directly, including WeChat's custom non-TextView widget. */
    private static String readBubbleText(View source) {
        if (source instanceof TextView) {
            CharSequence value = ((TextView) source).getText();
            return value == null ? "" : value.toString();
        }

        // MMNeat7extView in this WeChat build is not a TextView and exposes no
        // getText() method. Ask Android's accessibility representation first.
        try {
            AccessibilityNodeInfo node = source.createAccessibilityNodeInfo();
            if (node != null) {
                CharSequence value = node.getText();
                if (value != null && !value.toString().trim().isEmpty()) {
                    String result = value.toString();
                    diagnostic("direct bubble text read via=accessibility length=" + result.length());
                    return result;
                }
                CharSequence description = node.getContentDescription();
                if (description != null && !description.toString().trim().isEmpty()) {
                    String result = description.toString();
                    diagnostic("direct bubble text read via=accessibility-description length=" + result.length());
                    return result;
                }
            }
        } catch (Throwable error) {
            diagnostic("direct bubble accessibility read failed kind="
                    + error.getClass().getSimpleName());
        }

        // Try only conventional, zero-argument text accessors. Do not invoke
        // arbitrary methods on WeChat's view object.
        String[] getterNames = {"getText", "getTextContent", "getPlainText",
                "getTextString", "getContentText", "getSpannableText"};
        Class<?> type = source.getClass();
        while (type != null && type != Object.class) {
            for (String getterName : getterNames) {
                try {
                    java.lang.reflect.Method method = type.getDeclaredMethod(getterName);
                    if (method.getParameterTypes().length != 0) continue;
                    Class<?> resultType = method.getReturnType();
                    if (!CharSequence.class.isAssignableFrom(resultType)
                            && resultType != String.class) continue;
                    method.setAccessible(true);
                    Object value = method.invoke(source);
                    if (value != null && !value.toString().trim().isEmpty()) {
                        String result = value.toString();
                        diagnostic("direct bubble text read via=method:" + getterName
                                + " length=" + result.length());
                        return result;
                    }
                } catch (NoSuchMethodException ignored) {
                } catch (Throwable error) {
                    diagnostic("direct bubble getter failed name=" + getterName
                            + " kind=" + error.getClass().getSimpleName());
                }
            }

            // Some WeChat custom text widgets keep their rendered source in a
            // CharSequence/String field instead of exposing a getter.
            try {
                for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                    Class<?> fieldType = field.getType();
                    if (!CharSequence.class.isAssignableFrom(fieldType)
                            && fieldType != String.class) continue;
                    try {
                        field.setAccessible(true);
                        Object value = field.get(source);
                        if (value != null && !value.toString().trim().isEmpty()) {
                            String result = value.toString();
                            diagnostic("direct bubble text read via=field:"
                                    + type.getSimpleName() + "." + field.getName()
                                    + " length=" + result.length());
                            return result;
                        }
                    } catch (Throwable ignored) { }
                }
            } catch (Throwable ignored) { }
            type = type.getSuperclass();
        }

        diagnostic("direct bubble text unavailable view=" + source.getClass().getName()
                + " accessibility=empty; inspect custom widget internals required");
        return "";
    }

    private static TextView findSelectedBubbleText(View target) {
        View current = target;
        for (int level = 0; current != null && level < 5; level++) {
            TextView found = findBubbleInTree(current, new int[]{0});
            if (found != null) return found;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    /**
     * Fallback for WeChat builds where the pressed row/anchor is not itself the
     * MMNeat7extView. Prefer the longest visible non-menu TextView in that row.
     */
    private static TextView findBestTextInTree(View view, TextView[] best, int[] bestScore, int[] visited) {
        if (view == null || visited[0]++ > 500) return best[0];
        if (view instanceof TextView && view.getVisibility() == View.VISIBLE) {
            TextView textView = (TextView) view;
            CharSequence raw = textView.getText();
            String value = raw == null ? "" : raw.toString().trim();
            if (isEligibleMessageText(value)) {
                int score = value.length();
                String className = view.getClass().getName();
                if (className.contains("Neat") || className.contains("Chatting")) score += 1000;
                if (score > bestScore[0] || best[0] == null) {
                    best[0] = textView;
                    bestScore[0] = score;
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                findBestTextInTree(group.getChildAt(i), best, bestScore, visited);
            }
        }
        return best[0];
    }

    private static boolean isEligibleMessageText(String value) {
        if (value == null || value.isEmpty()) return false;
        switch (value) {
            case "复制": case "转发": case "收藏": case "删除": case "多选":
            case "引用": case "提醒": case "连续朗读": case "翻译": case "搜一搜":
            case "分享到朋友圈": case "撤回": case "编辑":
                return false;
            default:
                return value.length() >= 2;
        }
    }

    private static TextView findBubbleInTree(View view, int[] visited) {
        if (view == null || visited[0]++ >= 120) return null;
        if (view instanceof TextView && BUBBLE_CLASS.equals(view.getClass().getName())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findBubbleInTree(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean insideChatItem(View view) {
        View current = view;
        for (int i = 0; current != null && i < 10; i++) {
            String name = current.getClass().getName();
            if (name.startsWith("com.tencent.mm.ui.chatting.viewitems.")) return true;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static TextView findLabel(View view, String label, int[] visited) {
        if (view == null || visited[0]++ >= 120) return null;
        if (view instanceof TextView && label.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findLabel(group.getChildAt(i), label, visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ViewGroup clickableAncestor(View view) {
        View current = view;
        for (int i = 0; current != null && i < 5; i++) {
            if (current instanceof ViewGroup && current.isClickable()) {
                return (ViewGroup) current;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private static ImageView findIcon(View view, int[] visited) {
        if (view == null || visited[0]++ >= 60) return null;
        if (view instanceof ImageView && ((ImageView) view).getDrawable() != null) {
            return (ImageView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView found = findIcon(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void copyPadding(View from, View to) {
        to.setPadding(from.getPaddingLeft(), from.getPaddingTop(),
                from.getPaddingRight(), from.getPaddingBottom());
    }

    private static int dp(View view, float value) {
        return (int) (view.getResources().getDisplayMetrics().density * value + 0.5f);
    }

    private static void toast(View root, String message) {
        try { Toast.makeText(root.getContext(), message, Toast.LENGTH_SHORT).show(); }
        catch (Throwable ignored) { }
    }

    /** Keeps the inserted item the same measured width as the native template. */
    private static final class MatchedWidthItem extends LinearLayout {
        private final View template;
        private final LinearLayout row;
        MatchedWidthItem(View template, LinearLayout row) {
            super(template.getContext());
            this.template = template;
            this.row = row;
        }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            ViewGroup.LayoutParams own = getLayoutParams();
            if (row.getOrientation() == LinearLayout.HORIZONTAL
                    && template.getParent() == row
                    && own instanceof LinearLayout.LayoutParams
                    && own.width == ViewGroup.LayoutParams.WRAP_CONTENT
                    && ((LinearLayout.LayoutParams) own).weight == 0f
                    && View.MeasureSpec.getMode(widthSpec) != View.MeasureSpec.EXACTLY) {
                int width = template.getMeasuredWidth();
                if (width > 0) {
                    if (View.MeasureSpec.getMode(widthSpec) == View.MeasureSpec.AT_MOST) {
                        width = Math.min(width, View.MeasureSpec.getSize(widthSpec));
                    }
                    if (width > 0) widthSpec = View.MeasureSpec.makeMeasureSpec(
                            width, View.MeasureSpec.EXACTLY);
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }
}
