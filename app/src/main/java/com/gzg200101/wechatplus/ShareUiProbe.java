package com.gzg200101.wechatplus;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.util.Log;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Development-only, read-only probe for locating WeChat chat/favorites share UI.
 * It records View class/resource structure only; never reads message text,
 * contact names, media, or other user content, and never intercepts user actions.
 */
public final class ShareUiProbe {
    private static final String TAG = "WeChatShareProbe";
    // Breadth-first traversal prevents a large home-page list from consuming the
    // entire scan budget before sibling chat/page containers can be inspected.
    private static final int MAX_NODES = 1200;
    private static final int MAX_REPORTED_NODES = 90;
    private static final int MAX_CHANGES_PER_WINDOW = 20;
    private static final Map<View, String> LAST_SIGNATURE =
            Collections.synchronizedMap(new WeakHashMap<View, String>());
    private static final Map<View, Integer> CHANGE_COUNTS =
            Collections.synchronizedMap(new WeakHashMap<View, Integer>());
    private static final Map<View, Boolean> ATTACHED_ROOTS =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Boolean> EDITOR_WATCHERS =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Boolean> EDITOR_CHANGE_REPORTED =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Boolean> GRID_WATCHERS =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, String> LAST_GRID_SIGNATURE =
            Collections.synchronizedMap(new WeakHashMap<View, String>());
    private static final Map<View, String> ADAPTER_SIGNATURES =
            Collections.synchronizedMap(new WeakHashMap<View, String>());
    private static final Map<Activity, String> LAST_INTENT_SIGNATURE =
            Collections.synchronizedMap(new WeakHashMap<Activity, String>());

    public interface Logger {
        void log(String message);
    }

    private static final class PendingView {
        final View view;
        final int depth;
        final String path;

        PendingView(View view, int depth, String path) {
            this.view = view;
            this.depth = depth;
            this.path = path;
        }
    }

    private ShareUiProbe() {}

    public static void install(Application application) {
        install(application, null);
    }

    public static void install(Application application, Logger logger) {
        if (application == null) return;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity activity, Bundle state) {
                traceActivity(activity, "created", logger);
                inspectTargetIntent(activity, "created", logger);
            }

            @Override public void onActivityStarted(Activity activity) {
                traceActivity(activity, "started", logger);
            }

            @Override public void onActivityResumed(Activity activity) {
                try {
                    traceActivity(activity, "resumed", logger);
                    inspectTargetIntent(activity, "resumed", logger);
                    String name = activity.getClass().getName();
                    info(logger, "[ShareProbe] resumed Activity=" + name);
                    String lower = name.toLowerCase(java.util.Locale.ROOT);
                    boolean targetActivity = name.equals("com.tencent.mm.ui.LauncherUI")
                            || lower.contains("chat") || lower.contains("favorite")
                            || lower.contains("fav") || lower.contains("collect")
                            || lower.contains("sns")
                            // WeChat's native forward recipient picker commonly uses
                            // SelectConversationUI / transmit-related Activity names.
                            // Include these screens so their decor trees are inspected
                            // after the user chooses the native "Forward" action.
                            || lower.contains("selectconversation")
                            || lower.contains("conversation")
                            || lower.contains("transmit")
                            || lower.contains("forward")
                            || lower.contains("share")
                            || lower.contains("contact");
                    if (!targetActivity) return;
                    if (activity.getWindow() == null) return;
                    final View decor = activity.getWindow().getDecorView();
                    if (decor == null) return;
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

            @Override public void onActivityPaused(Activity activity) {
                traceActivity(activity, "paused", logger);
            }
            @Override public void onActivityStopped(Activity activity) {
                traceActivity(activity, "stopped", logger);
            }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
            @Override public void onActivityDestroyed(Activity activity) {
                traceActivity(activity, "destroyed", logger);
            }
        });
        info(logger, "[ShareProbe] read-only probe installed");
    }

    /**
     * Broad, privacy-preserving Activity lifecycle trace. Intent values and URI paths
     * are never logged; candidate media/editor pages include only metadata key names
     * and value shapes so the actual picker/editor route can be identified.
     */
    private static void traceActivity(Activity activity, String stage, Logger logger) {
        if (activity == null) return;
        try {
            String name = activity.getClass().getName();
            StringBuilder out = new StringBuilder("[ActivityTrace] stage=")
                    .append(stage).append(" activity=").append(name);
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            if (lower.contains("video") || lower.contains("record")
                    || lower.contains("gallery") || lower.contains("album")
                    || lower.contains("media") || lower.contains("editor")
                    || lower.contains("sns") || lower.contains("picker")) {
                android.content.Intent intent = activity.getIntent();
                if (intent == null) {
                    out.append(" intent=null");
                } else {
                    out.append(" action=").append(intent.getAction())
                            .append(" type=").append(intent.getType())
                            .append(" flags=0x").append(Integer.toHexString(intent.getFlags()))
                            .append(" data=").append(describeUri(intent.getData()));
                    java.util.Set<String> categories = intent.getCategories();
                    out.append(" categories=").append(categories == null ? "[]" : categories);
                    Bundle extras = intent.getExtras();
                    java.util.ArrayList<String> shapes = new java.util.ArrayList<>();
                    if (extras != null) {
                        for (String key : extras.keySet()) {
                            Object value;
                            try { value = extras.get(key); }
                            catch (Throwable ignored) { value = null; }
                            shapes.add(key + ":" + describeValueShape(value));
                        }
                        java.util.Collections.sort(shapes);
                    }
                    out.append(" extras=").append(shapes);
                    android.content.ClipData clip = intent.getClipData();
                    out.append(" clipItems=").append(clip == null ? 0 : clip.getItemCount());
                    if (clip != null) {
                        for (int i = 0; i < clip.getItemCount() && i < 6; i++) {
                            android.content.ClipData.Item item = clip.getItemAt(i);
                            out.append(" clip[").append(i).append("]=")
                                    .append(item == null ? "null" : describeUri(item.getUri()));
                        }
                    }
                }
            }
            info(logger, out.toString());
        } catch (Throwable error) {
            warn(logger, "[ActivityTrace] inspection failed stage=" + stage, error);
        }
    }

    /**
     * Development-only Intent metadata probe for the real WeChat video editor.
     * Logs extra names and value types only; never logs captions, paths, URI paths,
     * byte contents, media bytes, or arbitrary extra values.
     */
    private static void inspectTargetIntent(Activity activity, String stage, Logger logger) {
        if (activity == null || !"com.tencent.mm.plugin.recordvideo.activity.MMRecordUI"
                .equals(activity.getClass().getName())) return;
        try {
            android.content.Intent intent = activity.getIntent();
            if (intent == null) {
                info(logger, "[RecordIntent] stage=" + stage + " intent=null");
                return;
            }
            StringBuilder out = new StringBuilder("[RecordIntent] stage=").append(stage)
                    .append(" activity=").append(activity.getClass().getName())
                    .append(" action=").append(intent.getAction())
                    .append(" type=").append(intent.getType())
                    .append(" flags=0x").append(Integer.toHexString(intent.getFlags()));
            out.append(" data=").append(describeUri(intent.getData()));
            java.util.Set<String> categories = intent.getCategories();
            out.append(" categories=").append(categories == null ? "[]" : categories);
            android.content.ClipData clip = intent.getClipData();
            if (clip == null) {
                out.append(" clip=null");
            } else {
                out.append(" clipItems=").append(clip.getItemCount());
                for (int i = 0; i < clip.getItemCount() && i < 8; i++) {
                    android.content.ClipData.Item item = clip.getItemAt(i);
                    out.append(" clip[").append(i).append("]=")
                            .append(item == null ? "null" : describeUri(item.getUri()))
                            .append(":text=").append(item != null && item.getText() != null)
                            .append(":intent=").append(item != null && item.getIntent() != null);
                }
            }
            Bundle extras = intent.getExtras();
            java.util.ArrayList<String> extraShape = new java.util.ArrayList<>();
            if (extras != null) {
                for (String key : extras.keySet()) {
                    Object value;
                    try { value = extras.get(key); }
                    catch (Throwable error) { value = null; }
                    extraShape.add(key + ":" + describeValueShape(value));
                }
                java.util.Collections.sort(extraShape);
            }
            out.append(" extras=").append(extraShape);
            String signature = out.toString().replace("stage=created", "")
                    .replace("stage=resumed", "");
            String previous = LAST_INTENT_SIGNATURE.put(activity, signature);
            if (!signature.equals(previous)) info(logger, out.toString());
        } catch (Throwable error) {
            warn(logger, "[RecordIntent] metadata inspection failed", error);
        }
    }

    private static String describeUri(android.net.Uri uri) {
        if (uri == null) return "null";
        return "scheme=" + uri.getScheme() + ",authority=" + uri.getAuthority();
    }

    private static String describeValueShape(Object value) {
        if (value == null) return "null";
        if (value instanceof Bundle) {
            Bundle nested = (Bundle) value;
            return "Bundle(keys=" + nested.keySet() + ")";
        }
        if (value instanceof String || value instanceof CharSequence) {
            return value.getClass().getSimpleName() + "(length=" + value.toString().length() + ")";
        }
        if (value instanceof byte[]) return "byte[](length=" + ((byte[]) value).length + ")";
        if (value instanceof int[]) return "int[](length=" + ((int[]) value).length + ")";
        if (value instanceof long[]) return "long[](length=" + ((long[]) value).length + ")";
        if (value instanceof android.os.Parcelable) {
            String className = value.getClass().getName();
            if (className.endsWith(".RecordConfigProvider")) {
                return className + describeClassSchema(value.getClass()) + describeRecordConfigValues(value);
            }
            return className;
        }
        if (value instanceof java.io.Serializable) return value.getClass().getName();
        return value.getClass().getName();
    }

    /**
     * Read-only schema inspection for WeChat's RecordConfigProvider.
     * Only declared member names, types and modifiers are logged; no field
     * values, paths, captions, identifiers, or media content are accessed.
     */
    /**
     * Runtime value shapes only; never emits field contents or media paths.
     */
    private static String describeRecordConfigValues(Object instance) {
        StringBuilder out = new StringBuilder("{fieldShapes=[");
        int count = 0;
        Class<?> current = instance.getClass();
        while (current != null && current != Object.class && count < 60) {
            java.lang.reflect.Field[] fields;
            try { fields = current.getDeclaredFields(); }
            catch (Throwable ignored) { fields = new java.lang.reflect.Field[0]; }
            for (java.lang.reflect.Field field : fields) {
                if (count >= 60) break;
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                if (count > 0) out.append(',');
                out.append(field.getName()).append('=');
                try {
                    field.setAccessible(true);
                    Object v = field.get(instance);
                    if (v == null) out.append("null");
                    else if (v instanceof String || v instanceof CharSequence)
                        out.append("String(length=").append(v.toString().length()).append(')');
                    else if (v instanceof Bundle)
                        out.append("Bundle(keys=").append(((Bundle) v).keySet()).append(')');
                    else if (v instanceof java.util.Collection)
                        out.append(v.getClass().getSimpleName()).append("(size=").append(((java.util.Collection<?>) v).size()).append(')');
                    else if (v instanceof java.util.Map)
                        out.append(v.getClass().getSimpleName()).append("(size=").append(((java.util.Map<?, ?>) v).size()).append(')');
                    else if (v.getClass().isArray())
                        out.append(v.getClass().getComponentType().getSimpleName()).append("[](length=").append(java.lang.reflect.Array.getLength(v)).append(')');
                    else out.append(v.getClass().getSimpleName());
                    out.append(describeNestedValueStructure(v));
                } catch (Throwable error) {
                    out.append("unavailable:").append(error.getClass().getSimpleName());
                }
                count++;
            }
            current = current.getSuperclass();
        }
        return out.append("]}").toString();
    }
    /**
     * Bounded, content-blind inspection of nested config values. Only runtime
     * class names, declared field signatures, and collection element type shapes
     * are emitted; String contents, map keys, paths, IDs and media data are omitted.
     */
    private static String describeNestedValueStructure(Object value) {
        if (value == null || value instanceof String || value instanceof CharSequence
                || value instanceof Number || value instanceof Boolean || value instanceof Character) return "";
        StringBuilder out = new StringBuilder("{shape=");
        try {
            if (value instanceof Bundle) {
                Bundle bundle = (Bundle) value;
                out.append("BundleValues[");
                int n = 0;
                for (String key : bundle.keySet()) {
                    if (n >= 12) break;
                    if (n > 0) out.append(',');
                    Object item;
                    try { item = bundle.get(key); } catch (Throwable ignored) { item = null; }
                    out.append(key).append('=').append(runtimeTypeShape(item))
                            .append(describeNestedValueStructure(item));
                    n++;
                }
                return out.append("]}").toString();
            }
            if (value instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) value;
                out.append("MapEntries[");
                int n = 0;
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (n >= 6) break;
                    if (n > 0) out.append(',');
                    out.append("key:").append(runtimeTypeShape(entry.getKey()))
                            .append(",value:").append(runtimeTypeShape(entry.getValue()))
                            .append(describeNestedValueStructure(entry.getValue()));
                    n++;
                }
                return out.append("]}").toString();
            }
            if (value instanceof java.util.Collection) {
                java.util.Collection<?> collection = (java.util.Collection<?>) value;
                out.append("CollectionItems[");
                int n = 0;
                for (Object item : collection) {
                    if (n >= 6) break;
                    if (n > 0) out.append(',');
                    out.append(runtimeTypeShape(item))
                            .append(describeNestedValueStructure(item));
                    n++;
                }
                return out.append("]}").toString();
            }
            Class<?> type = value.getClass();
            if (type.isArray()) {
                out.append("ArrayItems[");
                int limit = Math.min(java.lang.reflect.Array.getLength(value), 6);
                for (int i = 0; i < limit; i++) {
                    if (i > 0) out.append(',');
                    out.append(runtimeTypeShape(java.lang.reflect.Array.get(value, i)));
                }
                return out.append("]}").toString();
            }
            out.append(type.getSimpleName()).append("Fields[");
            int count = 0;
            Class<?> current = type;
            while (current != null && current != Object.class && count < 24) {
                java.lang.reflect.Field[] fields;
                try { fields = current.getDeclaredFields(); }
                catch (Throwable ignored) { fields = new java.lang.reflect.Field[0]; }
                for (java.lang.reflect.Field field : fields) {
                    if (count >= 24) break;
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    if (count > 0) out.append(',');
                    out.append(field.getType().getSimpleName()).append(' ').append(field.getName());
                    count++;
                }
                current = current.getSuperclass();
            }
            return out.append("]}").toString();
        } catch (Throwable error) {
            return "{shapeUnavailable:" + error.getClass().getSimpleName() + "}";
        }
    }

    private static String runtimeTypeShape(Object value) {
        if (value == null) return "null";
        if (value instanceof String || value instanceof CharSequence) {
            String v = value.toString();
            boolean contentUri = v.startsWith("content://");
            boolean fileUri = v.startsWith("file://");
            boolean absolutePath = v.startsWith("/");
            boolean hasSlash = v.indexOf('/') >= 0;
            boolean hasDot = v.lastIndexOf('.') > v.lastIndexOf('/');
            return "String(length=" + v.length() + ",contentUri=" + contentUri
                    + ",fileUri=" + fileUri + ",absolutePath=" + absolutePath
                    + ",hasSlash=" + hasSlash + ",hasExtensionLikeSuffix=" + hasDot + ")";
        }
        if (value instanceof Number || value instanceof Boolean || value instanceof Character)
            return value.getClass().getSimpleName();
        if (value instanceof Bundle) return "Bundle";
        if (value instanceof Map) return value.getClass().getSimpleName() + "(size=" + ((Map<?, ?>) value).size() + ")";
        if (value instanceof java.util.Collection)
            return value.getClass().getSimpleName() + "(size=" + ((java.util.Collection<?>) value).size() + ")";
        return value.getClass().getName();
    }

    private static String describeClassSchema(Class<?> target) {
        if (target == null) return "";
        StringBuilder out = new StringBuilder("{schema=");
        int fieldCount = 0;
        int methodCount = 0;
        Class<?> current = target;
        while (current != null && current != Object.class && fieldCount < 60) {
            if (fieldCount > 0) out.append(';');
            out.append(current.getSimpleName()).append("[");
            java.lang.reflect.Field[] fields;
            try { fields = current.getDeclaredFields(); }
            catch (Throwable ignored) { fields = new java.lang.reflect.Field[0]; }
            for (java.lang.reflect.Field field : fields) {
                if (fieldCount >= 60) break;
                if (fieldCount > 0 && !out.toString().endsWith("[")) out.append(',');
                out.append(java.lang.reflect.Modifier.toString(field.getModifiers()))
                        .append(' ').append(field.getType().getSimpleName())
                        .append(' ').append(field.getName());
                fieldCount++;
            }
            out.append(']');
            current = current.getSuperclass();
        }
        out.append(",methods=[");
        try {
            java.lang.reflect.Method[] methods = target.getDeclaredMethods();
            java.util.Arrays.sort(methods, new java.util.Comparator<java.lang.reflect.Method>() {
                @Override public int compare(java.lang.reflect.Method a, java.lang.reflect.Method b) {
                    return a.getName().compareTo(b.getName());
                }
            });
            for (java.lang.reflect.Method method : methods) {
                if (methodCount >= 50) break;
                if (methodCount > 0) out.append(',');
                out.append(method.getName()).append('(');
                Class<?>[] params = method.getParameterTypes();
                for (int i = 0; i < params.length; i++) {
                    if (i > 0) out.append('|');
                    out.append(params[i].getSimpleName());
                }
                out.append("):").append(method.getReturnType().getSimpleName());
                methodCount++;
            }
        } catch (Throwable ignored) { }
        out.append("]}");
        return out.toString();
    }

    private static void inspect(Activity activity, View decor, Logger logger) {
        try {
            ArrayDeque<PendingView> queue = new ArrayDeque<>();
            queue.add(new PendingView(decor, 0, "0"));
            StringBuilder signature = new StringBuilder();
            StringBuilder candidates = new StringBuilder();
            int visited = 0;
            int reported = 0;

            while (!queue.isEmpty() && visited < MAX_NODES) {
                PendingView item = queue.removeFirst();
                View view = item.view;
                if (view == null) continue;
                visited++;

                String className = view.getClass().getName();
                String resourceName = resourceName(activity, view.getId());
                // ChattingListView is a WeChat-specific list widget and may not
                // inherit from Android ListView or RecyclerView. Inspect it explicitly.
                if (className.contains("RecyclerView")
                        || className.contains("ChattingListView")
                        || view instanceof android.widget.ListView) {
                    String adapterInfo = inspectAdapter(view);
                    if (!adapterInfo.isEmpty()) {
                        String previousAdapter = ADAPTER_SIGNATURES.put(view, adapterInfo);
                        if (!adapterInfo.equals(previousAdapter)) {
                            info(logger, "[ShareProbe] list-adapter Activity="
                                    + activity.getClass().getName()
                                    + " view=" + className + "#" + resourceName
                                    + " " + adapterInfo);
                        }
                        signature.append(":adapter=").append(adapterInfo);
                    }
                }
                signature.append(className).append('#').append(resourceName)
                        .append(':').append(view.getVisibility());
                if ("rjo".equals(resourceName)
                        && className.equals("com.tencent.mm.plugin.sns.ui.widget.SnsUploadV2EditText")) {
                    signature.append(":focused=").append(view.isFocused())
                            .append(":enabled=").append(view.isEnabled())
                            .append(":focusable=").append(view.isFocusable())
                            .append(":touchFocusable=").append(view.isFocusableInTouchMode())
                            .append(":size=").append(view.getWidth()).append('x').append(view.getHeight());
                    attachEditorWatcher(view, logger);
                } else if (className.equals("com.tencent.mm.ui.widget.button.WeButton")) {
                    signature.append(":enabled=").append(view.isEnabled())
                            .append(":focused=").append(view.isFocused());
                } else if (className.equals("com.tencent.mm.plugin.sns.ui.previewimageview.DynamicGridView")) {
                    signature.append(":enabled=").append(view.isEnabled())
                            .append(":size=").append(view.getWidth()).append('x').append(view.getHeight());
                    if (view instanceof ViewGroup) {
                        signature.append(":children=").append(((ViewGroup) view).getChildCount());
                    }
                    attachMomentsGridObserver(view, logger);
                }
                signature.append(';');

                if (isInteresting(className, resourceName, view)
                        && reported < MAX_REPORTED_NODES) {
                    if (candidates.length() > 0) candidates.append('|');
                    candidates.append(className);
                    if (!resourceName.isEmpty()) candidates.append('#').append(resourceName);
                    if (view.isClickable()) candidates.append("[C]");
                    if (view.isLongClickable()) candidates.append("[L]");
                    if (view.getVisibility() != View.VISIBLE) candidates.append("[hidden]");
                    candidates.append("@d").append(item.depth);
                    reported++;
                }

                if (view instanceof ViewGroup && item.depth < 24) {
                    ViewGroup group = (ViewGroup) view;
                    int children = group.getChildCount();
                    for (int i = 0; i < children; i++) {
                        View child = group.getChildAt(i);
                        if (child != null) queue.addLast(new PendingView(child, item.depth + 1, item.path + "." + i));
                    }
                }
            }

            String currentSignature = signature.toString();
            String previous = LAST_SIGNATURE.put(decor, currentSignature);
            if (currentSignature.equals(previous)) return;
            Integer oldCount = CHANGE_COUNTS.get(decor);
            int changes = oldCount == null ? 0 : oldCount.intValue();
            if (changes >= MAX_CHANGES_PER_WINDOW) return;
            CHANGE_COUNTS.put(decor, Integer.valueOf(changes + 1));

            info(logger, "[ShareProbe] view-tree change #" + (changes + 1)
                    + " Activity=" + activity.getClass().getName()
                    + " scanned=" + visited
                    + " truncated=" + (!queue.isEmpty())
                    + " candidates=" + candidates);
        } catch (Throwable error) {
            warn(logger, "[ShareProbe] view scan failed", error);
        }
    }

    /**
     * Read-only adapter inspection for WeChat list widgets. It emits class and
     * method signatures only; no rows, messages, contacts, IDs, or media are read.
     */
    private static String inspectAdapter(View list) {
        try {
            Method getter = null;
            Class<?> type = list.getClass();
            for (int depth = 0; type != null && depth < 8 && getter == null; depth++) {
                try { getter = type.getDeclaredMethod("getAdapter"); }
                catch (NoSuchMethodException ignored) { type = type.getSuperclass(); }
            }
            if (getter == null) {
                try { getter = list.getClass().getMethod("getAdapter"); }
                catch (NoSuchMethodException ignored) { return "adapterGetter=missing"; }
            }
            getter.setAccessible(true);
            Object adapter = getter.invoke(list);
            if (adapter == null) return "adapter=null";
            StringBuilder out = new StringBuilder("adapter=")
                    .append(adapter.getClass().getName());
            Class<?> current = adapter.getClass();
            int classDepth = 0;
            int methodCount = 0;
            while (current != null && current != Object.class
                    && classDepth++ < 5 && methodCount < 28) {
                out.append(" parent[").append(classDepth - 1).append("]=")
                        .append(current.getName()).append("{");
                Method[] methods = current.getDeclaredMethods();
                int emitted = 0;
                for (Method method : methods) {
                    if (methodCount >= 28 || emitted >= 12) break;
                    out.append(method.getName()).append("(");
                    Class<?>[] params = method.getParameterTypes();
                    for (int i = 0; i < params.length; i++) {
                        if (i > 0) out.append(",");
                        out.append(params[i].getSimpleName());
                    }
                    out.append("):").append(method.getReturnType().getSimpleName());
                    int modifiers = method.getModifiers();
                    if (Modifier.isAbstract(modifiers)) out.append("[abstract]");
                    if (Modifier.isStatic(modifiers)) out.append("[static]");
                    out.append(";");
                    emitted++;
                    methodCount++;
                }
                out.append("}");
                current = current.getSuperclass();
            }
            return out.toString();
        } catch (Throwable error) {
            return "adapterInspectError=" + error.getClass().getSimpleName();
        }
    }

    /**
     * Attach a one-time, content-blind watcher to the known Moments editor.
     * It reports only that an edit occurred; no text, length, or content is read.
     */
    private static void attachEditorWatcher(View view, Logger logger) {
        if (!(view instanceof EditText) || EDITOR_WATCHERS.put(view, Boolean.TRUE) != null) return;
        try {
            ((EditText) view).addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable editable) {
                    if (EDITOR_CHANGE_REPORTED.put(view, Boolean.TRUE) == null) {
                        info(logger, "[ShareProbe] Moments editor text-change observed (content omitted)");
                    }
                }
            });
            info(logger, "[ShareProbe] Moments editor watcher attached");
        } catch (Throwable error) {
            EDITOR_WATCHERS.remove(view);
            warn(logger, "[ShareProbe] Moments editor watcher attach failed", error);
        }
    }

    /**
     * Observe only the known Moments image-preview container. Reports structural
     * changes (dimensions, child classes, visibility) without reading pixels,
     * image URIs, filenames, captions, or any media content.
     */
    private static void attachMomentsGridObserver(View view, Logger logger) {
        if (!(view instanceof ViewGroup) || GRID_WATCHERS.put(view, Boolean.TRUE) != null) return;
        try {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (observer == null || !observer.isAlive()) {
                GRID_WATCHERS.remove(view);
                return;
            }
            observer.addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() {
                    try {
                        ViewGroup group = (ViewGroup) view;
                        StringBuilder state = new StringBuilder();
                        state.append("size=").append(view.getWidth()).append('x').append(view.getHeight())
                                .append(",children=").append(group.getChildCount());
                        int limit = Math.min(group.getChildCount(), 12);
                        for (int i = 0; i < limit; i++) {
                            View child = group.getChildAt(i);
                            if (child == null) continue;
                            state.append("|").append(i).append(':')
                                    .append(child.getClass().getName())
                                    .append('#').append(resourceName(child, child.getId()))
                                    .append(':').append(child.getVisibility())
                                    .append(':').append(child.getWidth()).append('x')
                                    .append(child.getHeight());
                        }
                        String current = state.toString();
                        String previous = LAST_GRID_SIGNATURE.put(view, current);
                        if (!current.equals(previous)) {
                            info(logger, "[ShareProbe] Moments image preview structure changed "
                                    + current + " (image content omitted)");
                        }
                    } catch (Throwable error) {
                        warn(logger, "[ShareProbe] Moments image preview observation failed", error);
                    }
                }
            });
            info(logger, "[ShareProbe] Moments image preview observer attached");
        } catch (Throwable error) {
            GRID_WATCHERS.remove(view);
            warn(logger, "[ShareProbe] Moments image preview observer attach failed", error);
        }
    }

    private static boolean isInteresting(String className, String resourceName, View view) {
        String value = (className + " " + resourceName).toLowerCase(java.util.Locale.ROOT);
        return value.contains("chat") || value.contains("msg") || value.contains("message")
                || value.contains("recycler") || value.contains("list")
                || value.contains("menu") || value.contains("popup")
                || value.contains("actionmode") || value.contains("bubble")
                || view.isLongClickable();
    }

    /**
     * Read-only inspection for non-Activity window roots (for example PopupWindow
     * and attached dialog windows observed at WindowManagerGlobal.addView).
     * Only class/resource identifiers and interaction flags are recorded.
     */
    public static void inspectWindowRoot(View root, String event, int windowType, Logger logger) {
        if (root == null) return;
        try {
            ArrayDeque<PendingView> queue = new ArrayDeque<>();
            queue.add(new PendingView(root, 0, "0"));
            StringBuilder candidates = new StringBuilder();
            int visited = 0;
            int reported = 0;
            while (!queue.isEmpty() && visited < 260) {
                PendingView item = queue.removeFirst();
                View view = item.view;
                if (view == null) continue;
                visited++;
                String className = view.getClass().getName();
                String resourceName = resourceName(view, view.getId());
                // PopupWindow menus often use anonymous/internal view classes whose
                // names do not contain "menu" or "popup". Record the bounded hierarchy,
                // not only keyword matches, so the actual action rows can be identified.
                if (reported < 100) {
                    if (candidates.length() > 0) candidates.append('|');
                    candidates.append("path=").append(item.path).append(':').append(className);
                    if (!resourceName.isEmpty()) candidates.append('#').append(resourceName);
                    if (view.isClickable()) candidates.append("[C]");
                    if (view.isLongClickable()) candidates.append("[L]");
                    if (view.isFocusable()) candidates.append("[F]");
                    if (view.isEnabled()) candidates.append("[E]");
                    if (view.getVisibility() != View.VISIBLE) candidates.append("[hidden]");
                    candidates.append("@d").append(item.depth)
                            .append("(").append(view.getWidth()).append('x')
                            .append(view.getHeight()).append(')');
                    if (view instanceof ViewGroup) {
                        candidates.append("{children=").append(((ViewGroup) view).getChildCount()).append('}');
                    }
                    if (view instanceof android.widget.ImageView) {
                        android.graphics.drawable.Drawable drawable =
                                ((android.widget.ImageView) view).getDrawable();
                        candidates.append("{drawable=")
                                .append(drawable == null ? "null" : drawable.getClass().getName())
                                .append('}');
                    }
                    // Read text only inside the observed WeChat long-press menu
                    // container (gl5.d5) under PopupDecorView. This captures changed
                    // resource IDs on newer builds without touching chat content.
                    boolean popupMenuNode = root.getClass().getName().equals(
                            "android.widget.PopupWindow$PopupDecorView") && windowType == 1000
                            && isInsideMenuContainer(view, root);
                    if (popupMenuNode && view instanceof android.widget.TextView) {
                        CharSequence label = ((android.widget.TextView) view).getText();
                        if (label != null) {
                            String safeLabel = label.toString().replaceAll("[\\r\\n\\t]+", " ").trim();
                            if (safeLabel.length() > 80) safeLabel = safeLabel.substring(0, 80);
                            candidates.append("{menuLabel=").append(safeLabel).append('}');
                        }
                    }
                    if (popupMenuNode && view.getContentDescription() != null) {
                        String description = view.getContentDescription().toString()
                                .replaceAll("[\\r\\n\\t]+", " ").trim();
                        if (description.length() > 80) description = description.substring(0, 80);
                        if (!description.isEmpty()) candidates.append("{menuDesc=").append(description).append('}');
                    }
                    reported++;
                }
                if (view instanceof ViewGroup && item.depth < 18) {
                    ViewGroup group = (ViewGroup) view;
                    int children = group.getChildCount();
                    for (int i = 0; i < children; i++) {
                        View child = group.getChildAt(i);
                        if (child != null) queue.addLast(new PendingView(child, item.depth + 1, item.path + "." + i));
                    }
                }
            }
            String message = "[ShareProbe] window-root event=" + event
                    + " type=" + windowType
                    + " root=" + root.getClass().getName()
                    + " scanned=" + visited
                    + " truncated=" + (!queue.isEmpty())
                    + " candidates=" + candidates;
            info(logger, message);
        } catch (Throwable error) {
            warn(logger, "[ShareProbe] window-root inspection failed", error);
        }
    }

    private static boolean isInsideMenuContainer(View view, View root) {
        View current = view;
        int depth = 0;
        while (current != null && depth++ < 24) {
            if ("gl5.d5".equals(current.getClass().getName())) return true;
            if (current == root) break;
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    /**
     * Describes a user-initiated click only when it occurs inside the known
     * WeChat long-press PopupWindow. Reads only the menu's szw/ju0 label IDs.
     */
    public static String describePopupMenuClick(View clicked) {
        if (clicked == null) return null;
        try {
            View root = clicked;
            int ancestors = 0;
            while (root.getParent() instanceof View && ancestors++ < 24) {
                root = (View) root.getParent();
            }
            if (!"android.widget.PopupWindow$PopupDecorView".equals(
                    root.getClass().getName())) return null;

            ArrayDeque<PendingView> queue = new ArrayDeque<>();
            queue.add(new PendingView(clicked, 0, "0"));
            String label = null;
            int visited = 0;
            while (!queue.isEmpty() && visited++ < 48) {
                PendingView item = queue.removeFirst();
                View view = item.view;
                if (view instanceof android.widget.TextView) {
                    String id = resourceName(view, view.getId());
                    if ("szw".equals(id) || "ju0".equals(id)) {
                        CharSequence value = ((android.widget.TextView) view).getText();
                        if (value != null) {
                            label = value.toString().replaceAll("[\\r\\n\\t]+", " ").trim();
                            if (label.length() > 80) label = label.substring(0, 80);
                            break;
                        }
                    }
                }
                if (view instanceof ViewGroup && item.depth < 8) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) {
                        View child = group.getChildAt(i);
                        if (child != null) queue.addLast(
                                new PendingView(child, item.depth + 1, item.path + "." + i));
                    }
                }
            }
            if (label == null || label.isEmpty()) return null;
            String id = resourceName(clicked, clicked.getId());
            return "[ShareProbe] popup-menu user click label=" + label
                    + " view=" + clicked.getClass().getName()
                    + (id.isEmpty() ? "" : "#" + id)
                    + " clickable=" + clicked.isClickable()
                    + " enabled=" + clicked.isEnabled();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String resourceName(View view, int id) {
        if (id == View.NO_ID) return "";
        try {
            return view.getResources().getResourceEntryName(id);
        } catch (Throwable ignored) {
            return "id" + id;
        }
    }

    private static String resourceName(Activity activity, int id) {
        if (id == View.NO_ID) return "";
        try {
            return activity.getResources().getResourceEntryName(id);
        } catch (Throwable ignored) {
            return "id" + id;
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
}
