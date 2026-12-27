package io.github.yylsping.wechatantirecall;

import android.app.Application;
import android.app.Activity;
import com.gzg200101.wechatplus.ChatTimestamp;
import com.gzg200101.wechatplus.MomentsTimestamp;
import com.gzg200101.wechatplus.ShareUiProbe;
import com.gzg200101.wechatplus.ChatMomentsShare;
import com.gzg200101.wechatplus.SnsRepostMedia;
import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Bundle;
import android.os.Message;
import android.os.Messenger;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.text.SpannableString;
import android.text.Spanned;
import android.util.Log;
import android.view.View;
import android.view.ContextMenu;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toast;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.ViewParent;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.WeakHashMap;
import java.util.Map;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ConcurrentLinkedQueue;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/** Modern libxposed API 102 entry point for supported WeChat versions. */
public final class WeChatAntiRecall extends XposedModule {
    static final String TARGET_PACKAGE = "com.tencent.mm";
    static final String CLICK_TEXT = "\u4e00\u6761\u6d88\u606f";
    static final String LOCATOR_PREFIX = "wechat-antirecall://locate?localId=";

    static final VersionSpec[] SUPPORTED_VERSIONS = {
            new VersionSpec(
                    "8.0.69",
                    3022L,
                    "com.tencent.mm.storage.y8",
                    "com.tencent.mm.storage.a9",
                    "iy0.c9",
                    "iy0.v9",
                    "iy0.u",
                    "com.tencent.mm.modelbase.p0",
                    "com.tencent.mm.pluginsdk.ui.span.z0",
                    "com.tencent.mm.ui.chatting.viewitems.xo",
                    "n95.d",
                    "com.tencent.mm.autogen.events.ScrollChattingUIConversationListEvent",
                    "b",
                    "v",
                    "f3",
                    "U2",
                    "E0",
                    "j",
                    "Q0",
                    "f2",
                    "L0",
                    "I1",
                    "h1",
                    "i1",
                    "n1",
                    "D1",
                    "w3",
                    "z1",
                    "x",
                    "g",
                    "a",
                    "d",
                    "b",
                    "b",
                    "c",
                    "g",
                    "a",
                    null,
                    "b",
                    "e"
            ),
            new VersionSpec(
                    "8.0.80",
                    3202L,
                    "com.tencent.mm.storage.f9",
                    "com.tencent.mm.storage.g9",
                    "c61.h9",
                    "c61.aa",
                    "c61.t",
                    "com.tencent.mm.modelbase.p0",
                    "com.tencent.mm.pluginsdk.ui.span.z0",
                    "com.tencent.mm.ui.chatting.viewitems.un",
                    "wn5.d",
                    "com.tencent.mm.autogen.events.ScrollChattingUIConversationListEvent",
                    "b",
                    "v",
                    "k4",
                    "V2",
                    "D0",
                    "j",
                    "P0",
                    "g2",
                    "L0",
                    "t1",
                    "c1",
                    "f1",
                    "k1",
                    "s1",
                    "w3",
                    "q1",
                    "z",
                    "c",
                    "a",
                    "d",
                    "b",
                    "b",
                    "c",
                    "g",
                    "a",
                    "c",
                    "b",
                    "e"
            ) ,
            new VersionSpec(
                    "8.0.80",
                    3204L,
                    "com.tencent.mm.storage.f9",
                    "com.tencent.mm.storage.g9",
                    "c61.h9",
                    "c61.aa",
                    "c61.t",
                    "com.tencent.mm.modelbase.p0",
                    "com.tencent.mm.pluginsdk.ui.span.z0",
                    "com.tencent.mm.ui.chatting.viewitems.un",
                    "wn5.d",
                    "com.tencent.mm.autogen.events.ScrollChattingUIConversationListEvent",
                    "b",
                    "v",
                    "k4",
                    "V2",
                    "D0",
                    "j",
                    "P0",
                    "g2",
                    "L0",
                    "t1",
                    "c1",
                    "f1",
                    "k1",
                    "s1",
                    "w3",
                    "q1",
                    "z",
                    "c",
                    "a",
                    "d",
                    "b",
                    "b",
                    "c",
                    "g",
                    "a",
                    "c",
                    "b",
                    "e"
            )
    };

    static VersionSpec findVersionSpec(String versionName, long versionCode) {
        if (versionName == null) return null;
        for (VersionSpec spec : SUPPORTED_VERSIONS) {
            if (spec.versionCode == versionCode && spec.versionName.equals(versionName)) {
                return spec;
            }
        }
        return null;
    }

    /**
     * Read-only compatibility check for the 8.0.80 (3204) update.
     * Resolves the previous 3202 reflection map without installing or invoking hooks.
     */
    private void diagnose3204Compatibility(ClassLoader loader) {
        VersionSpec previous = null;
        for (VersionSpec candidate : SUPPORTED_VERSIONS) {
            if ("8.0.80".equals(candidate.versionName) && candidate.versionCode == 3202L) {
                previous = candidate;
                break;
            }
        }
        if (previous == null) {
            info("[3204-diagnostic] previous 3202 mapping unavailable");
            return;
        }
        try {
            ReflectionCache.resolve(loader, previous);
            info("[3204-diagnostic] 3202 reflection map resolves on 3204; dry-run only, no hooks installed");
        } catch (Throwable error) {
            Throwable cause = error;
            while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
            info("[3204-diagnostic] 3202 reflection map mismatch: "
                    + cause.getClass().getSimpleName() + ":" + String.valueOf(cause.getMessage()));
        }
        inspect3204ClassHierarchy(loader, "com.tencent.mm.storage.f9");
        inspect3204ClassHierarchy(loader, "com.tencent.mm.storage.g9");
        inspect3204ClassHierarchy(loader, "com.tencent.mm.ui.chatting.viewitems.un");
        inspect3204CriticalMappings(loader, previous);

    }



    /** Read-only checks for the mappings that gate recall interception. */
    private void inspect3204CriticalMappings(ClassLoader loader, VersionSpec spec) {
        inspect3204Method(loader, spec.messageClass, "getMsgId");
        inspect3204Method(loader, spec.messageClass, "getType");
        inspect3204Method(loader, spec.messageClass, "getCreateTime");
        inspect3204Method(loader, spec.messageClass, spec.messageIsNativeRevokeProcessed);
        inspect3204Method(loader, spec.messageClass, spec.messageIsSend);
        inspect3204Method(loader, spec.messageClass, spec.messageGetContent);
        inspect3204Method(loader, spec.messageClass, spec.messageGetTalker);
        inspect3204Method(loader, spec.messageStorageClass, spec.storageFindMessage,
                String.class, long.class);
        inspect3204RevokeCandidates(loader, spec.consumerClass, spec.envelopeClass);
    }

    private void inspect3204Method(
            ClassLoader loader, String className, String methodName, Class<?>... parameterTypes) {
        try {
            Class<?> type = Class.forName(className, false, loader);
            Method found = null;
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                try {
                    found = current.getDeclaredMethod(methodName, parameterTypes);
                    break;
                } catch (NoSuchMethodException ignored) {
                }
            }
            StringBuilder signature = new StringBuilder("[3204-critical] ")
                    .append(className).append('#').append(methodName).append('(');
            for (int i = 0; i < parameterTypes.length; i++) {
                if (i > 0) signature.append(',');
                signature.append(parameterTypes[i].getName());
            }
            signature.append(") => ");
            if (found == null) {
                signature.append("MISSING");
            } else {
                signature.append(found.getDeclaringClass().getName())
                        .append(':').append(found.getReturnType().getName());
            }
            info(signature.toString());
        } catch (Throwable error) {
            info("[3204-critical] " + className + "#" + methodName + " => "
                    + error.getClass().getSimpleName() + ":" + String.valueOf(error.getMessage()));
        }
    }

    private void inspect3204RevokeCandidates(
            ClassLoader loader, String className, String envelopeClassName) {
        try {
            Class<?> type = Class.forName(className, false, loader);
            Class<?> envelope = Class.forName(envelopeClassName, false, loader);
            int matches = 0;
            for (Method candidate : type.getDeclaredMethods()) {
                Class<?>[] p = candidate.getParameterTypes();
                if (p.length == 6 && p[0] == String.class && p[1] == long.class
                        && p[2] == envelope && p[3] == String.class
                        && p[4] == String.class && p[5] == String.class
                        && candidate.getReturnType() == void.class) {
                    matches++;
                    info("[3204-critical] revoke-candidate " + candidate.toGenericString());
                }
            }
            info("[3204-critical] revoke-candidate-count " + className + "=" + matches);
        } catch (Throwable error) {
            info("[3204-critical] revoke-candidate-scan " + className + " => "
                    + error.getClass().getSimpleName() + ":" + String.valueOf(error.getMessage()));
        }
    }

    /**
     * 3204 read-only migration probe. The old diagnostic inspected only
     * getDeclaredFields(), which misses inherited message fields. Walk the
     * complete superclass chain and report signatures only; never read values.
     */
    private void inspect3204ClassHierarchy(ClassLoader loader, String className) {
        try {
            Class<?> type = Class.forName(className, false, loader);
            int depth = 0;
            for (Class<?> current = type; current != null && current != Object.class && depth < 12;
                    current = current.getSuperclass(), depth++) {
                StringBuilder out = new StringBuilder("[3204-diagnostic] hierarchy ")
                        .append(className).append(" level=").append(depth)
                        .append(" type=").append(current.getName()).append(" fields=");
                Field[] fields = current.getDeclaredFields();
                int count = Math.min(fields.length, 100);
                for (int i = 0; i < count; i++) {
                    if (i > 0) out.append(",");
                    Field field = fields[i];
                    out.append(field.getName()).append(":").append(field.getType().getName());
                }
                if (fields.length > count) out.append(",...");
                out.append(" methods=");
                Method[] methods = current.getDeclaredMethods();
                int methodCount = Math.min(methods.length, 100);
                for (int i = 0; i < methodCount; i++) {
                    if (i > 0) out.append(",");
                    Method method = methods[i];
                    out.append(method.getName()).append("(");
                    Class<?>[] params = method.getParameterTypes();
                    for (int p = 0; p < params.length; p++) {
                        if (p > 0) out.append("|");
                        out.append(params[p].getName());
                    }
                    out.append("):").append(method.getReturnType().getName());
                }
                if (methods.length > methodCount) out.append(",...");
                info(out.toString());
            }
        } catch (Throwable error) {
            info("[3204-diagnostic] class inspection failed: " + className + " "
                    + error.getClass().getSimpleName());
        }
    }

    static String supportedVersionsSummary() {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < SUPPORTED_VERSIONS.length; i++) {
            if (i > 0) builder.append(" / ");
            VersionSpec spec = SUPPORTED_VERSIONS[i];
            builder.append(spec.versionName).append(" (").append(spec.versionCode).append(')');
        }
        return builder.toString();
    }

    private static final String TAG = "WeChatAntiRecall";
    private static final int CACHE_LIMIT = 512;

    private final AtomicBoolean attachHookInstalled = new AtomicBoolean(false);
    private final AtomicBoolean groupMemberMonitorInstalled = new AtomicBoolean(false);
    private final BoundedSet<String> groupMemberNoticeKeys = new BoundedSet<>(256);
    private final AtomicBoolean windowLifecycleProbeInstalled = new AtomicBoolean(false);
    private final AtomicBoolean chatMomentsShareHooksInstalled = new AtomicBoolean(false);
    private final AtomicBoolean bubbleBindProbeInstalled = new AtomicBoolean(false);
    private final AtomicBoolean businessHooksInstalled = new AtomicBoolean(false);
    private final AtomicBoolean timestampActivityHookInstalled = new AtomicBoolean(false);
    private final AtomicBoolean momentsProbeHookInstalled = new AtomicBoolean(false);
    private final AtomicBoolean momentsDisplayHookInstalled = new AtomicBoolean(false);
    private final Map<View, Boolean> momentsProbeRoots = Collections.synchronizedMap(new WeakHashMap<>());
    private final BoundedSet<String> momentsActivityLogged = new BoundedSet<>(40);
    private final Map<View, Boolean> timestampRoots = Collections.synchronizedMap(new WeakHashMap<>());
    private final BoundedSet<String> insertedMarkers = new BoundedSet<>(CACHE_LIMIT);
    private final BoundedMap<Long, LocatorTarget> markerTargets =
            new BoundedMap<>(CACHE_LIMIT);
    private final BoundedSet<Long> spanAppliedLogged = new BoundedSet<>(CACHE_LIMIT);
    private final BoundedSet<Long> missingTargetLogged = new BoundedSet<>(CACHE_LIMIT);
    private final ScheduledThreadPoolExecutor finalizer = createFinalizer();

    private volatile boolean mainProcess;
    private volatile boolean moduleEnabled = true;
    private volatile boolean textRecallEnabled = true;
    private volatile boolean imageRecallEnabled = true;
    private volatile boolean momentsRecallEnabled = true;
    private volatile boolean momentsAdsEnabled = false;
    private volatile Context hostContext;
    private volatile Messenger companionMessenger;
    private volatile boolean companionBound;
    private final AtomicBoolean companionBindRequested = new AtomicBoolean(false);
    private final ConcurrentLinkedQueue<Bundle> pendingRecallRecords = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<String> pendingMomentsDiagnostics = new ConcurrentLinkedQueue<>();
    private final ServiceConnection companionConnection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            companionMessenger = new Messenger(binder);
            info("companion bridge connected: " + name.flattenToShortString());
            flushPendingBridgeMessages();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            companionMessenger = null;
            info("companion bridge disconnected: " + name.flattenToShortString());
        }
        @Override public void onBindingDied(ComponentName name) {
            companionMessenger = null;
            info("companion bridge binding died: " + name.flattenToShortString());
            unbindCompanionBridge();
            bindCompanionBridge();
        }
        @Override public void onNullBinding(ComponentName name) {
            companionMessenger = null;
            info("companion bridge returned null binding: " + name.flattenToShortString());
            unbindCompanionBridge();
        }
    };
    private static final int MSG_APPEND_RECALL = 3;
    private volatile ReflectionCache reflection;
    private volatile ClassLoader timestampClassLoader;
    private volatile SharedPreferences remoteTimeSettings;
    private final SharedPreferences.OnSharedPreferenceChangeListener timeSettingsListener =
            (preferences, key) -> {
                if (key == null || "exact_time".equals(key) || "time_seconds".equals(key)
                        || "module_enabled".equals(key) || "text_recall".equals(key)
                        || "image_recall".equals(key) || "moments_recall".equals(key)
                        || "moments_ads".equals(key)) applyRemoteTimeSettings();
            };

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        String processName = param.getProcessName();
        mainProcess = TARGET_PACKAGE.equals(processName);
        // Always emit this before any early return. If the process-name check is
        // what prevents the attach hook, this is the only reliable entry evidence.
        info("module loaded callback: package=" + TARGET_PACKAGE
                + " process=" + processName
                + " mainProcess=" + mainProcess
                + " framework=" + getFrameworkName()
                + ' ' + getFrameworkVersion() + " api=" + getApiVersion());
        if (!mainProcess) {
            detach();
            return;
        }
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        String packageName = param.getPackageName();
        info("package-ready callback: package=" + packageName
                + " first=" + param.isFirstPackage());
        if (!mainProcess || !TARGET_PACKAGE.equals(packageName)) {
            info("package-ready ignored: mainProcess=" + mainProcess
                    + " package=" + packageName);
            return;
        }
        // Do not depend on isFirstPackage(): the module is scoped to one target
        // package and our own atomic guard already prevents duplicate attach hooks.
        if (!attachHookInstalled.compareAndSet(false, true)) return;

        try {
            Method attach = Application.class.getDeclaredMethod("attach", Context.class);
            attach.setAccessible(true);
            hook(attach)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wechat-antirecall.application-attach")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        // Application.attach is an instance method. Use its receiver:
                        // Context.getApplicationContext() may still be null while makeApplication()
                        // is inside attach(), before LoadedApk publishes the Application instance.
                        Object receiver = chain.getThisObject();
                        Context attachContext = receiver instanceof Context
                                ? (Context) receiver : (Context) chain.getArg(0);
                        info("Application.attach callback reached; receiver="
                                + (receiver == null ? "null" : receiver.getClass().getName())
                                + " context=" + (attachContext == null
                                        ? "null" : attachContext.getClass().getName()));
                        installBusinessHooks(attachContext, param.getClassLoader());
                        return result;
                    });
            info("deterministic attach boundary armed; no delayed protection window");
        } catch (Throwable error) {
            failure("failed to hook Application.attach", error);
        }
    }

    /**
     * Observes attached sub-window roots after Android has added them.
     * The hook never changes arguments, return values, or window behavior.
     */

    /**
     * Adds a native-looking "分享到朋友圈" action to the verified WeChat 8.0.80
     * (Play 3202) chat long-press popup. The helper only acts when the selected
     * bubble is a known chat text view and the popup matches the exact build.
     */
    private static String describeClassShape(Class<?> type) {
        if (type == null) return "none";
        StringBuilder out = new StringBuilder(type.getName()).append("{fields=");
        try {
            java.lang.reflect.Field[] fields = type.getDeclaredFields();
            int count = Math.min(fields.length, 30);
            for (int i = 0; i < count; i++) {
                if (i > 0) out.append(",");
                out.append(fields[i].getName()).append(":")
                        .append(fields[i].getType().getName());
            }
            if (fields.length > count) out.append(",...");
        } catch (Throwable ignored) { out.append("unavailable"); }
        out.append(";methods=");
        try {
            java.lang.reflect.Method[] methods = type.getDeclaredMethods();
            int count = Math.min(methods.length, 35);
            for (int i = 0; i < count; i++) {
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
            if (methods.length > count) out.append(",...");
        } catch (Throwable ignored) { out.append("unavailable"); }
        return out.append("}").toString();
    }

    /**
     * Resolve the native message from the rendered chat row's View.tag, following
     * WCX's MessageForwardFeature.resolveNativeMessage(view.tag) strategy.
     */
    private void captureVideoMessageFromViewTags(View videoView) {
        View current = videoView;
        int level = 0;
        while (current != null && level < 12) {
            try {
                Object tag = current.getTag();
                if (tag != null) {
                    Object nativeMessage = findVideoNativeMessage(tag);
                    info("[ChatMomentsShare][video-view-tag] level=" + level
                            + " view=" + current.getClass().getName()
                            + " tag=" + describeClassShape(tag.getClass())
                            + " graph=" + describeVideoRuntimeGraph(tag)
                            + " nativeFound=" + (nativeMessage != null));
                    if (nativeMessage != null) {
                        ChatMomentsShare.captureNativeMessage(nativeMessage, "video");
                        info("[ChatMomentsShare][video-view-tag] native f9 message captured");
                        return;
                    }
                } else {
                    info("[ChatMomentsShare][video-view-tag] level=" + level
                            + " view=" + current.getClass().getName() + " tag=null");
                }
            } catch (Throwable tagError) {
                info("[ChatMomentsShare][video-view-tag] level=" + level
                        + " error=" + tagError.getClass().getSimpleName());
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
            level++;
        }
        info("[ChatMomentsShare][video-view-tag] no native message found in View.tag ancestry");
    }

    private static Object findVideoNativeMessage(Object source) {
        if (source instanceof View) source = ((View) source).getTag();
        return findVideoNativeMessageNode(source, 0, new java.util.IdentityHashMap<>());
    }

    /**
     * Describe only runtime classes in the first two object-field levels; never log field values.
     * This is used to identify the native message nested in the video MVVM binding state.
     */
    private static String describeVideoRuntimeGraph(Object... roots) {
        StringBuilder out = new StringBuilder();
        java.util.IdentityHashMap<Object, Boolean> seen = new java.util.IdentityHashMap<>();
        int[] budget = new int[]{36};
        if (roots != null) {
            for (int i = 0; i < roots.length; i++) {
                if (i > 0) out.append(";");
                describeVideoRuntimeGraphNode(roots[i], "arg" + i, 0, out, seen, budget);
            }
        }
        return out.toString();
    }

    private static void describeVideoRuntimeGraphNode(Object value, String label, int depth,
            StringBuilder out, java.util.IdentityHashMap<Object, Boolean> seen, int[] budget) {
        if (value == null || budget[0] <= 0) return;
        Class<?> type = value.getClass();
        out.append(label).append("=").append(type.getName());
        if (depth >= 2 || type.isPrimitive() || type == String.class
                || value instanceof View || type.getName().startsWith("java.")
                || type.getName().startsWith("android.")) return;
        if (seen.put(value, Boolean.TRUE) != null) return;
        for (Class<?> current = type; current != null && current != Object.class && budget[0] > 0;
                current = current.getSuperclass()) {
            for (java.lang.reflect.Field field : current.getDeclaredFields()) {
                if (budget[0]-- <= 0) break;
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        || field.getType().isPrimitive() || field.getType() == String.class
                        || View.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object nested = field.get(value);
                    if (nested != null) {
                        out.append("{").append(field.getName()).append(":");
                        describeVideoRuntimeGraphNode(nested, field.getName(), depth + 1,
                                out, seen, budget);
                        out.append("}");
                    }
                } catch (Throwable ignored) { }
            }
        }
    }

    private static Object findVideoNativeMessage(Object first, Object second) {
        java.util.IdentityHashMap<Object, Boolean> seen = new java.util.IdentityHashMap<>();
        Object found = findVideoNativeMessageNode(first, 0, seen);
        return found != null ? found : findVideoNativeMessageNode(second, 0, seen);
    }

    private static Object findVideoNativeMessageNode(Object value, int depth,
            java.util.IdentityHashMap<Object, Boolean> seen) {
        if (value == null || depth > 3 || value instanceof View) return null;
        Class<?> type = value.getClass();
        if ("com.tencent.mm.storage.f9".equals(type.getName())) return value;
        if (type.isPrimitive() || type == String.class || type.getName().startsWith("java.")
                || type.getName().startsWith("android.") || seen.put(value, Boolean.TRUE) != null) {
            return null;
        }
        for (Class<?> current = type; current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (java.lang.reflect.Field field : current.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        || field.getType().isPrimitive() || field.getType() == String.class
                        || View.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object nested = field.get(value);
                    Object found = findVideoNativeMessageNode(nested, depth + 1, seen);
                    if (found != null) return found;
                } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    /** Full method signatures for the small f9 model only; never invokes methods. */
    private static String describeMethodSignatures(Class<?> type) {
        if (type == null) return "none";
        StringBuilder out = new StringBuilder();
        try {
            java.lang.reflect.Method[] methods = type.getDeclaredMethods();
            for (int i = 0; i < methods.length; i++) {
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
        } catch (Throwable error) {
            out.append("unavailable:").append(error.getClass().getSimpleName());
        }
        return out.toString();
    }

    /** Read-only class/dimension summary of a view and its ancestors. */
    private static String describeViewPath(View view, int maxDepth) {
        StringBuilder out = new StringBuilder();
        View current = view;
        int depth = 0;
        while (current != null && depth < maxDepth) {
            if (depth > 0) out.append(" <- ");
            out.append(current.getClass().getName())
                    .append("(").append(current.getWidth()).append("x")
                    .append(current.getHeight()).append(")");
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
            depth++;
        }
        return out.toString();
    }

    /**
     * Read-only 3204 probe: records the PopupWindow anchor view hierarchy shape.
     * It does not cache message text, alter the popup, or install share actions.
     */
    private final AtomicBoolean chatMomentsShare3204ProbeInstalled = new AtomicBoolean(false);

    private void installChatMomentsShare3204Probe() {
        if (!chatMomentsShare3204ProbeInstalled.compareAndSet(false, true)) return;
        int hooks = 0;
        for (Method candidate : android.widget.PopupWindow.class.getDeclaredMethods()) {
            String name = candidate.getName();
            if (!"showAsDropDown".equals(name) && !"showAtLocation".equals(name)) continue;
            try {
                candidate.setAccessible(true);
                hook(candidate)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.chatmoments.3204.anchor." + name + "." + candidate.getParameterCount())
                        .intercept(chain -> {
                            View anchor = null;
                            if ("showAsDropDown".equals(name) && candidate.getParameterCount() > 0) {
                                Object arg = chain.getArg(0);
                                if (arg instanceof View) anchor = (View) arg;
                            }
                            if (anchor != null && Looper.myLooper() == Looper.getMainLooper()) {
                                try {
                                    StringBuilder out = new StringBuilder("[ChatMomentsShare-3204-probe] popup anchor=");
                                    View current = anchor;
                                    for (int depth = 0; current != null && depth < 7; depth++) {
                                        if (depth > 0) out.append(" > ");
                                        out.append(current.getClass().getName())
                                                .append("@").append(current.getWidth())
                                                .append("x").append(current.getHeight());
                                        ViewParent parent = current.getParent();
                                        current = parent instanceof View ? (View) parent : null;
                                    }
                                    info(out.toString());
                                    info("[ChatMomentsShare-3204-probe] anchor-shape="
                                            + describeClassShape(anchor.getClass()));
                                } catch (Throwable probeError) {
                                    info("[ChatMomentsShare-3204-probe] skipped="
                                            + probeError.getClass().getSimpleName());
                                }
                            }
                            return chain.proceed();
                        });
                hooks++;
            } catch (Throwable hookError) {
                info("[ChatMomentsShare-3204-probe] hook skipped "
                        + name + "/" + candidate.getParameterCount() + " "
                        + hookError.getClass().getSimpleName());
            }
        }
        info("[ChatMomentsShare-3204-probe] read-only popup anchor hooks=" + hooks);
        if (hooks == 0) chatMomentsShare3204ProbeInstalled.set(false);
    }


    /**
     * WCX-inspired Moments-to-Moments repost entry.
     * First migration slice: resolve the native TimeLineObject and repost text-only
     * posts through WeChat's own SnsUploadUI. Media posts are deliberately excluded
     * until the WCX media resolver is ported as a separate step.
     */
    private final AtomicBoolean snsRepostHooksInstalled = new AtomicBoolean(false);
    private volatile SnsRepostMedia snsRepostMedia;
    private static final int SNS_REPOST_MENU_ID = 0x57504331;
    private final Map<Integer, SnsRepostTarget> snsRepostTargets =
            Collections.synchronizedMap(new LinkedHashMap<>());
    private static final class SnsRepostTarget {
        final View anchor;
        final Object timeline;
        final String text;
        final int snsType;
        final boolean mediaPost;
        final AtomicBoolean consumed = new AtomicBoolean(false);
        SnsRepostTarget(View anchor, Object timeline, String text, int snsType, boolean mediaPost) {
            this.anchor = anchor;
            this.timeline = timeline;
            this.text = text;
            this.snsType = snsType;
            this.mediaPost = mediaPost;
        }
    }

    private void installSnsRepostHooks(ClassLoader loader) {
        if (loader == null || !snsRepostHooksInstalled.compareAndSet(false, true)) return;
        org.luckypray.dexkit.DexKitBridge bridge = null;
        int installed = 0;
        try {
            System.loadLibrary("dexkit");
            bridge = org.luckypray.dexkit.DexKitBridge.create(
                    hostContext.getApplicationInfo().sourceDir);
            snsRepostMedia = new SnsRepostMedia(hostContext, loader, bridge);
            info("[SnsRepost] WCX media resolver initialized="
                    + snsRepostMedia.isReady());
            org.luckypray.dexkit.query.FindMethod query =
                    new org.luckypray.dexkit.query.FindMethod();
            org.luckypray.dexkit.query.matchers.MethodMatcher matcher =
                    new org.luckypray.dexkit.query.matchers.MethodMatcher();
            matcher.usingStrings(java.util.Arrays.asList(
                    "MicroMsg.TimelineOnCreateContextMenuListener",
                    "onMMCreateContextMenu error"));
            query.matcher(matcher);
            for (org.luckypray.dexkit.result.MethodData data : bridge.findMethod(query)) {
                Method method;
                try { method = data.getMethodInstance(loader); }
                catch (Throwable ignored) { continue; }
                Class<?>[] p = method.getParameterTypes();
                if (!"onCreateContextMenu".equals(method.getName())
                        || method.getReturnType() != void.class || p.length != 3
                        || !android.view.ContextMenu.class.isAssignableFrom(p[0])
                        || !View.class.isAssignableFrom(p[1])
                        || !"android.view.ContextMenu$ContextMenuInfo".equals(p[2].getName())) {
                    continue;
                }
                method.setAccessible(true);
                hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.sns-repost.menu-create")
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            try {
                                Object rawMenu = chain.getArg(0);
                                Object rawView = chain.getArg(1);
                                if (!(rawMenu instanceof android.view.ContextMenu)
                                        || !(rawView instanceof View)) return result;
                                final View anchor = (View) rawView;
                                final Object[] snsRoots = new Object[]{
                                        rawView, chain.getThisObject(), chain.getArg(2)};
                                Object timeline = findSnsTimeline(
                                        snsRoots, loader, 0, new java.util.IdentityHashMap<>());
                                Object nativeSnsInfo = null;
                                if (timeline == null) {
                                    nativeSnsInfo = findSnsInfo(
                                            snsRoots, 0, new java.util.IdentityHashMap<>());
                                    timeline = timelineFromSnsInfo(nativeSnsInfo);
                                    if (timeline != null) {
                                        info("[SnsRepost][WCX] TimeLineObject resolved via native SnsInfo="
                                                + nativeSnsInfo.getClass().getName());
                                    }
                                }
                                if (timeline == null) {
                                    info("[SnsRepost][WCX] unresolved owner="
                                            + (chain.getThisObject() == null ? "null"
                                            : chain.getThisObject().getClass().getName())
                                            + " view=" + rawView.getClass().getName()
                                            + " tag=" + (((View) rawView).getTag() == null ? "null"
                                            : ((View) rawView).getTag().getClass().getName())
                                            + " nativeSnsInfo=" + (nativeSnsInfo == null ? "null"
                                            : nativeSnsInfo.getClass().getName()));
                                    return result;
                                }
                                final String text = readSnsText(timeline);
                                final Object content = readNamedField(timeline, "ContentObj");
                                final int snsType = readNumericField(content, "e");
                                // Text posts keep the original Build #363 path.
                                // Image/video posts are offered only for the WCX-confirmed types.
                                final boolean mediaPost = hasSnsMedia(content);
                                if (mediaPost ? (snsType != 1 && snsType != 15)
                                        : text.trim().isEmpty()) return result;
                                SnsRepostTarget target = new SnsRepostTarget(
                                        anchor, timeline, text, snsType, mediaPost);
                                ((android.view.ContextMenu) rawMenu).add(
                                        0, SNS_REPOST_MENU_ID, 900, "转发到朋友圈");
                                snsRepostTargets.clear();
                                snsRepostTargets.put(SNS_REPOST_MENU_ID, target);
                                info("[SnsRepost] post menu added; type=" + snsType
                                        + " media=" + mediaPost);
                            } catch (Throwable error) {
                                info("[SnsRepost] menu injection skipped: "
                                        + error.getClass().getSimpleName());
                            }
                            return result;
                        });
                installed++;
            }

            // Port WCX SnsContextMenuLocator exactly: query each Improve callback
            // anchor independently. The callback implementations are R8-moved into
            // zk4 on WeChat 8.0.80, so do not restrict declaringClass to sns.*.
            java.util.LinkedHashSet<Method> clickMethods = new java.util.LinkedHashSet<>();
            org.luckypray.dexkit.query.FindMethod legacyClickQuery =
                    new org.luckypray.dexkit.query.FindMethod();
            org.luckypray.dexkit.query.matchers.MethodMatcher legacyClickMatcher =
                    new org.luckypray.dexkit.query.matchers.MethodMatcher();
            legacyClickMatcher.usingStrings(java.util.Arrays.asList(
                    "delete comment fail!!! snsInfo is null",
                    "send photo fail, mediaObj is null",
                    "mediaObj is null, send failed!"));
            legacyClickQuery.matcher(legacyClickMatcher);
            try {
                for (org.luckypray.dexkit.result.MethodData data : bridge.findMethod(legacyClickQuery)) {
                    try { clickMethods.add(data.getMethodInstance(loader)); }
                    catch (Throwable ignored) { }
                }
            } catch (Throwable queryError) {
                info("[SnsRepost][WCX] legacy click locator failed: "
                        + queryError.getClass().getSimpleName());
            }

            String[] improveClickAnchors = {
                    "com.tencent.mm.plugin.sns.ui.improve.item.click.BaseImproveClick$register$2",
                    "com.tencent.mm.plugin.sns.ui.improve.item.click.BaseImproveClick$register$3",
                    "com.tencent.mm.plugin.sns.ui.improve.item.click.ImproveMultiPhotoClick$register$1$1$1"
            };
            for (String anchor : improveClickAnchors) {
                org.luckypray.dexkit.query.FindMethod clickQuery =
                        new org.luckypray.dexkit.query.FindMethod();
                org.luckypray.dexkit.query.matchers.MethodMatcher clickMatcher =
                        new org.luckypray.dexkit.query.matchers.MethodMatcher();
                clickMatcher.usingStrings(java.util.Arrays.asList(
                        "onMMMenuItemSelected", anchor));
                clickQuery.matcher(clickMatcher);
                try {
                    int before = clickMethods.size();
                    for (org.luckypray.dexkit.result.MethodData data : bridge.findMethod(clickQuery)) {
                        try { clickMethods.add(data.getMethodInstance(loader)); }
                        catch (Throwable ignored) { }
                    }
                    info("[SnsRepost][WCX] click locator anchor=" + anchor
                            + " added=" + (clickMethods.size() - before));
                } catch (Throwable queryError) {
                    info("[SnsRepost][WCX] click locator failed anchor=" + anchor
                            + " error=" + queryError.getClass().getSimpleName());
                }
            }

            int clickInstalled = 0;
            for (Method method : clickMethods) {
                Class<?>[] p = method.getParameterTypes();
                if (!"onMMMenuItemSelected".equals(method.getName())
                        || method.getReturnType() != void.class || p.length != 2
                        || !android.view.MenuItem.class.isAssignableFrom(p[0])
                        || p[1] != int.class || Modifier.isAbstract(method.getModifiers())
                        || Modifier.isNative(method.getModifiers())
                        || method.getDeclaringClass().isInterface()) continue;
                method.setAccessible(true);
                try {
                    hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.sns-repost.menu-click")
                            .intercept(chain -> {
                                Object result = chain.proceed();
                                try {
                                    Object rawItem = chain.getArg(0);
                                    if (!(rawItem instanceof android.view.MenuItem)) return result;
                                    android.view.MenuItem selected = (android.view.MenuItem) rawItem;
                                    if (selected.getItemId() != SNS_REPOST_MENU_ID) return result;
                                    SnsRepostTarget target = snsRepostTargets.remove(SNS_REPOST_MENU_ID);
                                    if (target == null || !target.consumed.compareAndSet(false, true)) {
                                        info("[SnsRepost][WCX] click target missing or already consumed");
                                        return result;
                                    }
                                    info("[SnsRepost][WCX] native menu click received");
                                    Activity activity = findActivity(target.anchor.getContext());
                                    if (activity == null || activity.isFinishing()
                                            || (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed())) {
                                        info("[SnsRepost][WCX] click activity unavailable");
                                        return result;
                                    }
                                    activity.runOnUiThread(() -> {
                                        try {
                                            if (!target.mediaPost) {
                                                Intent intent = new Intent();
                                                intent.setClassName(TARGET_PACKAGE,
                                                        "com.tencent.mm.plugin.sns.ui.SnsUploadUI");
                                                intent.putExtra("Ksnsupload_type", 9);
                                                intent.putExtra("Kdescription", target.text);
                                                activity.startActivity(intent);
                                                return;
                                            }
                                            SnsRepostMedia mediaResolver = snsRepostMedia;
                                            if (mediaResolver == null) {
                                                Toast.makeText(activity, "朋友圈媒体解析器未初始化",
                                                        Toast.LENGTH_SHORT).show();
                                                return;
                                            }
                                            mediaResolver.forward(activity, target.timeline,
                                                    target.text, target.snsType);
                                        } catch (Throwable error) {
                                            info("[SnsRepost][WCX] open editor failed: "
                                                    + error.getClass().getSimpleName());
                                            Toast.makeText(activity, "打开朋友圈编辑界面失败",
                                                    Toast.LENGTH_SHORT).show();
                                        }
                                    });
                                } catch (Throwable clickError) {
                                    info("[SnsRepost][WCX] click dispatch failed: "
                                            + clickError.getClass().getSimpleName());
                                }
                                return result;
                            });
                    clickInstalled++;
                    info("[SnsRepost][WCX] click hook installed: " + method.toGenericString());
                } catch (Throwable hookError) {
                    info("[SnsRepost][WCX] click hook failed: "
                            + hookError.getClass().getSimpleName());
                }
            }
            info("[SnsRepost][WCX] native menu click candidates=" + clickMethods.size());
            info("[SnsRepost][WCX] native menu click hooks installed=" + clickInstalled);
            info("[SnsRepost] WCX menu-create hooks installed=" + installed);
        } catch (Throwable error) {
            info("[SnsRepost] hook install failed: " + error.getClass().getSimpleName());
            snsRepostHooksInstalled.set(false);
        } finally {
            if (bridge != null) try { bridge.close(); } catch (Throwable ignored) { }
        }
    }

    private static Activity findActivity(Context context) {
        Context current = context;
        for (int i = 0; i < 8 && current != null; i++) {
            if (current instanceof Activity) return (Activity) current;
            if (current instanceof android.content.ContextWrapper) {
                current = ((android.content.ContextWrapper) current).getBaseContext();
            } else break;
        }
        return null;
    }

    private static Object findSnsTimeline(Object[] roots, ClassLoader loader, int depth,
            java.util.IdentityHashMap<Object, Boolean> seen) {
        if (roots == null || depth > 5) return null;
        for (Object value : roots) {
            if (value == null || seen.put(value, Boolean.TRUE) != null) continue;
            if ("com.tencent.mm.protocal.protobuf.TimeLineObject".equals(value.getClass().getName())) {
                return value;
            }
            if (value instanceof View) {
                Object found = findSnsTimeline(new Object[]{((View) value).getTag()}, loader,
                        depth + 1, seen);
                if (found != null) return found;
            }
            Class<?> type = value.getClass();
            String name = type.getName();
            if (name.startsWith("java.") || name.startsWith("android.")
                    || name.startsWith("kotlin.")) continue;
            for (Class<?> current = type; current != null && current != Object.class;
                    current = current.getSuperclass()) {
                for (Method candidate : current.getDeclaredMethods()) {
                    if (Modifier.isStatic(candidate.getModifiers())
                            || candidate.getParameterTypes().length != 0
                            || !"com.tencent.mm.protocal.protobuf.TimeLineObject"
                                    .equals(candidate.getReturnType().getName())) continue;
                    try {
                        candidate.setAccessible(true);
                        Object found = candidate.invoke(value);
                        if (found != null) return found;
                    } catch (Throwable ignored) { }
                }
                for (Field field : current.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    try {
                        field.setAccessible(true);
                        Object nested = field.get(value);
                        Object found = findSnsTimeline(new Object[]{nested}, loader,
                                depth + 1, seen);
                        if (found != null) return found;
                    } catch (Throwable ignored) { }
                }
            }
        }
        return null;
    }

    /**
     * WCX-compatible fallback: some ImproveTimeline rows expose SnsInfo rather
     * than the protobuf TimeLineObject directly. Resolve the native storage
     * object independently, then ask it for its TimeLineObject.
     */
    private static Object findSnsInfo(Object[] roots, int depth,
            java.util.IdentityHashMap<Object, Boolean> seen) {
        if (roots == null || depth > 5) return null;
        for (Object value : roots) {
            if (value == null || seen.put(value, Boolean.TRUE) != null) continue;
            if ("com.tencent.mm.plugin.sns.storage.SnsInfo".equals(value.getClass().getName())) {
                return value;
            }
            if (value.getClass().isArray()) {
                int count = java.lang.reflect.Array.getLength(value);
                for (int i = 0; i < count; i++) {
                    Object found = findSnsInfo(
                            new Object[]{java.lang.reflect.Array.get(value, i)},
                            depth + 1, seen);
                    if (found != null) return found;
                }
                continue;
            }
            if (value instanceof java.util.Collection) {
                for (Object nested : (java.util.Collection<?>) value) {
                    Object found = findSnsInfo(new Object[]{nested}, depth + 1, seen);
                    if (found != null) return found;
                }
                continue;
            }
            if (value instanceof View) {
                View view = (View) value;
                Object tagged = findSnsInfo(new Object[]{view.getTag()}, depth + 1, seen);
                if (tagged != null) return tagged;
                // ImproveTimeline custom views may carry their row model in fields.
                // Inspect only app/WeChat subclasses, never Android View internals.
                for (Class<?> current = value.getClass();
                        current != null && current != Object.class
                                && !current.getName().startsWith("android.");
                        current = current.getSuperclass()) {
                    for (Field field : current.getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()
                                || field.isSynthetic()) continue;
                        try {
                            field.setAccessible(true);
                            Object found = findSnsInfo(new Object[]{field.get(value)},
                                    depth + 1, seen);
                            if (found != null) return found;
                        } catch (Throwable ignored) { }
                    }
                }
                ViewParent parent = view.getParent();
                if (parent instanceof View) {
                    Object found = findSnsInfo(new Object[]{parent}, depth + 1, seen);
                    if (found != null) return found;
                }
                continue;
            }
            String name = value.getClass().getName();
            if (name.startsWith("java.") || name.startsWith("android.")
                    || name.startsWith("kotlin.")) continue;
            for (Class<?> current = value.getClass();
                    current != null && current != Object.class;
                    current = current.getSuperclass()) {
                for (Field field : current.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()
                            || field.isSynthetic()) continue;
                    try {
                        field.setAccessible(true);
                        Object found = findSnsInfo(new Object[]{field.get(value)},
                                depth + 1, seen);
                        if (found != null) return found;
                    } catch (Throwable ignored) { }
                }
            }
        }
        return null;
    }

    private static Object timelineFromSnsInfo(Object nativeInfo) {
        if (nativeInfo == null) return null;
        for (Class<?> current = nativeInfo.getClass();
                current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (!"getTimeLine".equals(method.getName())
                        || method.getParameterTypes().length != 0
                        || !"com.tencent.mm.protocal.protobuf.TimeLineObject"
                                .equals(method.getReturnType().getName())) continue;
                try {
                    method.setAccessible(true);
                    Object timeline = method.invoke(nativeInfo);
                    if (timeline != null) return timeline;
                } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    private static Object readNamedField(Object source, String name) {
        if (source == null) return null;
        for (Class<?> current = source.getClass(); current != null && current != Object.class;
                current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(source);
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static int readNumericField(Object source, String name) {
        Object value = readNamedField(source, name);
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private static String readSnsText(Object timeline) {
        Object value = readNamedField(timeline, "ContentDesc");
        return value instanceof String ? (String) value : "";
    }

    private static boolean hasSnsMedia(Object content) {
        if (content == null) return false;
        for (Class<?> current = content.getClass(); current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || !java.util.Collection.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(content);
                    if (value instanceof java.util.Collection && !((java.util.Collection<?>) value).isEmpty()) {
                        return true;
                    }
                } catch (Throwable ignored) { }
            }
        }
        return false;
    }


    // WCX-style single-message media menu: bind the exact native f9 message
    // from the message row's View.tag at menu creation, then consume that
    // binding on the matching menu click. This is deliberately separate from
    // the stable text-sharing popup path.
    private static final int CHAT_MEDIA_FORWARD_MENU_ID = 0x57435049;
    private final AtomicBoolean chatMediaMenuHooksInstalled = new AtomicBoolean(false);
    // WCX's proven selection model: the native click handler resolves the message
    // from the View captured during menu creation, rather than MenuItem identity.
    private volatile java.lang.ref.WeakReference<View> currentChatMediaView =
            new java.lang.ref.WeakReference<>(null);

    private static final class ChatMediaMenuBinding {
        final View anchor;
        final Object message;
        ChatMediaMenuBinding(View anchor, Object message) {
            this.anchor = anchor;
            this.message = message;
        }
    }

    private void installChatMediaMenuHooks(ClassLoader loader) {
        if (loader == null || !chatMediaMenuHooksInstalled.compareAndSet(false, true)) return;
        org.luckypray.dexkit.DexKitBridge bridge = null;
        int createCount = 0;
        int clickCount = 0;
        try {
            System.loadLibrary("dexkit");
            bridge = org.luckypray.dexkit.DexKitBridge.create(
                    hostContext.getApplicationInfo().sourceDir);

            org.luckypray.dexkit.query.FindMethod createQuery =
                    new org.luckypray.dexkit.query.FindMethod();
            org.luckypray.dexkit.query.matchers.MethodMatcher createMatcher =
                    new org.luckypray.dexkit.query.matchers.MethodMatcher();
            createMatcher.declaredClass("com.tencent.mm.ui.chatting.viewitems.",
                    org.luckypray.dexkit.query.enums.StringMatchType.Contains, false);
            createMatcher.returnType("void");
            createMatcher.paramCount(3);
            createMatcher.usingEqStrings("MicroMsg.ChattingItem", "msg is null!");
            createQuery.matcher(createMatcher);

            for (org.luckypray.dexkit.result.MethodData data : bridge.findMethod(createQuery)) {
                Method method;
                try { method = data.getMethodInstance(loader); }
                catch (Throwable ignored) { continue; }
                Class<?>[] p = method.getParameterTypes();
                // Match WCX SingleMessageMenuLocator: WeChat versions may declare
                // android.view.Menu rather than ContextMenu as the first parameter.
                if (method.getReturnType() != void.class || p.length != 3
                        || MenuItem.class.isAssignableFrom(p[0])
                        || !View.class.isAssignableFrom(p[1])
                        || !"android.view.ContextMenu$ContextMenuInfo".equals(p[2].getName())) continue;
                method.setAccessible(true);
                hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.chat-media.native-menu-create")
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            try {
                                Object rawMenu = chain.getArg(0);
                                Object rawView = chain.getArg(1);
                                if (!(rawMenu instanceof Menu) || !(rawView instanceof View)) return result;
                                View anchor = (View) rawView;
                                // Match WCX: the native selection callback obtains the exact
                                // row view captured at menu creation; it does not depend on
                                // MenuItem listener delivery or MenuItem object identity.
                                currentChatMediaView = new java.lang.ref.WeakReference<>(anchor);
                                Object message = resolveChatNativeMessage(anchor.getTag(), loader, 0,
                                        new java.util.IdentityHashMap<>());
                                int type = readChatNativeType(message);
                                if (message == null || (type != 3 && type != 43 && type != 62)) return result;
                                Menu menu = (Menu) rawMenu;
                                MenuItem item = menu.findItem(CHAT_MEDIA_FORWARD_MENU_ID);
                                if (item == null) {
                                    android.graphics.drawable.Drawable icon =
                                            anchor.getContext().getDrawable(android.R.drawable.ic_menu_share);
                                    Method addItem = null;
                                    for (Class<?> c = menu.getClass(); c != null && c != Object.class && addItem == null;
                                            c = c.getSuperclass()) {
                                        for (Method candidate : c.getDeclaredMethods()) {
                                            Class<?>[] candidateParams = candidate.getParameterTypes();
                                            if (candidateParams.length == 3 && (candidateParams[0] == int.class || candidateParams[0] == Integer.class)
                                                    && CharSequence.class.isAssignableFrom(candidateParams[1])
                                                    && android.graphics.drawable.Drawable.class.isAssignableFrom(candidateParams[2])
                                                    && MenuItem.class.isAssignableFrom(candidate.getReturnType())) {
                                                candidate.setAccessible(true);
                                                addItem = candidate;
                                                break;
                                            }
                                        }
                                    }
                                    if (addItem != null) {
                                        item = (MenuItem) addItem.invoke(menu, CHAT_MEDIA_FORWARD_MENU_ID,
                                                "分享到朋友圈", icon);
                                    } else {
                                        item = menu.add(0, CHAT_MEDIA_FORWARD_MENU_ID, 0, "分享到朋友圈");
                                    }
                                }
                                info("[ChatMomentsShare][WCX-menu] media item bound type=" + type
                                        + " messageClass=" + message.getClass().getName()
                                        + " dispatch=WCX-select-handler");
                            } catch (Throwable error) {
                                info("[ChatMomentsShare][WCX-menu] create skipped: "
                                        + error.getClass().getSimpleName());
                            }
                            return result;
                        });
                createCount++;
            }

            org.luckypray.dexkit.query.FindMethod clickQuery =
                    new org.luckypray.dexkit.query.FindMethod();
            org.luckypray.dexkit.query.matchers.MethodMatcher clickMatcher =
                    new org.luckypray.dexkit.query.matchers.MethodMatcher();
            clickMatcher.declaredClass("com.tencent.mm.ui.chatting.viewitems.",
                    org.luckypray.dexkit.query.enums.StringMatchType.Contains, false);
            clickMatcher.returnType("void");
            clickMatcher.paramTypes("android.view.MenuItem", "int");
            clickMatcher.usingEqStrings("MicroMsg.ChattingItem",
                    "context item select failed, null dataTag");
            clickQuery.matcher(clickMatcher);

            for (org.luckypray.dexkit.result.MethodData data : bridge.findMethod(clickQuery)) {
                Method method;
                try { method = data.getMethodInstance(loader); }
                catch (Throwable ignored) { continue; }
                Class<?>[] p = method.getParameterTypes();
                if (method.getReturnType() != void.class || p.length != 2
                        || !MenuItem.class.isAssignableFrom(p[0]) || p[1] != int.class) continue;
                method.setAccessible(true);
                hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.chat-media.native-menu-click")
                        .intercept(chain -> {
                            Object first = chain.getArg(0);
                            if (first instanceof MenuItem
                                    && ((MenuItem) first).getItemId() == CHAT_MEDIA_FORWARD_MENU_ID) {
                                View anchor = currentChatMediaView.get();
                                if (anchor == null) {
                                    info("[ChatMomentsShare][WCX-menu] native select has no current row view");
                                    return null;
                                }
                                Object message = resolveChatNativeMessage(anchor.getTag(), loader, 0,
                                        new java.util.IdentityHashMap<>());
                                int type = readChatNativeType(message);
                                info("[ChatMomentsShare][WCX-menu] native select dispatch type=" + type
                                        + " row=" + anchor.getClass().getName());
                                currentChatMediaView = new java.lang.ref.WeakReference<>(null);
                                if (message == null || (type != 3 && type != 43 && type != 62)) {
                                    Toast.makeText(anchor.getContext(), "未能读取这条图片或视频消息，请重新长按媒体消息",
                                            Toast.LENGTH_SHORT).show();
                                    return null;
                                }
                                ChatMomentsShare.shareNativeMessage(anchor, message);
                                return null;
                            }
                            return chain.proceed();
                        });
                clickCount++;
            }
            info("[ChatMomentsShare][WCX-menu] installed create=" + createCount
                    + " click=" + clickCount);
            if (createCount == 0 || clickCount == 0) chatMediaMenuHooksInstalled.set(false);
        } catch (Throwable error) {
            chatMediaMenuHooksInstalled.set(false);
            info("[ChatMomentsShare][WCX-menu] install failed: "
                    + error.getClass().getSimpleName());
        } finally {
            if (bridge != null) try { bridge.close(); } catch (Throwable ignored) { }
        }
    }

    private static Object resolveChatNativeMessage(Object source, ClassLoader loader, int depth,
            java.util.IdentityHashMap<Object, Boolean> seen) {
        if (source == null || depth > 3 || seen.put(source, Boolean.TRUE) != null) return null;
        if (source instanceof View) {
            return resolveChatNativeMessage(((View) source).getTag(), loader, depth + 1, seen);
        }
        String name = source.getClass().getName();
        if (name.startsWith("com.tencent.mm.storage.") && readChatMessageId(source) > 0L) return source;
        Class<?> current = source.getClass();
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(source);
                    Object found = resolveChatNativeMessage(value, loader, depth + 1, seen);
                    if (found != null) return found;
                } catch (Throwable ignored) { }
            }
            for (Method method : current.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers()) || method.getParameterTypes().length != 0
                        || !method.getReturnType().getName().startsWith("com.tencent.mm.storage.")) continue;
                try {
                    method.setAccessible(true);
                    Object value = method.invoke(source);
                    if (value != null && readChatMessageId(value) > 0L) return value;
                } catch (Throwable ignored) { }
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private static long readChatMessageId(Object message) {
        if (message == null) return 0L;
        for (String name : new String[]{"getMsgId", "getMsgID", "getId"}) {
            try {
                Method method = message.getClass().getMethod(name);
                Object value = method.invoke(message);
                if (value instanceof Number) return ((Number) value).longValue();
            } catch (Throwable ignored) { }
        }
        for (String name : new String[]{"field_msgId", "msgId", "msgID"}) {
            for (Class<?> c = message.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                try {
                    Field field = c.getDeclaredField(name);
                    field.setAccessible(true);
                    Object value = field.get(message);
                    if (value instanceof Number) return ((Number) value).longValue();
                } catch (Throwable ignored) { }
            }
        }
        return 0L;
    }

    private static int readChatNativeType(Object message) {
        if (message == null) return -1;
        try {
            Object value = message.getClass().getMethod("getType").invoke(message);
            if (value instanceof Number) return ((Number) value).intValue();
        } catch (Throwable ignored) { }
        for (String name : new String[]{"field_type", "type"}) {
            for (Class<?> c = message.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                try {
                    Field field = c.getDeclaredField(name);
                    field.setAccessible(true);
                    Object value = field.get(message);
                    if (value instanceof Number) return ((Number) value).intValue();
                } catch (Throwable ignored) { }
            }
        }
        return -1;
    }

    private void installChatMomentsShareHooks(long versionCode) {
        if (versionCode != 3202L && versionCode != 3204L) {
            info("[ChatMomentsShare] skipped: unsupported versionCode=" + versionCode);
            return;
        }
        if (!chatMomentsShareHooksInstalled.compareAndSet(false, true)) return;
        installSnsRepostHooks(hostClassLoader);
        installChatMediaMenuHooks(hostClassLoader);
        int longPressHooks = 0;
        int popupHooks = 0;
        try {
            ChatMomentsShare.setLogger(message -> info("[ChatMomentsShare] " + message));
            info("[ChatMomentsShare] diagnostic logger connected to LSPosed stream");
            installBubbleBindProbe(hostClassLoader);

            // WeChat 8.0.80 video row tag gp5.ac binds the real f9 message
            // through d(z61.l0, f9, cm5.d, Context). Capture that argument
            // at bind time instead of trying to recover it from the MVVM child View.
            try {
                Class<?> itemTagClass = Class.forName("gp5.ac", false, hostClassLoader);
                Class<?> nativeMessageClass = Class.forName(
                        "com.tencent.mm.storage.f9", false, hostClassLoader);
                int bindHooks = 0;
                for (Method candidate : itemTagClass.getDeclaredMethods()) {
                    Class<?>[] parameters = candidate.getParameterTypes();
                    if (!"d".equals(candidate.getName()) || parameters.length != 4
                            || parameters[1] != nativeMessageClass
                            || !parameters[0].getName().equals("z61.l0")
                            || !parameters[2].getName().equals("cm5.d")
                            || parameters[3] != Context.class) {
                        continue;
                    }
                    candidate.setAccessible(true);
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.video-message-bind")
                            .intercept(chain -> {
                                try {
                                    Object message = chain.getArg(1);
                                    if (message != null
                                            && nativeMessageClass.isInstance(message)) {
                                        Object rawType = null;
                                        try {
                                            Method getType = nativeMessageClass.getMethod("getType");
                                            rawType = getType.invoke(message);
                                        } catch (Throwable ignored) {
                                            try {
                                                Field typeField = nativeMessageClass.getDeclaredField("field_type");
                                                typeField.setAccessible(true);
                                                rawType = typeField.get(message);
                                            } catch (Throwable ignoredAgain) {
                                            }
                                        }
                                        int messageType = rawType instanceof Number
                                                ? ((Number) rawType).intValue() : -1;
                                        if (messageType == 43 || messageType == 62) {
                                            ChatMomentsShare.captureNativeMessage(message, "video");
                                            info("[ChatMomentsShare][video-message-bind] captured"
                                                    + " model=" + message.getClass().getName()
                                                    + " type=" + messageType);
                                        }
                                    }
                                } catch (Throwable captureError) {
                                    info("[ChatMomentsShare][video-message-bind] capture failed: "
                                            + captureError.getClass().getSimpleName());
                                }
                                return chain.proceed();
                            });
                    bindHooks++;
                }
                info("[ChatMomentsShare][video-message-bind] hooks=" + bindHooks
                        + " tagClass=" + itemTagClass.getName());
            } catch (Throwable bindHookError) {
                info("[ChatMomentsShare][video-message-bind] unavailable: "
                        + bindHookError.getClass().getSimpleName());
            }

            // WeChat's custom chat list may dispatch long-press gestures without
            // reaching View.performLongClick(). Observe Activity touch dispatch
            // before WeChat handles it, and cache only the visible text bubble
            // directly beneath the user's finger. No database or model access.
            try {
                Method dispatchTouch = Activity.class.getDeclaredMethod(
                        "dispatchTouchEvent", MotionEvent.class);
                dispatchTouch.setAccessible(true);
                hook(dispatchTouch)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.chatmoments.activity.touch")
                        .intercept(chain -> {
                            try {
                                Object activity = chain.getThisObject();
                                Object event = chain.getArg(0);
                                if (activity instanceof Activity && event instanceof MotionEvent
                                        && Looper.myLooper() == Looper.getMainLooper()) {
                                    ChatMomentsShare.onChatTouch(
                                            (Activity) activity, (MotionEvent) event);
                                }
                            } catch (Throwable touchError) {
                                info("[ChatMomentsShare] touch capture hook skipped: "
                                        + touchError.getClass().getSimpleName());
                            }
                            return chain.proceed();
                        });
                info("[ChatMomentsShare] Activity.dispatchTouchEvent capture hook installed");
            } catch (Throwable touchHookError) {
                info("[ChatMomentsShare] Activity touch hook unavailable: "
                        + touchHookError.getClass().getSimpleName());
            }

            // Fallback read-only probe on the actual image container. Some WeChat builds
            // dispatch touch events to the nested StretchFrameLayout without reaching the
            // ChattingImgMvvmView override above. Only inspect containers under image views.
            try {
                Class<?> imageContainerClass = Class.forName(
                        "com.tencent.mm.view.StretchFrameLayout", false, hostClassLoader);
                Method containerDispatch = imageContainerClass.getMethod(
                        "dispatchTouchEvent", MotionEvent.class);
                hook(containerDispatch)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.chatmoments.image-container.probe")
                        .intercept(chain -> {
                            try {
                                Object receiver = chain.getThisObject();
                                Object event = chain.getArg(0);
                                if (receiver instanceof View && event instanceof MotionEvent
                                        && receiver.getClass() == imageContainerClass
                                        && ((MotionEvent) event).getActionMasked()
                                                == MotionEvent.ACTION_DOWN
                                        && Looper.myLooper() == Looper.getMainLooper()) {
                                    View container = (View) receiver;
                                    View ancestor = container;
                                    boolean underImageView = false;
                                    StringBuilder parents = new StringBuilder();
                                    for (int depth = 0; depth < 8 && ancestor != null; depth++) {
                                        if (depth > 0) parents.append(">");
                                        parents.append(ancestor.getClass().getName());
                                        if ("com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingImgMvvmView"
                                                .equals(ancestor.getClass().getName())) {
                                            underImageView = true;
                                            break;
                                        }
                                        Object parent = ancestor.getParent();
                                        ancestor = parent instanceof View ? (View) parent : null;
                                    }
                                    if (underImageView) {
                                        Object itemTag = container.getTag();
                                        info("[ChatMomentsShare][image-container-probe] ACTION_DOWN"
                                                + " size=" + container.getWidth() + "x"
                                                + container.getHeight()
                                                + " tag=" + (itemTag == null ? "null"
                                                        : itemTag.getClass().getName())
                                                + " parents=" + parents);
                                        if (itemTag != null) {
                                            try {
                                                Method modelGetter = itemTag.getClass()
                                                        .getDeclaredMethod("c");
                                                modelGetter.setAccessible(true);
                                                Object model = modelGetter.invoke(itemTag);
                                                ChatMomentsShare.captureNativeMessage(model, "image");
                                                info("[ChatMomentsShare][image-container-model]"
                                                        + " tag=" + itemTag.getClass().getName()
                                                        + " getter=c()"
                                                        + " model=" + describeClassShape(
                                                                model == null ? null : model.getClass())
                                                        + " methodsFull=" + describeMethodSignatures(
                                                                model == null ? null : model.getClass()));
                                            } catch (Throwable modelError) {
                                                info("[ChatMomentsShare][image-container-model] probe="
                                                        + modelError.getClass().getSimpleName());
                                            }
                                        }
                                    }
                                }
                            } catch (Throwable probeError) {
                                info("[ChatMomentsShare][image-container-probe] skipped="
                                        + probeError.getClass().getSimpleName());
                            }
                            return chain.proceed();
                        });
                info("[ChatMomentsShare] image container fallback probe installed");
            } catch (Throwable imageContainerHookError) {
                info("[ChatMomentsShare] image container fallback probe unavailable: "
                        + imageContainerHookError.getClass().getSimpleName());
            }

            // Capture on the actual WeChat message text widget, rather than
            // reverse-hit-testing the whole Activity hierarchy.
            try {
                Class<?> bubbleClass = Class.forName(
                        "com.tencent.mm.ui.widget.MMNeat7extView", false, hostClassLoader);
                Method bubbleDispatch = bubbleClass.getMethod(
                        "dispatchTouchEvent", MotionEvent.class);
                bubbleDispatch.setAccessible(true);
                hook(bubbleDispatch)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.chatmoments.bubble.touch")
                        .intercept(chain -> {
                            Object target = chain.getThisObject();
                            Object event = chain.getArg(0);
                            if (target instanceof View && event instanceof MotionEvent
                                    && Looper.myLooper() == Looper.getMainLooper()) {
                                ChatMomentsShare.onBubbleTouch(
                                        (View) target, (MotionEvent) event);
                            }
                            return chain.proceed();
                        });
                info("[ChatMomentsShare] exact MMNeat7extView touch hook installed");
            } catch (Throwable bubbleTouchError) {
                info("[ChatMomentsShare] exact bubble touch hook unavailable: "
                        + bubbleTouchError.getClass().getSimpleName());
            }

            // Read-only image message view probe, kept separate from text sharing.
            // It records holder/model type signatures without reading message contents or file paths.
            try {
                Class<?> imageViewClass = Class.forName(
                        "com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingImgMvvmView",
                        false, hostClassLoader);
                Method imageDispatch = imageViewClass.getMethod(
                        "dispatchTouchEvent", MotionEvent.class);
                hook(imageDispatch)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.chatmoments.image-view.probe")
                        .intercept(chain -> {
                            try {
                                Object receiver = chain.getThisObject();
                                Object event = chain.getArg(0);
                                if (receiver != null && receiver.getClass() == imageViewClass
                                        && receiver instanceof View && event instanceof MotionEvent
                                        && ((MotionEvent) event).getActionMasked()
                                                == MotionEvent.ACTION_DOWN
                                        && Looper.myLooper() == Looper.getMainLooper()) {
                                    View target = (View) receiver;
                                    Object getterHolder = null;
                                    Object fieldHolder = null;
                                    try {
                                        Method getHolder = imageViewClass.getMethod("getHolder");
                                        getterHolder = getHolder.invoke(receiver);
                                    } catch (Throwable error) {
                                        info("[ChatMomentsShare][image-view-probe] getHolder failed="
                                                + error.getClass().getSimpleName());
                                    }
                                    try {
                                        Field holderField = imageViewClass.getDeclaredField("f");
                                        holderField.setAccessible(true);
                                        fieldHolder = holderField.get(receiver);
                                    } catch (Throwable error) {
                                        info("[ChatMomentsShare][image-view-probe] field f read failed="
                                                + error.getClass().getSimpleName());
                                    }
                                    info("[ChatMomentsShare][image-view-probe] ACTION_DOWN"
                                            + " view=" + describeClassShape(imageViewClass)
                                            + " getterHolder=" + describeClassShape(
                                                    getterHolder == null ? null : getterHolder.getClass())
                                            + " fieldF=" + describeClassShape(
                                                    fieldHolder == null ? null : fieldHolder.getClass())
                                            + " getterSameAsField=" + (getterHolder == fieldHolder)
                                            + " size=" + target.getWidth() + "x"
                                            + target.getHeight());
                                    // Read only View-typed holder members and report runtime
                                    // class/tag/parent signatures. Never read tag values.
                                    if (getterHolder != null) {
                                        for (Field member : getterHolder.getClass().getDeclaredFields()) {
                                            if (!View.class.isAssignableFrom(member.getType())) continue;
                                            try {
                                                member.setAccessible(true);
                                                Object child = member.get(getterHolder);
                                                if (child instanceof View) {
                                                    View childView = (View) child;
                                                    Object childTag = childView.getTag();
                                                    info("[ChatMomentsShare][image-holder-view] field="
                                                            + member.getName()
                                                            + " class=" + childView.getClass().getName()
                                                            + " size=" + childView.getWidth() + "x"
                                                            + childView.getHeight()
                                                            + " tagClass=" + (childTag == null ? "null"
                                                                    : childTag.getClass().getName())
                                                            + " tagShape=" + (childTag == null ? "null"
                                                                    : describeClassShape(childTag.getClass()))
                                                            + " path=" + describeViewPath(childView, 6));
                                                } else {
                                                    info("[ChatMomentsShare][image-holder-view] field="
                                                            + member.getName() + " value=null");
                                                }
                                            } catch (Throwable error) {
                                                info("[ChatMomentsShare][image-holder-view] field="
                                                        + member.getName() + " read="
                                                        + error.getClass().getSimpleName());
                                            }
                                        }
                                    }
                                    // The image holder's StretchFrameLayout carries the
                                    // WeChat item tag (vs). Probe its zero-arg c() getter
                                    // and report only the returned model's class signature.
                                    try {
                                        View itemContainer = null;
                                        for (Field member : getterHolder.getClass().getDeclaredFields()) {
                                            if (!View.class.isAssignableFrom(member.getType())) continue;
                                            if (!"b".equals(member.getName())) continue;
                                            member.setAccessible(true);
                                            Object value = member.get(getterHolder);
                                            if (value instanceof View) itemContainer = (View) value;
                                            break;
                                        }
                                        Object itemTag = itemContainer == null ? null : itemContainer.getTag();
                                        if (itemTag != null) {
                                            Method modelGetter = itemTag.getClass().getDeclaredMethod("c");
                                            modelGetter.setAccessible(true);
                                            Object model = modelGetter.invoke(itemTag);
                                            // The exact ChattingImgMvvmView holder exposes the
                                            // real f9 message through itemTag.c(). Capture it here:
                                            // the zero-sized nested container does not reliably
                                            // receive ACTION_DOWN on this WeChat build.
                                            if (model != null) {
                                                ChatMomentsShare.captureNativeMessage(model, "image");
                                                info("[ChatMomentsShare][image-item-model] native f9 message captured");
                                            }
                                            info("[ChatMomentsShare][image-item-model] tag="
                                                    + itemTag.getClass().getName()
                                                    + " getter=c()"
                                                    + " model=" + describeClassShape(
                                                            model == null ? null : model.getClass())
                                                    + " methodsFull=" + describeMethodSignatures(
                                                            model == null ? null : model.getClass()));
                                            // Inspect the additional u2 relation discovered in the
                                            // complete f9 field list. Never log message text or paths.
                                            if (model != null) {
                                                for (String stringFieldName : new String[]{"A2", "x2", "y2", "z2"}) {
                                                    try {
                                                        Field stringField = model.getClass()
                                                                .getDeclaredField(stringFieldName);
                                                        stringField.setAccessible(true);
                                                        Object stringValue = stringField.get(model);
                                                        info("[ChatMomentsShare][image-model-string-field] field="
                                                                + stringFieldName
                                                                + " null=" + (stringValue == null)
                                                                + " length=" + (stringValue instanceof String
                                                                        ? ((String) stringValue).length() : -1));
                                                    } catch (Throwable stringFieldError) {
                                                        info("[ChatMomentsShare][image-model-string-field] field="
                                                                + stringFieldName + " probe="
                                                                + stringFieldError.getClass().getSimpleName());
                                                    }
                                                }
                                                // Enumerate every String/CharSequence member on the live f9 model.
                                                // Report only shape metadata (length/path-like/extension), never the value.
                                                for (Field candidate : model.getClass().getDeclaredFields()) {
                                                    Class<?> candidateType = candidate.getType();
                                                    if (!String.class.isAssignableFrom(candidateType)
                                                            && !CharSequence.class.isAssignableFrom(candidateType)) {
                                                        continue;
                                                    }
                                                    try {
                                                        candidate.setAccessible(true);
                                                        Object rawValue = candidate.get(model);
                                                        String candidateValue = rawValue == null ? null : rawValue.toString();
                                                        String lowerValue = candidateValue == null
                                                                ? "" : candidateValue.toLowerCase(java.util.Locale.ROOT);
                                                        String extension = "none";
                                                        int dot = lowerValue.lastIndexOf('.');
                                                        if (dot >= 0 && lowerValue.length() - dot <= 6) {
                                                            extension = lowerValue.substring(dot);
                                                        }
                                                        info("[ChatMomentsShare][image-model-string-scan] field="
                                                                + candidate.getName()
                                                                + " null=" + (candidateValue == null)
                                                                + " length=" + (candidateValue == null ? -1 : candidateValue.length())
                                                                + " pathLike=" + (candidateValue != null
                                                                        && (candidateValue.contains("/") || candidateValue.contains("\\\\")
                                                                                || lowerValue.startsWith("file:")))
                                                                + " extension=" + extension);
                                                    } catch (Throwable scanError) {
                                                        info("[ChatMomentsShare][image-model-string-scan] field="
                                                                + candidate.getName() + " probe="
                                                                + scanError.getClass().getSimpleName());
                                                    }
                                                }
                                                // The live f9 model has no populated String fields, but its
                                                // zero-argument String getters may resolve media metadata from
                                                // backing records. Invoke only String/CharSequence getters and
                                                // log shape metadata, never returned text or file paths.
                                                int stringGetterCount = 0;
                                                for (Method getter : model.getClass().getDeclaredMethods()) {
                                                    if (Modifier.isStatic(getter.getModifiers())
                                                            || getter.getParameterTypes().length != 0
                                                            || (!String.class.isAssignableFrom(getter.getReturnType())
                                                                    && !CharSequence.class.isAssignableFrom(getter.getReturnType()))) {
                                                        continue;
                                                    }
                                                    if (stringGetterCount++ >= 40) break;
                                                    try {
                                                        getter.setAccessible(true);
                                                        Object getterValue = getter.invoke(model);
                                                        String getterText = getterValue == null ? null : getterValue.toString();
                                                        String lowerGetterText = getterText == null ? ""
                                                                : getterText.toLowerCase(java.util.Locale.ROOT);
                                                        String getterExtension = "none";
                                                        int getterDot = lowerGetterText.lastIndexOf('.');
                                                        if (getterDot >= 0 && lowerGetterText.length() - getterDot <= 6) {
                                                            getterExtension = lowerGetterText.substring(getterDot);
                                                        }
                                                        int slashCount = 0;
                                                        int backslashCount = 0;
                                                        int whitespaceCount = 0;
                                                        if (getterText != null) {
                                                            for (int charIndex = 0; charIndex < getterText.length(); charIndex++) {
                                                                char currentChar = getterText.charAt(charIndex);
                                                                if (currentChar == '/') slashCount++;
                                                                else if (currentChar == '\\') backslashCount++;
                                                                if (Character.isWhitespace(currentChar)) whitespaceCount++;
                                                            }
                                                        }
                                                        boolean imageExtensionHint = lowerGetterText.contains(".jpg")
                                                                || lowerGetterText.contains(".jpeg")
                                                                || lowerGetterText.contains(".png")
                                                                || lowerGetterText.contains(".webp")
                                                                || lowerGetterText.contains(".gif")
                                                                || lowerGetterText.contains(".heic");
                                                        info("[ChatMomentsShare][image-model-string-getter] method="
                                                                + getter.getName()
                                                                + " null=" + (getterText == null)
                                                                + " length=" + (getterText == null ? -1 : getterText.length())
                                                                + " pathLike=" + (getterText != null
                                                                        && (slashCount > 0 || backslashCount > 0
                                                                                || lowerGetterText.startsWith("file:")
                                                                                || lowerGetterText.startsWith("https:")))
                                                                + " slashCount=" + slashCount
                                                                + " backslashCount=" + backslashCount
                                                                + " whitespaceCount=" + whitespaceCount
                                                                + " startsXml=" + (getterText != null && getterText.trim().startsWith("<"))
                                                                + " startsJson=" + (getterText != null
                                                                        && (getterText.trim().startsWith("{") || getterText.trim().startsWith("[")))
                                                                + " uriScheme=" + (getterText != null
                                                                        && (lowerGetterText.startsWith("file:")
                                                                                || lowerGetterText.startsWith("content:")
                                                                                || lowerGetterText.startsWith("https:")
                                                                                || lowerGetterText.startsWith("http:")))
                                                                + " imageExtensionHint=" + imageExtensionHint
                                                                + " extension=" + getterExtension);
                                                    } catch (Throwable getterError) {
                                                        info("[ChatMomentsShare][image-model-string-getter] method="
                                                                + getter.getName() + " probe="
                                                                + getterError.getClass().getSimpleName());
                                                    }
                                                }
                                                for (String relationName : new String[]{"r2", "s2", "t2", "u2"}) {
                                                    try {
                                                        Field relation = model.getClass()
                                                                .getDeclaredField(relationName);
                                                        relation.setAccessible(true);
                                                        Object related = relation.get(model);
                                                        info("[ChatMomentsShare][image-model-relation] field="
                                                                + relationName
                                                                + " declared=" + relation.getType().getName()
                                                                + " runtime=" + (related == null ? "null"
                                                                        : describeClassShape(related.getClass())));
                                                        // r2 is quote-related; only inspect u2's direct
                                                        // non-text member types as a possible media relation.
                                                        if ("u2".equals(relationName) && related != null) {
                                                            for (Field nested : related.getClass().getDeclaredFields()) {
                                                                if (nested.getType().isPrimitive()
                                                                        || nested.getType().equals(String.class)) {
                                                                    continue;
                                                                }
                                                                try {
                                                                    nested.setAccessible(true);
                                                                    Object nestedValue = nested.get(related);
                                                                    info("[ChatMomentsShare][image-model-nested] parent=u2"
                                                                            + " field=" + nested.getName()
                                                                            + " declared=" + nested.getType().getName()
                                                                            + " runtime=" + (nestedValue == null ? "null"
                                                                                    : describeClassShape(nestedValue.getClass())));
                                                                } catch (Throwable nestedError) {
                                                                    info("[ChatMomentsShare][image-model-nested] parent=u2"
                                                                            + " field=" + nested.getName()
                                                                            + " probe=" + nestedError.getClass().getSimpleName());
                                                                }
                                                            }
                                                        }
                                                    } catch (Throwable relationError) {
                                                        info("[ChatMomentsShare][image-model-relation] field="
                                                                + relationName + " probe="
                                                                + relationError.getClass().getSimpleName());
                                                    }
                                                }
                                            }
                                        } else {
                                            info("[ChatMomentsShare][image-item-model] item tag unavailable");
                                        }
                                    } catch (Throwable modelProbeError) {
                                        info("[ChatMomentsShare][image-item-model] probe="
                                                + modelProbeError.getClass().getSimpleName());
                                    }
                                    ChatMomentsShare.logVideoAncestorShapes(target);
                                }
                            } catch (Throwable probeError) {
                                info("[ChatMomentsShare][image-view-probe] skipped="
                                        + probeError.getClass().getSimpleName());
                            }
                            return chain.proceed();
                        });
                info("[ChatMomentsShare] exact ChattingImgMvvmView probe installed");
            } catch (Throwable imageProbeError) {
                info("[ChatMomentsShare] image view probe unavailable: "
                        + imageProbeError.getClass().getSimpleName());
            }

            // Target the concrete video message view observed in WeChat 8.0.80.
            // This bypasses Activity-level hit testing, which is unreliable when
            // WeChat's taskbar/multitask container applies view transforms.
            try {
                Class<?> videoViewClass = Class.forName(
                        "com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingVideoMvvmView",
                        false, hostClassLoader);
                Method videoDispatch = videoViewClass.getMethod(
                        "dispatchTouchEvent", MotionEvent.class);
                hook(videoDispatch)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.chatmoments.video-view.touch")
                        .intercept(chain -> {
                            try {
                                Object receiver = chain.getThisObject();
                                Object event = chain.getArg(0);
                                if (receiver != null && receiver.getClass() == videoViewClass
                                        && receiver instanceof View && event instanceof MotionEvent
                                        && ((MotionEvent) event).getActionMasked()
                                                == MotionEvent.ACTION_DOWN
                                        && Looper.myLooper() == Looper.getMainLooper()) {
                                    View target = (View) receiver;
                                     // WCX reads the selected native message from the long-press row tag.
                                     // Run this on the video view's own ACTION_DOWN path.
                                     captureVideoMessageFromViewTags(target);
                                    int[] location = new int[2];
                                    target.getLocationOnScreen(location);
                                    StringBuilder ancestry = new StringBuilder();
                                    View current = target;
                                    Class<?> rowClass = null;
                                    for (int level = 0; current != null && level < 12; level++) {
                                        if (level > 0) ancestry.append(">");
                                        ancestry.append(current.getClass().getName())
                                                .append("@").append(current.getWidth())
                                                .append("x").append(current.getHeight());
                                        if (current != target && current.getClass().getName()
                                                .startsWith("com.tencent.mm.ui.chatting.viewitems.")) {
                                            rowClass = current.getClass();
                                        }
                                        ViewParent parent = current.getParent();
                                        current = parent instanceof View ? (View) parent : null;
                                    }
                                    info("[ChatMomentsShare][video-view-touch] ACTION_DOWN"
                                            + " screen=" + location[0] + "," + location[1]
                                            + " size=" + target.getWidth() + "x"
                                            + target.getHeight() + " ancestry=" + ancestry);
                                    Object holder = null;
                                    try {
                                        Method getHolder = videoViewClass.getMethod("getHolder");
                                        holder = getHolder.invoke(receiver);
                                    } catch (Throwable holderError) {
                                        info("[ChatMomentsShare][video-holder] getter failed: "
                                                + holderError.getClass().getSimpleName());
                                    }
                                    Class<?> holderClass = holder == null ? null : holder.getClass();
                                    Class<?> modelClass = null;
                                    try {
                                        // Field h is hp5.p0 (an OnLayoutChangeListener), not the message model.
                                        // Keep it as a class-only diagnostic; never cache it as a message.
                                        Field modelField = videoViewClass.getDeclaredField("h");
                                        modelField.setAccessible(true);
                                        Object model = modelField.get(receiver);
                                        modelClass = model == null ? null : model.getClass();
                                    } catch (Throwable modelError) {
                                        info("[ChatMomentsShare][video-model] field inspection failed: "
                                                + modelError.getClass().getSimpleName());
                                    }
                                    info("[ChatMomentsShare][video-view-shape] view="
                                            + describeClassShape(videoViewClass)
                                            + " row=" + describeClassShape(rowClass)
                                            + " holder=" + describeClassShape(holderClass)
                                            + " model=" + describeClassShape(modelClass));
                                    ChatMomentsShare.logVideoAncestorShapes(target);
                                }
                            } catch (Throwable probeError) {
                                info("[ChatMomentsShare][video-view-touch] probe skipped: "
                                        + probeError.getClass().getSimpleName());
                            }
                            return chain.proceed();
                        });
                info("[ChatMomentsShare] exact ChattingVideoMvvmView touch probe installed");

                // The view's e(r91.p,r91.p) binding method receives MVVM row state.
                // Inspect runtime argument graphs to locate the actual f9 native message;
                // do not assume the listener field h is the message.
                try {
                    Class<?> bindingType = Class.forName("r91.p", false, hostClassLoader);
                    Method bindMethod = videoViewClass.getDeclaredMethod(
                            "e", bindingType, bindingType);
                    bindMethod.setAccessible(true);
                    hook(bindMethod)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.video-view.binding")
                            .intercept(chain -> {
                                try {
                                    Object receiver = chain.getThisObject();
                                    if (receiver != null) {
                                        Object first = chain.getArg(0);
                                        Object second = chain.getArg(1);
                                        info("[ChatMomentsShare][video-binding] arg0="
                                                + describeClassShape(first == null ? null : first.getClass())
                                                + " graph0=" + describeVideoRuntimeGraph(first)
                                                + " arg1="
                                                + describeClassShape(second == null ? null : second.getClass())
                                                + " graph1=" + describeVideoRuntimeGraph(second));
                                        Object nativeMessage = findVideoNativeMessage(first, second);
                                        if (nativeMessage != null) {
                                            ChatMomentsShare.captureNativeMessage(nativeMessage, "video");
                                            info("[ChatMomentsShare][video-binding] native f9 message captured");
                                        }
                                    }
                                } catch (Throwable bindingError) {
                                    info("[ChatMomentsShare][video-binding] probe="
                                            + bindingError.getClass().getSimpleName());
                                }
                                return chain.proceed();
                            });
                    info("[ChatMomentsShare] video MVVM binding probe installed");
                } catch (Throwable bindingHookError) {
                    info("[ChatMomentsShare] video MVVM binding hook unavailable: "
                            + bindingHookError.getClass().getSimpleName());
                }
            } catch (Throwable videoProbeError) {
                info("[ChatMomentsShare] video view touch probe unavailable: "
                        + videoProbeError.getClass().getSimpleName());
            }

            for (Method candidate : View.class.getDeclaredMethods()) {
                if (!"performLongClick".equals(candidate.getName())
                        || candidate.getReturnType() != boolean.class) continue;
                try {
                    candidate.setAccessible(true);
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.longpress." + candidate.getParameterCount())
                            .intercept(chain -> {
                                try {
                                    Object receiver = chain.getThisObject();
                                    if (receiver instanceof View
                                            && Looper.myLooper() == Looper.getMainLooper()) {
                                        ChatMomentsShare.onLongPress((View) receiver);
                                    }
                                } catch (Throwable ignored) { }
                                return chain.proceed();
                            });
                    longPressHooks++;
                } catch (Throwable hookError) {
                    info("[ChatMomentsShare] long-press hook skipped: "
                            + hookError.getClass().getSimpleName());
                }
            }

            for (Method candidate : android.widget.PopupWindow.class.getDeclaredMethods()) {
                String name = candidate.getName();
                if (!"showAsDropDown".equals(name) && !"showAtLocation".equals(name)) continue;
                try {
                    candidate.setAccessible(true);
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.popup." + name + "." + candidate.getParameterCount())
                            .intercept(chain -> {
                                android.widget.PopupWindow popup =
                                        (android.widget.PopupWindow) chain.getThisObject();
                                View anchor = null;
                                if ("showAsDropDown".equals(name) && candidate.getParameterCount() > 0) {
                                    Object firstArg = chain.getArg(0);
                                    if (firstArg instanceof View) anchor = (View) firstArg;
                                }
                                if (Looper.myLooper() == Looper.getMainLooper()) {
                                    try { ChatMomentsShare.preparePopup(popup, anchor); }
                                    catch (Throwable ignored) { }
                                }
                                Object result = chain.proceed();
                                if (Looper.myLooper() == Looper.getMainLooper()) {
                                    try { ChatMomentsShare.preparePopup(popup, anchor); }
                                    catch (Throwable ignored) { }
                                }
                                return result;
                            });
                    popupHooks++;
                } catch (Throwable hookError) {
                    info("[ChatMomentsShare] popup hook skipped: "
                            + name + "/" + candidate.getParameterCount() + " "
                            + hookError.getClass().getSimpleName());
                }
            }
            if (longPressHooks == 0 || popupHooks == 0) {
                chatMomentsShareHooksInstalled.set(false);
                info("[ChatMomentsShare] hook incomplete: longPress=" + longPressHooks
                        + " popup=" + popupHooks);
                return;
            }
            info("[ChatMomentsShare] hooks installed: bindProbe="
                    + bubbleBindProbeInstalled.get() + " longPress=" + longPressHooks
                    + " popup=" + popupHooks + " build=3202");
        } catch (Throwable error) {
            chatMomentsShareHooksInstalled.set(false);
            info("[ChatMomentsShare] installation failed: " + error.getClass().getSimpleName());
        }
    }

    /**
     * Development probe for the exact message-view binding path.
     * It records class/method names only (never message text or identifiers), so
     * the next implementation can bind the native message model to the rendered bubble.
     */
    private volatile ClassLoader hostClassLoader;

    private final BoundedSet<String> recyclerBindLogged = new BoundedSet<>(160);

    /**
     * Read-only probe at RecyclerView.Adapter.bindViewHolder, the common final
     * binding boundary for RecyclerView-backed chat and favorites lists. It logs
     * adapter/holder/itemView class names and positions only; no message data.
     */
    private void installBubbleBindProbe(ClassLoader loader) {
        hostClassLoader = loader;
        if (!bubbleBindProbeInstalled.compareAndSet(false, true)) return;
        int hooked = 0;
        String[] adapterNames = {
                "androidx.recyclerview.widget.RecyclerView$Adapter",
                "android.support.v7.widget.RecyclerView$Adapter"
        };
        try {
            for (String adapterName : adapterNames) {
                try {
                    Class<?> adapterClass = Class.forName(adapterName, false, loader);
                    Class<?> holderClass = null;
                    for (Class<?> nested : adapterClass.getDeclaringClass().getDeclaredClasses()) {
                        if ("ViewHolder".equals(nested.getSimpleName())) {
                            holderClass = nested;
                            break;
                        }
                    }
                    if (holderClass == null) {
                        info("[ChatMomentsShare] RecyclerView holder type unavailable: " + adapterName);
                        continue;
                    }
                    final Class<?> boundHolderClass = holderClass;
                    for (Method candidate : adapterClass.getDeclaredMethods()) {
                        Class<?>[] params = candidate.getParameterTypes();
                        if (!"bindViewHolder".equals(candidate.getName())
                                || params.length != 2
                                || !params[0].equals(boundHolderClass)
                                || params[1] != int.class
                                || Modifier.isStatic(candidate.getModifiers())) continue;
                        try {
                            candidate.setAccessible(true);
                            hook(candidate)
                                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                    .setId("wechatplus.chatmoments.recycler-bind."
                                            + adapterName.replace('$', '.') + "."
                                            + candidate.getParameterCount())
                                    .intercept(chain -> {
                                        Object result = chain.proceed();
                                        try {
                                            Object adapter = chain.getThisObject();
                                            Object holder = chain.getArg(0);
                                            int position = ((Number) chain.getArg(1)).intValue();
                                            Object itemView = null;
                                            try {
                                                Field field = boundHolderClass.getField("itemView");
                                                itemView = field.get(holder);
                                            } catch (Throwable ignored) {
                                                try {
                                                    Method getter = holder.getClass().getMethod("getItemView");
                                                    itemView = getter.invoke(holder);
                                                } catch (Throwable ignoredAgain) { }
                                            }
                                            String line = "[ChatMomentsShare][recycler-bind] adapter="
                                                    + (adapter == null ? "null" : adapter.getClass().getName())
                                                    + " holder=" + (holder == null ? "null" : holder.getClass().getName())
                                                    + " itemView=" + (itemView == null ? "unknown" : itemView.getClass().getName())
                                                    + " position=" + position;
                                            if (recyclerBindLogged.add(line.substring(0, line.indexOf(" position=")))) {
                                                Log.i(TAG, line);
                                            }
                                        } catch (Throwable probeError) {
                                            Log.w(TAG, "[ChatMomentsShare] recycler bind probe skipped: "
                                                    + probeError.getClass().getSimpleName());
                                        }
                                        return result;
                                    });
                            hooked++;
                        } catch (Throwable hookError) {
                            info("[ChatMomentsShare] RecyclerView bind hook skipped: "
                                    + hookError.getClass().getSimpleName());
                        }
                    }
                } catch (ClassNotFoundException absent) {
                    info("[ChatMomentsShare] RecyclerView adapter not present: " + adapterName);
                }
            }
            info("[ChatMomentsShare] RecyclerView binding probe installed: hookedMethods="
                    + hooked + " (chat/favorites view types only; content omitted)");
        } catch (Throwable error) {
            bubbleBindProbeInstalled.set(false);
            info("[ChatMomentsShare] RecyclerView binding probe unavailable: "
                    + error.getClass().getSimpleName());
        }
    }

    private void installWindowLifecycleProbe() {
        if (!windowLifecycleProbeInstalled.compareAndSet(false, true)) return;
        try {
            // Observe real user clicks only inside the known long-press popup.
            // The original performClick implementation is always called unchanged.
            try {
                Method performClick = View.class.getDeclaredMethod("performClick");
                performClick.setAccessible(true);
                hook(performClick)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.share.popup.performClick")
                        .intercept(chain -> {
                            Object receiver = chain.getThisObject();
                            if (receiver instanceof View) {
                                String description = ShareUiProbe.describePopupMenuClick(
                                        (View) receiver);
                                if (description != null) info(description);
                            }
                            return chain.proceed();
                        });
                info("[ShareProbe] popup menu click observer installed");
            } catch (Throwable clickHookError) {
                info("[ShareProbe] popup menu click observer unavailable: "
                        + clickHookError.getClass().getName());
            }

            Class<?> manager = Class.forName("android.view.WindowManagerGlobal");
            int hooked = 0;
            for (Method candidate : manager.getDeclaredMethods()) {
                String name = candidate.getName();
                if (!("addView".equals(name) || name.startsWith("removeView"))) continue;
                Class<?>[] parameters = candidate.getParameterTypes();
                if (parameters.length == 0 || !View.class.isAssignableFrom(parameters[0])) continue;
                try {
                    candidate.setAccessible(true);
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.share.window." + name + "." + parameters.length)
                            .intercept(chain -> {
                                Object result = chain.proceed();
                                try {
                                    Object first = chain.getArg(0);
                                    if (first instanceof View) {
                                        int type = -1;
                                        if (parameters.length > 1
                                                && chain.getArg(1) instanceof android.view.WindowManager.LayoutParams) {
                                            type = ((android.view.WindowManager.LayoutParams) chain.getArg(1)).type;
                                        }
                                        // PopupWindow and attached dialogs normally use the
                                        // application sub-window range (1000-1999). Avoid
                                        // scanning ordinary Activity decor roots.
                                        if (type >= 1000 && type <= 1999) {
                                            View root = (View) first;
                                            if ("addView".equals(name)) {
                                                // WeChat may use different application-subwindow
                                                // types for its long-press menu. Do not assume type=1000
                                                // or a single PopupDecorView implementation.
                                                final String rootClass = root.getClass().getName();
                                                if (rootClass.contains("Popup")
                                                        || rootClass.contains("DecorView")) {
                                                    info("[ChatMomentsShare] popup root matched type="
                                                            + type + " root=" + rootClass
                                                            + " attached=" + root.isAttachedToWindow()
                                                            + " children=" + (root instanceof android.view.ViewGroup
                                                                    ? ((android.view.ViewGroup) root).getChildCount() : 0));
                                                    Runnable inspectShareMenu = () -> {
                                                        info("[ChatMomentsShare] scheduled popup inspection running root="
                                                                + root.getClass().getName());
                                                        ChatMomentsShare.prepareWindowRoot(root);
                                                    };
                                                    // addView has returned, and WeChat has already built the
                                                    // PopupDecorView hierarchy. Inspect immediately on the UI
                                                    // thread, then retry after layout in case children arrive late.
                                                    if (Looper.myLooper() == Looper.getMainLooper()) {
                                                        inspectShareMenu.run();
                                                    } else {
                                                        root.post(inspectShareMenu);
                                                    }
                                                    root.post(inspectShareMenu);
                                                    root.postDelayed(inspectShareMenu, 80L);
                                                    root.postDelayed(inspectShareMenu, 240L);
                                                }
                                            }
                                            if ("addView".equals(name)) {
                                                ShareUiProbe.Logger probeLogger =
                                                        message -> info("Share UI probe event: " + message);
                                                // addView runs before the popup has completed its
                                                // measure/layout pass. Capture once immediately and
                                                // once on the next UI queue turn, when dimensions
                                                // and visibility should be meaningful.
                                                ShareUiProbe.inspectWindowRoot(root, "addView",
                                                        type, probeLogger);
                                                final int popupType = type;
                                                root.post(() -> ShareUiProbe.inspectWindowRoot(
                                                        root, "afterLayout", popupType, probeLogger));
                                            } else {
                                                info("[ShareProbe] window-root event=removeView type="
                                                        + type + " root=" + root.getClass().getName());
                                            }
                                        }
                                    }
                                } catch (Throwable probeError) {
                                    info("Share UI window lifecycle probe skipped: "
                                            + probeError.getClass().getName());
                                }
                                return result;
                            });
                    hooked++;
                } catch (Throwable methodError) {
                    info("Share UI window hook skipped: " + name + "/" + parameters.length
                            + " reason=" + methodError.getClass().getName());
                }
            }
            info("Share UI window lifecycle probe installed; hookedMethods=" + hooked);
        } catch (Throwable error) {
            windowLifecycleProbeInstalled.set(false);
            failure("Share UI window lifecycle probe installation failed", error);
        }
    }

    private void installBusinessHooks(Context context, ClassLoader loader) {
        if (!businessHooksInstalled.compareAndSet(false, true)) {
            info("business hook initialization skipped: already entered");
            return;
        }
        info("business hook initialization entered; context="
                + (context == null ? "null" : context.getClass().getName()));
        try {
            // The Application receiver is already initialized by attachBaseContext().
            // Prefer it directly; its getApplicationContext() can be null until
            // LoadedApk.makeApplication() returns from Application.attach().
            Context appContext = context instanceof Application
                    ? context : context.getApplicationContext();
            if (appContext == null) {
                throw new IllegalStateException("WeChat Application context is unavailable after attach");
            }
            hostContext = appContext;
            hostClassLoader = loader;
            try {
                if (appContext instanceof Application) {
                    info("Share UI probe installation starting");
                    ShareUiProbe.install((Application) appContext,
                            message -> info("Share UI probe event: " + message));
                    info("Share UI probe installation completed");
                } else {
                    info("Share UI probe skipped: Application context unavailable; actual="
                            + appContext.getClass().getName());
                }
            } catch (Throwable shareProbeError) {
                failure("Share UI probe installation failed", shareProbeError);
            }
            installWindowLifecycleProbe();
            persistMomentsDiagnostic(appContext,
                    "[朋友圈诊断] Application.attach 已拦截；开始注册只读页面探针。");
            bindCompanionBridge();
            // Install the read-only Moments probe before optional reflection hooks.
            // A failure in chat timestamp/reflection setup must not prevent diagnostics.
            try {
                hookMomentsTimestampProbe(loader);
                hookMomentsTimestampDisplay(loader);
            } catch (Throwable probeError) {
                failure("Moments probe could not be installed", probeError);
            }
            PackageInfo info = appContext.getPackageManager().getPackageInfo(TARGET_PACKAGE, 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode() : info.versionCode;
            this.info("loading for WeChat " + info.versionName + " (" + versionCode + ")");
            VersionSpec spec = findVersionSpec(info.versionName, versionCode);
            if (spec == null) {
                this.info("unsupported version; business hooks are not installed");
                // 3204 diagnostics are keyed by the observed versionCode first.
                // Some WeChat distribution channels may report a variant versionName;
                // do not silently skip the migration diagnostics because of that string.
                if (versionCode == 3204L) {
                    this.info("[3204-diagnostic] migration path entered; reportedVersionName="
                            + info.versionName + " reportedVersionCode=" + versionCode);
                    // Reuse the existing chat-text share implementation on 3204.
                    // The observed 3204 popup keeps the same native 收藏 anchor/menu layout.
                    installChatMomentsShareHooks(versionCode);
                } else if ("8.0.80".equals(info.versionName)) {
                    this.info("[3204-diagnostic] versionName matched 8.0.80 but versionCode="
                            + versionCode + "; expected 3204, migration probe skipped");
                }
                return;
            }

            // First functional share feature: chat text to the native Moments composer.
            // Exact-build gated to the verified WeChat 8.0.80 (3202) Play mapping.
            installChatMomentsShareHooks(versionCode);

            ReflectionCache cache = ReflectionCache.resolve(loader, spec);
            reflection = cache;
            hookNativeLocatorSpan(cache);
            hookSystemMessageRenderer(cache);
            hookRevokeHandler(cache);
            installGroupMemberChangeMonitor(loader);
            if (versionCode == 3204L) {
                // Reuse the existing, narrowly filtered SnsInfo deletion-update guard.
                // Keep unrelated Moments/ad hooks disabled and preserve the working
                // chat timestamp observer without changing its implementation.
                hookSnsAntiRecall(loader);
                hookChatTimestamp(loader);
                this.info("3204 chat recall core + Moments SnsInfo anti-recall + "
                        + "exact-message-time observer installed; Moments/ad filtering remains disabled");
                return;
            }
            hookSnsAntiRecall(loader);
            hookMomentsAds(loader);
            hookChatTimestamp(loader);
            this.info("hooks installed at Application.attach for WeChat "
                    + spec.versionName + " (" + spec.versionCode
                    + "): recall path + native locator");
        } catch (Throwable error) {
            failure("business hook installation failed", error);
        }
    }


    /**
     * Development-only, read-only inspection of the Moments timeline view tree.
     * It records class names and resource IDs only; never reads post text or user data.
     * This gives us the exact 8.0.80 row/widget structure before adding a display hook.
     */
    private void hookMomentsTimestampProbe(ClassLoader loader) {
        if (!momentsProbeHookInstalled.compareAndSet(false, true)) return;
        try {
            final Context app = hostContext instanceof Application
                    ? hostContext
                    : (hostContext == null ? null : hostContext.getApplicationContext());
            if (!(app instanceof Application)) {
                throw new IllegalStateException("WeChat Application context unavailable");
            }
            Application application = (Application) app;
            application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityResumed(Activity activity) {
                    try {
                        String name = activity.getClass().getName();
                        String lower = name.toLowerCase(java.util.Locale.ROOT);
                        // Record a bounded list of resumed WeChat activity class names.
                        // This reveals the actual timeline class even if its name has no SNS token.
                        if (momentsActivityLogged.add(name)) {
                            persistMomentsDiagnostic(activity,
                                    "[朋友圈诊断] Activity观察：" + name);
                        }
                        // WeChat has used more than one package prefix for SNS screens.
                        if (lower.contains("sns") || lower.contains("timeline")) {
                            persistMomentsDiagnostic(activity,
                                    "[朋友圈诊断] 检测到候选页面：" + name);
                            if (activity.getWindow() != null) {
                                View decor = activity.getWindow().getDecorView();
                                decor.postDelayed(() -> inspectMomentsViewTree(activity, decor), 1200L);
                            }
                        }
                    } catch (Throwable error) {
                        failure("Moments activity callback failed", error);
                    }
                }
                @Override public void onActivityCreated(Activity activity, Bundle state) {}
                @Override public void onActivityStarted(Activity activity) {}
                @Override public void onActivityPaused(Activity activity) {}
                @Override public void onActivityStopped(Activity activity) {}
                @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
                @Override public void onActivityDestroyed(Activity activity) {}
            });
            inspectMomentsTimestampWidgetClasses(loader, app);
            persistMomentsDiagnostic(app, "[朋友圈诊断] 探针已启动；等待进入朋友圈页面。");
            info("Moments timestamp lifecycle probe registered");
        } catch (Throwable error) {
            momentsProbeHookInstalled.set(false);
            failure("Moments timestamp probe registration failed", error);
            persistMomentsDiagnostic(hostContext,
                    "[朋友圈诊断] 探针启动失败：" + error.getClass().getName());
        }
    }


    /**
     * Inspect only declared API shape of the visible Moments header/footer widgets.
     * No field values, post text, names, or runtime object contents are read.
     */
    private void inspectMomentsTimestampWidgetClasses(ClassLoader loader, Context context) {
        String[] candidates = {
                "com.tencent.mm.plugin.sns.ui.improve.item.header.ImproveItemHeader",
                "com.tencent.mm.plugin.sns.ui.improve.item.header.ImproveItemFooter",
                // Inspect the model and its backing WeChat storage/protobuf types.
                // Only method and field signatures are recorded; no post data is read.
                "hm4.p",
                "com.tencent.mm.plugin.sns.storage.SnsInfo",
                "com.tencent.mm.protocal.protobuf.SnsObject",
                "com.tencent.mm.protocal.protobuf.TimeLineObject"
        };
        installMomentsModelTimeProbe(loader, context);
        for (String className : candidates) {
            try {
                Class<?> type = Class.forName(className, false, loader);
                StringBuilder details = new StringBuilder();
                details.append("[朋友圈结构诊断] ").append(className);
                Class<?> parent = type.getSuperclass();
                details.append("\\n父类=").append(parent == null ? "null" : parent.getName());
                int methodCount = 0;
                for (Method method : type.getDeclaredMethods()) {
                    if (methodCount >= 80) break;
                    details.append("\\n方法 ").append(method.getName()).append("(");
                    Class<?>[] params = method.getParameterTypes();
                    for (int i = 0; i < params.length; i++) {
                        if (i > 0) details.append(",");
                        details.append(params[i].getName());
                    }
                    details.append("):").append(method.getReturnType().getName());
                    methodCount++;
                }
                int fieldCount = 0;
                for (Field field : type.getDeclaredFields()) {
                    if (fieldCount >= 80) break;
                    Class<?> fieldType = field.getType();
                    details.append("\\n字段 ").append(field.getName())
                            .append(":").append(fieldType.getName());
                    if (!fieldType.isPrimitive() && !fieldType.getName().startsWith("java.")
                            && !fieldType.getName().startsWith("android.")) {
                        details.append(" [引用类型]");
                    }
                    fieldCount++;
                }
                details.append("\\n方法数=").append(methodCount)
                        .append(" 字段数=").append(fieldCount);
                persistMomentsDiagnostic(context, details.toString());

                if (className.endsWith("ImproveItemFooter")) {
                    int inspected = 0;
                    for (Field field : type.getDeclaredFields()) {
                        Class<?> fieldType = field.getType();
                        if (fieldType.isPrimitive() || fieldType.isArray()
                                || fieldType.getName().startsWith("java.")
                                || fieldType.getName().startsWith("android.")
                                || inspected >= 8) continue;
                        StringBuilder referenced = new StringBuilder();
                        referenced.append("[朋友圈引用类型诊断] 字段 ")
                                .append(field.getName()).append(" -> ")
                                .append(fieldType.getName());
                        Class<?> fieldParent = fieldType.getSuperclass();
                        referenced.append("\\n父类=")
                                .append(fieldParent == null ? "null" : fieldParent.getName());
                        int nestedFields = 0;
                        for (Field nested : fieldType.getDeclaredFields()) {
                            if (nestedFields >= 24) break;
                            referenced.append("\\n成员字段 ").append(nested.getName())
                                    .append(":").append(nested.getType().getName());
                            nestedFields++;
                        }
                        int nestedMethods = 0;
                        for (Method nested : fieldType.getDeclaredMethods()) {
                            if (nestedMethods >= 24) break;
                            referenced.append("\\n成员方法 ").append(nested.getName()).append("(");
                            Class<?>[] nestedParams = nested.getParameterTypes();
                            for (int i = 0; i < nestedParams.length; i++) {
                                if (i > 0) referenced.append(",");
                                referenced.append(nestedParams[i].getName());
                            }
                            referenced.append("):").append(nested.getReturnType().getName());
                            nestedMethods++;
                        }
                        persistMomentsDiagnostic(context, referenced.toString());
                        inspected++;
                    }
                }
            } catch (Throwable error) {
                persistMomentsDiagnostic(context, "[朋友圈结构诊断] "
                        + className + " 不可读取：" + error.getClass().getSimpleName());
            }
        }
    }

    /**
     * Development-only read of the model's numeric time accessor while a timeline
     * row is bound. The value is numeric metadata only; no post text or identity
     * fields are accessed or persisted.
     */
    /**
     * Add the verified Unix-second CreateTime to each bound Moments footer.
     * Only the timestamp is read; post text and account identity are never accessed.
     */
    private void hookMomentsTimestampDisplay(ClassLoader loader) {
        if (!momentsDisplayHookInstalled.compareAndSet(false, true)) return;
        try {
            Class<?> footer = Class.forName(
                    "com.tencent.mm.plugin.sns.ui.improve.item.header.ImproveItemFooter",
                    false, loader);
            Class<?> model = Class.forName("hm4.p", false, loader);
            Class<?> wrapper = Class.forName("jm4.b", false, loader);
            Class<?> recyclerAdapter = Class.forName("wx5.s0", false, loader);

            // Keep the two known footer entry points, but do not assume that
            // WeChat actually calls them on every timeline layout.
            Method bindModel = footer.getDeclaredMethod("f", footer, model, boolean.class);
            bindModel.setAccessible(true);
            hook(bindModel)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wechatplus.moments.timestamp-display.bind-model")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            MomentsTimestamp.bind(chain.getArg(0), chain.getArg(1), loader);
                        } catch (Throwable error) {
                            info("Moments timestamp bind-model skipped: "
                                    + error.getClass().getSimpleName());
                        }
                        return result;
                    });

            Method bindWrapper = footer.getDeclaredMethod(
                    "j", recyclerAdapter, wrapper, int.class, int.class);
            bindWrapper.setAccessible(true);
            hook(bindWrapper)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wechatplus.moments.timestamp-display.bind-wrapper")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            Object target = chain.getThisObject();
                            if (!(target instanceof View)) target = chain.getArg(0);
                            MomentsTimestamp.bind(target, chain.getArg(1), loader);
                        } catch (Throwable error) {
                            info("Moments timestamp bind-wrapper skipped: "
                                    + error.getClass().getSimpleName());
                        }
                        return result;
                    });

            // The previous footer hooks were confirmed not to run on the
            // ImproveSnsTimelineUI screen. Hook the adapter's real item-binding
            // methods that receive the same bound model/wrapper instead, then
            // locate that item's footer in the holder/RecyclerView hierarchy.
            int adapterHooks = 0;
            for (Method candidate : recyclerAdapter.getDeclaredMethods()) {
                Class<?>[] parameters = candidate.getParameterTypes();
                int modelIndex = -1;
                for (int i = 0; i < parameters.length; i++) {
                    if (parameters[i] == wrapper || parameters[i] == model) {
                        modelIndex = i;
                        break;
                    }
                }
                if (modelIndex < 0) continue;
                try {
                    candidate.setAccessible(true);
                    final int boundModelIndex = modelIndex;
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.moments.timestamp-display.adapter."
                                    + candidate.getName() + "." + candidate.getParameterCount()
                                    + "." + modelIndex)
                            .intercept(chain -> {
                                Object result = chain.proceed();
                                try {
                                    Object boundModel = chain.getArg(boundModelIndex);
                                    bindTimestampFromCandidate(chain.getThisObject(),
                                            boundModel, loader);
                                    for (int i = 0; i < candidate.getParameterCount(); i++) {
                                        if (i != boundModelIndex) {
                                            bindTimestampFromCandidate(chain.getArg(i),
                                                    boundModel, loader);
                                        }
                                    }
                                } catch (Throwable error) {
                                    info("Moments adapter timestamp bind skipped: "
                                            + error.getClass().getSimpleName());
                                }
                                return result;
                            });
                    adapterHooks++;
                } catch (Throwable hookError) {
                    info("Moments adapter method hook skipped: "
                            + candidate.getName() + "/"
                            + candidate.getParameterCount() + " "
                            + hookError.getClass().getSimpleName());
                }
            }
            info("Moments timestamp display hooks installed; adapter model hooks="
                    + adapterHooks + " for WeChat 8.0.80");
        } catch (Throwable error) {
            momentsDisplayHookInstalled.set(false);
            failure("Moments timestamp display hook unavailable", error);
        }
    }

    /** Find the bound timeline footer from a holder, row, or adapter argument. */
    private void bindTimestampFromCandidate(Object candidate, Object modelOrWrapper,
                                            ClassLoader loader) {
        View root = findViewRoot(candidate);
        if (root == null) return;
        ViewGroup footer = findMomentsFooter(root, new int[]{0});
        if (footer == null) {
            View current = root;
            for (int level = 0; current != null && level < 12; level++) {
                if (current instanceof ViewGroup
                        && "com.tencent.mm.plugin.sns.ui.improve.item.header.ImproveItemFooter"
                                .equals(current.getClass().getName())) {
                    footer = (ViewGroup) current;
                    break;
                }
                android.view.ViewParent parent = current.getParent();
                current = parent instanceof View ? (View) parent : null;
            }
        }
        if (footer != null) {
            MomentsTimestamp.bind(footer, modelOrWrapper, loader);
        }
    }

    /** Resolve a View directly or through a small holder object's View fields. */
    private View findViewRoot(Object candidate) {
        if (candidate instanceof View) return (View) candidate;
        if (candidate == null) return null;
        Class<?> type = candidate.getClass();
        int inspected = 0;
        while (type != null && type != Object.class && inspected < 32) {
            for (Field field : type.getDeclaredFields()) {
                if (++inspected > 32) break;
                if (Modifier.isStatic(field.getModifiers())
                        || !View.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(candidate);
                    if (value instanceof View) return (View) value;
                } catch (Throwable ignored) { }
            }
            type = type.getSuperclass();
        }
        return null;
    }

    private ViewGroup findMomentsFooter(View view, int[] visited) {
        if (view == null || visited[0]++ >= 1200
                || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof ViewGroup
                && "com.tencent.mm.plugin.sns.ui.improve.item.header.ImproveItemFooter"
                        .equals(view.getClass().getName())) {
            return (ViewGroup) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ViewGroup found = findMomentsFooter(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void installMomentsModelTimeProbe(ClassLoader loader, Context context) {
        try {
            Class<?> model = Class.forName("hm4.p", false, loader);
            Method time = model.getDeclaredMethod("T0");
            Method createTime = model.getDeclaredMethod("setCreateTime", int.class);
            time.setAccessible(true);
            createTime.setAccessible(true);
            int[] timeCalls = {0};
            int[] setterCalls = {0};

            hook(time)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wechatplus.dev.moments-model-time-accessor")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        if (timeCalls[0]++ < 20) {
                            String value = result instanceof Number
                                    ? Long.toString(((Number) result).longValue())
                                    : (result == null ? "null" : result.getClass().getName());
                            persistMomentsDiagnostic(context,
                                    "[朋友圈时间字段探针] T0被调用，返回=" + value
                                            + "，调用序号=" + timeCalls[0]);
                        }
                        return result;
                    });

            hook(createTime)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wechatplus.dev.moments-model-create-time-setter")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        if (setterCalls[0]++ < 20) {
                            Object arg = chain.getArg(0);
                            persistMomentsDiagnostic(context,
                                    "[朋友圈时间字段探针] setCreateTime被调用，参数="
                                            + (arg instanceof Number
                                                    ? Integer.toString(((Number) arg).intValue())
                                                    : "非数字")
                                            + "，调用序号=" + setterCalls[0]);
                        }
                        return result;
                    });

            // Read the parsed TimeLineObject from the timeline model accessor.
            // Only the numeric CreateTime field is emitted; no post text or identity is read.
            try {
                Method timelineAccessor = model.getDeclaredMethod("i1");
                timelineAccessor.setAccessible(true);
                Field timelineCreateTime = Class.forName(
                        "com.tencent.mm.protocal.protobuf.TimeLineObject", false, loader)
                        .getDeclaredField("CreateTime");
                timelineCreateTime.setAccessible(true);
                int[] readCalls = {0};
                hook(timelineAccessor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.dev.moments-timeline-create-time-reader")
                        .intercept(chain -> {
                            Object value = chain.proceed();
                            if (value != null && readCalls[0]++ < 40) {
                                Object raw = timelineCreateTime.get(value);
                                if (raw instanceof Number) {
                                    persistMomentsDiagnostic(context,
                                            "[朋友圈时间字段探针] 从hm4.p.i1读取CreateTime="
                                                    + ((Number) raw).intValue()
                                                    + "，读取序号=" + readCalls[0]);
                                }
                            }
                            return value;
                        });
                persistMomentsDiagnostic(context,
                        "[朋友圈时间字段探针] 已挂接 hm4.p.i1() 返回对象的 CreateTime 读取入口。");
            } catch (Throwable readError) {
                persistMomentsDiagnostic(context,
                        "[朋友圈时间字段探针] CreateTime读取入口挂接失败："
                                + readError.getClass().getSimpleName());
            }

            // TimeLineObject.CreateTime is the first concrete timestamp candidate.
            // Observe only its numeric setter values; never inspect post content or identity.
            try {
                Class<?> timeline = Class.forName(
                        "com.tencent.mm.protocal.protobuf.TimeLineObject", false, loader);
                Method timelineSetter = timeline.getDeclaredMethod("setCreateTime", int.class);
                timelineSetter.setAccessible(true);
                int[] timelineSetCalls = {0};
                hook(timelineSetter)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.dev.moments-timeline-create-time-setter")
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            if (timelineSetCalls[0]++ < 30) {
                                Object arg = chain.getArg(0);
                                persistMomentsDiagnostic(context,
                                        "[朋友圈时间字段探针] TimeLineObject.setCreateTime="
                                                + (arg instanceof Number
                                                        ? Integer.toString(((Number) arg).intValue())
                                                        : "非数字")
                                                + "，调用序号=" + timelineSetCalls[0]);
                            }
                            return result;
                        });
                persistMomentsDiagnostic(context,
                        "[朋友圈时间字段探针] 已挂接 TimeLineObject.CreateTime 写入入口。");
            } catch (Throwable timelineError) {
                persistMomentsDiagnostic(context,
                        "[朋友圈时间字段探针] TimeLineObject时间入口挂接失败："
                                + timelineError.getClass().getSimpleName());
            }

            persistMomentsDiagnostic(context,
                    "[朋友圈时间字段探针] 已挂接 hm4.p.T0()、setCreateTime(int) 与 TimeLineObject 时间写入入口。");
        } catch (Throwable error) {
            persistMomentsDiagnostic(context,
                    "[朋友圈时间字段探针] 直接挂接失败：" + error.getClass().getSimpleName());
        }
    }

    private void bindCompanionBridge() {
        Context context = hostContext;
        if (context == null || !companionBindRequested.compareAndSet(false, true)) return;
        try {
            Intent intent = new Intent();
            intent.setComponent(new ComponentName(
                    "com.gzg200101.wechatplus.dev",
                    "com.gzg200101.wechatplus.CompanionBridgeService"));
            companionBound = context.bindService(intent, companionConnection, Context.BIND_AUTO_CREATE);
            if (!companionBound) {
                companionBindRequested.set(false);
                failure("companion bridge bindService returned false", null);
            } else {
                info("companion bridge bind requested");
            }
        } catch (Throwable error) {
            companionBindRequested.set(false);
            failure("companion bridge bindService failed", error);
        }
    }

    private void unbindCompanionBridge() {
        Context context = hostContext;
        if (context != null && companionBound) {
            try { context.unbindService(companionConnection); }
            catch (Throwable error) { failure("companion bridge unbind failed", error); }
        }
        companionBound = false;
        companionBindRequested.set(false);
    }

    private void flushPendingBridgeMessages() {
        Messenger service = companionMessenger;
        if (service == null) return;
        String diagnostic;
        while ((diagnostic = pendingMomentsDiagnostics.poll()) != null) {
            try {
                Message message = Message.obtain(null, 4);
                Bundle data = new Bundle();
                data.putString("diagnostic", diagnostic);
                message.setData(data);
                service.send(message);
            } catch (Throwable error) {
                pendingMomentsDiagnostics.offer(diagnostic);
                failure("Moments diagnostic forwarding failed", error);
                break;
            }
        }
        Bundle record;
        while ((record = pendingRecallRecords.poll()) != null) {
            try {
                Message message = Message.obtain(null, MSG_APPEND_RECALL);
                message.setData(record);
                service.send(message);
            } catch (Throwable error) {
                pendingRecallRecords.offer(record);
                failure("queued recall record forwarding failed", error);
                break;
            }
        }
    }

    private void persistMomentsDiagnostic(Context context, String diagnostic) {
        if (context == null || diagnostic == null || diagnostic.isEmpty()) return;

        // Resolve the exact exported component in the same Android user as WeChat
        // before sending. sendBroadcast() returning normally does not prove delivery.
        try {
            Intent intent = new Intent("com.gzg200101.wechatplus.dev.APPEND_DIAGNOSTIC");
            ComponentName target = new ComponentName(
                    "com.gzg200101.wechatplus.dev",
                    "com.gzg200101.wechatplus.DiagnosticReceiver");
            intent.setComponent(target);
            intent.putExtra("diagnostic", diagnostic);

            String targetState;
            try {
                android.content.pm.PackageInfo targetPackage =
                        context.getPackageManager().getPackageInfo(target.getPackageName(), 0);
                android.content.pm.ResolveInfo resolved =
                        context.getPackageManager().queryBroadcastReceivers(intent, 0).stream().findFirst().orElse(null);
                if (resolved == null || resolved.activityInfo == null) {
                    targetState = "packageInstalled=true receiverResolved=false";
                } else {
                    android.content.pm.ActivityInfo receiver = resolved.activityInfo;
                    targetState = "packageInstalled=true receiverResolved=true"
                            + " receiver=" + receiver.packageName + "/" + receiver.name
                            + " enabled=" + receiver.enabled
                            + " exported=" + receiver.exported
                            + " targetUid=" + receiver.applicationInfo.uid;
                }
            } catch (Throwable lookupError) {
                targetState = "lookupFailed=" + lookupError.getClass().getName()
                        + ":" + String.valueOf(lookupError.getMessage());
            }

            final String targetStateForLog = targetState;

            info("Moments receiver preflight: senderPackage=" + context.getPackageName()
                    + " senderUserId=" + (Process.myUid() / 100000)
                    + " senderUid=" + Process.myUid()
                    + " targetPackage=" + target.getPackageName()
                    + " " + targetState);

            // Ordered delivery lets the sender know when the receiver chain has
            // completed; a normal sendBroadcast() only confirms enqueueing.
            context.sendOrderedBroadcast(intent, null,
                    new android.content.BroadcastReceiver() {
                        @Override public void onReceive(Context receiverContext, Intent resultIntent) {
                            Bundle ack = getResultExtras(false);
                            boolean received = ack != null
                                    && ack.getBoolean("wechatplus_diagnostic_received", false);
                            String receiverStatus = ack == null ? "no_ack"
                                    : String.valueOf(ack.getString("wechatplus_diagnostic_status", "unknown"));
                            info("Moments diagnostic ordered broadcast completed"
                                    + " resultCode=" + getResultCode()
                                    + " received=" + received
                                    + " receiverStatus=" + receiverStatus
                                    + " resultData=" + getResultData()
                                    + " targetState=" + targetStateForLog);
                            if (getResultCode() != android.app.Activity.RESULT_OK || !received) {
                                info("Moments diagnostic receiver did not confirm persistence");
                            }
                        }
                    }, null, android.app.Activity.RESULT_CANCELED, null, null);
            info("Moments diagnostic ordered broadcast queued");
            return;
        } catch (Throwable error) {
            failure("Moments diagnostic ordered broadcast failed", error);
        }

        // Messenger remains a fallback if the explicit broadcast cannot be sent.
        Messenger service = companionMessenger;
        if (service == null) {
            if (pendingMomentsDiagnostics.size() < 32) pendingMomentsDiagnostics.offer(diagnostic);
            bindCompanionBridge();
            info("Moments diagnostic queued; waiting for companion bridge");
            return;
        }
        try {
            Message message = Message.obtain(null, 4);
            Bundle data = new Bundle();
            data.putString("diagnostic", diagnostic);
            message.setData(data);
            service.send(message);
            info("Moments diagnostic forwarded through companion bridge");
        } catch (Throwable error) {
            pendingMomentsDiagnostics.offer(diagnostic);
            failure("Moments diagnostic forwarding failed", error);
        }
    }

    private void inspectMomentsViewTree(Activity activity, View decor) {
        if (activity.isFinishing() || decor == null) return;
        synchronized (momentsProbeRoots) {
            if (momentsProbeRoots.containsKey(decor)) return;
            momentsProbeRoots.put(decor, Boolean.TRUE);
        }
        StringBuilder tree = new StringBuilder(12000);
        int[] count = {0};
        int[] timeLikeCount = {0};
        int[] secondLikeCount = {0};
        appendMomentsViewTree(decor, 0, tree, count, timeLikeCount, secondLikeCount);
        String diagnostic = "[朋友圈诊断] 页面=" + activity.getClass().getName()
                + "，节点数=" + count[0]
                + "，时间样式标签数=" + timeLikeCount[0]
                + "，含秒样式标签数=" + secondLikeCount[0]
                + "（只记录控件元数据，不记录文本内容）\\n" + tree;
        persistMomentsDiagnostic(activity, diagnostic);
        info("Moments view tree captured; nodes=" + count[0]
                + " timeLikeLabels=" + timeLikeCount[0]
                + " secondLikeLabels=" + secondLikeCount[0]);
    }

    private void appendMomentsViewTree(View view, int depth, StringBuilder out,
                                       int[] count, int[] timeLikeCount, int[] secondLikeCount) {
        if (view == null || count[0] >= 1200) return;
        count[0]++;
        for (int i = 0; i < Math.min(depth, 16); i++) out.append("  ");
        out.append(view.getClass().getName());
        int id = view.getId();
        if (id != View.NO_ID) {
            try {
                out.append(" #").append(view.getResources().getResourceEntryName(id));
            } catch (Throwable ignored) {
                out.append(" #id/").append(id);
            }
        }
        Object tag = view.getTag();
        if (tag != null) out.append(" tag=").append(tag.getClass().getName());
        out.append(" visibility=").append(view.getVisibility());
        CharSequence candidateLabel = view instanceof TextView
                ? ((TextView) view).getText() : view.getContentDescription();
        if (candidateLabel != null) {
            String value = candidateLabel.toString().trim();
            boolean secondLike = value.matches(".*(?:[0-2]?\\d:[0-5]\\d:[0-5]\\d).*");
            boolean timeLike = secondLike
                    || value.matches(".*(?:[0-2]?\\d:[0-5]\\d).*")
                    || value.matches(".*(?:昨天|前天|\\d{1,2}月\\d{1,2}日).*");
            if (timeLike) {
                timeLikeCount[0]++;
                out.append(" [time-like-label]");
            }
            if (secondLike) {
                secondLikeCount[0]++;
                out.append(" [second-like-label]");
            }
        }
        if (!(view instanceof TextView) && view.getContentDescription() != null) {
            out.append(" [has-content-description]");
        }
        out.append('\n');
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount() && count[0] < 1200; i++) {
                appendMomentsViewTree(group.getChildAt(i), depth + 1, out,
                        count, timeLikeCount, secondLikeCount);
            }
        }
    }

    /**
     * Preserve remote Moments posts when WeChat applies its local deletion update.
     * This is deliberately isolated from the chat revoke hook.
     */
    private void hookSnsAntiRecall(ClassLoader loader) {
        String[] candidates = {
                "com.tencent.wcdb.database.SQLiteDatabase",
                "com.tencent.wcdb.compat.SQLiteDatabase",
                "android.database.sqlite.SQLiteDatabase"
        };
        int installed = 0;
        for (String className : candidates) {
            try {
                Class<?> dbClass = Class.forName(className, false, loader);
                for (Method candidate : dbClass.getDeclaredMethods()) {
                    if (!("update".equals(candidate.getName())
                            || "updateWithOnConflict".equals(candidate.getName()))) continue;
                    if (candidate.getReturnType() != int.class) continue;
                    boolean hasValues = false;
                    boolean hasTable = false;
                    for (Class<?> parameter : candidate.getParameterTypes()) {
                        if (ContentValues.class.isAssignableFrom(parameter)) hasValues = true;
                        if (parameter == String.class) hasTable = true;
                    }
                    if (!hasValues || !hasTable) continue;
                    try {
                        candidate.setAccessible(true);
                        hook(candidate)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .setId("wechatplus.moments-anti-recall."
                                        + className.replace('.', '_') + "." + candidate.getName()
                                        + "." + candidate.getParameterCount())
                                .intercept(chain -> {
                                    try {
                                        Object[] args = new Object[candidate.getParameterCount()];
                                        for (int i = 0; i < args.length; i++) {
                                            args[i] = chain.getArg(i);
                                        }
                                        preserveMomentDeletion(args);
                                    } catch (Throwable error) {
                                        failure("Moments anti-recall update inspection failed", error);
                                    }
                                    return chain.proceed();
                                });
                        installed++;
                    } catch (Throwable error) {
                        failure("Moments anti-recall method hook skipped: " + candidate, error);
                    }
                }
                info("Moments anti-recall database class checked: " + className);
            } catch (ClassNotFoundException ignored) {
                info("Moments anti-recall database class not present: " + className);
            } catch (Throwable error) {
                failure("Moments anti-recall database hook failed: " + className, error);
            }
        }
        info("Moments anti-recall SnsInfo update hooks installed=" + installed
                + "; deletion-field filter active for supported WeChat build");
    }

    /**
     * Filter Moments ads by suppressing the dedicated ADInfo(String) parser.
     * This independent experimental switch is disabled by default.
     */
    private void hookMomentsAds(ClassLoader loader) {
        final String className = "com.tencent.mm.plugin.sns.storage.ADInfo";
        try {
            Class<?> adInfoClass = Class.forName(className, false, loader);
            int installed = 0;
            for (Constructor<?> constructor : adInfoClass.getDeclaredConstructors()) {
                Class<?>[] parameters = constructor.getParameterTypes();
                if (parameters.length != 1 || parameters[0] != String.class) continue;
                constructor.setAccessible(true);
                hook(constructor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("wechatplus.moments-ads.ADInfo")
                        .intercept(chain -> {
                            if (moduleEnabled && momentsAdsEnabled) {
                                info("Moments ad metadata constructor suppressed");
                                return null;
                            }
                            return chain.proceed();
                        });
                installed++;
            }
            info("Moments ad filter hooks installed=" + installed + " class=" + className);
        } catch (ClassNotFoundException error) {
            info("Moments ad filter class unavailable: " + className);
        } catch (Throwable error) {
            failure("Moments ad filter hook failed", error);
        }
    }

    private void preserveMomentDeletion(Object[] args) {
        if (!moduleEnabled || !momentsRecallEnabled || args == null) return;
        String table = null;
        ContentValues values = null;
        for (Object arg : args) {
            if (arg instanceof String && table == null) table = (String) arg;
            if (arg instanceof ContentValues) values = (ContentValues) arg;
        }
        if (!"SnsInfo".equals(table) || values == null) return;

        Integer type = getInteger(values, "type", "field_type");
        Integer sourceType = getInteger(values, "sourceType", "field_sourceType");
        if (type == null || sourceType == null || sourceType != 0) return;
        if (type != 1 && type != 2 && type != 3 && type != 15) return;

        values.remove("sourceType");
        values.remove("field_sourceType");
        // The Moments text is stored in the protobuf content field.
        // Mark only one content key: writing contentDesc as well can cause
        // duplicate rendering, while contentDesc alone is not displayed by
        // some WeChat 8.0.80 timeline rows.
        if (values.containsKey("content")) {
            markMomentContent(values, "content");
        } else if (values.containsKey("field_content")) {
            markMomentContent(values, "field_content");
        }
        info("Moments anti-recall intercepted local delete update; type=" + type);
    }

    private static Integer getInteger(ContentValues values, String first, String second) {
        try {
            Integer value = values.getAsInteger(first);
            return value != null ? value : values.getAsInteger(second);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void markMomentDescription(ContentValues values, String key) {
        try {
            String old = values.getAsString(key);
            if (old != null && !old.startsWith("【已删除】")) {
                values.put(key, "【已删除】 " + old);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void markMomentContent(ContentValues values, String key) {
        try {
            byte[] old = values.getAsByteArray(key);
            byte[] updated = prependMomentDeletedLabel(old);
            if (updated != null && updated != old) values.put(key, updated);
        } catch (Throwable ignored) {
        }
    }

    /**
     * SnsInfo.content is protobuf data. Field tag 0x2A is the length-delimited
     * text field used by the supported WeChat schema. Preserve all other bytes.
     */
    private static byte[] prependMomentDeletedLabel(byte[] message) {
        if (message == null || message.length < 3) return null;
        final byte[] label = "【已删除】 ".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (int i = 0; i < message.length; i++) {
            if ((message[i] & 0xFF) != 0x2A) continue;
            int lengthStart = i + 1;
            int value = 0;
            int shift = 0;
            int cursor = lengthStart;
            boolean valid = false;
            while (cursor < message.length && shift < 35) {
                int b = message[cursor++] & 0xFF;
                value |= (b & 0x7F) << shift;
                if ((b & 0x80) == 0) {
                    valid = true;
                    break;
                }
                shift += 7;
            }
            if (!valid || value < 0 || cursor + value > message.length) continue;
            if (value >= label.length) {
                boolean alreadyMarked = true;
                for (int j = 0; j < label.length; j++) {
                    if (message[cursor + j] != label[j]) {
                        alreadyMarked = false;
                        break;
                    }
                }
                if (alreadyMarked) return null;
            }

            int newLength = value + label.length;
            byte[] encodedLength = encodeProtoVarint(newLength);
            byte[] result = new byte[i + 1 + encodedLength.length
                    + label.length + value + (message.length - cursor - value)];
            int out = 0;
            System.arraycopy(message, 0, result, out, i + 1);
            out += i + 1;
            System.arraycopy(encodedLength, 0, result, out, encodedLength.length);
            out += encodedLength.length;
            System.arraycopy(label, 0, result, out, label.length);
            out += label.length;
            System.arraycopy(message, cursor, result, out, message.length - cursor);
            return result;
        }
        return null;
    }

    private static byte[] encodeProtoVarint(int value) {
        byte[] buffer = new byte[5];
        int count = 0;
        while ((value & ~0x7F) != 0) {
            buffer[count++] = (byte) ((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        buffer[count++] = (byte) value;
        return java.util.Arrays.copyOf(buffer, count);
    }

    /**
     * Read live settings from LSPosed Remote Preferences. This avoids Android
     * cross-package provider/service resolution inside the WeChat sandbox.
     */
    private void hookChatTimestamp(ClassLoader loader) {
        if (hostContext == null) {
            failure("exact time settings unavailable: WeChat context is null", null);
            return;
        }
        timestampClassLoader = loader;
        try {
            if ((getFrameworkProperties() & XposedInterface.PROP_CAP_REMOTE) == 0) {
                failure("LSPosed remote preferences capability is unavailable", null);
                return;
            }
            SharedPreferences preferences = getRemotePreferences("wechatplus_settings");
            remoteTimeSettings = preferences;
            preferences.registerOnSharedPreferenceChangeListener(timeSettingsListener);
            applyRemoteTimeSettings();
            info("exact time settings connected through LSPosed Remote Preferences");
        } catch (Throwable error) {
            failure("failed to read LSPosed Remote Preferences", error);
        }
    }

    private void applyRemoteTimeSettings() {
        SharedPreferences preferences = remoteTimeSettings;
        if (preferences == null) return;
        boolean enabled = preferences.getBoolean("exact_time", false);
        boolean seconds = preferences.getBoolean("time_seconds", true);
        moduleEnabled = preferences.getBoolean("module_enabled", true);
        textRecallEnabled = preferences.getBoolean("text_recall", true);
        imageRecallEnabled = preferences.getBoolean("image_recall", true);
        momentsRecallEnabled = preferences.getBoolean("moments_recall", true);
        momentsAdsEnabled = preferences.getBoolean("moments_ads", false);
        info("remote settings applied: module_enabled=" + moduleEnabled
                + " text_recall=" + textRecallEnabled
                + " image_recall=" + imageRecallEnabled
                + " moments_recall=" + momentsRecallEnabled
                + " moments_ads=" + momentsAdsEnabled
                + " exact_time=" + enabled + " time_seconds=" + seconds);
        installChatTimestampHooks(timestampClassLoader, enabled && moduleEnabled, seconds);
    }

    private void installChatTimestampHooks(ClassLoader loader, boolean enabled, boolean seconds) {
        try {
            ChatTimestamp.configure(enabled, seconds);
            if (!enabled) {
                info("exact message time disabled by user");
                return;
            }
            if (!timestampActivityHookInstalled.compareAndSet(false, true)) return;

            // Observe the actual visible chat hierarchy. The previously selected
            // rendererMethod is the system-message renderer, not ordinary chat rows.
            Method onResume = Activity.class.getDeclaredMethod("onResume");
            onResume.setAccessible(true);
            hook(onResume)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wechatplus.exact-time.activity-layout-observer")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            Activity activity = (Activity) chain.getThisObject();
                            if (Looper.myLooper() == Looper.getMainLooper()
                                    && activity != null && activity.getWindow() != null) {
                                View decor = activity.getWindow().getDecorView();
                                if (decor != null) {
                                    boolean attach;
                                    synchronized (timestampRoots) {
                                        attach = !timestampRoots.containsKey(decor);
                                        if (attach) timestampRoots.put(decor, Boolean.TRUE);
                                    }
                                    if (attach) {
                                        ViewTreeObserver observer = decor.getViewTreeObserver();
                                        if (observer.isAlive()) {
                                            observer.addOnGlobalLayoutListener(
                                                    () -> ChatTimestamp.updateVisibleRows(decor));
                                        }
                                    }
                                    ChatTimestamp.updateVisibleRows(decor);
                                }
                            }
                        } catch (Throwable observerError) {
                            failure("exact time activity hierarchy observer failed", observerError);
                        }
                        return result;
                    });
            info("exact message time hierarchy observer installed; seconds=" + seconds
                    + " (device verification pending)");
        } catch (Throwable error) {
            timestampActivityHookInstalled.set(false);
            failure("exact message time hierarchy observer unavailable", error);
        }
    }


    /**
     * Monitors the real chatroom table update path used by WeChat 8.0.80.
     * We snapshot the row immediately before and after the same SQLite update,
     * so no speculative member-list polling or startup sync can create notices.
     * The hook is isolated: if WCDB is unavailable, existing features continue.
     */
    private void installGroupMemberChangeMonitor(ClassLoader loader) {
        if (!groupMemberMonitorInstalled.compareAndSet(false, true)) return;
        try {
            Class<?> databaseClass = Class.forName(
                    "com.tencent.wcdb.database.SQLiteDatabase", false, loader);
            int installed = 0;
            for (Class<?> current = databaseClass;
                    current != null && current != Object.class;
                    current = current.getSuperclass()) {
                for (Method method : current.getDeclaredMethods()) {
                    if (!isChatroomUpdateMethod(method)) continue;
                    method.setAccessible(true);
                    try {
                        hook(method)
                                .setPriority(XposedInterface.PRIORITY_LOWEST)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .setId("wechatplus.group-member-change."
                                        + method.getName() + "." + method.getParameterCount())
                                .intercept(chain -> {
                                    String table = (String) chain.getArg(0);
                                    if (table == null || !"chatroom".equalsIgnoreCase(table)) {
                                        return chain.proceed();
                                    }
                                    ContentValues values = (ContentValues) chain.getArg(1);
                                    if (values == null
                                            || !(values.containsKey("memberlist")
                                            || values.containsKey("displayname")
                                            || values.containsKey("roomdata"))) {
                                        return chain.proceed();
                                    }
                                    String groupId = groupIdFromUpdate(chain, values);
                                    if (groupId.isEmpty() || !groupId.endsWith("@chatroom")) {
                                        return chain.proceed();
                                    }
                                    GroupChatSnapshot before = readGroupSnapshot(
                                            chain.getThisObject(), groupId);
                                    Object result = chain.proceed();
                                    if (result instanceof Number
                                            && ((Number) result).intValue() > 0
                                            && before != null) {
                                        try {
                                            GroupChatSnapshot after = readGroupSnapshot(
                                                    chain.getThisObject(), groupId);
                                            if (after != null) {
                                                handleGroupChatroomSnapshotChange(
                                                        groupId, before, after);
                                            }
                                        } catch (Throwable error) {
                                            failure("[GroupMemberNotice] after-update compare failed "
                                                    + groupId, error);
                                        }
                                    }
                                    return result;
                                });
                        installed++;
                        info("[GroupMemberNotice] hooked " + method.toGenericString());
                    } catch (Throwable error) {
                        failure("[GroupMemberNotice] hook failed " + method.toGenericString(), error);
                    }
                }
            }
            if (installed == 0) {
                groupMemberMonitorInstalled.set(false);
                info("[GroupMemberNotice] no compatible WCDB update method found");
            } else {
                info("[GroupMemberNotice] monitor installed; updateHooks=" + installed);
            }
        } catch (Throwable error) {
            groupMemberMonitorInstalled.set(false);
            failure("[GroupMemberNotice] monitor unavailable; other features unchanged", error);
        }
    }

    private boolean isChatroomUpdateMethod(Method method) {
        if (method == null || method.getReturnType() != int.class) return false;
        String name = method.getName();
        if (!"update".equals(name) && !"updateWithOnConflict".equals(name)) return false;
        Class<?>[] p = method.getParameterTypes();
        return (p.length == 4 || p.length == 5)
                && p[0] == String.class
                && ContentValues.class.isAssignableFrom(p[1])
                && p[2] == String.class
                && p[3] == String[].class
                && (p.length == 4 || p[4] == int.class);
    }

    private String groupIdFromUpdate(
            XposedInterface.Chain chain, ContentValues values) {
        try {
            String value = values.getAsString("chatroomname");
            if (value != null && value.endsWith("@chatroom")) return value.trim();
        } catch (Throwable ignored) {
        }
        try {
            Object where = chain.getArg(2);
            Object args = chain.getArg(3);
            if (where instanceof String
                    && ((String) where).toLowerCase(java.util.Locale.ROOT).contains("chatroomname")
                    && args instanceof String[]
                    && ((String[]) args).length > 0) {
                return ((String[]) args)[0].trim();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private GroupChatSnapshot readGroupSnapshot(Object database, String groupId)
            throws Throwable {
        Method rawQuery = findGroupRawQuery(database.getClass());
        if (rawQuery == null) {
            info("[GroupMemberNotice] rawQuery method missing on "
                    + database.getClass().getName());
            return null;
        }
        Cursor cursor = null;
        try {
            try {
                Object value = invoke(rawQuery, database,
                        "SELECT memberlist, displayname, roomdata FROM chatroom "
                                + "WHERE chatroomname=? LIMIT 1",
                        new String[]{groupId});
                if (value instanceof Cursor) cursor = (Cursor) value;
            } catch (Throwable withRoomDataError) {
                Object value = invoke(rawQuery, database,
                        "SELECT memberlist, displayname FROM chatroom "
                                + "WHERE chatroomname=? LIMIT 1",
                        new String[]{groupId});
                if (value instanceof Cursor) cursor = (Cursor) value;
            }
            if (cursor == null || !cursor.moveToFirst()) return null;
            int memberIndex = cursor.getColumnIndex("memberlist");
            int displayIndex = cursor.getColumnIndex("displayname");
            int roomDataIndex = cursor.getColumnIndex("roomdata");
            String memberList = memberIndex >= 0 ? cursor.getString(memberIndex) : "";
            String displayNames = displayIndex >= 0 ? cursor.getString(displayIndex) : "";
            byte[] roomData = roomDataIndex >= 0 ? cursor.getBlob(roomDataIndex) : null;
            Set<String> members = parseGroupMemberIds(memberList);
            if (members.isEmpty()) return null;
            Map<String, String> names = parseRoomDataNames(roomData);
            Map<String, String> displayFallback = parseAlignedDisplayNames(
                    members, displayNames);
            for (Map.Entry<String, String> entry : displayFallback.entrySet()) {
                if (!names.containsKey(entry.getKey()) || names.get(entry.getKey()).isEmpty()) {
                    names.put(entry.getKey(), entry.getValue());
                }
            }
            return new GroupChatSnapshot(members, names);
        } finally {
            if (cursor != null) {
                try { cursor.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private Method findGroupRawQuery(Class<?> type) {
        for (Class<?> current = type; current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (method.getName().equals("rawQuery")
                        && Cursor.class.isAssignableFrom(method.getReturnType())
                        && p.length == 2 && p[0] == String.class && p[1] == String[].class) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }
        return null;
    }

    private Set<String> parseGroupMemberIds(String memberList) {
        Set<String> result = new LinkedHashSet<>();
        if (memberList == null || memberList.trim().isEmpty()) return result;
        for (String member : memberList.split(";", -1)) {
            String value = member.trim();
            if (!value.isEmpty() && !value.endsWith("@chatroom")) result.add(value);
        }
        return result;
    }

    private Map<String, String> parseAlignedDisplayNames(
            Set<String> members, String displayNames) {
        Map<String, String> result = new LinkedHashMap<>();
        if (displayNames == null || displayNames.isEmpty() || members.isEmpty()) return result;
        String[] delimiters = {"\u0001", "\u0002", "\n", ";"};
        String[] parts = null;
        for (String delimiter : delimiters) {
            String[] candidate = displayNames.split(
                    java.util.regex.Pattern.quote(delimiter), -1);
            if (candidate.length == members.size()) {
                parts = candidate;
                break;
            }
        }
        if (parts == null) return result;
        int index = 0;
        for (String member : members) {
            String name = parts[index++].trim();
            if (!name.isEmpty() && !name.equals(member)) result.put(member, name);
        }
        return result;
    }

    private Map<String, String> parseRoomDataNames(byte[] data) {
        Map<String, String> result = new LinkedHashMap<>();
        if (data == null || data.length == 0) return result;
        int[] position = {0};
        try {
            while (position[0] < data.length) {
                long tag = readProtoVarint(data, position);
                int field = (int) (tag >>> 3);
                int wire = (int) (tag & 7);
                if (field == 1 && wire == 2) {
                    byte[] member = readProtoBytes(data, position);
                    parseRoomDataMember(member, result);
                } else {
                    skipProtoField(data, position, wire);
                }
            }
        } catch (Throwable ignored) {
            result.clear();
        }
        return result;
    }

    private void parseRoomDataMember(byte[] data, Map<String, String> result) {
        int[] position = {0};
        String username = "";
        String displayName = "";
        try {
            while (position[0] < data.length) {
                long tag = readProtoVarint(data, position);
                int field = (int) (tag >>> 3);
                int wire = (int) (tag & 7);
                if (wire == 2 && (field == 1 || field == 2)) {
                    byte[] bytes = readProtoBytes(data, position);
                    String value = new String(bytes, StandardCharsets.UTF_8).trim();
                    if (field == 1) username = value;
                    if (field == 2) displayName = value;
                } else {
                    skipProtoField(data, position, wire);
                }
            }
        } catch (Throwable ignored) {
            return;
        }
        if (!username.isEmpty() && !displayName.isEmpty() && !username.equals(displayName)) {
            result.put(username, displayName);
        }
    }

    private long readProtoVarint(byte[] data, int[] position) {
        long result = 0L;
        int shift = 0;
        while (position[0] < data.length && shift < 64) {
            int value = data[position[0]++] & 0xff;
            result |= (long) (value & 0x7f) << shift;
            if ((value & 0x80) == 0) return result;
            shift += 7;
        }
        throw new IllegalArgumentException("invalid protobuf varint");
    }

    private byte[] readProtoBytes(byte[] data, int[] position) {
        long rawLength = readProtoVarint(data, position);
        if (rawLength < 0 || rawLength > data.length - position[0]) {
            throw new IllegalArgumentException("invalid protobuf length");
        }
        int length = (int) rawLength;
        byte[] result = new byte[length];
        System.arraycopy(data, position[0], result, 0, length);
        position[0] += length;
        return result;
    }

    private void skipProtoField(byte[] data, int[] position, int wire) {
        switch (wire) {
            case 0:
                readProtoVarint(data, position);
                return;
            case 1:
                position[0] += 8;
                break;
            case 2:
                long length = readProtoVarint(data, position);
                if (length < 0 || length > data.length - position[0]) {
                    throw new IllegalArgumentException("invalid protobuf field length");
                }
                position[0] += (int) length;
                break;
            case 5:
                position[0] += 4;
                break;
            default:
                throw new IllegalArgumentException("unsupported protobuf wire type " + wire);
        }
        if (position[0] > data.length) {
            throw new IllegalArgumentException("protobuf field overflow");
        }
    }

    private void handleGroupChatroomSnapshotChange(
            String groupId, GroupChatSnapshot before, GroupChatSnapshot after) {
        if (!moduleEnabled) return;
        Set<String> leftMembers = new LinkedHashSet<>(before.members);
        leftMembers.removeAll(after.members);
        Set<String> joinedMembers = new LinkedHashSet<>(after.members);
        joinedMembers.removeAll(before.members);

        // Large server-side roster refreshes are not reliable individual leave events.
        if (leftMembers.size() > 4 || joinedMembers.size() >= 8) {
            info("[GroupMemberNotice] ignored bulk roster sync group=" + groupId
                    + " left=" + leftMembers.size() + " joined=" + joinedMembers.size());
            return;
        }

        ReflectionCache cache = reflection;
        for (String memberId : leftMembers) {
            String name = before.names.get(memberId);
            if (name == null || name.isEmpty()) name = memberId;
            insertGroupMemberNotice(cache, groupId,
                    "群成员退群提示：" + name + "（" + memberId + "）退出了群聊",
                    "left|" + memberId);
        }

        for (String memberId : before.members) {
            if (!after.members.contains(memberId)) continue;
            String oldName = before.names.get(memberId);
            String newName = after.names.get(memberId);
            if (oldName == null || newName == null
                    || oldName.trim().isEmpty() || newName.trim().isEmpty()
                    || oldName.equals(newName)) continue;
            insertGroupMemberNotice(cache, groupId,
                    "群成员改昵称提示：" + oldName + " 将群昵称修改为 " + newName
                            + "（" + memberId + "）",
                    "rename|" + memberId + "|" + oldName + "|" + newName);
        }
    }

    private void insertGroupMemberNotice(
            ReflectionCache cache, String groupId, String content, String eventKey) {
        if (cache == null || groupId == null || groupId.isEmpty()) return;
        long now = System.currentTimeMillis();
        String dedupKey = groupId + "|" + eventKey + "|" + (now / 5000L);
        if (!groupMemberNoticeKeys.add(dedupKey)) return;
        try {
            Object message = cache.messageConstructor.newInstance();
            invoke(cache.messageSetTalker, message, groupId);
            invoke(cache.messageSetContent, message, content);
            invoke(cache.messageSetType, message, 10000);
            invoke(cache.messageSetCreateTime, message, now);
            invoke(cache.messageSetIsSend, message, 0);
            invoke(cache.messageSetStatus, message, 6);
            invoke(cache.messageSetMsgSource, message, "");
            invoke(cache.messageSetReserved, message, "");
            long insertedId = number(invoke(cache.insertMessage, null, message)).longValue();
            if (insertedId > 0L) {
                info("[GroupMemberNotice] system notice inserted group=" + groupId
                        + " id=" + insertedId + " event=" + eventKey);
            } else {
                info("[GroupMemberNotice] system notice insert returned " + insertedId
                        + " group=" + groupId);
            }
        } catch (Throwable error) {
            failure("[GroupMemberNotice] system notice insert failed group=" + groupId, error);
        }
    }

    private static final class GroupChatSnapshot {
        final Set<String> members;
        final Map<String, String> names;

        GroupChatSnapshot(Set<String> members, Map<String, String> names) {
            this.members = members;
            this.names = names;
        }
    }

    private void hookRevokeHandler(ReflectionCache cache) {
        hook(cache.revokeMethod)
                .setPriority(10_000)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .setId("wechat-antirecall.revoke")
                .intercept(chain -> {
                    RecallContext recall;
                    try {
                        String talker = (String) chain.getArg(0);
                        long serverId = ((Number) chain.getArg(1)).longValue();
                        Object storage = cache.getMessageStorage();
                        Object original = invoke(cache.storageFindMessage, storage,
                                talker, serverId);
                        long localId = number(invoke(cache.messageGetId, original)).longValue();
                        if (localId == 0) {
                            info("revoke target not found serverId=" + serverId);
                            return chain.proceed();
                        }

                        int type = number(invoke(cache.messageGetType, original)).intValue();
                        if (!moduleEnabled || (type == 1 && !textRecallEnabled)
                                || (type == 3 && !imageRecallEnabled)) {
                            info("recall protection disabled by user for type=" + type);
                            return chain.proceed();
                        }
                        boolean nativeRevokeProcessed = Boolean.TRUE.equals(
                                invoke(cache.messageIsNativeRevokeProcessed, original));
                        if (nativeRevokeProcessed || isNativeRecallType(type)) {
                            info("native/self revoke already processed localId=" + localId
                                    + " type=" + type + "; native handling preserved");
                            return chain.proceed();
                        }

                        int isSend = number(invoke(cache.messageIsSend, original)).intValue();
                        if (isSend != 0) {
                            info("self revoke identified localId=" + localId
                                    + "; native handling preserved");
                            return chain.proceed();
                        }

                        long createTime = number(invoke(
                                cache.messageGetCreateTime, original)).longValue();
                        String originalContent = (String) invoke(cache.messageGetContent, original);
                        recall = new RecallContext(talker, serverId, localId, type, createTime,
                                originalContent, buildRecallNotice((String) chain.getArg(3)));
                    } catch (Throwable error) {
                        failure("revoke inspection failed; native handling preserved", error);
                        return chain.proceed();
                    }

                    // W6 already received and parsed the protocol event. Skip only g's local
                    // destructive body, then insert the marker outside the sync callback locks.
                    info("revoke identified localId=" + recall.localId
                            + " serverId=" + recall.serverId
                            + " originalType=" + recall.originalType
                            + "; local overwrite skipped");
                    appendRecallRecord(recall);
                    try {
                        finalizer.schedule(() -> finalizeRecall(recall),
                                750, TimeUnit.MILLISECONDS);
                    } catch (Throwable error) {
                        failure("recall marker scheduling failed", error);
                    }
                    return null;
                });
    }

    private void hookNativeLocatorSpan(ReflectionCache cache) {
        hook(cache.spanOnClick)
                .setPriority(10_000)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .setId("wechat-antirecall.native-span-click")
                .intercept(chain -> {
                    Object tag;
                    try {
                        tag = invoke(cache.spanGetTag, chain.getThisObject());
                    } catch (Throwable error) {
                        failure("native span tag read failed", error);
                        return chain.proceed();
                    }
                    if (!(tag instanceof LocatorTarget)) return chain.proceed();

                    LocatorTarget target = (LocatorTarget) tag;
                    new Handler(Looper.getMainLooper()).post(
                            () -> dispatchNativeLocation(target));
                    return null;
                });
    }

    private static boolean isNativeRecallType(int type) {
        return type == 268445456 || type == 268445458 || type == 285222674;
    }

    private void hookSystemMessageRenderer(ReflectionCache cache) {
        hook(cache.rendererMethod)
                .setPriority(10_000)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .setId("wechat-antirecall.system-renderer")
                .intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        Object item = chain.getArg(3);
                        Object holder = cache.itemHolderField.get(item);
                        Object message = cache.holderMessageField.get(holder);
                        int type = number(invoke(cache.messageGetType, message)).intValue();
                        if (type != 10000) return result;

                        String text = (String) invoke(cache.messageGetContent, message);
                        int start = text == null ? -1 : text.lastIndexOf(CLICK_TEXT);
                        if (start < 0 || start + CLICK_TEXT.length() != text.length()) {
                            return result;
                        }

                        String talker = (String) invoke(cache.messageGetTalker, message);
                        long markerLocalId = number(invoke(
                                cache.messageGetId, message)).longValue();
                        long originalLocalId = resolveOriginalLocalId(
                                cache, message, markerLocalId);
                        if (originalLocalId <= 0) {
                            if (missingTargetLogged.add(markerLocalId)) {
                                info("locator target unavailable markerLocalId=" + markerLocalId);
                            }
                            return result;
                        }

                        Object nativeSpan = cache.spanConstructor.newInstance();
                        invoke(cache.spanSetColorConfig, nativeSpan, 1);
                        invoke(cache.spanSetTextBold, nativeSpan, true);
                        invoke(cache.spanSetTag, nativeSpan,
                                new LocatorTarget(talker, originalLocalId));

                        SpannableString styled = new SpannableString(text);
                        styled.setSpan(nativeSpan, start, text.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        Object neatTextView = cache.getNeatTextView(chain.getArg(0));
                        invoke(cache.spanSetContext, nativeSpan,
                                ((View) neatTextView).getContext());
                        cache.setNeatText(neatTextView, styled);
                        ((View) neatTextView).setClickable(true);
                        ((View) neatTextView).invalidate();
                        if (spanAppliedLogged.add(markerLocalId)) {
                            info("native locator span applied markerLocalId=" + markerLocalId
                                    + " targetLocalId=" + originalLocalId
                                    + " range=" + start + '-' + text.length());
                        }
                    } catch (Throwable error) {
                        failure("system marker rendering failed", error);
                    }
                    return result;
                });
    }

    private void dispatchNativeLocation(LocatorTarget target) {
        ReflectionCache cache = reflection;
        if (cache == null) return;
        try {
            Object event = cache.eventConstructor.newInstance();
            Object payload = cache.eventPayloadField.get(event);
            cache.payloadTalkerField.set(payload, target.talker);
            if (cache.payloadMsgTalkerField != null) {
                cache.payloadMsgTalkerField.set(payload, target.talker);
            }
            cache.payloadLocalIdField.setLong(payload, target.localId);
            invoke(cache.eventPublish, event);
            info("native locator dispatched targetLocalId=" + target.localId);
        } catch (Throwable error) {
            failure("native locator dispatch failed", error);
        }
    }

    private long resolveOriginalLocalId(
            ReflectionCache cache, Object message, long markerLocalId) {
        try {
            long id = parseOriginalLocalId((String) invoke(cache.messageGetMsgSource, message));
            if (id > 0) return id;
        } catch (Throwable ignored) {
        }
        try {
            long id = parseOriginalLocalId((String) invoke(cache.messageGetReserved, message));
            if (id > 0) return id;
        } catch (Throwable ignored) {
        }
        LocatorTarget cached = markerTargets.get(markerLocalId);
        if (cached != null && cached.localId > 0) return cached.localId;

        // Compatibility for markers created by 1.3.0. New markers always persist an
        // explicit locator in two database-backed fields.
        return markerLocalId > 1 ? markerLocalId - 1 : -1L;
    }

    private static long parseOriginalLocalId(String locator) {
        if (locator == null || !locator.startsWith(LOCATOR_PREFIX)) return -1L;
        try {
            return Long.parseLong(locator.substring(LOCATOR_PREFIX.length()));
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    private static String buildRecallNotice(String nativeReplacement) {
        if (nativeReplacement == null || nativeReplacement.isEmpty()) {
            return "\u5bf9\u65b9\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f";
        }
        String[] revokePhrases = {
                "\u64a4\u56de\u4e86\u4e00\u6761\u6d88\u606f",
                "\u64a4\u56de\u4e00\u6761\u6d88\u606f",
                "\u64a4\u56de"
        };
        for (String phrase : revokePhrases) {
            int index = nativeReplacement.indexOf(phrase);
            if (index >= 0) {
                return nativeReplacement.substring(0, index)
                        + "\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f";
            }
        }
        return "\u5bf9\u65b9\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f";
    }

    private void appendRecallRecord(RecallContext recall) {
        if (hostContext == null) return;
        Bundle data = new Bundle();
        data.putString("talker", recall.talker);
        data.putLong("server_id", recall.serverId);
        data.putLong("local_id", recall.localId);
        data.putInt("message_type", recall.originalType);
        data.putLong("create_time", recall.createTime);
        data.putString("content", recall.originalContent);
        Messenger service = companionMessenger;
        if (service == null) {
            pendingRecallRecords.offer(data);
            bindCompanionBridge();
            info("local recall record queued until companion bridge connects");
            return;
        }
        try {
            Message message = Message.obtain(null, MSG_APPEND_RECALL);
            message.setData(data);
            service.send(message);
            info("local recall record forwarded through companion bridge");
        } catch (Throwable error) {
            pendingRecallRecords.offer(data);
            failure("local recall record forwarding failed", error);
        }
    }

    private void finalizeRecall(RecallContext recall) {
        try {
            insertMarkerOnce(recall);
        } catch (Throwable error) {
            insertedMarkers.remove(markerKey(recall));
            failure("recall marker insertion failed", error);
        }
    }

    private void insertMarkerOnce(RecallContext recall) throws Throwable {
        String key = markerKey(recall);
        if (!insertedMarkers.add(key)) return;
        ReflectionCache cache = reflection;
        if (cache == null) {
            insertedMarkers.remove(key);
            return;
        }

        Object marker = cache.messageConstructor.newInstance();
        invoke(cache.messageSetTalker, marker, recall.talker);
        invoke(cache.messageSetContent, marker, recall.noticeText);
        invoke(cache.messageSetType, marker, 10000);
        invoke(cache.messageSetCreateTime, marker,
                Math.max(System.currentTimeMillis(), recall.createTime + 1));
        invoke(cache.messageSetIsSend, marker, 0);
        invoke(cache.messageSetStatus, marker, 6);
        String locator = LOCATOR_PREFIX + recall.localId;
        invoke(cache.messageSetMsgSource, marker, locator);
        invoke(cache.messageSetReserved, marker, locator);

        long insertedId = number(invoke(cache.insertMessage, null, marker)).longValue();
        if (insertedId > 0) {
            markerTargets.put(insertedId, new LocatorTarget(recall.talker, recall.localId));
            info("recall marker inserted localId=" + insertedId
                    + " for serverId=" + recall.serverId);
        } else {
            insertedMarkers.remove(key);
            info("recall marker insert failed for serverId=" + recall.serverId);
        }
    }

    private static String markerKey(RecallContext recall) {
        return Integer.toHexString(recall.talker.hashCode()) + ':' + recall.serverId;
    }

    private static ScheduledThreadPoolExecutor createFinalizer() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "wechat-anti-recall-finalizer");
            thread.setDaemon(true);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        return executor;
    }

    private void info(String message) {
        log(Log.INFO, TAG, message);
    }

    private void failure(String message, Throwable error) {
        log(Log.ERROR, TAG, message, error);
    }

    private static Number number(Object value) {
        return (Number) value;
    }

    private static Object invoke(Method method, Object receiver, Object... args)
            throws Throwable {
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }

    static final class VersionSpec {
        final String versionName;
        final long versionCode;
        final String messageClass;
        final String messageStorageClass;
        final String coreClass;
        final String messageLogicClass;
        final String consumerClass;
        final String envelopeClass;
        final String spanClass;
        final String rendererClass;
        final String rendererItemClass;
        final String eventClass;
        final String coreGetInstance;
        final String coreGetStorage;
        final String storageFindMessage;
        final String messageIsNativeRevokeProcessed;
        final String messageIsSend;
        final String messageGetContent;
        final String messageGetTalker;
        final String messageGetMsgSource;
        final String messageGetReserved;
        final String messageSetTalker;
        final String messageSetContent;
        final String messageSetCreateTime;
        final String messageSetIsSend;
        final String messageSetStatus;
        final String messageSetMsgSource;
        final String messageSetReserved;
        final String insertMessage;
        final String revokeMethod;
        final String rendererMethod;
        final String itemHolderField;
        final String holderMessageField;
        final String neatTextViewField;
        final String neatTextSetterMethod;
        final String eventPayloadField;
        final String payloadTalkerField;
        final String payloadMsgTalkerField;
        final String payloadLocalIdField;
        final String eventPublish;

        VersionSpec(
                String versionName,
                long versionCode,
                String messageClass,
                String messageStorageClass,
                String coreClass,
                String messageLogicClass,
                String consumerClass,
                String envelopeClass,
                String spanClass,
                String rendererClass,
                String rendererItemClass,
                String eventClass,
                String coreGetInstance,
                String coreGetStorage,
                String storageFindMessage,
                String messageIsNativeRevokeProcessed,
                String messageIsSend,
                String messageGetContent,
                String messageGetTalker,
                String messageGetMsgSource,
                String messageGetReserved,
                String messageSetTalker,
                String messageSetContent,
                String messageSetCreateTime,
                String messageSetIsSend,
                String messageSetStatus,
                String messageSetMsgSource,
                String messageSetReserved,
                String insertMessage,
                String revokeMethod,
                String rendererMethod,
                String itemHolderField,
                String holderMessageField,
                String neatTextViewField,
                String neatTextSetterMethod,
                String eventPayloadField,
                String payloadTalkerField,
                String payloadMsgTalkerField,
                String payloadLocalIdField,
                String eventPublish) {
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.messageClass = messageClass;
            this.messageStorageClass = messageStorageClass;
            this.coreClass = coreClass;
            this.messageLogicClass = messageLogicClass;
            this.consumerClass = consumerClass;
            this.envelopeClass = envelopeClass;
            this.spanClass = spanClass;
            this.rendererClass = rendererClass;
            this.rendererItemClass = rendererItemClass;
            this.eventClass = eventClass;
            this.coreGetInstance = coreGetInstance;
            this.coreGetStorage = coreGetStorage;
            this.storageFindMessage = storageFindMessage;
            this.messageIsNativeRevokeProcessed = messageIsNativeRevokeProcessed;
            this.messageIsSend = messageIsSend;
            this.messageGetContent = messageGetContent;
            this.messageGetTalker = messageGetTalker;
            this.messageGetMsgSource = messageGetMsgSource;
            this.messageGetReserved = messageGetReserved;
            this.messageSetTalker = messageSetTalker;
            this.messageSetContent = messageSetContent;
            this.messageSetCreateTime = messageSetCreateTime;
            this.messageSetIsSend = messageSetIsSend;
            this.messageSetStatus = messageSetStatus;
            this.messageSetMsgSource = messageSetMsgSource;
            this.messageSetReserved = messageSetReserved;
            this.insertMessage = insertMessage;
            this.revokeMethod = revokeMethod;
            this.rendererMethod = rendererMethod;
            this.itemHolderField = itemHolderField;
            this.holderMessageField = holderMessageField;
            this.neatTextViewField = neatTextViewField;
            this.neatTextSetterMethod = neatTextSetterMethod;
            this.eventPayloadField = eventPayloadField;
            this.payloadTalkerField = payloadTalkerField;
            this.payloadMsgTalkerField = payloadMsgTalkerField;
            this.payloadLocalIdField = payloadLocalIdField;
            this.eventPublish = eventPublish;
        }
    }

    private static final class ReflectionCache {
        final VersionSpec spec;
        final Constructor<?> messageConstructor;
        final Constructor<?> spanConstructor;
        final Constructor<?> eventConstructor;

        final Method coreGetInstance;
        final Method coreGetStorage;
        final Method storageFindMessage;
        final Method messageGetId;
        final Method messageGetType;
        final Method messageGetCreateTime;
        final Method messageIsNativeRevokeProcessed;
        final Method messageIsSend;
        final Method messageGetContent;
        final Method messageGetTalker;
        final Method messageGetMsgSource;
        final Method messageGetReserved;
        final Method messageSetTalker;
        final Method messageSetContent;
        final Method messageSetType;
        final Method messageSetCreateTime;
        final Method messageSetIsSend;
        final Method messageSetStatus;
        final Method messageSetMsgSource;
        final Method messageSetReserved;
        final Method insertMessage;
        final Method revokeMethod;
        final Method rendererMethod;
        final Method spanOnClick;
        final Method spanGetTag;
        final Method spanSetColorConfig;
        final Method spanSetTextBold;
        final Method spanSetTag;
        final Method spanSetContext;
        volatile Method neatTextSetText;
        final Method eventPublish;

        final Field itemHolderField;
        final Field holderMessageField;
        volatile Field neatTextViewField;
        final Field eventPayloadField;
        final Field payloadTalkerField;
        final Field payloadMsgTalkerField;
        final Field payloadLocalIdField;

        private ReflectionCache(ClassLoader loader, VersionSpec spec) throws Exception {
            this.spec = spec;
            Class<?> messageClass = load(loader, spec.messageClass);
            Class<?> messageStorageClass = load(loader, spec.messageStorageClass);
            Class<?> coreClass = load(loader, spec.coreClass);
            Class<?> messageLogicClass = load(loader, spec.messageLogicClass);
            Class<?> consumerClass = load(loader, spec.consumerClass);
            Class<?> envelopeClass = load(loader, spec.envelopeClass);
            Class<?> spanClass = load(loader, spec.spanClass);
            Class<?> rendererClass = load(loader, spec.rendererClass);
            Class<?> eventClass = load(loader, spec.eventClass);

            messageConstructor = constructor(messageClass);
            spanConstructor = constructor(spanClass);
            eventConstructor = constructor(eventClass);

            coreGetInstance = method(coreClass, spec.coreGetInstance);
            coreGetStorage = method(coreGetInstance.getReturnType(), spec.coreGetStorage);
            storageFindMessage = method(messageStorageClass, spec.storageFindMessage,
                    String.class, long.class);
            messageGetId = method(messageClass, "getMsgId");
            messageGetType = method(messageClass, "getType");
            messageGetCreateTime = method(messageClass, "getCreateTime");
            messageIsNativeRevokeProcessed = method(messageClass,
                    spec.messageIsNativeRevokeProcessed);
            messageIsSend = method(messageClass, spec.messageIsSend);
            messageGetContent = method(messageClass, spec.messageGetContent);
            messageGetTalker = method(messageClass, spec.messageGetTalker);
            messageGetMsgSource = method(messageClass, spec.messageGetMsgSource);
            messageGetReserved = method(messageClass, spec.messageGetReserved);
            messageSetTalker = method(messageClass, spec.messageSetTalker, String.class);
            messageSetContent = method(messageClass, spec.messageSetContent, String.class);
            messageSetType = method(messageClass, "setType", int.class);
            messageSetCreateTime = method(messageClass, spec.messageSetCreateTime, long.class);
            messageSetIsSend = method(messageClass, spec.messageSetIsSend, int.class);
            messageSetStatus = method(messageClass, spec.messageSetStatus, int.class);
            messageSetMsgSource = method(messageClass, spec.messageSetMsgSource, String.class);
            messageSetReserved = method(messageClass, spec.messageSetReserved, String.class);
            insertMessage = method(messageLogicClass, spec.insertMessage, messageClass);
            revokeMethod = findRevokeMethod(consumerClass, spec.revokeMethod, envelopeClass);
            rendererMethod = findRendererMethod(rendererClass, spec.rendererMethod,
                    spec.rendererItemClass);

            spanOnClick = method(spanClass, "onClick", View.class);
            spanGetTag = method(spanClass, "getTag");
            spanSetColorConfig = method(spanClass, "setColorConfig", int.class);
            spanSetTextBold = method(spanClass, "setTextBold", boolean.class);
            spanSetTag = compatibleMethod(spanClass, "setTag", Object.class);
            spanSetContext = compatibleMethod(spanClass, "setContext", Context.class);

            itemHolderField = field(rendererMethod.getParameterTypes()[3], spec.itemHolderField);
            holderMessageField = field(itemHolderField.getType(), spec.holderMessageField);
            // The system item renderer declares its first parameter as the base holder, while
            // the NeatTextView field lives on the concrete holder. Resolve that field lazily
            // from the first rendered system row, then reuse it for subsequent bindings.
            neatTextSetText = null;

            eventPayloadField = field(eventClass, spec.eventPayloadField);
            payloadTalkerField = field(eventPayloadField.getType(), spec.payloadTalkerField);
            payloadMsgTalkerField = spec.payloadMsgTalkerField == null
                    ? null : field(eventPayloadField.getType(), spec.payloadMsgTalkerField);
            payloadLocalIdField = field(eventPayloadField.getType(), spec.payloadLocalIdField);
            eventPublish = method(eventClass, spec.eventPublish);
        }

        static ReflectionCache resolve(ClassLoader loader, VersionSpec spec) throws Exception {
            return new ReflectionCache(loader, spec);
        }

        Object getMessageStorage() throws Throwable {
            Object core = invoke(coreGetInstance, null);
            return invoke(coreGetStorage, core);
        }

        Object getNeatTextView(Object rowHolder) throws IllegalAccessException,
                NoSuchFieldException {
            Field value = neatTextViewField;
            if (value == null || !value.getDeclaringClass().isInstance(rowHolder)) {
                synchronized (this) {
                    value = neatTextViewField;
                    if (value == null || !value.getDeclaringClass().isInstance(rowHolder)) {
                        value = field(rowHolder.getClass(), spec.neatTextViewField);
                        neatTextViewField = value;
                    }
                }
            }
            return value.get(rowHolder);
        }

        void setNeatText(Object neatTextView, CharSequence text) throws Throwable {
            Method value = neatTextSetText;
            if (value == null || !value.getDeclaringClass().isInstance(neatTextView)) {
                synchronized (this) {
                    value = neatTextSetText;
                    if (value == null || !value.getDeclaringClass().isInstance(neatTextView)) {
                        value = findNeatTextSetter(neatTextView.getClass(),
                                spec.neatTextSetterMethod);
                        neatTextSetText = value;
                    }
                }
            }
            invoke(value, neatTextView, text, TextView.BufferType.SPANNABLE, null);
        }

        private static Class<?> load(ClassLoader loader, String name)
                throws ClassNotFoundException {
            return Class.forName(name, false, loader);
        }

        private static Constructor<?> constructor(Class<?> type) throws Exception {
            Constructor<?> value = type.getDeclaredConstructor();
            value.setAccessible(true);
            return value;
        }

        private static Method method(Class<?> type, String name, Class<?>... params)
                throws NoSuchMethodException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                try {
                    Method value = current.getDeclaredMethod(name, params);
                    value.setAccessible(true);
                    return value;
                } catch (NoSuchMethodException ignored) {
                }
            }
            throw new NoSuchMethodException(type.getName() + '#' + name);
        }

        private static Method compatibleMethod(
                Class<?> type, String name, Class<?>... argumentTypes)
                throws NoSuchMethodException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                for (Method candidate : current.getDeclaredMethods()) {
                    Class<?>[] params = candidate.getParameterTypes();
                    if (!candidate.getName().equals(name) || params.length != argumentTypes.length) {
                        continue;
                    }
                    boolean compatible = true;
                    for (int i = 0; i < params.length; i++) {
                        if (!box(params[i]).isAssignableFrom(box(argumentTypes[i]))) {
                            compatible = false;
                            break;
                        }
                    }
                    if (compatible) {
                        candidate.setAccessible(true);
                        return candidate;
                    }
                }
            }
            throw new NoSuchMethodException(type.getName() + '#' + name);
        }

        private static Field field(Class<?> type, String name) throws NoSuchFieldException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                try {
                    Field value = current.getDeclaredField(name);
                    value.setAccessible(true);
                    return value;
                } catch (NoSuchFieldException ignored) {
                }
            }
            throw new NoSuchFieldException(type.getName() + '#' + name);
        }

        private static Method findRevokeMethod(
                Class<?> type, String methodName, Class<?> envelopeClass)
                throws NoSuchMethodException {
            try {
                return method(type, methodName, String.class, long.class, envelopeClass,
                        String.class, String.class, String.class);
            } catch (NoSuchMethodException ignored) {
                for (Method candidate : type.getDeclaredMethods()) {
                    Class<?>[] p = candidate.getParameterTypes();
                    if (Modifier.isPublic(candidate.getModifiers())
                            && candidate.getReturnType() == void.class
                            && p.length == 6
                            && p[0] == String.class
                            && p[1] == long.class
                            && p[2] == envelopeClass
                            && p[3] == String.class
                            && p[4] == String.class
                            && p[5] == String.class) {
                        candidate.setAccessible(true);
                        return candidate;
                    }
                }
                throw new NoSuchMethodException(type.getName() + " revoke handler");
            }
        }

        private static Method findRendererMethod(
                Class<?> type, String methodName, String itemClassName)
                throws NoSuchMethodException {
            for (Method candidate : type.getDeclaredMethods()) {
                Class<?>[] p = candidate.getParameterTypes();
                if (candidate.getName().equals(methodName)
                        && candidate.getReturnType() == void.class
                        && p.length == 5
                        && p[4] == String.class
                        && p[3].getName().equals(itemClassName)) {
                    candidate.setAccessible(true);
                    return candidate;
                }
            }
            throw new NoSuchMethodException(type.getName() + " renderer");
        }

        private static Method findNeatTextSetter(Class<?> type, String methodName)
                throws NoSuchMethodException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                for (Method candidate : current.getDeclaredMethods()) {
                    Class<?>[] p = candidate.getParameterTypes();
                    if (candidate.getName().equals(methodName)
                            && p.length == 3
                            && CharSequence.class.isAssignableFrom(p[0])
                            && p[1] == TextView.BufferType.class
                            && !p[2].isPrimitive()) {
                        candidate.setAccessible(true);
                        return candidate;
                    }
                }
            }
            throw new NoSuchMethodException(type.getName() + " spannable setter");
        }

        private static Class<?> box(Class<?> type) {
            if (!type.isPrimitive()) return type;
            if (type == boolean.class) return Boolean.class;
            if (type == byte.class) return Byte.class;
            if (type == char.class) return Character.class;
            if (type == short.class) return Short.class;
            if (type == int.class) return Integer.class;
            if (type == long.class) return Long.class;
            if (type == float.class) return Float.class;
            if (type == double.class) return Double.class;
            return Void.class;
        }
    }

    private static final class RecallContext {
        final String talker;
        final long serverId;
        final long localId;
        final int originalType;
        final long createTime;
        final String originalContent;
        final String noticeText;

        RecallContext(String talker, long serverId, long localId, int originalType,
                      long createTime, String originalContent, String noticeText) {
            this.talker = talker;
            this.serverId = serverId;
            this.localId = localId;
            this.originalType = originalType;
            this.createTime = createTime;
            this.originalContent = originalContent;
            this.noticeText = noticeText;
        }
    }

    private static final class LocatorTarget {
        final String talker;
        final long localId;

        LocatorTarget(String talker, long localId) {
            this.talker = talker;
            this.localId = localId;
        }
    }

    private static final class BoundedSet<K> {
        private final int limit;
        private final LinkedHashMap<K, Boolean> values = new LinkedHashMap<>();

        BoundedSet(int limit) {
            this.limit = limit;
        }

        synchronized boolean add(K key) {
            if (values.containsKey(key)) return false;
            values.put(key, Boolean.TRUE);
            trim(values, limit);
            return true;
        }

        synchronized void remove(K key) {
            values.remove(key);
        }
    }

    private static final class BoundedMap<K, V> {
        private final int limit;
        private final LinkedHashMap<K, V> values = new LinkedHashMap<>();

        BoundedMap(int limit) {
            this.limit = limit;
        }

        synchronized void put(K key, V value) {
            values.remove(key);
            values.put(key, value);
            trim(values, limit);
        }

        synchronized V get(K key) {
            return values.get(key);
        }
    }

    private static <K, V> void trim(LinkedHashMap<K, V> values, int limit) {
        while (values.size() > limit) {
            K eldest = values.keySet().iterator().next();
            values.remove(eldest);
        }
    }
}
