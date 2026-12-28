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

        // WCX order: isDownloadFinish first, then getSnsVideoFullPath.
        // Validate the actual media instead of treating path existence as completion.
        String path = resolveNativeVideoPath(tableId, id, media);
        if (path != null) {
            android.util.Log.i("WeChatPlus-SnsRepost",
                    "native video cache hit bytes=" + new File(path).length());
            return path;
        }

        boolean requested = triggerVideoDownload(tableId, id, media);
        android.util.Log.i("WeChatPlus-SnsRepost",
                "native video request=" + requested
                        + " service=" + (videoService != null)
                        + " download=" + (videoDownload != null)
                        + " finishedPath=" + (videoFinishedPath != null)
                        + " fullPath=" + (videoFullPath != null));
        if (requested) {
            long until = SystemClock.elapsedRealtime() + 90000L;
            while (SystemClock.elapsedRealtime() < until) {
                SystemClock.sleep(500L);
                path = resolveNativeVideoPath(tableId, id, media);
                if (path != null) {
                    android.util.Log.i("WeChatPlus-SnsRepost",
                            "native video download completed bytes=" + new File(path).length());
                    return path;
                }
            }
            android.util.Log.w("WeChatPlus-SnsRepost", "native video wait timed out");
        }

        String url = mediaUrl(media);
        android.util.Log.i("WeChatPlus-SnsRepost", "remote video url available=" + (url != null));
        String downloaded = downloadRemoteVideo(url, id);
        if (downloaded != null && usableVideo(downloaded)) {
            android.util.Log.i("WeChatPlus-SnsRepost", "remote video download completed bytes="
                    + new File(downloaded).length());
            return downloaded;
        }
        if (downloaded != null) new File(downloaded).delete();
        android.util.Log.w("WeChatPlus-SnsRepost", "video resolution exhausted; no usable source");
        return null;
    }

    private String resolveNativeVideoPath(String snsId, String id, Object media) {
        Method[] methods = new Method[]{videoFinishedPath, videoFullPath};
        for (Method method : methods) {
            if (method == null || method.getParameterTypes().length != 2
                    || !method.getParameterTypes()[1].isInstance(media)) continue;
            String source = invokeString(method, null, snsId, media);
            if (source == null || source.isEmpty()) continue;
            String local = materialize(source, "sns_video_" + safe(id) + ".mp4");
            if (local != null && usableVideo(local)) {
                android.util.Log.i("WeChatPlus-SnsRepost",
                        "native video path accepted method=" + method.getName()
                                + " sourceExists=" + exists(source));
                return local;
            }
            if (local != null) new File(local).delete();
        }

        // Older WeChat builds may expose only SnsVideoLogic.getSnsVideoPath(media).
        String fallback = invokeString(videoPath, null, media);
        if (fallback != null && !fallback.isEmpty()) {
            String local = materialize(fallback, "sns_video_" + safe(id) + ".mp4");
            if (local != null && usableVideo(local)) return local;
            if (local != null) new File(local).delete();
        }
        return null;
    }

    private boolean triggerVideoDownload(String snsId, String id, Object media) {
        if (videoService == null || videoDownload == null
                || !videoDownload.getParameterTypes()[0].isInstance(media)) return false;
        Object result = callMain(() -> {
            Object service = videoService.invoke(null);
            if (service == null || !videoDownload.getDeclaringClass().isInstance(service)) return false;
            Object accepted = videoDownload.invoke(service, media, 1, snsId, false, true, 31, id);
            return accepted instanceof Boolean && (Boolean) accepted;
        });
        return Boolean.TRUE.equals(result);
    }

    private String mediaUrl(Object media) {
        String standardThumb = decodeUrl(stringField(media, "o"));
        String version58Thumb = decodeUrl(stringField(media, "q"));
        String standardUrl = decodeUrl(stringField(media, "i"));
        String version58Url = decodeUrl(stringField(media, "n"));
        String candidate = !version58Thumb.isEmpty() ? version58Url
                : !standardThumb.isEmpty() ? standardUrl
                : (!standardUrl.isEmpty() ? standardUrl : version58Url);
        return candidate.startsWith("https://") || candidate.startsWith("http://")
                ? candidate : null;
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
                        if (item == null || mediaId(item) == null) { valid = false; break; }
                        values.add(item);
                    }
                    if (valid && !values.isEmpty()) return values;
                } catch (Throwable ignored) { }
            }
        }
        return new ArrayList<>();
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
