package io.github.yylsping.wechatantirecall;

import android.app.Application;
import android.app.Activity;
import com.gzg200101.wechatplus.ChatTimestamp;
import com.gzg200101.wechatplus.MomentsTimestamp;
import com.gzg200101.wechatplus.ShareUiProbe;
import com.gzg200101.wechatplus.ChatMomentsShare;
import android.content.Context;
import android.content.ContentValues;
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
    private final AtomicBoolean windowLifecycleProbeInstalled = new AtomicBoolean(false);
    private final AtomicBoolean chatMomentsShareHooksInstalled = new AtomicBoolean(false);
    private final AtomicBoolean bubbleBindProbeInstalled = new AtomicBoolean(false);
    private final AtomicBoolean mvvmSetViewModelProbeInstalled = new AtomicBoolean(false);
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

    private void installChatMomentsShareHooks(long versionCode) {
        if (versionCode != 3202L && versionCode != 3204L) {
            info("[ChatMomentsShare] skipped: unsupported versionCode=" + versionCode);
            return;
        }
        if (!chatMomentsShareHooksInstalled.compareAndSet(false, true)) return;
        int longPressHooks = 0;
        int popupHooks = 0;
        try {
            ChatMomentsShare.setLogger(message -> info("[ChatMomentsShare] " + message));
            info("[ChatMomentsShare] diagnostic logger connected to LSPosed stream");
            installBubbleBindProbe(hostClassLoader);
            installMvvmSetViewModelProbe(hostClassLoader);
            installImageMvvmTouchProbe(hostClassLoader);
            installImageLongClickHandlerProbe(hostClassLoader);
            installImageAttachmentModelProbe(hostClassLoader);
            installImageMessageRecordProbe(hostClassLoader);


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
            } catch (Throwable videoProbeError) {
                info("[ChatMomentsShare] video view touch probe unavailable: "
                        + videoProbeError.getClass().getSimpleName());
            }

            // Directly observe the concrete MVVM video view's known bind/update
            // method. The native holder hook can be bypassed by the MVVM renderer,
            // while this method receives the two model-layer arguments.
            try {
                Class<?> videoViewClass = Class.forName(
                        "com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingVideoMvvmView",
                        false, hostClassLoader);
                int videoMvvmHooks = 0;
                for (Method candidate : videoViewClass.getDeclaredMethods()) {
                    Class<?>[] params = candidate.getParameterTypes();
                    if (!"e".equals(candidate.getName()) || params.length != 2
                            || candidate.getReturnType() != void.class) continue;
                    candidate.setAccessible(true);
                    final String signature = candidate.toGenericString();
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.video.mvvm.bind." + videoMvvmHooks)
                            .intercept(chain -> {
                                Object receiver = chain.getThisObject();
                                Object first = chain.getArg(0);
                                Object second = chain.getArg(1);
                                info("[ChatMomentsShare][video-mvvm-bind] phase=before"
                                        + " signature=" + signature
                                        + " receiver=" + (receiver == null ? "null" : receiver.getClass().getName())
                                        + " arg0=" + (first == null ? "null" : first.getClass().getName())
                                        + " arg1=" + (second == null ? "null" : second.getClass().getName()));
                                // Read reference types only. Never emit values, IDs, paths, URLs or media.
                                Object[] models = new Object[]{first, second};
                                for (int modelIndex = 0; modelIndex < models.length; modelIndex++) {
                                    Object modelArg = models[modelIndex];
                                    if (modelArg == null) {
                                        info("[ChatMomentsShare][video-mvvm-ref-summary] arg="
                                                + modelIndex + " nullModel=true fields=0 success=0 errors=0");
                                        continue;
                                    }
                                    info("[ChatMomentsShare][video-mvvm-shape] arg=" + modelIndex
                                            + " " + describeClassShape(modelArg.getClass()));
                                    int checkedFields = 0;
                                    int successfulReads = 0;
                                    int readErrors = 0;
                                    for (Class<?> current = modelArg.getClass();
                                            current != null && current != Object.class;
                                            current = current.getSuperclass()) {
                                        for (Field modelField : current.getDeclaredFields()) {
                                            if (Modifier.isStatic(modelField.getModifiers())
                                                    || modelField.getType().isPrimitive()) continue;
                                            checkedFields++;
                                            try {
                                                modelField.setAccessible(true);
                                                Object nested = modelField.get(modelArg);
                                                successfulReads++;
                                                info("[ChatMomentsShare][video-mvvm-ref] arg=" + modelIndex
                                                        + " field=" + modelField.getName()
                                                        + " declared=" + modelField.getType().getName()
                                                        + " read=ok runtime="
                                                        + (nested == null ? "null" : nested.getClass().getName()));
                                                // Class signatures only; deliberately do not inspect
                                                // String contents or invoke toString() on any object.
                                                if (nested != null) {
                                                    info("[ChatMomentsShare][video-mvvm-ref-shape] arg="
                                                            + modelIndex + " field=" + modelField.getName()
                                                            + " " + describeClassShape(nested.getClass()));
                                                    // Narrow, read-only second-level probe for the
                                                    // confirmed z61.l0.q -> z61.k0.g reference.
                                                    // Never read String values or call toString().
                                                    if ("q".equals(modelField.getName())
                                                            && "z61.k0".equals(nested.getClass().getName())) {
                                                        for (Class<?> stateType = nested.getClass();
                                                                stateType != null && stateType != Object.class;
                                                                stateType = stateType.getSuperclass()) {
                                                            for (Field stateField : stateType.getDeclaredFields()) {
                                                                if (Modifier.isStatic(stateField.getModifiers())
                                                                        || stateField.getType().isPrimitive()
                                                                        || stateField.getType() == String.class) continue;
                                                                try {
                                                                    stateField.setAccessible(true);
                                                                    Object stateRef = stateField.get(nested);
                                                                    info("[ChatMomentsShare][video-mvvm-state-ref] arg="
                                                                            + modelIndex + " field=q." + stateField.getName()
                                                                            + " declared=" + stateField.getType().getName()
                                                                            + " read=ok runtime="
                                                                            + (stateRef == null ? "null" : stateRef.getClass().getName()));
                                                                    if (stateRef != null) {
                                                                        info("[ChatMomentsShare][video-mvvm-state-shape] arg="
                                                                                + modelIndex + " field=q." + stateField.getName()
                                                                                + " " + describeClassShape(stateRef.getClass()));
                                                                    }
                                                                } catch (Throwable stateError) {
                                                                    info("[ChatMomentsShare][video-mvvm-state-error] arg="
                                                                            + modelIndex + " field=q." + stateField.getName()
                                                                            + " error=" + stateError.getClass().getSimpleName());
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            } catch (Throwable fieldError) {
                                                readErrors++;
                                                info("[ChatMomentsShare][video-mvvm-ref-error] arg="
                                                        + modelIndex + " field=" + modelField.getName()
                                                        + " error=" + fieldError.getClass().getSimpleName());
                                            }
                                        }
                                    }
                                    info("[ChatMomentsShare][video-mvvm-ref-summary] arg="
                                            + modelIndex + " fields=" + checkedFields
                                            + " success=" + successfulReads + " errors=" + readErrors);
                                }
                                Object result = chain.proceed();
                                info("[ChatMomentsShare][video-mvvm-bind] phase=after signature="
                                        + signature);
                                return result;
                            });
                    videoMvvmHooks++;
                    info("[ChatMomentsShare] video MVVM bind hook installed: " + signature);
                }
                info("[ChatMomentsShare] video MVVM bind probe hooks=" + videoMvvmHooks);
                if (videoMvvmHooks == 0) {
                    info("[ChatMomentsShare] video MVVM bind probe: no matching e/2/void method");
                }
            } catch (Throwable videoMvvmError) {
                info("[ChatMomentsShare] video MVVM bind probe unavailable: "
                        + videoMvvmError.getClass().getSimpleName());
            }

            // Inspect the native video-holder binding method. Its signature was
            // observed on the actual video row: d(z61.l0, f9, cm5.d, Context).
            try {
                Class<?> videoHolderClass = Class.forName(
                        "gp5.ac", false, hostClassLoader);
                int videoBindHooks = 0;
                for (Method candidate : videoHolderClass.getDeclaredMethods()) {
                    Class<?>[] params = candidate.getParameterTypes();
                    if (!"d".equals(candidate.getName()) || params.length != 4
                            || !"z61.l0".equals(params[0].getName())
                            || !"com.tencent.mm.storage.f9".equals(params[1].getName())
                            || !"cm5.d".equals(params[2].getName())
                            || params[3] != android.content.Context.class) {
                        continue;
                    }
                    candidate.setAccessible(true);
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.video.native.bind")
                            .intercept(chain -> {
                                StringBuilder argTypes = new StringBuilder();
                                for (int i = 0; i < 4; i++) {
                                    Object arg = chain.getArg(i);
                                    if (i > 0) argTypes.append(",");
                                    argTypes.append(i).append("=")
                                            .append(arg == null ? "null" : arg.getClass().getName());
                                }
                                Object receiver = chain.getThisObject();
                                info("[ChatMomentsShare][video-native-bind] phase=before"
                                        + " receiver=" + (receiver == null ? "null" : receiver.getClass().getName())
                                        + " args=[" + argTypes + "]");
                                for (int i = 0; i < 3; i++) {
                                    Object arg = chain.getArg(i);
                                    if (arg != null) {
                                        info("[ChatMomentsShare][video-native-bind-shape] arg="
                                                + i + " " + describeClassShape(arg.getClass()));
                                    }
                                }

                                // Read-only scan of the original video message record (f9).
                                // Log field declarations and runtime class shapes only; never
                                // read String contents, invoke toString(), or expose media paths.
                                Object messageRecord = chain.getArg(1);
                                if (messageRecord != null) {
                                    int recordFields = 0;
                                    for (Class<?> recordType = messageRecord.getClass();
                                            recordType != null && recordType != Object.class;
                                            recordType = recordType.getSuperclass()) {
                                        for (Field recordField : recordType.getDeclaredFields()) {
                                            if (recordFields >= 100) break;
                                            if (Modifier.isStatic(recordField.getModifiers())
                                                    || recordField.getType().isPrimitive()) continue;
                                            recordFields++;
                                            try {
                                                recordField.setAccessible(true);
                                                Object recordRef = recordField.get(messageRecord);
                                                String fieldName = recordField.getName();
                                                if (recordField.getType() == String.class) {
                                                    String value = (String) recordRef;
                                                    info("[ChatMomentsShare][video-message-meta] field="
                                                            + fieldName + " type=String present="
                                                            + (value != null) + " length="
                                                            + (value == null ? -1 : value.length()));
                                                } else if (recordRef instanceof byte[]) {
                                                    info("[ChatMomentsShare][video-message-meta] field="
                                                            + fieldName + " type=byte[] present=true length="
                                                            + ((byte[]) recordRef).length);
                                                } else {
                                                    info("[ChatMomentsShare][video-message-ref] field="
                                                            + fieldName
                                                            + " declared=" + recordField.getType().getName()
                                                            + " read=ok runtime="
                                                            + (recordRef == null ? "null" : recordRef.getClass().getName()));
                                                    if (recordRef != null) {
                                                        info("[ChatMomentsShare][video-message-ref-shape] field="
                                                                + fieldName + " "
                                                                + describeClassShape(recordRef.getClass()));
                                                    }
                                                }
                                            } catch (Throwable recordError) {
                                                info("[ChatMomentsShare][video-message-ref-error] field="
                                                        + recordField.getName() + " error="
                                                        + recordError.getClass().getSimpleName());
                                            }
                                        }
                                    }
                                    info("[ChatMomentsShare][video-message-ref-summary] checked="
                                            + recordFields);
                                }
                                // Read only the runtime types of the two promising model
                                // references (callback e and state q). Never log field values,
                                // message identifiers, paths, URLs, or media contents.
                                Object model = chain.getArg(0);
                                if (model != null) {
                                    for (String fieldName : new String[]{"e", "q"}) {
                                        try {
                                            Field field = model.getClass().getDeclaredField(fieldName);
                                            field.setAccessible(true);
                                            Object nested = field.get(model);
                                            info("[ChatMomentsShare][video-model-ref] field=" + fieldName
                                                    + " runtime=" + (nested == null ? "null" : nested.getClass().getName()));
                                            if (nested != null) {
                                                info("[ChatMomentsShare][video-model-ref-shape] field="
                                                        + fieldName + " " + describeClassShape(nested.getClass()));
                                                if ("q".equals(fieldName)) {
                                                    try {
                                                        Field child = nested.getClass().getDeclaredField("g");
                                                        child.setAccessible(true);
                                                        Object deeper = child.get(nested);
                                                        info("[ChatMomentsShare][video-model-ref] field=q.g runtime="
                                                                + (deeper == null ? "null" : deeper.getClass().getName()));
                                                        if (deeper != null) info(
                                                                "[ChatMomentsShare][video-model-ref-shape] field=q.g "
                                                                        + describeClassShape(deeper.getClass()));
                                                    } catch (Throwable ignored) { }
                                                }
                                            }
                                        } catch (Throwable inspectError) {
                                            info("[ChatMomentsShare][video-model-ref] field=" + fieldName
                                                    + " inspect=" + inspectError.getClass().getSimpleName());
                                        }
                                    }
                                }
                                Object result = chain.proceed();
                                info("[ChatMomentsShare][video-native-bind] phase=after result="
                                        + (result == null ? "null" : result.getClass().getName()));
                                if (result != null) {
                                    info("[ChatMomentsShare][video-native-bind-shape] result="
                                            + describeClassShape(result.getClass()));
                                }
                                return result;
                            });
                    videoBindHooks++;
                }
                info("[ChatMomentsShare] native video bind probe hooks=" + videoBindHooks);
            } catch (Throwable videoBindProbeError) {
                info("[ChatMomentsShare] native video bind probe unavailable: "
                        + videoBindProbeError.getClass().getSimpleName());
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
                                        ChatMomentsShare.logMessageLongPressShape((View) receiver);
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
                                    try {
                                        StringBuilder argsShape = new StringBuilder();
                                        for (int i = 0; i < candidate.getParameterCount(); i++) {
                                            Object arg = chain.getArg(i);
                                            if (i > 0) argsShape.append(",");
                                            argsShape.append(i).append("=")
                                                    .append(arg == null ? "null" : arg.getClass().getName());
                                        }
                                        info("[ChatMomentsShare][popup-show] phase=before method="
                                                + name + " overload=" + candidate.getParameterCount()
                                                + " anchor=" + (anchor == null ? "null" : anchor.getClass().getName())
                                                + " args=[" + argsShape + "]");
                                        ChatMomentsShare.preparePopup(popup, anchor);
                                    } catch (Throwable popupProbeError) {
                                        info("[ChatMomentsShare][popup-show] before probe skipped: "
                                                + popupProbeError.getClass().getSimpleName());
                                    }
                                }
                                Object result = chain.proceed();
                                if (Looper.myLooper() == Looper.getMainLooper()) {
                                    try {
                                        ChatMomentsShare.preparePopup(popup, anchor);
                                    } catch (Throwable popupProbeError) {
                                        info("[ChatMomentsShare][popup-show] after probe skipped: "
                                                + popupProbeError.getClass().getSimpleName());
                                    }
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

    /**
     * Read-only probe for the image MVVM binding boundary.
     * Logs only runtime class names and caller class/method names; no values,
     * message content, media paths, or identifiers are inspected.
     */

    /**
     * Observe only the image-row callbacks that receive WeChat's message record
     * (f9) together with a View. The callback is always allowed to proceed.
     */
    /** Hook the actual image item long-click handler observed in the 3204 runtime. */
    private void installImageLongClickHandlerProbe(ClassLoader loader) {
        int hooked = 0;
        try {
            Class<?> handlerClass = Class.forName(
                    "com.tencent.mm.ui.chatting.viewitems.m0", false, loader);
            for (Method candidate : handlerClass.getDeclaredMethods()) {
                if (!"onLongClick".equals(candidate.getName())
                        || Modifier.isStatic(candidate.getModifiers())
                        || candidate.getReturnType() != boolean.class) continue;
                try {
                    candidate.setAccessible(true);
                    final String signature = candidate.toGenericString();
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.image-long-click." + hooked)
                            .intercept(chain -> {
                                try {
                                    ChatMomentsShare.logImageHandlerDelegate(
                                            chain.getThisObject(), "long-click-handler");
                                    for (int i = 0; i < candidate.getParameterCount(); i++) {
                                        Object arg = chain.getArg(i);
                                        if (arg != null) {
                                            ChatMomentsShare.logImageMessageRecord(
                                                    arg, "long-click-arg-" + i);
                                        } else {
                                            info("[ChatMomentsShare][image-long-click] arg="
                                                    + i + " null");
                                        }
                                    }
                                } catch (Throwable probeError) {
                                    info("[ChatMomentsShare][image-long-click] probe skipped="
                                            + probeError.getClass().getSimpleName());
                                }
                                return chain.proceed();
                            });
                    hooked++;
                    info("[ChatMomentsShare][image-long-click] hooked " + signature);
                } catch (Throwable hookError) {
                    info("[ChatMomentsShare][image-long-click] candidate skipped="
                            + hookError.getClass().getSimpleName());
                }
            }
        } catch (Throwable error) {
            info("[ChatMomentsShare][image-long-click] unavailable="
                    + error.getClass().getSimpleName());
        }
        info("[ChatMomentsShare][image-long-click] hooks=" + hooked);
    }

    /** Probe the f9 -> a9 image attachment model conversion without invoking extra methods. */
    private void installImageAttachmentModelProbe(ClassLoader loader) {
        int hooked = 0;
        try {
            Class<?> handler = Class.forName("gp5.i7", false, loader);
            for (Method candidate : handler.getDeclaredMethods()) {
                Class<?>[] params = candidate.getParameterTypes();
                if (!"k".equals(candidate.getName()) || Modifier.isStatic(candidate.getModifiers())
                        || params.length != 4
                        || !"com.tencent.mm.storage.f9".equals(params[0].getName())
                        || !"com.tencent.mm.storage.a9".equals(candidate.getReturnType().getName())) {
                    continue;
                }
                try {
                    candidate.setAccessible(true);
                    final String signature = candidate.toGenericString();
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.image-attachment-model." + hooked)
                            .intercept(chain -> {
                                Object record = chain.getArg(0);
                                Object result = chain.proceed();
                                try {
                                    ChatMomentsShare.logImageMessageRecord(
                                            record, "handler-k-input");
                                    ChatMomentsShare.logImageAttachmentModel(
                                            result, "handler-k-result");
                                } catch (Throwable probeError) {
                                    info("[ChatMomentsShare][image-attachment-model] probe skipped="
                                            + probeError.getClass().getSimpleName());
                                }
                                return result;
                            });
                    hooked++;
                    info("[ChatMomentsShare][image-attachment-model] hooked " + signature);
                } catch (Throwable hookError) {
                    info("[ChatMomentsShare][image-attachment-model] candidate skipped="
                            + hookError.getClass().getSimpleName());
                }
            }
        } catch (Throwable error) {
            info("[ChatMomentsShare][image-attachment-model] unavailable="
                    + error.getClass().getSimpleName());
        }
        info("[ChatMomentsShare][image-attachment-model] hooks=" + hooked);
    }

    private void installImageMessageRecordProbe(ClassLoader loader) {
        int hooked = 0;
        try {
            Class<?> rowHandler = Class.forName("gp5.l7", false, loader);
            for (Method candidate : rowHandler.getDeclaredMethods()) {
                Class<?>[] params = candidate.getParameterTypes();
                if (Modifier.isStatic(candidate.getModifiers()) || params.length < 2
                        || !"com.tencent.mm.storage.f9".equals(params[0].getName())) continue;
                boolean hasView = false;
                for (Class<?> param : params) {
                    if (View.class.isAssignableFrom(param)) { hasView = true; break; }
                }
                if (!hasView) continue;
                try {
                    candidate.setAccessible(true);
                    final String signature = candidate.toGenericString();
                    hook(candidate)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("wechatplus.chatmoments.image-message-record." + hooked)
                            .intercept(chain -> {
                                try {
                                    Object[] args = new Object[params.length];
                                    for (int i = 0; i < params.length; i++) args[i] = chain.getArg(i);
                                    ChatMomentsShare.logImageMessageRecord(args[0],
                                            candidate.getName());
                                } catch (Throwable probeError) {
                                    info("[ChatMomentsShare][image-message-record] probe skipped="
                                            + probeError.getClass().getSimpleName());
                                }
                                return chain.proceed();
                            });
                    hooked++;
                    info("[ChatMomentsShare][image-message-record] hooked " + signature);
                } catch (Throwable hookError) {
                    info("[ChatMomentsShare][image-message-record] candidate skipped="
                            + candidate.getName() + " "
                            + hookError.getClass().getSimpleName());
                }
            }
        } catch (Throwable error) {
            info("[ChatMomentsShare][image-message-record] unavailable="
                    + error.getClass().getSimpleName());
        }
        info("[ChatMomentsShare][image-message-record] hooks=" + hooked);
    }

    private void installImageMvvmTouchProbe(ClassLoader loader) {
        try {
            Class<?> imageViewClass = Class.forName(
                    "com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingImgMvvmView",
                    false, loader);
            Method dispatch = imageViewClass.getMethod("dispatchTouchEvent", MotionEvent.class);
            hook(dispatch)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("wechatplus.chatmoments.image-view.touch")
                    .intercept(chain -> {
                        Object receiver = chain.getThisObject();
                        Object event = chain.getArg(0);
                        if (receiver instanceof View && event instanceof MotionEvent
                                && Looper.myLooper() == Looper.getMainLooper()) {
                            int action = ((MotionEvent) event).getActionMasked();
                            if (action == MotionEvent.ACTION_DOWN
                                    || action == MotionEvent.ACTION_UP
                                    || action == MotionEvent.ACTION_CANCEL) {
                                ChatMomentsShare.logImageViewInteraction(
                                        (View) receiver, "touch-" + action);
                            }
                        }
                        return chain.proceed();
                    });
            info("[ChatMomentsShare][image-view-touch] installed class="
                    + imageViewClass.getName());
        } catch (Throwable error) {
            info("[ChatMomentsShare][image-view-touch] unavailable="
                    + error.getClass().getSimpleName());
        }
    }

    private void installMvvmSetViewModelProbe(ClassLoader loader) {
        if (!mvvmSetViewModelProbeInstalled.compareAndSet(false, true)) return;
        int hooked = 0;
        try {
            Class<?> mvvmClass = Class.forName("com.tencent.mm.mvvm.MvvmView", false, loader);
            for (Class<?> current = mvvmClass; current != null && current != Object.class;
                    current = current.getSuperclass()) {
                for (Method candidate : current.getDeclaredMethods()) {
                    if (!"setViewModel".equals(candidate.getName())
                            || candidate.getParameterCount() != 1
                            || Modifier.isStatic(candidate.getModifiers())) continue;
                    try {
                        candidate.setAccessible(true);
                        final String signature = candidate.toGenericString();
                        hook(candidate)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .setId("wechatplus.chatmoments.mvvm.setViewModel."
                                        + hooked)
                                .intercept(chain -> {
                                    Object receiver = chain.getThisObject();
                                    Object model = chain.getArg(0);
                                    String receiverName = receiver == null ? "null"
                                            : receiver.getClass().getName();
                                    String modelName = model == null ? "null"
                                            : model.getClass().getName();
                                    String caller = "unknown";
                                    try {
                                        for (StackTraceElement frame
                                                : new Throwable().getStackTrace()) {
                                            String className = frame.getClassName();
                                            if (className.startsWith("com.tencent.mm.")
                                                    && !className.equals(
                                                            WeChatAntiRecall.class.getName())) {
                                                caller = className + "#" + frame.getMethodName();
                                                break;
                                            }
                                        }
                                    } catch (Throwable ignored) { }
                                    ChatMomentsShare.logImageViewModelState(receiver, "before");
                                    Object result = chain.proceed();
                                    info("[ChatMomentsShare][mvvm-setViewModel] signature="
                                            + signature + " receiver=" + receiverName
                                            + " model=" + modelName + " caller=" + caller);
                                    ChatMomentsShare.logImageViewModelState(receiver, "after");
                                    return result;
                                });
                        hooked++;
                        info("[ChatMomentsShare][mvvm-setViewModel] hooked signature="
                                + signature);
                    } catch (Throwable hookError) {
                        info("[ChatMomentsShare][mvvm-setViewModel] candidate skipped="
                                + candidate.getName() + "/" + candidate.getParameterCount()
                                + " error=" + hookError.getClass().getSimpleName());
                    }
                }
            }
        } catch (Throwable error) {
            info("[ChatMomentsShare][mvvm-setViewModel] hook unavailable="
                    + error.getClass().getSimpleName());
            mvvmSetViewModelProbeInstalled.set(false);
        }
        info("[ChatMomentsShare][mvvm-setViewModel] installed hooks=" + hooked);
        if (hooked == 0) mvvmSetViewModelProbeInstalled.set(false);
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
