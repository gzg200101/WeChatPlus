package com.gzg200101.wechatplus;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Minimal Java adaptation of WCX's native Moments media resolver.
 * It deliberately handles only ordinary image albums and single videos.
 */
public final class SnsRepostMedia {
    private static final String SNS_MODEL = "com.tencent.mm.plugin.sns.model.";
    private static final String VIDEO_LOGIC = "com.tencent.mm.plugin.sns.model.SnsVideoLogic";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "WeChatPlus-SnsRepostMedia");
        t.setDaemon(true);
        return t;
    });

    private final Context context;
    private final ClassLoader loader;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Method snsRoot;
    private final Method mediaDirectory;
    private final Method bigImageName;
    private final Method videoPath;
    private final Method videoFullPath;
    private final Method videoFinishedPath;
    private final Method videoThumbPath;
    private final Method imageManager;
    private final Method imageDownload;
    private final Object imageScene;
    private final Method videoService;
    private final Method videoDownload;

    public SnsRepostMedia(Context context, ClassLoader loader, DexKitBridge bridge) {
        this.context = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        this.loader = loader;
        snsRoot = locate(bridge,
                new String[]{"getAccSnsPath", "com.tencent.mm.plugin.sns.model.SnsCore"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 0
                        && m.getReturnType() == String.class && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        mediaDirectory = locate(bridge,
                new String[]{"getMediaFilePath", "com.tencent.mm.plugin.sns.model.SnsPathHelper"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[0] == String.class && m.getParameterTypes()[1] == String.class
                        && m.getReturnType() == String.class
                        && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        bigImageName = locate(bridge, new String[]{"getSnsBigName", "snsb_"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 1
                        && m.getReturnType() == String.class && !m.getParameterTypes()[0].isPrimitive()
                        && m.getParameterTypes()[0] != String.class);
        videoPath = locate(bridge,
                new String[]{"MicroMsg.SnsVideoLogic", "getSnsVideoPath", VIDEO_LOGIC},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 1
                        && m.getReturnType() == String.class && !m.getParameterTypes()[0].isPrimitive()
                        && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        videoFullPath = locate(bridge, new String[]{"getSnsVideoFullPath"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[0] == String.class
                        && !m.getParameterTypes()[1].isPrimitive()
                        && m.getReturnType() == String.class
                        && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        videoFinishedPath = locate(bridge,
                new String[]{"isDownloadFinish", "it don't download video[%s] finish. file[%b], return null."},
                m -> Modifier.isStatic(m.getModifiers()) && m.getReturnType() == String.class
                        && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[0] == String.class
                        && !m.getParameterTypes()[1].isPrimitive()
                        && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        videoThumbPath = locate(bridge, new String[]{"getSnsVideoThumbImagePath"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 1
                        && !m.getParameterTypes()[0].isPrimitive()
                        && m.getReturnType() == String.class
                        && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        imageManager = locate(bridge, new String[]{"getSnsDownManager", "com.tencent.mm.plugin.sns.model.SnsCore"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 0
                        && !m.getReturnType().isPrimitive() && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        imageDownload = locate(bridge, new String[]{"addDownLoadSns", "com.tencent.mm.plugin.sns.model.DownloadManager"},
                m -> !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class
                        && m.getParameterTypes().length == 4 && !m.getParameterTypes()[0].isPrimitive()
                        && m.getParameterTypes()[1] == int.class && !m.getParameterTypes()[2].isPrimitive()
                        && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        imageScene = imageDownload == null ? null : findTimelineScene(imageDownload.getParameterTypes()[3]);
        videoService = locate(bridge, new String[]{"getSnsVideoService", "com.tencent.mm.plugin.sns.model.SnsCore"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 0
                        && !m.getReturnType().isPrimitive() && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        videoDownload = locate(bridge, new String[]{"addSnsVideoTask", "com.tencent.mm.plugin.sns.model.SnsVideoService"},
                m -> !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class
                        && m.getParameterTypes().length == 7
                        && m.getParameterTypes()[1] == int.class
                        && m.getParameterTypes()[2] == String.class
                        && m.getParameterTypes()[3] == boolean.class
                        && m.getParameterTypes()[4] == boolean.class
                        && m.getParameterTypes()[5] == int.class
                        && m.getParameterTypes()[6] == String.class
                        && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
    }

    public boolean isReady() {
        return snsRoot != null && mediaDirectory != null && bigImageName != null
                && (videoPath != null || videoFullPath != null);
    }

    public void forward(Activity activity, Object timeline, String text, int type) {
        if (activity == null || timeline == null) return;
        WORKER.execute(() -> {
            try {
                Object content = readField(timeline, "ContentObj");
                List<Object> media = mediaObjects(content);
                if (media.isEmpty()) throw new IllegalStateException("朋友圈媒体列表为空");
                if (type == 1 || type == 54) {
                    if (media.size() > 9) throw new IllegalStateException("图片数量超过朋友圈限制");
                    ArrayList<String> paths = new ArrayList<>();
                    for (int i = 0; i < media.size(); i++) {
                        String path = resolveImage(media.get(i), i);
                        if (path == null) throw new IllegalStateException("第" + (i + 1) + "张图片准备失败");
                        paths.add(path);
                    }
                    Intent intent = new Intent();
                    intent.setClassName("com.tencent.mm", "com.tencent.mm.plugin.sns.ui.SnsUploadUI");
                    intent.putStringArrayListExtra("sns_kemdia_path_list", paths);
                    intent.putExtra("Kdescription", text == null ? "" : text);
                    activity.runOnUiThread(() -> launch(activity, intent));
                } else if (type == 15 || type == 5) {
                    Object nativeMedia = media.get(0);
                    String id = mediaId(nativeMedia);
                    String snsId = stringField(timeline, "Id");
                    String source = resolveVideo(snsId, id, nativeMedia);
                    if (source == null) throw new IllegalStateException("朋友圈视频尚未缓存或下载失败");
                    String localVideo = materialize(source, "sns_video_" + safe(id) + ".mp4");
                    if (localVideo == null || !usableVideo(localVideo)) throw new IllegalStateException("视频文件无效");
                    String thumbSource = invokeString(videoThumbPath, null, nativeMedia);
                    String localThumb = thumbSource == null ? null : materialize(thumbSource, "sns_video_" + safe(id) + ".jpg");
                    if (localThumb == null || !usableImage(localThumb)) localThumb = makeVideoThumb(localVideo, id);
                    if (localThumb == null) throw new IllegalStateException("视频封面生成失败");
                    Intent intent = new Intent();
                    intent.setClassName("com.tencent.mm", "com.tencent.mm.plugin.sns.ui.SnsUploadUI");
                    intent.putExtra("Ksnsupload_type", 14);
                    intent.putExtra("KSightPath", localVideo);
                    intent.putExtra("KSightThumbPath", localThumb);
                    intent.putExtra("Kdescription", text == null ? "" : text);
                    activity.runOnUiThread(() -> launch(activity, intent));
                } else {
                    throw new IllegalStateException("暂不支持该朋友圈媒体类型：" + type);
                }
            } catch (Throwable error) {
                String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                activity.runOnUiThread(() -> Toast.makeText(activity, message, Toast.LENGTH_LONG).show());
                android.util.Log.w("WeChatPlus-SnsRepost", "media repost failed", error);
            }
        });
    }

    private void launch(Activity activity, Intent intent) {
        try {
            if (activity.isFinishing() || (android.os.Build.VERSION.SDK_INT >= 17 && activity.isDestroyed())) return;
            activity.startActivity(intent);
        } catch (Throwable error) {
            Toast.makeText(activity, "打开朋友圈编辑界面失败", Toast.LENGTH_SHORT).show();
        }
    }

    private String resolveImage(Object media, int index) throws Exception {
        String id = mediaId(media);
        if (id == null || id.isEmpty()) throw new IllegalStateException("图片媒体ID为空");
        String path = null;
        try {
            String root = snsRoot == null ? null : (String) snsRoot.invoke(null);
            String dir = root == null || mediaDirectory == null ? null
                    : (String) mediaDirectory.invoke(null, root, id);
            String name = bigImageName == null ? null : (String) bigImageName.invoke(null, media);
            if (dir != null && name != null) path = dir + name;
        } catch (Throwable ignored) { }
        String local = path == null ? null
                : materialize(path, "sns_image_" + safe(id) + "_" + index + ".jpg");
        if (local != null && usableImage(local)) return local;

        triggerImageDownload(media);
        long until = SystemClock.elapsedRealtime() + 60000L;
        while (SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(500L);
            local = path == null ? null
                    : materialize(path, "sns_image_" + safe(id) + "_" + index + ".jpg");
            if (local != null && usableImage(local)) return local;
        }
        local = downloadMedia(mediaUrls(media), "sns_image_" + safe(id) + "_" + index,
                "jpg", 40L * 1024L * 1024L);
        if (local != null && usableImage(local)) return local;
        throw new IllegalStateException("朋友圈图片本地缓存及原图下载均失败：" + (index + 1));
    }

    private void triggerImageDownload(Object media) {
        if (imageManager == null || imageDownload == null || imageScene == null) return;
        callMain(() -> {
            Object manager = imageManager.invoke(null);
            if (manager != null && imageDownload.getDeclaringClass().isInstance(manager)) {
                imageDownload.invoke(manager, media, 2, null, imageScene);
            }
            return null;
        });
    }

    private String resolveVideo(String snsId, String id, Object media) throws Exception {
        String tableId = snsId == null || snsId.isEmpty() ? id : snsId;
        String path = invokeString(videoFinishedPath, null, tableId, media);
        if (!exists(path)) path = invokeString(videoFullPath, null, tableId, media);
        if (!exists(path) && videoFinishedPath == null && videoFullPath == null) {
            path = invokeString(videoPath, null, media);
        }
        if (!exists(path)) {
            triggerVideoDownload(tableId, id, media);
            long until = SystemClock.elapsedRealtime() + 90000L;
            while (SystemClock.elapsedRealtime() < until) {
                SystemClock.sleep(500L);
                path = invokeString(videoFinishedPath, null, tableId, media);
                if (!exists(path)) path = invokeString(videoFullPath, null, tableId, media);
                if (!exists(path) && videoFinishedPath == null && videoFullPath == null) {
                    path = invokeString(videoPath, null, media);
                }
                if (exists(path)) break;
            }
        }
        if (exists(path)) return path;
        String downloaded = downloadMedia(mediaUrls(media), "sns_video_" + safe(id),
                "mp4", 512L * 1024L * 1024L);
        return downloaded != null && usableVideo(downloaded) ? downloaded : null;
    }

    private void triggerVideoDownload(String snsId, String id, Object media) {
        if (videoService == null || videoDownload == null) return;
        callMain(() -> {
            Object service = videoService.invoke(null);
            if (service != null && videoDownload.getDeclaringClass().isInstance(service)) {
                videoDownload.invoke(service, media, 1, snsId, false, true, 31, id);
            }
            return null;
        });
    }

    private List<Object> mediaObjects(Object content) {
        if (content == null) return new ArrayList<>();
        for (Class<?> c = content.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !Collection.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object raw = f.get(content);
                    if (!(raw instanceof Collection)) continue;
                    ArrayList<Object> values = new ArrayList<>();
                    boolean valid = true;
                    for (Object item : (Collection<?>) raw) {
                        if (item == null || !looksLikeMediaObject(item)) { valid = false; break; }
                        values.add(item);
                    }
                    if (valid && !values.isEmpty()) return values;
                } catch (Throwable ignored) { }
            }
        }
        return new ArrayList<>();
    }

    // WCX SnsForwardContentResolver uses the protobuf field shape rather than
    // requiring a particular obfuscated ID field to be populated.
    private boolean looksLikeMediaObject(Object value) {
        boolean hasString = false;
        boolean hasInteger = false;
        for (Class<?> c = value.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                Class<?> type = field.getType();
                if (type == String.class) hasString = true;
                if (type == int.class || type == Integer.class) hasInteger = true;
                if (hasString && hasInteger) return true;
            }
        }
        return false;
    }

    private String mediaId(Object media) {
        Object id = readField(media, "d");
        if (!(id instanceof String) || ((String) id).trim().isEmpty()) {
            for (Class<?> c = media.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (f.getType() != String.class || Modifier.isStatic(f.getModifiers())) continue;
                    try {
                        f.setAccessible(true);
                        Object value = f.get(media);
                        if (value instanceof String && !((String) value).isEmpty()
                                && !((String) value).startsWith("http")) return (String) value;
                    } catch (Throwable ignored) { }
                }
            }
            return null;
        }
        return (String) id;
    }

    private String materialize(String source, String filename) {
        if (source == null || source.isEmpty()) return null;
        File direct = new File(source);
        if (direct.isFile() && direct.length() > 0) return direct.getAbsolutePath();
        File targetDir = new File(context.getCacheDir(), "wechatplus_sns_repost");
        if (!targetDir.exists() && !targetDir.mkdirs()) return null;
        File target = new File(targetDir, filename);
        try {
            InputStream in = openVfs(source);
            if (in == null) return null;
            try (InputStream input = in; FileOutputStream output = new FileOutputStream(target, false)) {
                byte[] buffer = new byte[8192];
                long total = 0L;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > 512L * 1024L * 1024L) throw new IllegalStateException("媒体文件过大");
                    output.write(buffer, 0, count);
                }
            }
            return target.isFile() && target.length() > 0 ? target.getAbsolutePath() : null;
        } catch (Throwable error) {
            target.delete();
            return null;
        }
    }

    private InputStream openVfs(String path) {
        for (String name : new String[]{"com.tencent.mm.vfs.w6", "com.tencent.mm.vfs.p6"}) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                for (Method m : type.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == InputStream.class
                            && m.getParameterTypes().length == 1 && m.getParameterTypes()[0] == String.class) {
                        m.setAccessible(true);
                        Object value = m.invoke(null, path);
                        if (value instanceof InputStream) return (InputStream) value;
                    }
                }
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private boolean exists(String path) {
        if (path == null || path.isEmpty()) return false;
        File f = new File(path);
        if (f.isFile() && f.length() > 0) return true;
        InputStream in = openVfs(path);
        if (in == null) return false;
        try { return in.read() >= 0; } catch (Throwable ignored) { return false; }
        finally { try { in.close(); } catch (Throwable ignored) { } }
    }

    // WCX SnsForwardContentResolver: extract the original media URL from the
    // protobuf media item. WeChat's VFS cache may not contain the original file
    // yet; the native downloader is attempted first, then the same CDN URL fallback.
    private List<String> mediaUrls(Object media) {
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        String version58Thumb = httpField(media, "q");
        String standardThumb = httpField(media, "o");
        String original = version58Thumb.length() > 0
                ? httpField(media, "n")
                : (standardThumb.length() > 0 ? httpField(media, "i")
                        : firstNonEmpty(httpField(media, "i"), httpField(media, "n")));
        if (isHttpUrl(original)) urls.add(original);
        for (Class<?> c = media.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()
                        || field.getType() != String.class) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(media);
                    if (value instanceof String) {
                        String decoded = decodeUrl((String) value);
                        if (isHttpUrl(decoded)) urls.add(decoded);
                    }
                } catch (Throwable ignored) { }
            }
        }
        return new ArrayList<>(urls);
    }

    private String httpField(Object source, String name) {
        String value = decodeUrl(stringField(source, name));
        return isHttpUrl(value) ? value : "";
    }

    private String firstNonEmpty(String first, String second) {
        return first == null || first.isEmpty() ? second : first;
    }

    private String decodeUrl(String value) {
        if (value == null) return "";
        return value.trim().replace("&amp;", "&").replace("&#38;", "&");
    }

    private boolean isHttpUrl(String value) {
        return value != null && (value.startsWith("https://") || value.startsWith("http://"));
    }

    private String downloadMedia(List<String> urls, String cacheKey, String extension, long maxBytes) {
        File dir = new File(context.getCacheDir(), "wechatplus_sns_repost");
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        String key = safe(cacheKey);
        File target = new File(dir, "remote_" + key + "." + extension);
        if (target.isFile() && target.length() > 0 && target.length() <= maxBytes) return target.getAbsolutePath();
        for (String url : urls) {
            if (!isHttpUrl(url)) continue;
            HttpURLConnection connection = null;
            File part = new File(dir, key + ".part");
            try {
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(30000);
                connection.setReadTimeout(120000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", "MicroMessenger Client");
                int status = connection.getResponseCode();
                if (status < 200 || status >= 300) continue;
                long declared = connection.getContentLengthLong();
                if (declared > maxBytes) continue;
                try (InputStream input = connection.getInputStream();
                     FileOutputStream output = new FileOutputStream(part, false)) {
                    byte[] buffer = new byte[32768];
                    long total = 0L;
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        total += count;
                        if (total > maxBytes) throw new IllegalStateException("媒体文件过大");
                        output.write(buffer, 0, count);
                    }
                }
                if (!part.isFile() || part.length() <= 0) continue;
                if (target.exists()) target.delete();
                if (!part.renameTo(target)) {
                    try (InputStream input = new java.io.FileInputStream(part);
                         FileOutputStream output = new FileOutputStream(target, false)) {
                        byte[] buffer = new byte[32768];
                        int count;
                        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    }
                    part.delete();
                }
                if (target.isFile() && target.length() > 0) return target.getAbsolutePath();
            } catch (Throwable ignored) {
                part.delete();
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        return null;
    }

    private boolean usableImage(String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        return o.outWidth > 0 && o.outHeight > 0;
    }

    private boolean usableVideo(String path) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(path);
            long duration = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            int w = Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            return duration > 0 && w > 0 && h > 0;
        } catch (Throwable ignored) { return false; }
        finally { try { r.release(); } catch (Throwable ignored) { } }
    }

    private String makeVideoThumb(String video, String id) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(video);
            android.graphics.Bitmap bitmap = r.getFrameAtTime();
            if (bitmap == null) return null;
            File out = new File(context.getCacheDir(), "wechatplus_sns_repost/thumb_" + safe(id) + ".jpg");
            File parent = out.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (java.io.FileOutputStream stream = new java.io.FileOutputStream(out)) {
                if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, stream)) return null;
            } finally { bitmap.recycle(); }
            return out.isFile() && out.length() > 0 ? out.getAbsolutePath() : null;
        } catch (Throwable ignored) { return null; }
        finally { try { r.release(); } catch (Throwable ignored) { } }
    }

    private Object findTimelineScene(Class<?> sceneClass) {
        for (Field f : sceneClass.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || !sceneClass.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object scene = f.get(null);
                if (scene == null) continue;
                for (Class<?> c = scene.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field sf : c.getDeclaredFields()) {
                        if (sf.getType() != String.class || Modifier.isStatic(sf.getModifiers())) continue;
                        sf.setAccessible(true);
                        if ("timeline".equals(sf.get(scene))) return scene;
                    }
                }
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private Method locate(DexKitBridge bridge, String[] anchors, java.util.function.Predicate<Method> valid) {
        try {
            FindMethod query = new FindMethod();
            MethodMatcher matcher = new MethodMatcher();
            matcher.usingStrings(java.util.Arrays.asList(anchors));
            query.matcher(matcher);
            for (MethodData data : bridge.findMethod(query)) {
                try {
                    Method m = data.getMethodInstance(loader);
                    if (m != null && valid.test(m)) { m.setAccessible(true); return m; }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private String invokeString(Method method, Object receiver, Object... args) {
        if (method == null) return null;
        try {
            Object value = method.invoke(receiver, args);
            return value instanceof String ? (String) value : null;
        } catch (Throwable ignored) { return null; }
    }

    private Object readField(Object source, String name) {
        if (source == null) return null;
        for (Class<?> c = source.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(source);
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private String stringField(Object source, String name) {
        Object value = readField(source, name);
        return value instanceof String ? (String) value : null;
    }

    private String safe(String value) {
        return Integer.toHexString((value == null ? "sns" : value).hashCode());
    }

    private interface MainCall { Object run() throws Exception; }

    private Object callMain(MainCall action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try { return action.run(); } catch (Throwable ignored) { return null; }
        }
        AtomicReference<Object> result = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        main.post(() -> {
            try { result.set(action.run()); } catch (Throwable ignored) { }
            finally { latch.countDown(); }
        });
        try { latch.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return result.get();
    }
}
