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
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.IdentityHashMap;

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
        if (nativeMessage == null) return "";
        return resolve(context, loader, nativeMessage,
                readMessageContent(nativeMessage),
                readString(nativeMessage, "getImgPath", "field_imgPath", "imgPath"));
    }

    /**
     * WCX WeChatRetransmitPayloadFactory.resolveImagePath port:
     * try every native storage-message candidate, then direct imgPath values,
     * then resolve the image token through the image storage API; choose the
     * largest materialized file rather than trusting the first thumbnail.
     */
    static String resolve(Context context, ClassLoader loader, Object nativeMessage,
            String messageContent, String imagePath) {
        if (context == null || loader == null || nativeMessage == null) return "";
        try {
            ensureMethods(context, loader);
            LinkedHashSet<String> tokens = new LinkedHashSet<>();
            addToken(tokens, imagePath);
            addToken(tokens, xmlValue(messageContent, "imgpath", true));
            addToken(tokens, xmlValue(messageContent, "imgpath", false));

            LinkedHashSet<String> paths = new LinkedHashSet<>();
            for (Object candidate : nativeMessageCandidates(nativeMessage)) {
                String best = resolveBestAvailablePath(context, candidate);
                if (!TextUtils.isEmpty(best)) paths.add(best);
                addToken(tokens, readString(candidate, "getImgPath", "field_imgPath", "imgPath"));
            }

            for (String token : tokens) {
                File direct = new File(token);
                if (direct.isFile() && direct.length() > 0L) paths.add(direct.getAbsolutePath());
            }
            for (String token : tokens) {
                String resolved = resolvePathToken(context, loader, token);
                if (!TextUtils.isEmpty(resolved)) paths.add(resolved);
            }

            String largest = "";
            long largestBytes = -1L;
            for (String path : paths) {
                File file = new File(path);
                if (file.isFile() && file.length() > largestBytes) {
                    largest = file.getAbsolutePath();
                    largestBytes = file.length();
                }
            }
            return largest;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolveBestAvailablePath(Context context, Object nativeMessage) {
        Method best = bestPathMethod;
        if (nativeMessage == null || best == null
                || best.getParameterTypes().length != 1
                || !best.getParameterTypes()[0].isInstance(nativeMessage)) return "";
        try {
            Object storage = imageStorage(best.getDeclaringClass());
            if (storage == null) return "";
            Object value = best.invoke(storage, nativeMessage);
            return materialize(context, best.getDeclaringClass().getClassLoader(),
                    value instanceof String ? (String) value : "");
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolvePathToken(Context context, ClassLoader loader, String token) {
        Method method = tokenPathMethod;
        if (TextUtils.isEmpty(token) || method == null) return "";
        try {
            Object storage = imageStorage(method.getDeclaringClass());
            if (storage == null) return "";
            String best = "";
            for (boolean original : new boolean[]{true, false}) {
                Object value = method.invoke(storage, token, original);
                String readable = materialize(context, method.getDeclaringClass().getClassLoader(),
                        value instanceof String ? (String) value : "");
                if (!TextUtils.isEmpty(readable)
                        && (best.isEmpty()
                        || new File(readable).length() > new File(best).length())) {
                    best = readable;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void addToken(Set<String> tokens, String value) {
        if (value == null) return;
        String token = value.trim();
        if (!token.isEmpty()) tokens.add(token);
    }

    private static java.util.List<Object> nativeMessageCandidates(Object source) {
        java.util.ArrayList<Object> result = new java.util.ArrayList<>();
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        result.add(source);
        visited.add(source);
        long sourceId = messageId(source);
        for (Class<?> current = source.getClass(); current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (java.lang.reflect.Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(source);
                    if (value == null || !visited.add(value)) continue;
                    if (!value.getClass().getName().startsWith("com.tencent.mm.storage.")
                            && sourceId <= 0L) continue;
                    if (sourceId > 0L && messageId(value) != sourceId) continue;
                    result.add(value);
                } catch (Throwable ignored) { }
            }
        }
        return result;
    }

    private static long messageId(Object message) {
        if (message == null) return 0L;
        for (String name : new String[]{"getMsgId", "getMsgID", "getId"}) {
            try {
                Method method = message.getClass().getMethod(name);
                Object value = method.invoke(message);
                if (value instanceof Number && ((Number) value).longValue() > 0L)
                    return ((Number) value).longValue();
            } catch (Throwable ignored) { }
        }
        for (String name : new String[]{"field_msgId", "msgId", "msgID", "id"}) {
            Object value = readField(message, name);
            if (value instanceof Number && ((Number) value).longValue() > 0L)
                return ((Number) value).longValue();
        }
        return 0L;
    }

    private static String readMessageContent(Object source) {
        String value = readString(source, "getContent", "field_content", "content");
        if (!TextUtils.isEmpty(value)) return value;
        try {
            Method method = source.getClass().getMethod("j");
            Object result = method.invoke(source);
            if (result instanceof String) return (String) result;
        } catch (Throwable ignored) { }
        return "";
    }

    private static String readString(Object source, String getter, String field, String fallback) {
        if (source == null) return "";
        try {
            Method method = source.getClass().getMethod(getter);
            Object value = method.invoke(source);
            if (value != null) return String.valueOf(value);
        } catch (Throwable ignored) { }
        Object value = readField(source, field);
        if (value == null) value = readField(source, fallback);
        return value == null ? "" : String.valueOf(value);
    }

    private static Object readField(Object source, String name) {
        if (source == null || name == null) return null;
        for (Class<?> current = source.getClass(); current != null && current != Object.class;
                current = current.getSuperclass()) {
            try {
                java.lang.reflect.Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(source);
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static String xmlValue(String xml, String tag, boolean attribute) {
        if (TextUtils.isEmpty(xml)) return "";
        try {
            String escaped = java.util.regex.Pattern.quote(tag);
            java.util.regex.Pattern pattern = attribute
                    ? java.util.regex.Pattern.compile("(?i)" + escaped + "\\s*=\\s*[\\\"']([^\\\"']+)[\\\"']")
                    : java.util.regex.Pattern.compile("(?is)<" + escaped + ">\\s*([^<]+)\\s*</" + escaped + ">");
            java.util.regex.Matcher matcher = pattern.matcher(xml);
            return matcher.find() ? matcher.group(1).trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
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
