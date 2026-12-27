package com.gzg200101.wechatplus;

import android.content.Context;
import android.text.TextUtils;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;

/**
 * Minimal port of wcx's native image resolver:
 * [getBigPicPath] -> image storage -> VFS materialization.
 *
 * The resolver consumes the exact f9 model captured from the pressed chat row.
 * It deliberately does not perform the unreliable g9.k4(talker, msgId) lookup.
 */
final class ChatImagePathResolver {
    private static volatile Method bestPathMethod;
    private static volatile Method storageGetterMethod;
    private static volatile Method tokenPathMethod;
    private static volatile Method serviceGetterMethod;
    private static volatile ClassLoader resolvedFor;
    private static volatile boolean resolutionComplete;

    static {
        System.loadLibrary("dexkit");
    }

    private ChatImagePathResolver() {}

    static String resolve(Context context, ClassLoader loader, Object nativeMessage) {
        if (context == null || loader == null || nativeMessage == null) return "";
        try {
            ensureMethods(context, loader);
            Method best = bestPathMethod;
            if (best != null && best.getParameterTypes()[0].isInstance(nativeMessage)) {
                Object storage = imageStorage(best.getDeclaringClass());
                if (storage != null) {
                    Object value = best.invoke(storage, nativeMessage);
                    String readable = materialize(context, best.getDeclaringClass().getClassLoader(),
                            value instanceof String ? (String) value : "");
                    if (!TextUtils.isEmpty(readable)) return readable;
                }
            }

            String token = extractImagePathToken(nativeMessage);
            Method tokenMethod = tokenPathMethod;
            if (!TextUtils.isEmpty(token) && tokenMethod != null) {
                Object storage = imageStorage(tokenMethod.getDeclaringClass());
                if (storage != null) {
                    String bestReadable = "";
                    for (boolean original : new boolean[]{true, false}) {
                        Object value = tokenMethod.invoke(storage, token, original);
                        String readable = materialize(context,
                                tokenMethod.getDeclaringClass().getClassLoader(),
                                value instanceof String ? (String) value : "");
                        if (!TextUtils.isEmpty(readable)
                                && (bestReadable.isEmpty()
                                || new File(readable).length() > new File(bestReadable).length())) {
                            bestReadable = readable;
                        }
                    }
                    return bestReadable;
                }
            }
        } catch (Throwable ignored) {
            // Keep failures local to this optional feature; never affect WeChat.
        }
        return "";
    }

    private static synchronized void ensureMethods(Context context, ClassLoader loader) {
        if (resolvedFor == loader && resolutionComplete) return;
        Method best = null;
        Method getter = null;
        Method token = null;
        Method serviceGetter = null;
        DexKitBridge bridge = null;
        try {
            bridge = DexKitBridge.create(context.getApplicationInfo().sourceDir);

            FindMethod bestQuery = new FindMethod();
            MethodMatcher bestMatcher = new MethodMatcher();
            bestMatcher.usingStrings(Collections.singletonList("[getBigPicPath] msg is null."));
            bestQuery.matcher(bestMatcher);
            for (MethodData data : bridge.findMethod(bestQuery)) {
                try {
                    Method candidate = data.getMethodInstance(loader);
                    Class<?>[] params = candidate.getParameterTypes();
                    if (!Modifier.isStatic(candidate.getModifiers())
                            && candidate.getReturnType() == String.class
                            && params.length == 1
                            && params[0].getName().startsWith("com.tencent.mm.storage.")) {
                        best = candidate;
                        best.setAccessible(true);
                        break;
                    }
                } catch (Throwable ignored) { }
            }

            if (best != null) {
                FindMethod getterQuery = new FindMethod();
                MethodMatcher getterMatcher = new MethodMatcher();
                getterMatcher.paramCount(0);
                getterMatcher.returnType(best.getDeclaringClass().getName());
                getterQuery.matcher(getterMatcher);
                for (MethodData data : bridge.findMethod(getterQuery)) {
                    try {
                        Method candidate = data.getMethodInstance(loader);
                        if (Modifier.isStatic(candidate.getModifiers())
                                && candidate.getParameterTypes().length == 0
                                && candidate.getReturnType() == best.getDeclaringClass()) {
                            getter = candidate;
                            getter.setAccessible(true);
                            break;
                        }
                    } catch (Throwable ignored) { }
                }
            }

            // WCX WeChatInternalServices fallback: image storage may be registered
            // in the service container rather than exposed by a static getter.
            FindMethod serviceQuery = new FindMethod();
            MethodMatcher serviceMatcher = new MethodMatcher();
            serviceMatcher.usingStrings(Collections.singletonList("calling getService(...)"));
            serviceQuery.matcher(serviceMatcher);
            for (MethodData data : bridge.findMethod(serviceQuery)) {
                try {
                    Method candidate = data.getMethodInstance(loader);
                    Class<?>[] params = candidate.getParameterTypes();
                    if (Modifier.isStatic(candidate.getModifiers())
                            && params.length == 1 && params[0] == Class.class
                            && candidate.getReturnType() != void.class) {
                        serviceGetter = candidate;
                        serviceGetter.setAccessible(true);
                        break;
                    }
                } catch (Throwable ignored) { }
            }

            FindMethod tokenQuery = new FindMethod();
            MethodMatcher tokenMatcher = new MethodMatcher();
            tokenMatcher.usingStrings(Arrays.asList(
                    "THUMBNAIL://", "THUMBNAIL_DIRPATH://", "read img buf failed: "));
            tokenQuery.matcher(tokenMatcher);
            for (MethodData data : bridge.findMethod(tokenQuery)) {
                try {
                    Method candidate = data.getMethodInstance(loader);
                    Class<?>[] params = candidate.getParameterTypes();
                    if (!Modifier.isStatic(candidate.getModifiers())
                            && candidate.getReturnType() == String.class
                            && params.length == 2 && params[0] == String.class
                            && (params[1] == boolean.class || params[1] == Boolean.class)) {
                        token = candidate;
                        token.setAccessible(true);
                        break;
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) {
            // No DexKit scan result: leave media sharing unavailable, not broken.
        } finally {
            if (bridge != null) {
                try { bridge.close(); } catch (Throwable ignored) { }
            }
        }
        bestPathMethod = best;
        storageGetterMethod = getter;
        tokenPathMethod = token;
        serviceGetterMethod = serviceGetter;
        resolvedFor = loader;
        resolutionComplete = true;
    }

    private static Object imageStorage(Class<?> storageClass) {
        if (storageClass == null) return null;
        Method getter = storageGetterMethod;
        if (getter != null && Modifier.isStatic(getter.getModifiers())
                && getter.getParameterTypes().length == 0
                && getter.getReturnType() == storageClass) {
            try {
                Object storage = getter.invoke(null);
                if (storageClass.isInstance(storage)) return storage;
            } catch (Throwable ignored) { }
        }
        // Match WCX's WeChatInternalServices.getService(): try the concrete
        // storage class, then implemented interfaces and superclasses.
        Method serviceGetter = serviceGetterMethod;
        if (serviceGetter == null || !Modifier.isStatic(serviceGetter.getModifiers())
                || serviceGetter.getParameterTypes().length != 1
                || serviceGetter.getParameterTypes()[0] != Class.class) return null;
        return serviceInstanceByClass(serviceGetter, storageClass, storageClass,
                new java.util.HashSet<Class<?>>());
    }

    private static Object serviceInstanceByClass(Method getter, Class<?> owner,
            Class<?> candidate, java.util.Set<Class<?>> visited) {
        if (candidate == null || candidate == Object.class || !visited.add(candidate)) return null;
        Object direct = invokeServiceGetter(getter, candidate, owner);
        if (direct != null) return direct;
        for (Class<?> itf : candidate.getInterfaces()) {
            Object fromInterface = serviceInstanceByClass(getter, owner, itf, visited);
            if (fromInterface != null) return fromInterface;
        }
        return serviceInstanceByClass(getter, owner, candidate.getSuperclass(), visited);
    }

    private static Object invokeServiceGetter(Method getter, Class<?> serviceClass, Class<?> owner) {
        try {
            Object value = getter.invoke(null, serviceClass);
            return value != null && owner.isInstance(value) ? value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String extractImagePathToken(Object message) {
        try {
            Method content = message.getClass().getMethod("j");
            Object raw = content.invoke(message);
            if (!(raw instanceof String)) return "";
            String xml = (String) raw;
            java.util.regex.Matcher attr = java.util.regex.Pattern
                    .compile("(?i)imgpath\\s*=\\s*[\"']([^\"']+)[\"']")
                    .matcher(xml);
            if (attr.find()) return attr.group(1);
            java.util.regex.Matcher tag = java.util.regex.Pattern
                    .compile("(?is)<imgpath>\\s*([^<]+)\\s*</imgpath>")
                    .matcher(xml);
            return tag.find() ? tag.group(1).trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String materialize(Context context, ClassLoader loader, String path) {
        if (TextUtils.isEmpty(path)) return "";
        File direct = new File(path);
        if (direct.isFile() && direct.length() > 0L) return direct.getAbsolutePath();
        InputStream input = openVfsInputStream(loader, path);
        if (input == null) return "";
        File dir = new File(context.getCacheDir(), "wechatplus_chat_images");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            try { input.close(); } catch (Throwable ignored) { }
            return "";
        }
        File target = new File(dir, "image_" + Integer.toHexString(path.hashCode()) + ".jpg");
        try (InputStream stream = input;
             FileOutputStream output = new FileOutputStream(target, false)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) > 0) output.write(buffer, 0, count);
        } catch (Throwable ignored) {
            if (target.exists()) target.delete();
            return "";
        }
        return target.isFile() && target.length() > 0L ? target.getAbsolutePath() : "";
    }

    private static InputStream openVfsInputStream(ClassLoader loader, String path) {
        if (loader == null || TextUtils.isEmpty(path)) return null;
        for (String name : new String[]{"com.tencent.mm.vfs.w6", "com.tencent.mm.vfs.p6"}) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                // Match WCX's resolver order: invoke E(String), then F(String),
                // and trust the runtime result instead of pre-filtering the
                // obfuscated method by modifiers or declared return type.
                for (String methodName : new String[]{"E", "F"}) {
                    Method method = findVfsMethod(type, methodName);
                    if (method == null) continue;
                    try {
                        method.setAccessible(true);
                        Object value = method.invoke(null, path);
                        if (value instanceof InputStream) return (InputStream) value;
                    } catch (Throwable ignored) { }
                }
                for (Class<?> current = type; current != null && current != Object.class;
                        current = current.getSuperclass()) {
                    for (Method method : current.getDeclaredMethods()) {
                        if (!Modifier.isStatic(method.getModifiers())
                                || method.getReturnType() != InputStream.class) continue;
                        Class<?>[] params = method.getParameterTypes();
                        if (params.length != 1 || params[0] != String.class) continue;
                        try {
                            method.setAccessible(true);
                            Object value = method.invoke(null, path);
                            if (value instanceof InputStream) return (InputStream) value;
                        } catch (Throwable ignored) { }
                    }
                }
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static Method findVfsMethod(Class<?> type, String name) {
        for (Class<?> current = type; current != null && current != Object.class;
                current = current.getSuperclass()) {
            try {
                return current.getDeclaredMethod(name, String.class);
            } catch (NoSuchMethodException ignored) { }
        }
        try {
            return type.getMethod(name, String.class);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }
}
