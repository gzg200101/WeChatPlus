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
import java.util.List;
import java.util.Set;
import java.util.IdentityHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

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
    private final Consumer<String> logger;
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

    public SnsRepostMedia(Context context, ClassLoader loader, DexKitBridge bridge, Consumer<String> logger) {
        this.logger = logger;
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
                        && m.getReturnType() == String.class);
        bigImageName = locate(bridge, new String[]{"getSnsBigName", "snsb_"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 1
                        && m.getReturnType() == String.class && !m.getParameterTypes()[0].isPrimitive()
                        && m.getParameterTypes()[0] != String.class);
        videoPath = locate(bridge,
                new String[]{"MicroMsg.SnsVideoLogic", "getSnsVideoPath", VIDEO_LOGIC},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 1
                        && m.getReturnType() == String.class && !m.getParameterTypes()[0].isPrimitive());
        // WCX SnsForwardNativeMediaLocator.isVideoStatusPath:
        // getSnsVideoFullPath(String snsId, <native media object>).
        // The second parameter is the obfuscated media model, NOT String.
        videoFullPath = locate(bridge, new String[]{"getSnsVideoFullPath", "getSnsVideoFullPath have flag %s, %s >>"},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[0] == String.class
                        && !m.getParameterTypes()[1].isPrimitive()
                        && m.getParameterTypes()[1] != String.class
                        && m.getReturnType() == String.class
                        && m.getDeclaringClass().getName().startsWith(SNS_MODEL));
        videoFinishedPath = locate(bridge,
                new String[]{"isDownloadFinish", "it don't download video[%s] finish. file[%b], return null."},
                m -> Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[0] == String.class
                        && !m.getParameterTypes()[1].isPrimitive()
                        && m.getReturnType() == String.class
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

    private void trace(String message) {
        try { if (logger != null) logger.accept(message); } catch (Throwable ignored) { }
    }

    public boolean isReady() {
        return snsRoot != null && mediaDirectory != null && bigImageName != null
                && (videoFinishedPath != null || videoFullPath != null || videoPath != null);
    }

    public void forward(Activity activity, Object timeline, String text, int type) {
        if (activity == null || timeline == null) { trace("forward skipped: activity or timeline is null"); return; }
        trace("forward accepted type=" + type + " timeline=" + timeline.getClass().getName());
        WORKER.execute(() -> {
            trace("worker started type=" + type);
            try {
                Object content = readField(timeline, "ContentObj");
                List<Object> media = mediaObjects(content);
                trace("media objects resolved count=" + media.size());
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
                    trace("video resolve entered snsId=" + (snsId == null ? "null" : "present")
                            + " mediaId=" + (id == null ? "null" : "present")
                            + " mediaClass=" + nativeMedia.getClass().getName());
                    String source = resolveVideo(snsId, id, nativeMedia);
                    trace("video resolve returned=" + (source != null));
                    if (source == null) throw new IllegalStateException("朋友圈视频尚未缓存或下载失败");
                    String localVideo = materialize(source, "sns_video_" + safe(id) + ".mp4");
                    if (localVideo == null || !usableVideo(localVideo)) throw new IllegalStateException("视频文件无效");
                    Object thumbMedia = videoThumbPath != null
                            && videoThumbPath.getParameterTypes()[0].isInstance(nativeMedia)
                            ? nativeMedia : null;
                    trace("video thumb media argument=" + (thumbMedia == null ? "missing" : thumbMedia.getClass().getName()));
                    String thumbSource = thumbMedia == null ? null : invokeString(videoThumbPath, null, thumbMedia);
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
                trace("media repost failed: " + message + " error=" + error.getClass().getName());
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
        String root = (String) snsRoot.invoke(null);
        String dir = (String) mediaDirectory.invoke(null, root, id);
        String name = (String) bigImageName.invoke(null, media);
        if (dir == null || name == null) return null;
        String path = dir + name;
        String local = materialize(path, "sns_image_" + safe(id) + "_" + index + ".jpg");
        if (local != null && usableImage(local)) return local;

        triggerImageDownload(media);
        long until = SystemClock.elapsedRealtime() + 60000L;
        while (SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(500L);
            local = materialize(path, "sns_image_" + safe(id) + "_" + index + ".jpg");
            if (local != null && usableImage(local)) return local;
        }
        throw new IllegalStateException("图片下载超时：" + (index + 1));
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
        trace("video resolver methods finished=" + (videoFinishedPath != null)
                + " full=" + (videoFullPath != null) + " legacy=" + (videoPath != null)
                + " service=" + (videoService != null) + " download=" + (videoDownload != null)
                + " mediaArgCompatible=" + (videoDownload != null && videoDownload.getParameterTypes()[0].isInstance(media)));
        String path = resolveNativeVideoPath(tableId, id, media);
        trace("video initial native path=" + (path != null));
        if (path != null) return path;

        boolean requested = triggerVideoDownload(tableId, id, media);
        trace("video native request result=" + requested);
        if (requested) {
            long until = SystemClock.elapsedRealtime() + 90000L;
            while (SystemClock.elapsedRealtime() < until) {
                SystemClock.sleep(500L);
                path = resolveNativeVideoPath(tableId, id, media);
                if (path != null) {
                    trace("video native download completed bytes=" + new File(path).length());
                    return path;
                }
            }
            trace("video native wait timed out");
        }

        trace("video remote url fields thumbO=" + nonEmpty(stringField(media, "o"))
                + " thumbQ=" + nonEmpty(stringField(media, "q"))
                + " urlI=" + nonEmpty(stringField(media, "i"))
                + " urlN=" + nonEmpty(stringField(media, "n")));
        String url = mediaUrl(media);
        trace("video remote url selected=" + (url != null));
        String downloaded = downloadRemoteVideo(url, id);
        trace("video remote download result=" + (downloaded != null)
                + (downloaded == null ? "" : " bytes=" + new File(downloaded).length()));
        if (downloaded != null && usableVideo(downloaded)) return downloaded;
        if (downloaded != null) new File(downloaded).delete();
        trace("video resolution exhausted");
        return null;
    }

    private boolean nonEmpty(String value) { return value != null && !value.isEmpty(); }

    /**
     * Some WeChat builds wrap the protobuf media item in another obfuscated model.
     * Resolve the exact native parameter type from the object graph, as WCX does
     * with its native media model, instead of forcing an incompatible argument.
     */
    private Object compatibleArgument(Method method, int parameterIndex, Object root) {
        if (method == null || root == null || parameterIndex >= method.getParameterTypes().length) return null;
        Class<?> expected = method.getParameterTypes()[parameterIndex];
        if (expected.isInstance(root)) return root;
        Set<Object> visited = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        return findCompatibleObject(root, expected, visited, 0);
    }

    private Object findCompatibleObject(Object value, Class<?> expected, Set<Object> visited, int depth) {
        if (value == null || depth > 4 || !visited.add(value)) return null;
        if (expected.isInstance(value)) return value;
        Class<?> type = value.getClass();
        String name = type.getName();
        if (name.startsWith("java.") || name.startsWith("android.") || type.isArray()) return null;
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    Object nested = field.get(value);
                    if (nested == null) continue;
                    if (expected.isInstance(nested)) return nested;
                    Object found = findCompatibleObject(nested, expected, visited, depth + 1);
                    if (found != null) return found;
                } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    private String resolveNativeVideoPath(String snsId, String id, Object media) {
        Method[] methods = new Method[]{videoFinishedPath, videoFullPath};
        for (Method method : methods) {
            if (method == null) continue;
            Object pathMedia = method.getParameterTypes()[1].isInstance(media) ? media : null;
            boolean compatible = pathMedia != null;
            trace("video path method=" + method.getName() + " compatible=" + compatible
                    + (compatible ? " argument=" + pathMedia.getClass().getName() : ""));
            if (!compatible) continue;
            String source = invokeString(method, null, snsId, pathMedia);
            trace("video path method=" + method.getName() + " returned=" + nonEmpty(source)
                    + (nonEmpty(source) ? " length=" + source.length() : ""));
            if (source == null || source.isEmpty()) continue;
            String local = materialize(source, "sns_video_" + safe(id) + ".mp4");
            boolean valid = local != null && usableVideo(local);
            trace("video path materialized method=" + method.getName()
                    + " local=" + (local != null) + " valid=" + valid
                    + (local == null ? "" : " bytes=" + new File(local).length()));
            if (valid) return local;
            if (local != null) new File(local).delete();
        }
        if (videoPath != null) {
            Object legacyMedia = videoPath.getParameterTypes()[0].isInstance(media) ? media : null;
            String fallback = legacyMedia == null ? null : invokeString(videoPath, null, legacyMedia);
            trace("video legacy argument=" + (legacyMedia == null ? "missing" : legacyMedia.getClass().getName()));
            trace("video legacy path returned=" + nonEmpty(fallback)
                    + (nonEmpty(fallback) ? " length=" + fallback.length() : ""));
            if (nonEmpty(fallback)) {
                String local = materialize(fallback, "sns_video_" + safe(id) + ".mp4");
                boolean valid = local != null && usableVideo(local);
                trace("video legacy path materialized=" + (local != null) + " valid=" + valid);
                if (valid) return local;
                if (local != null) new File(local).delete();
            }
        }
        return null;
    }

    private boolean triggerVideoDownload(String snsId, String id, Object media) {
        if (videoService == null || videoDownload == null) {
            trace("video download skipped: service or method missing");
            return false;
        }
        // Match WCX exactly: the selected protobuf media object itself must be
        // assignable to the native download API. No speculative object-graph unwrap.
        Object downloadMedia = videoDownload.getParameterTypes()[0].isInstance(media) ? media : null;
        if (downloadMedia == null) {
            trace("WCX native media type mismatch expected="
                    + videoDownload.getParameterTypes()[0].getName()
                    + " selected=" + media.getClass().getName());
            return false;
        }
        trace("WCX native media argument accepted=" + downloadMedia.getClass().getName());
        Object result = callMain(() -> {
            Object service = videoService.invoke(null);
            trace("video service instance=" + (service != null)
                    + (service == null ? "" : " class=" + service.getClass().getName()));
            if (service == null || !videoDownload.getDeclaringClass().isInstance(service)) {
                trace("video download skipped: service class mismatch");
                return false;
            }
            Object accepted = videoDownload.invoke(service, downloadMedia, 1, snsId, false, true, 31, id);
            trace("video native method returned=" + accepted);
            return accepted instanceof Boolean && (Boolean) accepted;
        });
        trace("video main-thread request result=" + result);
        return Boolean.TRUE.equals(result);
    }

    // WCX mediaFromNative() also falls back to any direct URL string in the
    // protobuf model when the version-specific i/n fields are absent.
    private String mediaUrl(Object media) {
        String standardThumb = httpField(media, "o");
        String version58Thumb = httpField(media, "q");
        String standardUrl = httpField(media, "i");
        String version58Url = httpField(media, "n");
        String candidate = !version58Thumb.isEmpty() ? version58Url
                : !standardThumb.isEmpty() ? standardUrl
                : (!standardUrl.isEmpty() ? standardUrl : version58Url);
        if (isHttpUrl(candidate)) return decodeUrl(candidate);
        for (Class<?> current = media.getClass();
                current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.getType() != String.class || Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(media);
                    if (value instanceof String) {
                        String url = decodeUrl((String) value);
                        if (isHttpUrl(url)) return url;
                    }
                } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    private String httpField(Object source, String name) {
        String value = decodeUrl(stringField(source, name));
        return isHttpUrl(value) ? value : "";
    }

    private String decodeUrl(String value) {
        return value == null ? "" : value.trim()
                .replace("&amp;", "&").replace("&#38;", "&");
    }

    private String downloadRemoteVideo(String url, String id) {
        if (url == null || url.isEmpty()) return null;
        File dir = new File(context.getCacheDir(), "wechatplus_sns_repost");
        if (!dir.exists() && !dir.mkdirs()) return null;
        File target = new File(dir, "remote_video_" + safe(id) + ".mp4");
        File part = new File(dir, "remote_video_" + safe(id) + ".part");
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "MicroMessenger Client");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                android.util.Log.w("WeChatPlus-SnsRepost", "remote video HTTP status=" + code);
                return null;
            }
            long declared = connection.getContentLengthLong();
            if (declared > 512L * 1024L * 1024L) return null;
            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(part, false)) {
                byte[] buffer = new byte[64 * 1024];
                long total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > 512L * 1024L * 1024L) {
                        throw new IllegalStateException("朋友圈视频文件过大");
                    }
                    output.write(buffer, 0, count);
                }
                output.flush();
            }
            if (!part.isFile() || part.length() == 0) return null;
            if (target.exists()) target.delete();
            if (!part.renameTo(target)) {
                try (InputStream input = new java.io.FileInputStream(part);
                     FileOutputStream output = new FileOutputStream(target, false)) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                }
                part.delete();
            }
            return target.isFile() && target.length() > 0 ? target.getAbsolutePath() : null;
        } catch (Throwable error) {
            android.util.Log.w("WeChatPlus-SnsRepost", "remote video download failed: "
                    + error.getClass().getSimpleName());
            part.delete();
            target.delete();
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }


    // Direct Java port of WCX SnsForwardContentResolver.firstMediaCollection().
    // Do not select a random collection merely because its objects contain a String ID:
    // WCX requires each candidate media object to contain both String and integer fields.
    private List<Object> mediaObjects(Object content) {
        if (content == null) return new ArrayList<>();
        for (Class<?> current = content.getClass();
                current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || !Collection.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object raw = field.get(content);
                    if (!(raw instanceof Collection)) continue;
                    ArrayList<Object> values = new ArrayList<>();
                    for (Object item : (Collection<?>) raw) if (item != null) values.add(item);
                    boolean valid = !values.isEmpty();
                    for (Object item : values) {
                        if (!looksLikeMediaObject(item)) { valid = false; break; }
                    }
                    trace("WCX media collection field=" + field.getName()
                            + " count=" + values.size() + " accepted=" + valid
                            + (values.isEmpty() ? "" : " itemClass=" + values.get(0).getClass().getName()));
                    if (valid) return values;
                } catch (Throwable error) {
                    trace("WCX media collection read failed field=" + field.getName()
                            + " error=" + error.getClass().getSimpleName());
                }
            }
        }
        return new ArrayList<>();
    }

    private boolean looksLikeMediaObject(Object value) {
        boolean hasString = false;
        boolean hasInteger = false;
        for (Class<?> current = value.getClass();
                current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                Class<?> type = field.getType();
                if (type == String.class) hasString = true;
                if (type == int.class || type == Integer.class) hasInteger = true;
            }
        }
        return hasString && hasInteger;
    }

    // Mirrors WCX mediaFromNative(): use protobuf field d, then a non-URL
    // string field, and finally an identity fallback rather than rejecting the item.
    private String mediaId(Object media) {
        Object id = readField(media, "d");
        if (id instanceof String && !((String) id).trim().isEmpty()) return ((String) id).trim();
        for (Class<?> current = media.getClass();
                current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.getType() != String.class || Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(media);
                    if (value instanceof String) {
                        String candidate = ((String) value).trim();
                        if (!candidate.isEmpty() && !isHttpUrl(candidate)) return candidate;
                    }
                } catch (Throwable ignored) { }
            }
        }
        return Integer.toHexString(System.identityHashCode(media));
    }

    private boolean isHttpUrl(String value) {
        return value != null && (value.startsWith("https://") || value.startsWith("http://"));
    }

    private String materialize(String source, String filename) {
        if (source == null || source.isEmpty()) return null;
        File direct = new File(source);
        File targetDir = new File(context.getCacheDir(), "wechatplus_sns_repost");
        if (!targetDir.exists() && !targetDir.mkdirs()) return null;
        File target = new File(targetDir, filename);
        try {
            if (direct.isFile() && direct.length() > 0) {
                Files.copy(direct.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return target.length() > 0 ? target.getAbsolutePath() : null;
            }
            InputStream in = openVfs(source);
            if (in == null) return null;
            try (InputStream input = in) {
                Files.copy(input, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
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
