package com.gzg200101.wechatplus;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;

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
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * WCX-inspired resolver for reposting an existing Moments image/video.
 * Resolve the original protobuf media object, use WeChat's own download
 * services when needed, and materialize VFS-backed files before opening SnsUploadUI.
 */
final class SnsMomentsMediaResolver {
    private static final String UPLOAD_UI = "com.tencent.mm.plugin.sns.ui.SnsUploadUI";
    private static final long MAX_IMAGE_BYTES = 40L * 1024L * 1024L;
    private static final long MAX_VIDEO_BYTES = 512L * 1024L * 1024L;
    private static final long IMAGE_WAIT_MS = 60000L;
    private static final long VIDEO_WAIT_MS = 90000L;

    private SnsMomentsMediaResolver() {}

    static Intent prepareIntent(Context context, ClassLoader loader, Object timeline)
            throws Exception {
        if (context == null || loader == null || timeline == null) {
            throw new IllegalStateException("朋友圈原始内容不可用");
        }
        Object content = readField(timeline, "ContentObj");
        int type = number(readField(content, "e"));
        String text = string(readField(timeline, "ContentDesc"));
        String snsId = string(readField(timeline, "Id"));
        List<Object> media = mediaItems(content);
        if (media.isEmpty()) throw new IllegalStateException("未找到朋友圈媒体对象");

        DexKitBridge bridge = null;
        try {
            bridge = DexKitBridge.create(context.getApplicationInfo().sourceDir);
            Intent intent = new Intent();
            intent.setClassName(context.getPackageName(), UPLOAD_UI);
            intent.putExtra("Kdescription", text);

            if (type == 1) {
                if (media.size() > 9) throw new IllegalStateException("朋友圈最多支持 9 张图片");
                ArrayList<String> paths = new ArrayList<>();
                for (int i = 0; i < media.size(); i++) {
                    String path = resolveImage(context, loader, bridge, media.get(i), i);
                    if (path == null) throw new IllegalStateException("第" + (i + 1) + "张图片无法读取");
                    paths.add(path);
                }
                intent.putStringArrayListExtra("sns_kemdia_path_list", paths);
                intent.putExtra("KSnsPostManu", true);
                intent.putExtra("Ksnsupload_type", 0);
            } else if (type == 15) {
                Object item = media.get(0);
                String id = string(readField(item, "d"));
                if (id.isEmpty()) id = Integer.toHexString(System.identityHashCode(item));
                String video = resolveVideo(context, loader, bridge, snsId, id, item);
                if (video == null) throw new IllegalStateException("朋友圈视频尚未下载完成或无法读取");
                String thumb = resolveVideoThumb(context, loader, bridge, item, video, id);
                intent.putExtra("Ksnsupload_type", 14);
                intent.putExtra("KSightPath", video);
                intent.putExtra("KSightThumbPath", thumb == null ? video : thumb);
            } else {
                throw new IllegalStateException("暂不支持该朋友圈媒体类型：" + type);
            }
            return intent;
        } finally {
            if (bridge != null) {
                try { bridge.close(); } catch (Throwable ignored) { }
            }
        }
    }

    private static String resolveImage(Context context, ClassLoader loader, DexKitBridge bridge,
            Object media, int index) throws Exception {
        String id = string(readField(media, "d"));
        if (id.isEmpty()) id = Integer.toHexString(System.identityHashCode(media));
        Method root = locate(bridge, loader,
                new String[]{"getAccSnsPath", "com.tencent.mm.plugin.sns.model.SnsCore"},
                m -> isStaticString(m) && m.getParameterTypes().length == 0);
        Method directory = locate(bridge, loader,
                new String[]{"getMediaFilePath", "com.tencent.mm.plugin.sns.model.SnsPathHelper"},
                m -> isStaticString(m) && hasParams(m, String.class, String.class));
        Method bigName = locate(bridge, loader,
                new String[]{"getSnsBigName", "snsb_"},
                m -> isStaticString(m) && m.getParameterTypes().length == 1
                        && !m.getParameterTypes()[0].isPrimitive()
                        && m.getParameterTypes()[0].isInstance(media));
        if (root == null || directory == null || bigName == null) {
            throw new IllegalStateException("微信朋友圈图片定位方法未找到");
        }
        String path = imageSourcePath(root, directory, bigName, media, id);
        String local = materialize(context, loader, path, "image_" + id + "_" + index,
                "jpg", MAX_IMAGE_BYTES);
        if (isUsableImage(local)) return local;

        triggerImageDownload(loader, bridge, media);
        long deadline = System.currentTimeMillis() + IMAGE_WAIT_MS;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(500L);
            path = imageSourcePath(root, directory, bigName, media, id);
            local = materialize(context, loader, path, "image_" + id + "_" + index,
                    "jpg", MAX_IMAGE_BYTES);
            if (isUsableImage(local)) return local;
        }
        return null;
    }

    private static String imageSourcePath(Method root, Method directory, Method bigName,
            Object media, String id) {
        try {
            String rootPath = (String) root.invoke(null);
            String dir = (String) directory.invoke(null, rootPath, id);
            String name = (String) bigName.invoke(null, media);
            if (rootPath == null || dir == null || name == null) return null;
            return dir + name;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String resolveVideo(Context context, ClassLoader loader, DexKitBridge bridge,
            String snsId, String id, Object media) throws Exception {
        Method videoPath = locate(bridge, loader,
                new String[]{"MicroMsg.SnsVideoLogic", "getSnsVideoPath",
                        "com.tencent.mm.plugin.sns.model.SnsVideoLogic"},
                m -> isStaticString(m) && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0].isInstance(media));
        Method fullPath = locate(bridge, loader,
                new String[]{"getSnsVideoFullPath", "getSnsVideoFullPath have flag %s, %s >>"},
                m -> isStaticString(m) && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[0] == String.class
                        && m.getParameterTypes()[1].isInstance(media));
        String path = invokeString(videoPath, media);
        String local = materialize(context, loader, path, "video_" + id, "mp4", MAX_VIDEO_BYTES);
        if (isUsableVideo(local)) return local;
        path = invokeString(fullPath, snsId, media);
        local = materialize(context, loader, path, "video_" + id, "mp4", MAX_VIDEO_BYTES);
        if (isUsableVideo(local)) return local;

        triggerVideoDownload(loader, bridge, snsId, id, media);
        long deadline = System.currentTimeMillis() + VIDEO_WAIT_MS;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(500L);
            path = invokeString(videoPath, media);
            local = materialize(context, loader, path, "video_" + id, "mp4", MAX_VIDEO_BYTES);
            if (isUsableVideo(local)) return local;
            path = invokeString(fullPath, snsId, media);
            local = materialize(context, loader, path, "video_" + id, "mp4", MAX_VIDEO_BYTES);
            if (isUsableVideo(local)) return local;
        }
        return null;
    }

    private static String resolveVideoThumb(Context context, ClassLoader loader,
            DexKitBridge bridge, Object media, String video, String id) {
        Method thumb = locate(bridge, loader,
                new String[]{"getSnsVideoThumbImagePath"},
                m -> isStaticString(m) && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0].isInstance(media));
        String path = invokeString(thumb, media);
        String local = materialize(context, loader, path, "video_thumb_" + id,
                "jpg", MAX_IMAGE_BYTES);
        if (isUsableImage(local)) return local;

        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(video);
            Bitmap bitmap = retriever.getFrameAtTime();
            if (bitmap == null) return null;
            File dir = new File(context.getCacheDir(), "WeChatPlus_SnsForward");
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            File target = new File(dir, "thumb_" + Integer.toHexString(id.hashCode()) + ".jpg");
            try (FileOutputStream out = new FileOutputStream(target)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out);
                out.flush();
            }
            bitmap.recycle();
            return isUsableImage(target.getAbsolutePath()) ? target.getAbsolutePath() : null;
        } catch (Throwable ignored) {
            return null;
        } finally {
            try { retriever.release(); } catch (Throwable ignored) { }
        }
    }

    private static void triggerImageDownload(ClassLoader loader, DexKitBridge bridge, Object media) {
        Method getter = locate(bridge, loader,
                new String[]{"getSnsDownManager", "com.tencent.mm.plugin.sns.model.SnsCore"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 0
                        && !m.getReturnType().isPrimitive());
        Method download = locate(bridge, loader,
                new String[]{"addDownLoadSns", "com.tencent.mm.plugin.sns.model.DownloadManager"},
                m -> !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class
                        && m.getParameterTypes().length == 4
                        && m.getParameterTypes()[0].isInstance(media)
                        && m.getParameterTypes()[1] == int.class
                        && !m.getParameterTypes()[3].isPrimitive());
        if (getter == null || download == null) return;
        Object scene = timelineScene(download.getParameterTypes()[3]);
        if (scene == null) return;
        invokeOnMain(() -> {
            try {
                Object manager = getter.invoke(null);
                if (manager != null) download.invoke(manager, media, 2, null, scene);
            } catch (Throwable ignored) { }
        });
    }

    private static void triggerVideoDownload(ClassLoader loader, DexKitBridge bridge,
            String snsId, String id, Object media) {
        Method getter = locate(bridge, loader,
                new String[]{"getSnsVideoService", "com.tencent.mm.plugin.sns.model.SnsCore"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 0
                        && !m.getReturnType().isPrimitive());
        Method download = locate(bridge, loader,
                new String[]{"addSnsVideoTask", "com.tencent.mm.plugin.sns.model.SnsVideoService"},
                m -> !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class
                        && m.getParameterTypes().length == 7
                        && m.getParameterTypes()[0].isInstance(media)
                        && m.getParameterTypes()[1] == int.class
                        && m.getParameterTypes()[2] == String.class
                        && m.getParameterTypes()[3] == boolean.class
                        && m.getParameterTypes()[4] == boolean.class
                        && m.getParameterTypes()[5] == int.class
                        && m.getParameterTypes()[6] == String.class);
        if (getter == null || download == null) return;
        invokeOnMain(() -> {
            try {
                Object service = getter.invoke(null);
                if (service != null) {
                    download.invoke(service, media, 1, snsId == null || snsId.isEmpty() ? id : snsId,
                            false, true, 31, id);
                }
            } catch (Throwable ignored) { }
        });
    }

    private static Object timelineScene(Class<?> sceneClass) {
        try {
            Field nameField = null;
            for (Field field : sceneClass.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                    nameField = field;
                    break;
                }
            }
            if (nameField == null) return null;
            nameField.setAccessible(true);
            for (Field field : sceneClass.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())
                        || !sceneClass.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                Object value = field.get(null);
                if (value != null && "timeline".equals(nameField.get(value))) return value;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static String materialize(Context context, ClassLoader loader, String path,
            String key, String extension, long maxBytes) {
        if (path == null || path.isEmpty()) return null;
        File source = new File(path);
        if (source.isFile() && source.length() > 0 && source.length() <= maxBytes) {
            return source.getAbsolutePath();
        }
        InputStream input = openVfs(loader, path);
        if (input == null) return null;
        File dir = new File(context.getCacheDir(), "WeChatPlus_SnsForward");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            try { input.close(); } catch (Throwable ignored) { }
            return null;
        }
        File target = new File(dir, "media_" + Integer.toHexString(key.hashCode()) + "." + extension);
        try (InputStream in = input; FileOutputStream out = new FileOutputStream(target, false)) {
            byte[] buffer = new byte[32768];
            long total = 0L;
            int count;
            while ((count = in.read(buffer)) > 0) {
                total += count;
                if (total > maxBytes) throw new IllegalStateException("媒体文件过大");
                out.write(buffer, 0, count);
            }
            out.flush();
            return target.isFile() && target.length() > 0 ? target.getAbsolutePath() : null;
        } catch (Throwable error) {
            target.delete();
            return null;
        }
    }

    private static InputStream openVfs(ClassLoader loader, String path) {
        for (String name : new String[]{"com.tencent.mm.vfs.w6", "com.tencent.mm.vfs.p6"}) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                for (Method method : type.getDeclaredMethods()) {
                    if (!Modifier.isStatic(method.getModifiers())
                            || method.getReturnType() != InputStream.class
                            || method.getParameterTypes().length != 1
                            || method.getParameterTypes()[0] != String.class) continue;
                    method.setAccessible(true);
                    Object value = method.invoke(null, path);
                    if (value instanceof InputStream) return (InputStream) value;
                }
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static boolean isUsableImage(String path) {
        if (path == null) return false;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, options);
        return options.outWidth > 0 && options.outHeight > 0;
    }

    private static boolean isUsableVideo(String path) {
        if (path == null) return false;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(path);
            long duration = Long.parseLong(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION));
            int width = Integer.parseInt(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int height = Integer.parseInt(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            return duration > 0 && width > 0 && height > 0;
        } catch (Throwable ignored) {
            return false;
        } finally {
            try { retriever.release(); } catch (Throwable ignored) { }
        }
    }

    private static Method locate(DexKitBridge bridge, ClassLoader loader, String[] anchors,
            Predicate<Method> validator) {
        try {
            FindMethod query = new FindMethod();
            MethodMatcher matcher = new MethodMatcher();
            matcher.usingStrings(java.util.Arrays.asList(anchors));
            query.matcher(matcher);
            for (MethodData data : bridge.findMethod(query)) {
                try {
                    Method method = data.getMethodInstance(loader);
                    if (validator.test(method)) {
                        method.setAccessible(true);
                        return method;
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static boolean isStaticString(Method method) {
        return Modifier.isStatic(method.getModifiers()) && method.getReturnType() == String.class;
    }

    private static boolean hasParams(Method method, Class<?>... types) {
        Class<?>[] actual = method.getParameterTypes();
        if (actual.length != types.length) return false;
        for (int i = 0; i < types.length; i++) if (actual[i] != types[i]) return false;
        return true;
    }

    private static String invokeString(Method method, Object... args) {
        if (method == null) return null;
        try { return (String) method.invoke(null, args); }
        catch (Throwable ignored) { return null; }
    }

    private static List<Object> mediaItems(Object content) {
        List<Object> result = new ArrayList<>();
        if (content == null) return result;
        for (Class<?> current = content.getClass(); current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || !Collection.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object raw = field.get(content);
                    if (!(raw instanceof Collection)) continue;
                    Collection<?> values = (Collection<?>) raw;
                    if (values.isEmpty()) continue;
                    List<Object> candidate = new ArrayList<>();
                    boolean valid = true;
                    for (Object value : values) {
                        if (value == null || !looksLikeMedia(value)) { valid = false; break; }
                        candidate.add(value);
                    }
                    if (valid) {
                        result.addAll(candidate);
                        return result;
                    }
                } catch (Throwable ignored) { }
            }
        }
        return result;
    }

    private static boolean looksLikeMedia(Object value) {
        boolean hasString = false;
        boolean hasInt = false;
        for (Class<?> current = value.getClass(); current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                hasString |= field.getType() == String.class;
                hasInt |= field.getType() == int.class || field.getType() == Integer.class;
            }
        }
        return hasString && hasInt;
    }

    private static Object readField(Object source, String name) {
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

    private static int number(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private static String string(Object value) {
        return value instanceof String ? ((String) value).trim() : "";
    }

    private interface MainAction { void run() throws Exception; }

    private static void invokeOnMain(MainAction action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try { action.run(); } catch (Throwable ignored) { }
            return;
        }
        CountDownLatch latch = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            try { action.run(); } catch (Throwable ignored) { }
            finally { latch.countDown(); }
        });
        try { latch.await(5L, TimeUnit.SECONDS); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
