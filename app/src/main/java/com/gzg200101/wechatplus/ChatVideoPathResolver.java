package com.gzg200101.wechatplus;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.text.TextUtils;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;

/**
 * Minimal Java adaptation of WCX's WeChatVideoApi.resolvePathToken().
 *
 * Uses the native C2C video path feature and WeChat's service container, then
 * materializes the VFS path into the module cache for the Moments editor.
 */
final class ChatVideoPathResolver {
    static final class ResolvedVideo {
        final String path;
        final String thumbPath;
        ResolvedVideo(String path, String thumbPath) {
            this.path = path;
            this.thumbPath = thumbPath;
        }
    }

    private static volatile Method videoPathMethod;
    private static volatile Method serviceGetterMethod;
    private static volatile Method ownerGetterMethod;
    private static volatile ClassLoader resolvedFor;

    static {
        System.loadLibrary("dexkit");
    }

    private ChatVideoPathResolver() {}

    static ResolvedVideo resolve(Context context, ClassLoader loader, Object nativeMessage) {
        if (context == null || loader == null || nativeMessage == null) return null;
        try {
            String imgPath = readStringMember(nativeMessage, "getImgPath", "field_imgPath", "imgPath");
            String content = readStringMember(nativeMessage, "getContent", "field_content", "content");
            String token = readVideoPathToken(nativeMessage);
            ChatMomentsShare.resolverDiagnostic("[video-resolver] token imgPathLen="
                    + (imgPath == null ? 0 : imgPath.length())
                    + " contentLen=" + (content == null ? 0 : content.length())
                    + " tokenLen=" + (token == null ? 0 : token.length()));
            if (TextUtils.isEmpty(token)) {
                ChatMomentsShare.resolverDiagnostic("[video-resolver] stop: no path token in native message");
                return null;
            }
            File direct = new File(token);
            String localPath = direct.isFile() && direct.length() > 0L
                    ? direct.getAbsolutePath() : resolveNativePath(context, loader, token);
            if (TextUtils.isEmpty(localPath)) {
                ChatMomentsShare.resolverDiagnostic("[video-resolver] stop: native path resolution returned empty");
                return null;
            }
            File video = new File(localPath);
            if (!video.isFile() || video.length() <= 0L) {
                ChatMomentsShare.resolverDiagnostic("[video-resolver] stop: resolved file missing or empty");
                return null;
            }
            ChatMomentsShare.resolverDiagnostic("[video-resolver] video file ready bytes=" + video.length());
            String thumb = createThumbnail(context, video);
            if (TextUtils.isEmpty(thumb)) {
                ChatMomentsShare.resolverDiagnostic("[video-resolver] stop: thumbnail generation failed");
                return null;
            }
            return new ResolvedVideo(video.getAbsolutePath(), thumb);
        } catch (Throwable error) {
            ChatMomentsShare.resolverDiagnostic("[video-resolver] resolve exception="
                    + error.getClass().getSimpleName());
            return null;
        }
    }

    private static String readVideoPathToken(Object message) {
        String value = readStringMember(message, "getImgPath", "field_imgPath", "imgPath");
        if (!TextUtils.isEmpty(value)) return value.trim();
        String content = readStringMember(message, "getContent", "field_content", "content");
        String token = xmlValue(content, "imgpath");
        if (!TextUtils.isEmpty(token)) return token;
        // Some builds keep the CDN file token in videomsg's md5 attribute.
        token = xmlValue(content, "newmd5");
        if (!TextUtils.isEmpty(token)) return token;
        return xmlValue(content, "md5");
    }

    private static String readStringMember(Object source, String getter, String... fields) {
        if (source == null) return "";
        Class<?> current = source.getClass();
        while (current != null && current != Object.class) {
            try {
                Method method = current.getDeclaredMethod(getter);
                method.setAccessible(true);
                Object value = method.invoke(source);
                if (value instanceof String && !TextUtils.isEmpty((String) value)) {
                    return (String) value;
                }
            } catch (Throwable ignored) { }
            for (String name : fields) {
                try {
                    Field field = current.getDeclaredField(name);
                    if (Modifier.isStatic(field.getModifiers()) || field.getType() != String.class) continue;
                    field.setAccessible(true);
                    Object value = field.get(source);
                    if (value instanceof String && !TextUtils.isEmpty((String) value)) {
                        return (String) value;
                    }
                } catch (Throwable ignored) { }
            }
            current = current.getSuperclass();
        }
        return "";
    }

    private static String xmlValue(String xml, String name) {
        if (TextUtils.isEmpty(xml) || TextUtils.isEmpty(name)) return "";
        try {
            java.util.regex.Matcher attr = java.util.regex.Pattern
                    .compile("(?i)" + name + "\\s*=\\s*[\"']([^\"']+)[\"']")
                    .matcher(xml);
            if (attr.find()) return attr.group(1).trim();
            java.util.regex.Matcher tag = java.util.regex.Pattern
                    .compile("(?is)<" + name + ">\\s*([^<]+)\\s*</" + name + ">")
                    .matcher(xml);
            return tag.find() ? tag.group(1).trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolveNativePath(Context context, ClassLoader loader, String token) {
        ensureMethods(context, loader);
        Method pathMethod = videoPathMethod;
        ChatMomentsShare.resolverDiagnostic("[video-resolver] locator pathMethod="
                + (pathMethod == null ? "null" : pathMethod.getDeclaringClass().getName()
                + "#" + pathMethod.getName())
                + " static=" + (pathMethod != null && Modifier.isStatic(pathMethod.getModifiers()))
                + " ownerGetter=" + (ownerGetterMethod == null ? "null" : ownerGetterMethod.getName())
                + " serviceGetter=" + (serviceGetterMethod == null ? "null" : serviceGetterMethod.getName()));
        if (pathMethod == null) return "";
        try {
            Object receiver = null;
            if (!Modifier.isStatic(pathMethod.getModifiers())) {
                receiver = serviceInstance(pathMethod.getDeclaringClass());
                if (receiver == null) {
                    ChatMomentsShare.resolverDiagnostic("[video-resolver] stop: service receiver unavailable");
                    return "";
                }
            }
            Object result = pathMethod.invoke(receiver, token);
            if (!(result instanceof String) || TextUtils.isEmpty((String) result)) {
                ChatMomentsShare.resolverDiagnostic("[video-resolver] path method returned empty/non-string");
                return "";
            }
            String resolved = (String) result;
            ChatMomentsShare.resolverDiagnostic("[video-resolver] path method returned len=" + resolved.length()
                    + " directFile=" + new File(resolved).isFile());
            return materialize(context, pathMethod.getDeclaringClass().getClassLoader(), resolved, token);
        } catch (Throwable error) {
            ChatMomentsShare.resolverDiagnostic("[video-resolver] path method exception="
                    + error.getClass().getSimpleName());
            return "";
        }
    }

    private static synchronized void ensureMethods(Context context, ClassLoader loader) {
        if (resolvedFor == loader && videoPathMethod != null) return;
        Method path = null;
        Method serviceGetter = null;
        Method ownerGetter = null;
        DexKitBridge bridge = null;
        try {
            bridge = DexKitBridge.create(context.getApplicationInfo().sourceDir);
            path = findVideoPathMethod(bridge, loader,
                    Arrays.asList("MicroMsg.C2CVideoPathFeatureService",
                            "success restore file, from ", ".mp4"));
            if (path == null) {
                // WCX's 8.0.80 fallback: the old feature-service log moved, but
                // the restored-file marker remains a stable method anchor.
                path = findVideoPathMethod(bridge, loader,
                        Arrays.asList("success restore file, from ", ".mp4"));
            }
            if (path != null && !Modifier.isStatic(path.getModifiers())) {
                FindMethod getterQuery = new FindMethod();
                MethodMatcher getterMatcher = new MethodMatcher();
                getterMatcher.paramCount(0);
                getterMatcher.returnType(path.getDeclaringClass().getName());
                getterQuery.matcher(getterMatcher);
                for (MethodData data : bridge.findMethod(getterQuery)) {
                    try {
                        Method candidate = data.getMethodInstance(loader);
                        if (Modifier.isStatic(candidate.getModifiers())
                                && candidate.getParameterTypes().length == 0
                                && path.getDeclaringClass().isAssignableFrom(candidate.getReturnType())) {
                            ownerGetter = candidate;
                            ownerGetter.setAccessible(true);
                            break;
                        }
                    } catch (Throwable ignored) { }
                }
            }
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
        } catch (Throwable ignored) {
            // Fail closed: an unavailable locator must not affect WeChat.
        } finally {
            if (bridge != null) {
                try { bridge.close(); } catch (Throwable ignored) { }
            }
        }
        videoPathMethod = path;
        ownerGetterMethod = ownerGetter;
        serviceGetterMethod = serviceGetter;
        resolvedFor = loader;
        ChatMomentsShare.resolverDiagnostic("[video-resolver] dex discovery path="
                + (path == null ? "null" : path.getDeclaringClass().getName() + "#" + path.getName())
                + " ownerGetter=" + (ownerGetter == null ? "null" : ownerGetter.getName())
                + " serviceGetter=" + (serviceGetter == null ? "null" : serviceGetter.getName()));
    }

    private static Method findVideoPathMethod(DexKitBridge bridge, ClassLoader loader,
                                               java.util.List<String> anchors) {
        try {
            FindMethod query = new FindMethod();
            MethodMatcher matcher = new MethodMatcher();
            matcher.usingStrings(anchors);
            query.matcher(matcher);
            for (MethodData data : bridge.findMethod(query)) {
                try {
                    Method method = data.getMethodInstance(loader);
                    Class<?>[] params = method.getParameterTypes();
                    if (method.getReturnType() == String.class
                            && params.length == 1 && params[0] == String.class) {
                        method.setAccessible(true);
                        return method;
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static Object serviceInstance(Class<?> owner) {
        Method getter = serviceGetterMethod;
        if (getter != null) {
            Object service = serviceInstanceByClass(getter, owner, owner,
                    new java.util.HashSet<Class<?>>());
            if (service != null) return service;
        }
        Method fallback = ownerGetterMethod;
        if (fallback != null) {
            try {
                Object service = fallback.invoke(null);
                if (owner.isInstance(service)) return service;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    // Port of WCX WeChatInternalServices: service containers may register the
    // implementation under an interface or superclass, not the obfuscated
    // concrete owner class returned by DexKit.
    private static Object serviceInstanceByClass(Method getter, Class<?> owner,
                                                  Class<?> candidate,
                                                  java.util.Set<Class<?>> visited) {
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
            if (!Modifier.isStatic(getter.getModifiers())
                    || getter.getParameterTypes().length != 1
                    || getter.getParameterTypes()[0] != Class.class) return null;
            Object value = getter.invoke(null, serviceClass);
            return owner.isInstance(value) ? value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String materialize(Context context, ClassLoader loader, String path, String token) {
        if (TextUtils.isEmpty(path)) return "";
        File direct = new File(path);
        if (direct.isFile() && direct.length() > 0L) return direct.getAbsolutePath();
        InputStream input = openVfsInputStream(context, loader, path);
        if (input == null) {
            ChatMomentsShare.resolverDiagnostic("[video-resolver] VFS InputStream unavailable");
            return "";
        }
        File dir = new File(context.getCacheDir(), "wechatplus_chat_videos");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            try { input.close(); } catch (Throwable ignored) { }
            return "";
        }
        File target = new File(dir, "video_" + Integer.toHexString(token.hashCode()) + ".mp4");
        try (InputStream stream = input;
             FileOutputStream output = new FileOutputStream(target, false)) {
            byte[] buffer = new byte[16384];
            int count;
            while ((count = stream.read(buffer)) > 0) output.write(buffer, 0, count);
        } catch (Throwable ignored) {
            if (target.exists()) target.delete();
            return "";
        }
        ChatMomentsShare.resolverDiagnostic("[video-resolver] VFS copy bytes="
                + (target.isFile() ? target.length() : 0L));
        return target.isFile() && target.length() > 0L ? target.getAbsolutePath() : "";
    }

    /**
     * Direct Java port of WCX WeChatVideoApi.openVfsInputStream().
     *
     * Important: WCX does NOT filter E/F by static modifier or declared
     * return type before invoking. KavaReflector.findMethod first checks
     * declared methods, then public inherited methods; invoke() makes the
     * method accessible and attempts invocation. Only the actual result
     * decides whether it is an InputStream.
     */
    private static InputStream openVfsInputStream(Context context, ClassLoader loader, String path) {
        if (loader == null || TextUtils.isEmpty(path)) return null;
        for (String className : new String[]{"com.tencent.mm.vfs.w6", "com.tencent.mm.vfs.p6"}) {
            Class<?> clazz = null;
            try {
                clazz = Class.forName(className, false, loader);
            } catch (Throwable ignored) {
                continue;
            }
            if (clazz == null) continue;

            // Exact WCX order: E(String), F(String), then all declared
            // static methods returning InputStream with one String argument.
            for (String methodName : new String[]{"E", "F"}) {
                Method method = findVfsMethod(clazz, methodName, String.class);
                if (method == null) continue;
                try {
                    method.setAccessible(true);
                    Object value = method.invoke(null, path);
                    if (value instanceof InputStream) {
                        ChatMomentsShare.resolverDiagnostic("[video-resolver] WCX VFS "
                                + className + "#" + methodName + " opened InputStream");
                        return (InputStream) value;
                    }
                } catch (Throwable error) {
                    ChatMomentsShare.resolverDiagnostic("[video-resolver] WCX VFS "
                            + className + "#" + methodName + " invoke failed="
                            + error.getClass().getSimpleName());
                }
            }

            for (Method method : clazz.getDeclaredMethods()) {
                if (!Modifier.isStatic(method.getModifiers())) continue;
                if (method.getReturnType() != InputStream.class) continue;
                Class<?>[] params = method.getParameterTypes();
                if (params.length != 1 || params[0] != String.class) continue;
                try {
                    method.setAccessible(true);
                    Object value = method.invoke(null, path);
                    if (value instanceof InputStream) {
                        ChatMomentsShare.resolverDiagnostic("[video-resolver] WCX VFS fallback "
                                + className + "#" + method.getName() + " opened InputStream");
                        return (InputStream) value;
                    }
                } catch (Throwable error) {
                    ChatMomentsShare.resolverDiagnostic("[video-resolver] WCX VFS fallback "
                            + className + "#" + method.getName() + " failed="
                            + error.getClass().getSimpleName());
                }
            }
        }

        // The user's WeChat 8.0.80 build (3204) has the w6/p6 classes, but
        // unlike the WCX reference build their E/F(String) methods are not
        // exposed by ordinary reflection. Resolve the equivalent VFS factory
        // from DEX instead of assuming the obfuscated owner class is identical.
        DexKitBridge bridge = null;
        try {
            bridge = DexKitBridge.create(context.getApplicationInfo().sourceDir);
            for (String methodName : new String[]{"E", "F"}) {
                FindMethod query = new FindMethod();
                MethodMatcher matcher = new MethodMatcher();
                matcher.name(methodName);
                matcher.paramTypes(String.class);
                query.matcher(matcher);
                for (MethodData data : bridge.findMethod(query)) {
                    try {
                        Method method = data.getMethodInstance(loader);
                        if (!Modifier.isStatic(method.getModifiers())
                                || method.getParameterTypes().length != 1
                                || method.getParameterTypes()[0] != String.class) continue;
                        method.setAccessible(true);
                        Object value = method.invoke(null, path);
                        if (value instanceof InputStream) {
                            ChatMomentsShare.resolverDiagnostic("[video-resolver] WCX VFS DexKit "
                                    + method.getDeclaringClass().getName() + "#" + methodName
                                    + " opened InputStream");
                            return (InputStream) value;
                        }
                    } catch (Throwable ignored) { }
                }
            }

            FindMethod query = new FindMethod();
            MethodMatcher matcher = new MethodMatcher();
            matcher.paramTypes(String.class);
            matcher.returnType(InputStream.class.getName());
            query.matcher(matcher);
            int candidates = 0;
            for (MethodData data : bridge.findMethod(query)) {
                try {
                    Method method = data.getMethodInstance(loader);
                    if (!Modifier.isStatic(method.getModifiers())
                            || method.getParameterTypes().length != 1
                            || method.getParameterTypes()[0] != String.class) continue;
                    String owner = method.getDeclaringClass().getName();
                    if (!owner.toLowerCase(java.util.Locale.ROOT).contains("vfs")) continue;
                    candidates++;
                    method.setAccessible(true);
                    Object value = method.invoke(null, path);
                    if (value instanceof InputStream) {
                        ChatMomentsShare.resolverDiagnostic("[video-resolver] WCX VFS DexKit signature "
                                + owner + "#" + method.getName() + " opened InputStream");
                        return (InputStream) value;
                    }
                } catch (Throwable ignored) { }
            }
            ChatMomentsShare.resolverDiagnostic("[video-resolver] WCX VFS DexKit signature candidates="
                    + candidates);
        } catch (Throwable error) {
            ChatMomentsShare.resolverDiagnostic("[video-resolver] WCX VFS DexKit failed="
                    + error.getClass().getSimpleName());
        } finally {
            if (bridge != null) try { bridge.close(); } catch (Throwable ignored) { }
        }
        return null;
    }

    private static Method findVfsMethod(Class<?> type, String name, Class<?> parameter) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredMethod(name, parameter);
            } catch (Throwable ignored) {
                current = current.getSuperclass();
            }
        }
        try {
            return type.getMethod(name, parameter);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void dumpVfsSignatures(ClassLoader loader, String className) {
        try {
            Class<?> type = Class.forName(className, false, loader);
            StringBuilder out = new StringBuilder("[video-resolver] VFS signatures ")
                    .append(className).append(" super=")
                    .append(type.getSuperclass() == null ? "null" : type.getSuperclass().getName())
                    .append(" interfaces=");
            for (Class<?> itf : type.getInterfaces()) out.append(itf.getName()).append(',');
            int shown = 0;
            for (Method method : type.getDeclaredMethods()) {
                Class<?>[] params = method.getParameterTypes();
                boolean relevant = method.getReturnType() == InputStream.class;
                for (Class<?> param : params) {
                    if (param == String.class || InputStream.class.isAssignableFrom(param)
                            || param.getName().contains("VFS") || param.getName().contains("FileSystem")) {
                        relevant = true;
                    }
                }
                if (!relevant || shown >= 35) continue;
                out.append(" | ").append(Modifier.isStatic(method.getModifiers()) ? "static " : "")
                        .append(method.getName()).append('(');
                for (int i = 0; i < params.length; i++) {
                    if (i > 0) out.append(',');
                    out.append(params[i].getSimpleName());
                }
                out.append("):").append(method.getReturnType().getSimpleName());
                shown++;
            }
            out.append(" [shown=").append(shown).append(']');
            ChatMomentsShare.resolverDiagnostic(out.toString());
        } catch (Throwable error) {
            ChatMomentsShare.resolverDiagnostic("[video-resolver] VFS signatures "
                    + className + " unavailable=" + error.getClass().getSimpleName());
        }
    }

    private static String createThumbnail(Context context, File video) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap bitmap = null;
        FileOutputStream output = null;
        try {
            retriever.setDataSource(video.getAbsolutePath());
            bitmap = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (bitmap == null) return "";
            File dir = new File(context.getCacheDir(), "wechatplus_chat_videos");
            if (!dir.isDirectory() && !dir.mkdirs()) return "";
            File thumb = new File(dir, "thumb_" + Integer.toHexString(video.getAbsolutePath().hashCode()) + ".jpg");
            output = new FileOutputStream(thumb, false);
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) return "";
            output.flush();
            return thumb.isFile() && thumb.length() > 0L ? thumb.getAbsolutePath() : "";
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (output != null) try { output.close(); } catch (Throwable ignored) { }
            if (bitmap != null) bitmap.recycle();
            try { retriever.release(); } catch (Throwable ignored) { }
        }
    }
}
