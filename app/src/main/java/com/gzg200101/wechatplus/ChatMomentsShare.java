package com.gzg200101.wechatplus;

import android.app.Activity;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.ClipData;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.os.Build;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;
import android.system.Os;
import android.system.StructStat;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.OutputStream;


/**
 * First functional share action: the user explicitly long-presses a chat text
 * bubble, then chooses the injected menu item. Text is read only on that click
 * and passed to WeChat's native Moments composer. No message DB access or auto-post.
 *
 * Exact mapping: WeChat 8.0.80 Play build 3202.
 */
public final class ChatMomentsShare {
    private static final String TAG = "ChatMomentsShare";
    private static final String POPUP_CONTENT_CLASS = "gl5.d5";
    private static final String ITEM_TAG = "wechatplus_chat_moments_share";
    private static final String BUBBLE_CLASS = "com.tencent.mm.ui.widget.MMNeat7extView";
    // Cache the selected message text itself. The chat row may detach while
    // WeChat opens its popup, so retaining a View reference is unreliable.
    private static volatile String selectedValue;
    private static volatile long selectedAt;
    // Keep only a weak reference to the exact native message resolved from the
    // actual long-press receiver. This lets the popup action identify media
    // messages without retaining a detached chat row or extending message life.
    // The popup may outlive the row and the message wrapper may otherwise be
    // collected before the user taps the injected action. Retain it only for
    // the bounded 30-second selection window; clear on miss/expiry/new press.
    private static volatile Object selectedMessage;
    private static volatile int selectedMessageType = Integer.MIN_VALUE;
    private static volatile long selectedMessageAt;

    // A duplicated descriptor keeps the exact MediaExtractor source alive until
    // the user explicitly taps the injected share action. No bytes are copied
    // during playback; extraction happens only inside shareSelected().
    private static FileDescriptor pendingVideoFd;
    private static long pendingVideoSize;
    private static long pendingVideoOffset;
    private static long pendingVideoAt;
    private static File pendingVideoCopy;

    public static synchronized void captureVideoSource(
            FileDescriptor source, long sourceOffset, long requestedLength) {
        if (source == null || !source.valid()) return;
        FileDescriptor duplicate = null;
        try {
            StructStat stat = Os.fstat(source);
            if ((stat.st_mode & 0170000) != 0100000
                    || stat.st_size <= 0L || sourceOffset < 0L
                    || sourceOffset > stat.st_size) return;
            long available = stat.st_size - sourceOffset;
            // Some WeChat MediaExtractor callers pass a very large sentinel
            // instead of the physical byte count. For a regular file, never
            // read beyond fstat's remaining size: treat non-positive or
            // oversized lengths as "to end of file" and clamp safely.
            long length = requestedLength <= 0L || requestedLength > available
                    ? available : requestedLength;
            if (requestedLength > available) {
                diagnostic("[video-extract] source length clamped requested="
                        + requestedLength + " available=" + available);
            }
            if (length <= 0L || length > 64L * 1024L * 1024L) {
                diagnostic("[video-extract] source range rejected regular=true"
                        + " offset=" + sourceOffset + " requestedLength=" + requestedLength
                        + " available=" + available);
                return;
            }
            duplicate = Os.dup(source);
            FileDescriptor old = pendingVideoFd;
            pendingVideoFd = duplicate;
            pendingVideoSize = length;
            pendingVideoOffset = sourceOffset;
            pendingVideoAt = SystemClock.uptimeMillis();
            duplicate = null;
            if (old != null && old.valid()) {
                try { Os.close(old); } catch (Throwable ignored) { }
            }
            diagnostic("[video-extract] source retained kind=regular offset="
                    + pendingVideoOffset + " size=" + pendingVideoSize
                    + " bytes; copy deferred until explicit share click");
        } catch (Throwable error) {
            diagnostic("[video-extract] retain failed kind="
                    + error.getClass().getSimpleName());
        } finally {
            if (duplicate != null && duplicate.valid()) {
                try { Os.close(duplicate); } catch (Throwable ignored) { }
            }
        }
    }

    private static synchronized File extractPendingVideo(Context context) {
        FileDescriptor source = pendingVideoFd;
        long size = pendingVideoSize;
        long sourceOffset = pendingVideoOffset;
        long age = pendingVideoAt == 0L ? -1L
                : SystemClock.uptimeMillis() - pendingVideoAt;
        if (source == null || !source.valid() || size <= 0
                || size > 64L * 1024L * 1024L || age < 0L || age > 120000L) {
            diagnostic("[video-extract] unavailable or expired source ageMs=" + age);
            return null;
        }
        File dir = new File(context.getCacheDir(), "wechatplus-media-test");
        File output = new File(dir, "selected-video.mp4");
        try {
            if (!dir.exists() && !dir.mkdirs()) throw new java.io.IOException("cache dir");
            if (output.exists() && !output.delete()) {
                throw new java.io.IOException("old cache");
            }
            try (FileOutputStream stream = new FileOutputStream(output)) {
                byte[] buffer = new byte[64 * 1024];
                long offset = 0L;
                while (offset < size) {
                    int wanted = (int) Math.min(buffer.length, size - offset);
                    int read = Os.pread(source, buffer, 0, wanted, sourceOffset + offset);
                    if (read <= 0) throw new java.io.IOException("short read");
                    stream.write(buffer, 0, read);
                    offset += read;
                }
                stream.getFD().sync();
            }
            if (!output.isFile() || output.length() != size) {
                throw new java.io.IOException("size mismatch");
            }
            pendingVideoCopy = output;
            diagnostic("[video-extract] copy verified bytes=" + output.length()
                    + " ageMs=" + age + " privateCache=true");
            return output;
        } catch (Throwable error) {
            if (output.exists()) output.delete();
            diagnostic("[video-extract] copy failed kind="
                    + error.getClass().getSimpleName());
            return null;
        }
    }

    /** Routes diagnostics into the module's LSPosed log stream for easy collection. */
    public interface Logger {
        void log(String message);
    }
    private static volatile Logger diagnosticLogger;

    public static void setLogger(Logger logger) {
        diagnosticLogger = logger;
    }

    private static void diagnostic(String message) {
        Logger logger = diagnosticLogger;
        if (logger != null) {
            try { logger.log(message); return; }
            catch (Throwable ignored) { }
        }
        android.util.Log.i(TAG, message);
    }


    /**
     * Read-only diagnostic for the video widget's ancestor views. Logs only
     * class/member signatures and safe view structure metadata, never field
     * values, message content, file paths, or account identifiers.
     */
    public static void logVideoAncestorShapes(View target) {
        if (target == null) return;
        View current = target;
        for (int level = 0; current != null && level < 8; level++) {
            try {
                Class<?> type = current.getClass();
                StringBuilder line = new StringBuilder("[video-ancestor] level=")
                        .append(level).append(" shape=").append(type.getName())
                        .append("{fields=");
                java.lang.reflect.Field[] fields = type.getDeclaredFields();
                int fieldCount = Math.min(fields.length, 18);
                for (int i = 0; i < fieldCount; i++) {
                    if (i > 0) line.append(",");
                    line.append(fields[i].getName()).append(":")
                            .append(fields[i].getType().getName());
                }
                if (fields.length > fieldCount) line.append(",...");
                line.append(";methods=");
                java.lang.reflect.Method[] methods = type.getDeclaredMethods();
                int methodCount = Math.min(methods.length, 22);
                for (int i = 0; i < methodCount; i++) {
                    if (i > 0) line.append(",");
                    java.lang.reflect.Method method = methods[i];
                    line.append(method.getName()).append("(");
                    Class<?>[] params = method.getParameterTypes();
                    for (int p = 0; p < params.length; p++) {
                        if (p > 0) line.append("|");
                        line.append(params[p].getName());
                    }
                    line.append("):").append(method.getReturnType().getName());
                }
                if (methods.length > methodCount) line.append(",...");
                line.append("} viewSize=").append(current.getWidth())
                        .append("x").append(current.getHeight())
                        .append(" children=")
                        .append(current instanceof ViewGroup
                                ? ((ViewGroup) current).getChildCount() : 0);
                Object tag = current.getTag();
                line.append(" tagClass=").append(tag == null ? "null" : tag.getClass().getName());
                if (tag != null && level == 6) {
                    line.append(" tagShape=").append(describeDiagnosticObjectShape(tag));
                    line.append(" tagTypeDeps=").append(describeDiagnosticTypeDependencies(
                            tag.getClass()));
                    line.append(" tagInstanceRefs=").append(describeInstanceReferenceTypes(tag,
                            new String[]{"b","c","d","e","f","g","h","i","j","k","l","m","n","o"}));
                }
                diagnostic(line.toString());
                if (tag != null && level == 6) {
                    logVideoModelTypeShapes(tag.getClass().getClassLoader());
                    View videoView = findAncestorByClass(target,
                            "com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingVideoMvvmView");
                    if (videoView != null) {
                        Object holder = readNativeField(videoView, "g");
                        Object videoState = readNativeField(videoView, "h");
                        diagnostic("[video-instance] viewHolderField="
                                + describeInstanceReferenceTypes(videoView, new String[]{"g","h"})
                                + " holder=" + describeInstanceReferenceTypes(holder, null)
                                + " videoState=" + describeInstanceReferenceTypes(videoState, null));
                        diagnostic("[video-holder-tags] " + describeHolderViewTags(holder));
                        diagnostic("[video-widget-fields] "
                                + describeInstanceFieldRuntimeTypes(videoView, 48));
                        diagnostic("[video-widget-methods] "
                                + describeDeclaredMethodSignatures(videoView, 48));
                        diagnostic("[video-widget-tree] "
                                + describeViewTreeStructure(videoView, 5, 72));
                        Object viewModel = invokeNativeNoArg(videoView, "getViewModel");
                        diagnostic("[video-viewmodel] "
                                + describeInstanceFieldRuntimeTypes(viewModel, 48));
                        diagnostic("[video-viewmodel-methods] "
                                + describeDeclaredMethodSignatures(viewModel, 48));
                        // Inspect only the two already-observed ViewModel references:
                        // q is z61.k0 (video state), e is ob6.p (possibly late-bound media pipeline).
                        // No unknown methods are invoked and no raw field values are logged.
                        Object videoStatus = readNativeField(viewModel, "q");
                        Object mediaPipeline = readNativeField(viewModel, "e");
                        diagnostic("[video-status-fields] "
                                + describeInstanceFieldRuntimeTypes(videoStatus, 48));
                        diagnostic("[video-status-methods] "
                                + describeDeclaredMethodSignatures(videoStatus, 48));
                        // Follow only the already-observed z61.k0.g reference.
                        // Do not invoke methods or emit raw field values.
                        Object videoStatusDetail = readNativeField(videoStatus, "g");
                        diagnostic("[video-status-detail-fields] "
                                + describeInstanceFieldRuntimeTypes(videoStatusDetail, 48));
                        diagnostic("[video-status-detail-methods] "
                                + describeDeclaredMethodSignatures(videoStatusDetail, 48));
                        diagnostic("[video-media-pipeline-fields] "
                                + describeInstanceFieldRuntimeTypes(mediaPipeline, 48));
                        diagnostic("[video-media-pipeline-methods] "
                                + describeDeclaredMethodSignatures(mediaPipeline, 48));
                        // e is currently null, so inspect its declared class metadata
                        // without constructing it or invoking any of its methods.
                        diagnostic("[video-media-pipeline-type] "
                                + describeDeclaredTypeSignatures(
                                        videoView.getClass().getClassLoader(), "ob6.p", 48, 48));
                        diagnostic("[video-media-pipeline-interface-type] "
                                + describeDeclaredTypeSignatures(
                                        videoView.getClass().getClassLoader(), "za6.b", 48, 48));
                        diagnostic("[video-viewmodel-loaded-state] "
                                + describeVideoViewModelState(viewModel));
                        diagnostic("[video-state-fields] "
                                + describeInstanceFieldRuntimeTypes(videoState, 48));
                        diagnostic("[video-state-methods] "
                                + describeDeclaredMethodSignatures(videoState, 48));
                    }
                }
            } catch (Throwable error) {
                diagnostic("[video-ancestor] level=" + level + " skipped="
                        + error.getClass().getSimpleName());
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
    }

    /** Logs runtime classes of selected object references only; never logs values. */
    private static String describeInstanceReferenceTypes(Object owner, String[] selectedNames) {
        if (owner == null) return "null";
        StringBuilder out = new StringBuilder(owner.getClass().getName()).append("{");
        int count = 0;
        for (Class<?> type = owner.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                if (selectedNames != null) {
                    boolean selected = false;
                    for (String name : selectedNames) if (name.equals(field.getName())) {
                        selected = true; break;
                    }
                    if (!selected) continue;
                }
                if (count++ >= 20) { out.append("..."); return out.append("}").toString(); }
                try {
                    field.setAccessible(true);
                    Object value = field.get(owner);
                    if (count > 1) out.append(",");
                    out.append(field.getName()).append(":")
                            .append(value == null ? "null" : value.getClass().getName());
                    if (value instanceof java.util.Map) {
                        out.append("(size=").append(((java.util.Map<?, ?>) value).size()).append(")");
                    } else if (value instanceof android.util.SparseArray) {
                        out.append("(size=").append(((android.util.SparseArray<?>) value).size()).append(")");
                    }
                } catch (Throwable error) {
                    out.append(field.getName()).append(":unreadable");
                }
            }
        }
        return out.append("}").toString();
    }

    /**
     * Reports metadata for String fields on the video tag and its wn5.d child.
     * Raw values are never emitted; this is a read-only diagnostic.
     */
    private static String describeSafeStringFieldStats(Object owner) {
        if (owner == null) return "null";
        StringBuilder out = new StringBuilder(owner.getClass().getName()).append("{");
        int count = 0;
        for (Class<?> type = owner.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        || field.getType() != String.class) continue;
                if (count++ >= 40) { out.append("..."); return out.append("}").toString(); }
                if (count > 1) out.append(",");
                out.append(field.getName()).append("=");
                try {
                    field.setAccessible(true);
                    String value = (String) field.get(owner);
                    if (value == null) {
                        out.append("null");
                    } else {
                        String lower = value.toLowerCase(java.util.Locale.ROOT);
                        boolean slash = value.indexOf('/') >= 0
                                || value.indexOf(92) >= 0;
                        boolean extension = lower.endsWith(".mp4") || lower.endsWith(".mov")
                                || lower.endsWith(".m4v") || lower.endsWith(".3gp")
                                || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                                || lower.endsWith(".png") || lower.endsWith(".gif")
                                || lower.endsWith(".webp");
                        boolean url = lower.startsWith("http://") || lower.startsWith("https://")
                                || lower.startsWith("file://");
                        out.append("len=").append(value.length())
                                .append(",pathSep=").append(slash)
                                .append(",urlPrefix=").append(url)
                                .append(",mediaExt=").append(extension);
                    }
                } catch (Throwable error) {
                    out.append("unreadable:").append(error.getClass().getSimpleName());
                }
            }
        }
        return out.append("}").toString();
    }

    /**
     * Reports field declarations and runtime value types without exposing values.
     * Strings are represented by length only; collections by size only.
     */
    private static String describeSafeFieldRuntimeShape(Object owner) {
        if (owner == null) return "null";
        StringBuilder out = new StringBuilder(owner.getClass().getName()).append("{");
        int count = 0;
        for (Class<?> type = owner.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                if (count++ >= 48) { out.append("..."); return out.append("}").toString(); }
                if (count > 1) out.append(",");
                out.append(field.getName()).append(":").append(field.getType().getName()).append("=");
                try {
                    field.setAccessible(true);
                    Object value = field.get(owner);
                    if (value == null) {
                        out.append("null");
                    } else if (value instanceof String) {
                        out.append("String(len=").append(((String) value).length()).append(")");
                    } else {
                        out.append(value.getClass().getName());
                        if (value instanceof java.util.Collection) {
                            out.append("(size=").append(((java.util.Collection<?>) value).size()).append(")");
                        } else if (value instanceof java.util.Map) {
                            out.append("(size=").append(((java.util.Map<?, ?>) value).size()).append(")");
                        } else if (value instanceof android.util.SparseArray) {
                            out.append("(size=").append(((android.util.SparseArray<?>) value).size()).append(")");
                        }
                    }
                } catch (Throwable error) {
                    out.append("unreadable:").append(error.getClass().getSimpleName());
                }
            }
        }
        return out.append("}").toString();
    }

    /** Reads one named object reference and reports metadata only; never invokes methods. */
    private static String describeSelectedReferenceMetadata(Object owner, String fieldName) {
        if (owner == null) return "null";
        for (Class<?> type = owner.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            try {
                java.lang.reflect.Field field = type.getDeclaredField(fieldName);
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) return "static";
                field.setAccessible(true);
                Object value = field.get(owner);
                if (value == null) return "null";
                return value.getClass().getName()
                        + " shape=" + describeSafeFieldRuntimeShape(value)
                        + " strings=" + describeSafeStringFieldStats(value);
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable error) {
                return "unreadable:" + error.getClass().getSimpleName();
            }
        }
        return "not-found";
    }

    /** Reports structural hints for one selected String field without exposing its contents. */
    private static String describeSelectedStringStructure(Object owner, String fieldName) {
        if (owner == null) return fieldName + "=owner-null";
        for (Class<?> type = owner.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            try {
                java.lang.reflect.Field field = type.getDeclaredField(fieldName);
                if (field.getType() != String.class) return fieldName + "=not-string";
                field.setAccessible(true);
                String value = (String) field.get(owner);
                if (value == null) return fieldName + "=null";
                String lower = value.toLowerCase(java.util.Locale.ROOT);
                int slashCount = 0;
                int backslashCount = 0;
                for (int i = 0; i < value.length(); i++) {
                    char c = value.charAt(i);
                    if (c == '/') slashCount++;
                    else if (c == 92) backslashCount++;
                }
                return fieldName + "{len=" + value.length()
                        + ",slashes=" + slashCount
                        + ",backslashes=" + backslashCount
                        + ",absolutePath=" + value.startsWith("/")
                        + ",fileUrl=" + lower.startsWith("file://")
                        + ",httpUrl=" + (lower.startsWith("http://")
                                || lower.startsWith("https://"))
                        + ",xmlLike=" + (value.indexOf('<') >= 0 && value.indexOf('>') >= 0)
                        + ",hasVideoWord=" + lower.contains("video")
                        + ",hasMp4=" + lower.contains(".mp4")
                        + ",has3gp=" + lower.contains(".3gp")
                        + ",hasMediaStore=" + lower.contains("mediastore")
                        + "}";
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable error) {
                return fieldName + "=unreadable:" + error.getClass().getSimpleName();
            }
        }
        return fieldName + "=not-found";
    }

    /**
     * Parses only XML element names from one selected message-record String.
     * Never logs text nodes, attribute values, URLs, or the original XML.
     */
    private static String describeXmlTagStructure(Object owner, String fieldName) {
        if (owner == null) return fieldName + "=owner-null";
        try {
            java.lang.reflect.Field selected = null;
            for (Class<?> type = owner.getClass(); type != null && type != Object.class;
                 type = type.getSuperclass()) {
                try { selected = type.getDeclaredField(fieldName); break; }
                catch (NoSuchFieldException ignored) { }
            }
            if (selected == null || selected.getType() != String.class) {
                return fieldName + "=not-found-or-not-string";
            }
            selected.setAccessible(true);
            String xml = (String) selected.get(owner);
            if (xml == null) return fieldName + "=null";
            if (xml.length() > 4096 || xml.indexOf('<') < 0 || xml.indexOf('>') < 0) {
                return fieldName + "=not-bounded-xml";
            }
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("<\\s*([A-Za-z_][A-Za-z0-9_.:-]*)\\b[^>]*>")
                    .matcher(xml);
            java.util.TreeMap<String, Integer> counts = new java.util.TreeMap<>();
            String root = null;
            int total = 0;
            while (matcher.find() && total < 64) {
                int prefixStart = matcher.start() + 1;
                int nameStart = matcher.start(1);
                boolean closing = false;
                for (int i = prefixStart; i < nameStart; i++) {
                    if (xml.charAt(i) == '/') { closing = true; break; }
                }
                if (closing) continue;
                String name = matcher.group(1);
                if (root == null) root = name;
                Integer old = counts.get(name);
                if (old == null && counts.size() >= 16) continue;
                counts.put(name, old == null ? 1 : old + 1);
                total++;
            }
            StringBuilder out = new StringBuilder(fieldName).append("{root=")
                    .append(root == null ? "none" : root)
                    .append(",openTags=").append(total).append(",names=");
            boolean first = true;
            for (java.util.Map.Entry<String, Integer> entry : counts.entrySet()) {
                if (!first) out.append(",");
                first = false;
                out.append(entry.getKey()).append(":").append(entry.getValue());
            }
            String names = counts.keySet().toString().toLowerCase(java.util.Locale.ROOT);
            out.append(",hasMediaName=").append(names.contains("media")
                    || names.contains("video") || names.contains("cdn")
                    || names.contains("url") || names.contains("path"))
                    .append("}");
            return out.toString();
        } catch (Throwable error) {
            return fieldName + "=unreadable:" + error.getClass().getSimpleName();
        }
    }

    /** Inspects only the gp5.bc tag and its wn5.d child; no methods are invoked. */
    /**
     * Reports bounded instance-field runtime types across the owner hierarchy.
     * String contents, object values, paths, URLs and message text are never emitted.
     */
    private static String describeInstanceFieldRuntimeTypes(Object owner, int maxFields) {
        if (owner == null) return "owner=null";
        StringBuilder out = new StringBuilder(owner.getClass().getName()).append("{");
        int count = 0;
        for (Class<?> type = owner.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                if (count >= maxFields) {
                    out.append("...");
                    return out.append("}").toString();
                }
                if (count++ > 0) out.append(",");
                out.append(field.getName()).append(":").append(field.getType().getName()).append("=");
                try {
                    field.setAccessible(true);
                    Object value = field.get(owner);
                    if (value == null) {
                        out.append("null");
                    } else if (value instanceof String) {
                        out.append("String(len=").append(((String) value).length()).append(")");
                    } else {
                        out.append(value.getClass().getName());
                        if (value instanceof java.util.Map) {
                            out.append("(size=").append(((java.util.Map<?, ?>) value).size()).append(")");
                        } else if (value instanceof java.util.Collection) {
                            out.append("(size=").append(((java.util.Collection<?>) value).size()).append(")");
                        } else if (value instanceof android.util.SparseArray) {
                            out.append("(size=").append(((android.util.SparseArray<?>) value).size()).append(")");
                        }
                    }
                } catch (Throwable error) {
                    out.append("unreadable:").append(error.getClass().getSimpleName());
                }
            }
        }
        return out.append("}").toString();
    }


    /**
     * Describes the video widget's view tree without reading text, tags,
     * resource identifiers, image pixels, URIs, or listener objects.
     */
    private static String describeViewTreeStructure(View root, int maxDepth, int maxNodes) {
        if (root == null) return "root=null";
        StringBuilder out = new StringBuilder();
        appendViewTreeStructure(root, out, 0, maxDepth, maxNodes, new int[]{0});
        return out.toString();
    }

    private static void appendViewTreeStructure(View view, StringBuilder out,
            int depth, int maxDepth, int maxNodes, int[] visited) {
        if (view == null || visited[0] >= maxNodes) return;
        if (visited[0]++ > 0) out.append(";");
        out.append("d").append(depth).append(":").append(view.getClass().getName())
                .append("{v=").append(view.getVisibility())
                .append(",size=").append(view.getWidth()).append("x").append(view.getHeight())
                .append(",click=").append(view.isClickable())
                .append(",focus=").append(view.isFocusable())
                .append(",enabled=").append(view.isEnabled());
        int children = view instanceof ViewGroup
                ? ((ViewGroup) view).getChildCount() : 0;
        out.append(",children=").append(children).append("}");
        if (depth >= maxDepth || !(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount() && visited[0] < maxNodes; i++) {
            appendViewTreeStructure(group.getChildAt(i), out, depth + 1,
                    maxDepth, maxNodes, visited);
        }
    }

    /**
     * Reports only the runtime drawable type and dimensions for ImageViews held
     * by the video row holder; no bitmap pixels, URI, path, or message data.
     */
    private static String describeHolderMediaViewStates(Object holder) {
        if (holder == null) return "holder=null";
        StringBuilder out = new StringBuilder(holder.getClass().getName()).append("[");
        int count = 0;
        for (Class<?> type = holder.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        || !ImageView.class.isAssignableFrom(field.getType())) continue;
                if (count >= 12) {
                    out.append("...");
                    return out.append("]").toString();
                }
                if (count++ > 0) out.append(",");
                out.append(field.getName()).append("=");
                try {
                    field.setAccessible(true);
                    Object value = field.get(holder);
                    if (!(value instanceof ImageView)) {
                        out.append(value == null ? "null" : value.getClass().getName());
                        continue;
                    }
                    ImageView image = (ImageView) value;
                    Drawable drawable = image.getDrawable();
                    out.append(image.getClass().getName())
                            .append("{visibility=").append(image.getVisibility())
                            .append(",size=").append(image.getWidth()).append("x").append(image.getHeight())
                            .append(",drawable=");
                    if (drawable == null) {
                        out.append("null");
                    } else {
                        out.append(drawable.getClass().getName())
                                .append(",intrinsic=").append(drawable.getIntrinsicWidth())
                                .append("x").append(drawable.getIntrinsicHeight());
                    }
                    out.append("}");
                } catch (Throwable error) {
                    out.append("unreadable:").append(error.getClass().getSimpleName());
                }
            }
        }
        return out.append("]").toString();
    }

    private static String describeVideoTagStringStats(Object tag) {
        if (tag == null || !"gp5.bc".equals(tag.getClass().getName())) return "";
        StringBuilder out = new StringBuilder("[video-string-stats] tag=")
                .append(describeSafeStringFieldStats(tag));
        try {
            java.lang.reflect.Field childField = null;
            for (Class<?> type = tag.getClass(); type != null && type != Object.class;
                 type = type.getSuperclass()) {
                try { childField = type.getDeclaredField("a"); break; }
                catch (NoSuchFieldException ignored) { }
            }
            if (childField != null && "wn5.d".equals(childField.getType().getName())) {
                childField.setAccessible(true);
                Object child = childField.get(tag);
                out.append(" childA=").append(describeSafeStringFieldStats(child));
                out.append(" childA-shape=").append(describeSafeFieldRuntimeShape(child));
                // wn5.d.i is a b0 reference not yet inspected; report only its
                // runtime field types and safe String metadata, without invoking methods.
                out.append(" childA-i=").append(describeSelectedReferenceMetadata(child, "i"));
                // wn5.d.d is the only non-null media-related reference found so far.
                // Inspect its field declarations and runtime metadata only; never invoke methods.
                try {
                    java.lang.reflect.Field dataField = child.getClass().getDeclaredField("d");
                    dataField.setAccessible(true);
                    Object dataObject = dataField.get(child);
                    out.append(" childA-d-shape=")
                            .append(describeSafeFieldRuntimeShape(dataObject));
                    out.append(" childA-d-strings=")
                            .append(describeSafeStringFieldStats(dataObject));
                    // dp5.a exposes two object references (cm5.d and storage.f9).
                    // Inspect only their runtime field metadata; no methods or raw values.
                    out.append(" childA-d-a=")
                            .append(describeSelectedReferenceMetadata(dataObject, "a"));
                    out.append(" childA-d-b=")
                            .append(describeSelectedReferenceMetadata(dataObject, "b"));
                    Object messageRecord = null;
                    try {
                        java.lang.reflect.Field recordField = dataObject.getClass().getDeclaredField("b");
                        recordField.setAccessible(true);
                        messageRecord = recordField.get(dataObject);
                    } catch (Throwable ignoredRecord) { }
                    out.append(" record-string-structure=")
                            .append(describeSelectedStringStructure(messageRecord, "G"))
                            .append("|")
                            .append(describeSelectedStringStructure(messageRecord, "field_imgPath"))
                            .append("|")
                            .append(describeSelectedStringStructure(messageRecord, "field_content"))
                            .append("|")
                            .append(describeSelectedStringStructure(messageRecord, "field_reserved"))
                            .append("|record-xml-shape=")
                            .append(describeXmlTagStructure(messageRecord, "G"))
                            .append("|record-r2=")
                            .append(describeSelectedReferenceMetadata(messageRecord, "r2"))
                            .append("|record-t2=")
                            .append(describeSelectedReferenceMetadata(messageRecord, "t2"));
                } catch (Throwable dataError) {
                    out.append(" childA-d=unreadable:")
                            .append(dataError.getClass().getSimpleName());
                }
                out.append(" tag-shape=").append(describeSafeFieldRuntimeShape(tag));
                // gp5.bc.d is the row adapter reference (gp5.ac); inspect its
                // runtime fields without invoking adapter methods or logging values.
                out.append(" tag-d=").append(describeSelectedReferenceMetadata(tag, "d"));
            } else {
                out.append(" childA=not-found");
            }
        } catch (Throwable error) {
            out.append(" childA=unreadable:").append(error.getClass().getSimpleName());
        }
        return out.toString();
    }

    /**
     * Inspects only tag runtime types on the View instances held by the video
     * holder. No tag values, message contents, paths, or methods are accessed.
     */
    private static String describeHolderViewTags(Object holder) {
        if (holder == null) return "holder=null";
        StringBuilder out = new StringBuilder(holder.getClass().getName()).append("[");
        int count = 0;
        for (Class<?> type = holder.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        || !View.class.isAssignableFrom(field.getType())) continue;
                if (count++ >= 24) { out.append("..."); return out.append("]").toString(); }
                if (count > 1) out.append(",");
                out.append(field.getName()).append("=");
                try {
                    field.setAccessible(true);
                    Object value = field.get(holder);
                    if (!(value instanceof View)) {
                        out.append(value == null ? "null" : value.getClass().getName());
                        continue;
                    }
                    View view = (View) value;
                    Object tag = view.getTag();
                    out.append(view.getClass().getName()).append("{tag=")
                            .append(tag == null ? "null" : describeInstanceReferenceTypes(tag, null))
                            .append("}");                    if (tag != null && "gp5.bc".equals(tag.getClass().getName())) {
                        diagnostic(describeVideoTagStringStats(tag));
                        // Read only bounded runtime type metadata. Never emit raw strings,
                        // paths, URLs, message content, or invoke obfuscated WeChat methods.
                        Object model = readNativeField(tag, "a");
                        Object diagnosticModelData = readNativeField(model, "d");
                        diagnostic("[video-tag-runtime-fields] "
                                + describeInstanceFieldRuntimeTypes(tag, 48));
                        diagnostic("[video-model-runtime-fields] "
                                + describeInstanceFieldRuntimeTypes(model, 48));
                        diagnostic("[video-model-data-runtime-fields] "
                                + describeInstanceFieldRuntimeTypes(diagnosticModelData, 32));
                        // Inspect the already-observed native message record (dp5.a.b)
                        // using metadata only. Never emit message text or raw paths.
                        Object videoMessageRecord = readNativeField(diagnosticModelData, "b");
                        diagnostic("[video-message-record-fields] "
                                + describeInstanceFieldRuntimeTypes(videoMessageRecord, 96));
                        diagnostic("[video-message-record-strings] "
                                + describeSafeStringFieldStats(videoMessageRecord));
                        diagnostic("[video-message-record-methods] "
                                + describeDeclaredMethodSignatures(videoMessageRecord, 64));
                        diagnostic("[video-holder-media-views] "
                                + describeHolderMediaViewStates(holder));
                        Object modelExtras = readNativeField(model, "h");
                        Object adapter = readNativeField(tag, "d");
                        diagnostic("[video-runtime-meta] model-h="
                                + describeSelectedFieldsMetadata(modelExtras,
                                        new String[]{"a","b","c","d","e","f"}));
                        diagnostic("[video-runtime-meta] adapter-collections="
                                + describeSelectedFieldsMetadata(adapter,
                                        new String[]{"n","o"}));
                        diagnostic("[video-methods] adapter="
                                + describeDeclaredMethodSignatures(adapter, 48));
                        diagnostic("[video-methods] model="
                                + describeDeclaredMethodSignatures(model, 48));
                        Object sparseN = readNativeField(adapter, "n");
                        Object modelData = readNativeField(model, "d");
                        diagnostic("[video-methods] model-data="
                                + describeDeclaredMethodSignatures(modelData, 32));
                        Object messageRecord = readNativeField(modelData, "b");
                        diagnostic("[video-sparse-n] "
                                + describeSparseArrayMetadata(sparseN));
                        diagnostic("[video-sparse-correl] "
                                + describeSparseArrayCorrelations(sparseN, messageRecord,
                                        readNativeField(adapter, "o")));
                        diagnostic("[video-weakref-targets] "
                                + describeWeakReferenceTargets(readNativeField(adapter, "o")));
                    }
                } catch (Throwable error) {
                    out.append("unreadable:").append(error.getClass().getSimpleName());
                }
            }
        }
        return out.append("]").toString();
    }

    /**
     * Reports runtime type and bounded collection-shape metadata for selected fields.
     * Never emits field values, collection contents, paths, URLs, or message text.
     */
    private static String describeSelectedFieldsMetadata(Object owner, String[] names) {
        if (owner == null) return "owner=null";
        StringBuilder out = new StringBuilder(owner.getClass().getName()).append("{");
        int emitted = 0;
        for (String name : names) {
            java.lang.reflect.Field selected = null;
            for (Class<?> type = owner.getClass(); type != null && type != Object.class;
                 type = type.getSuperclass()) {
                try { selected = type.getDeclaredField(name); break; }
                catch (NoSuchFieldException ignored) { }
            }
            if (emitted++ > 0) out.append(",");
            out.append(name).append("=");
            if (selected == null) {
                out.append("missing");
                continue;
            }
            out.append(selected.getType().getName()).append(":");
            try {
                selected.setAccessible(true);
                Object value = selected.get(owner);
                if (value == null) {
                    out.append("null");
                } else if (value instanceof String) {
                    out.append("String(len=").append(((String) value).length()).append(")");
                } else {
                    out.append(value.getClass().getName());
                    if (value instanceof java.util.Collection) {
                        java.util.Collection<?> collection = (java.util.Collection<?>) value;
                        out.append("(size=").append(collection.size()).append(",types=");
                        int sampled = 0;
                        for (Object item : collection) {
                            if (sampled >= 4) break;
                            if (sampled++ > 0) out.append("|");
                            out.append(item == null ? "null" : item.getClass().getName());
                        }
                        out.append(")");
                    } else if (value instanceof java.util.Map) {
                        java.util.Map<?, ?> map = (java.util.Map<?, ?>) value;
                        out.append("(size=").append(map.size()).append(",entryTypes=");
                        int sampled = 0;
                        for (java.util.Map.Entry<?, ?> entry : map.entrySet()) {
                            if (sampled >= 4) break;
                            if (sampled++ > 0) out.append("|");
                            out.append(entry.getKey() == null ? "null" : entry.getKey().getClass().getName())
                                    .append("->")
                                    .append(entry.getValue() == null ? "null" : entry.getValue().getClass().getName());
                        }
                        out.append(")");
                    } else if (value instanceof android.util.SparseArray) {
                        android.util.SparseArray<?> sparse = (android.util.SparseArray<?>) value;
                        out.append("(size=").append(sparse.size()).append(",types=");
                        int limit = Math.min(4, sparse.size());
                        for (int i = 0; i < limit; i++) {
                            if (i > 0) out.append("|");
                            Object item = sparse.valueAt(i);
                            out.append(item == null ? "null" : item.getClass().getName());
                        }
                        out.append(")");
                    }
                }
            } catch (Throwable error) {
                out.append("unreadable:").append(error.getClass().getSimpleName());
            }
        }
        return out.append("}").toString();
    }

    /**
     * Lists bounded method signatures only. It never invokes methods or reads their values.
     * Names, parameter types, and return types help identify media binding/cache APIs.
     */
    private static String describeDeclaredMethodSignatures(Object owner, int maxMethods) {
        if (owner == null) return "owner=null";
        StringBuilder out = new StringBuilder(owner.getClass().getName()).append("[");
        int count = 0;
        for (Class<?> type = owner.getClass();
             type != null && type != Object.class && count < maxMethods;
             type = type.getSuperclass()) {
            for (java.lang.reflect.Method method : type.getDeclaredMethods()) {
                if (method.isSynthetic() || method.isBridge()) continue;
                if (count >= maxMethods) break;
                if (count++ > 0) out.append(";");
                out.append(method.getName()).append("(");
                Class<?>[] parameters = method.getParameterTypes();
                for (int i = 0; i < parameters.length; i++) {
                    if (i > 0) out.append(",");
                    out.append(parameters[i].getSimpleName());
                }
                out.append("):").append(method.getReturnType().getSimpleName());
            }
        }
        if (count >= maxMethods) out.append(";...");
        return out.append("]").toString();
    }

    /**
     * Emits only safe state metadata for the observed video ViewModel fields.
     * String values, paths, URLs, message content, and bitmap pixels are never read.
     */
    private static String describeVideoViewModelState(Object viewModel) {
        if (viewModel == null) return "viewModel=null";
        StringBuilder out = new StringBuilder(viewModel.getClass().getName()).append("{");
        String[] names = {"d", "e", "q"};
        for (int i = 0; i < names.length; i++) {
            if (i > 0) out.append(",");
            String name = names[i];
            Object value = readNativeField(viewModel, name);
            out.append(name).append("=");
            if (value == null) {
                out.append("null");
            } else if (value instanceof android.graphics.Bitmap) {
                android.graphics.Bitmap bitmap = (android.graphics.Bitmap) value;
                out.append("Bitmap(").append(bitmap.getWidth()).append("x")
                        .append(bitmap.getHeight()).append(",recycled=")
                        .append(bitmap.isRecycled()).append(")");
            } else {
                out.append(value.getClass().getName());
            }
        }
        return out.append("}").toString();
    }

    /**
     * Inspects a known declared type even when its field currently has no instance.
     * Emits only class hierarchy, field type names, and bounded method signatures.
     * Does not initialize the class, construct objects, invoke methods, or read values.
     */
    private static String describeDeclaredTypeSignatures(
            ClassLoader loader, String className, int maxFields, int maxMethods) {
        if (loader == null || className == null) return "type-unavailable";
        try {
            Class<?> root = Class.forName(className, false, loader);
            StringBuilder out = new StringBuilder(root.getName())
                    .append("{super=")
                    .append(root.getSuperclass() == null ? "null"
                            : root.getSuperclass().getName())
                    .append(",interfaces=");
            Class<?>[] interfaces = root.getInterfaces();
            for (int i = 0; i < interfaces.length && i < 12; i++) {
                if (i > 0) out.append("|");
                out.append(interfaces[i].getName());
            }
            out.append(",fields=");
            int fieldCount = 0;
            for (Class<?> type = root; type != null && type != Object.class
                    && fieldCount < maxFields; type = type.getSuperclass()) {
                for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                    if (fieldCount >= maxFields) break;
                    if (fieldCount++ > 0) out.append(";");
                    out.append(type.getSimpleName()).append(".")
                            .append(field.getName()).append(":")
                            .append(field.getType().getName());
                }
            }
            if (fieldCount >= maxFields) out.append(";...");
            out.append(",methods=");
            int methodCount = 0;
            for (Class<?> type = root; type != null && type != Object.class
                    && methodCount < maxMethods; type = type.getSuperclass()) {
                for (java.lang.reflect.Method method : type.getDeclaredMethods()) {
                    if (method.isSynthetic() || method.isBridge()) continue;
                    if (methodCount >= maxMethods) break;
                    if (methodCount++ > 0) out.append(";");
                    out.append(type.getSimpleName()).append(".")
                            .append(method.getName()).append("(");
                    Class<?>[] parameters = method.getParameterTypes();
                    for (int i = 0; i < parameters.length; i++) {
                        if (i > 0) out.append(",");
                        out.append(parameters[i].getName());
                    }
                    out.append("):").append(method.getReturnType().getName());
                }
            }
            if (methodCount >= maxMethods) out.append(";...");
            return out.append("}").toString();
        } catch (Throwable error) {
            return className + "=unavailable:" + error.getClass().getSimpleName();
        }
    }

    /**
     * Inspects only integer keys and bounded value metadata in the selected SparseArray.
     * String contents are never emitted; only length and coarse media/path indicators.
     */
    private static String describeSparseArrayMetadata(Object value) {
        if (!(value instanceof android.util.SparseArray)) return "sparse-unavailable";
        android.util.SparseArray<?> sparse = (android.util.SparseArray<?>) value;
        StringBuilder out = new StringBuilder("size=").append(sparse.size()).append("[");
        int limit = Math.min(8, sparse.size());
        for (int i = 0; i < limit; i++) {
            if (i > 0) out.append(",");
            Object item = sparse.valueAt(i);
            out.append("key=").append(sparse.keyAt(i)).append(":");
            if (item == null) {
                out.append("null");
            } else if (item instanceof String) {
                String s = (String) item;
                String lower = s.toLowerCase(java.util.Locale.ROOT);
                out.append("String(len=").append(s.length())
                        .append(",pathSep=").append(s.indexOf('/') >= 0 || s.indexOf(92) >= 0)
                        .append(",url=").append(lower.startsWith("http://")
                                || lower.startsWith("https://") || lower.startsWith("file://"))
                        .append(",videoExt=").append(lower.endsWith(".mp4")
                                || lower.endsWith(".mov") || lower.endsWith(".m4v")
                                || lower.endsWith(".3gp")).append(")");
            } else {
                out.append(item.getClass().getName());
            }
        }
        if (sparse.size() > limit) out.append(",...");
        return out.append("]").toString();
    }

    /**
     * Compares SparseArray strings against selected message-record identifiers.
     * Only match booleans are emitted; no identifier values are logged.
     */
    private static String describeSparseArrayCorrelations(Object sparseValue, Object record,
            Object mapValue) {
        if (!(sparseValue instanceof android.util.SparseArray)) return "sparse-unavailable";
        if (record == null) return "record-null";
        android.util.SparseArray<?> sparse = (android.util.SparseArray<?>) sparseValue;
        java.util.Map<?, ?> map = mapValue instanceof java.util.Map
                ? (java.util.Map<?, ?>) mapValue : null;
        String[] fields = {"field_imgPath", "field_content", "field_reserved"};
        StringBuilder out = new StringBuilder("size=").append(sparse.size());
        Object imagePath = readNativeField(record, "field_imgPath");
        int imagePathIndex = -1;
        int imagePathKey = Integer.MIN_VALUE;
        int mapKeySparseMatches = 0;
        for (int i = 0; i < sparse.size(); i++) {
            Object item = sparse.valueAt(i);
            if (imagePath instanceof String && imagePath.equals(item)) {
                imagePathIndex = i;
                imagePathKey = sparse.keyAt(i);
            }
            if (map != null && item != null && map.containsKey(item)) {
                mapKeySparseMatches++;
            }
        }
        for (String name : fields) {
            Object candidate = readNativeField(record, name);
            int matches = 0;
            if (candidate instanceof String) {
                for (int i = 0; i < sparse.size(); i++) {
                    if (candidate.equals(sparse.valueAt(i))) matches++;
                }
            }
            out.append(" ").append(name).append("Matches=").append(matches);
        }
        out.append(" imgPathSparseIndex=").append(imagePathIndex < 0 ? "none" : imagePathIndex)
                .append(" imgPathSparseKey=")
                .append(imagePathIndex < 0 ? "none" : imagePathKey)
                .append(" sparseValuesFoundInMap=").append(mapKeySparseMatches)
                .append(" mapAvailable=").append(map != null);
        if (map != null && imagePath instanceof String) {
            out.append(" imgPathIsMapKey=").append(map.containsKey(imagePath));
            Object mapped = map.get(imagePath);
            if (mapped instanceof java.lang.ref.WeakReference) {
                Object target = ((java.lang.ref.WeakReference<?>) mapped).get();
                out.append(" imgPathMapTarget=")
                        .append(target == null ? "cleared" : target.getClass().getName());
            } else {
                out.append(" imgPathMapTarget=")
                        .append(mapped == null ? "null" : mapped.getClass().getName());
            }
        }
        return out.toString();
    }

    /**
     * Inspects only the runtime classes/liveness of weak-reference targets.
     * Does not emit map keys, referent values, paths, URLs, or message content.
     */
    private static String describeWeakReferenceTargets(Object value) {
        if (!(value instanceof java.util.Map)) return "map-unavailable";
        java.util.Map<?, ?> map = (java.util.Map<?, ?>) value;
        StringBuilder out = new StringBuilder("size=").append(map.size()).append("[");
        int count = 0;
        for (Object entryValue : map.values()) {
            if (count >= 8) { out.append("..."); break; }
            if (count > 0) out.append(",");
            if (entryValue instanceof java.lang.ref.WeakReference) {
                Object target = ((java.lang.ref.WeakReference<?>) entryValue).get();
                out.append(target == null ? "cleared" : target.getClass().getName());
            } else {
                out.append(entryValue == null ? "null" : entryValue.getClass().getName());
            }
            count++;
        }
        return out.append("]").toString();
    }

    private static View findAncestorByClass(View target, String className) {
        for (View current = target; current != null;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            if (className.equals(current.getClass().getName())) return current;
        }
        return null;
    }

    /**
     * Describes a non-View tag object's declared member signatures only.
     * Never reads field values or invokes methods.
     */
    private static String describeDiagnosticObjectShape(Object value) {
        if (value == null) return "null";
        try {
            Class<?> type = value.getClass();
            StringBuilder out = new StringBuilder(type.getName()).append("{fields=");
            java.lang.reflect.Field[] fields = type.getDeclaredFields();
            int fieldCount = Math.min(fields.length, 24);
            for (int i = 0; i < fieldCount; i++) {
                if (i > 0) out.append(",");
                out.append(fields[i].getName()).append(":")
                        .append(fields[i].getType().getName());
            }
            if (fields.length > fieldCount) out.append(",...");
            out.append(";methods=");
            java.lang.reflect.Method[] methods = type.getDeclaredMethods();
            int methodCount = Math.min(methods.length, 28);
            for (int i = 0; i < methodCount; i++) {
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
            if (methods.length > methodCount) out.append(",...");
            return out.append("}").toString();
        } catch (Throwable error) {
            return value.getClass().getName() + "{shape-error="
                    + error.getClass().getSimpleName() + "}";
        }
    }

    /**
     * Logs signatures of non-platform types referenced by the video row tag.
     * This is class metadata only: no fields are read and no methods are invoked.
     */
    private static String describeDiagnosticTypeDependencies(Class<?> owner) {
        StringBuilder out = new StringBuilder("[");
        java.util.LinkedHashSet<Class<?>> types = new java.util.LinkedHashSet<>();
        try {
            for (java.lang.reflect.Field field : owner.getDeclaredFields()) {
                Class<?> type = field.getType();
                if (!type.isPrimitive() && !type.getName().startsWith("java.")
                        && !type.getName().startsWith("android.")) types.add(type);
            }
            for (java.lang.reflect.Method method : owner.getDeclaredMethods()) {
                Class<?> result = method.getReturnType();
                if (!result.isPrimitive() && result != Void.TYPE
                        && !result.getName().startsWith("java.")
                        && !result.getName().startsWith("android.")) types.add(result);
                for (Class<?> param : method.getParameterTypes()) {
                    if (!param.isPrimitive() && !param.getName().startsWith("java.")
                            && !param.getName().startsWith("android.")) types.add(param);
                }
            }
            int count = 0;
            for (Class<?> type : types) {
                if (count++ >= 12) { out.append("..."); break; }
                if (count > 1) out.append(";");
                out.append(type.getName()).append("{fields=");
                java.lang.reflect.Field[] fields = type.getDeclaredFields();
                int fc = Math.min(fields.length, 18);
                for (int i = 0; i < fc; i++) {
                    if (i > 0) out.append(",");
                    out.append(fields[i].getName()).append(":")
                            .append(fields[i].getType().getName());
                }
                if (fields.length > fc) out.append(",...");
                out.append(";methods=");
                java.lang.reflect.Method[] methods = type.getDeclaredMethods();
                int mc = Math.min(methods.length, 20);
                for (int i = 0; i < mc; i++) {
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
                if (methods.length > mc) out.append(",...");
                out.append("}");
            }
        } catch (Throwable error) {
            out.append("shape-error=").append(error.getClass().getSimpleName());
        }
        return out.append("]").toString();
    }

    /**
     * Focused read-only signatures for the video row's message/model classes.
     * This records class metadata only; it never reads instance fields or invokes methods.
     */
    private static void logVideoModelTypeShapes(ClassLoader loader) {
        String[] names = {"z61.l0", "ob6.p", "z61.k0", "kk0.r", "gp5.bc", "wn5.d", "gp5.ac", "dp5.a", "dp5.a1", "hp5.p0"};
        for (String name : names) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                StringBuilder out = new StringBuilder("[video-model-shape] ")
                        .append(type.getName()).append("{hierarchy=");
                Class<?> current = type;
                int depth = 0;
                while (current != null && current != Object.class && depth++ < 8) {
                    if (depth > 1) out.append("->");
                    out.append(current.getName()).append("[fields=");
                    java.lang.reflect.Field[] fields = current.getDeclaredFields();
                    int fieldCount = Math.min(fields.length, 64);
                    for (int i = 0; i < fieldCount; i++) {
                        if (i > 0) out.append(",");
                        out.append(fields[i].getName()).append(":")
                                .append(fields[i].getType().getName());
                    }
                    if (fields.length > fieldCount) out.append(",...");
                    out.append(";methods=");
                    java.lang.reflect.Method[] methods = current.getDeclaredMethods();
                    int methodCount = Math.min(methods.length, 64);
                    for (int i = 0; i < methodCount; i++) {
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
                    if (methods.length > methodCount) out.append(",...");
                    out.append("]");
                    current = current.getSuperclass();
                }
                diagnostic(out.append("}").toString());
            } catch (Throwable error) {
                diagnostic("[video-model-shape] " + name + " unavailable="
                        + error.getClass().getSimpleName());
            }
        }
    }

    private ChatMomentsShare() { }

    /**
     * Capture the exact message bubble under the user's initial touch. Activity
     * dispatch sees the original screen coordinates before WeChat's custom
     * long-press gesture handler consumes the sequence.
     */
    public static void onChatTouch(Activity activity, MotionEvent event) {
        if (activity == null || event == null || event.getActionMasked() != MotionEvent.ACTION_DOWN) return;
        try {
            View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            if (decor == null) {
                diagnostic("touch ACTION_DOWN decor=null activity=" + activity.getClass().getName());
                return;
            }
            int x = Math.round(event.getRawX());
            int y = Math.round(event.getRawY());
            int[] visited = new int[]{0};
            TextView bubble = findBubbleAtScreenPoint(decor, x, y, visited);
            int[] bubbleCount = new int[]{0};
            countVisibleBubbles(decor, bubbleCount, new int[]{0});
            String hitTarget = "none";
            String hitPath = "none";
            String mediaTree = "none";
            View touched = null;
            if (bubble == null) {
                // A long-press may land on the rounded bubble background or its
                // chat-row container rather than on MMNeat7extView itself.
                // Resolve the deepest view under the finger, then search only
                // its enclosing WeChat chat-item row for the actual text widget.
                touched = findViewAtScreenPoint(decor, x, y, new int[]{0});
                if (touched != null) {
                    hitTarget = touched.getClass().getName();
                    hitPath = describeViewPath(touched, 12);
                    mediaTree = describeChatItemTree(touched);
                    View current = touched;
                    for (int level = 0; current != null && level < 16; level++) {
                        if (current.getClass().getName().startsWith(
                                "com.tencent.mm.ui.chatting.viewitems.")) {
                            bubble = findBubbleInTree(current, new int[]{0});
                            if (bubble != null) break;
                        }
                        ViewParent parent = current.getParent();
                        current = parent instanceof View ? (View) parent : null;
                    }
                }
            }
            if (touched != null && bubble == null) {
                Object nativeMessage = ChatTimestamp.messageForView(touched);
                if (nativeMessage != null) {
                    Object type = readNativeField(nativeMessage, "field_type");
                    Object imagePath = readNativeField(nativeMessage, "field_imgPath");
                    diagnostic("media message resolved view=" + touched.getClass().getName()
                            + " messageClass=" + nativeMessage.getClass().getName()
                            + " type=" + (type instanceof Number ? type : "unknown")
                            + " imgPathPresent=" + (imagePath instanceof String
                                    && !((String) imagePath).isEmpty())
                            + " imgPathLength=" + (imagePath instanceof String
                                    ? ((String) imagePath).length() : -1));
                } else {
                    diagnostic("media message resolve miss hit=" + touched.getClass().getName());
                }
            }
            if (bubble == null) {
                diagnostic("touch ACTION_DOWN hit=none activity=" + activity.getClass().getName()
                        + " raw=" + x + "," + y + " decor=" + decor.getWidth() + "x"
                        + decor.getHeight() + " visited=" + visited[0]
                        + " visibleBubbleCount=" + bubbleCount[0] + " hitTarget=" + hitTarget
                        + " hitPath=" + hitPath
                        + " mediaTree=" + mediaTree);
                return;
            }
            CharSequence raw = bubble.getText();
            String value = raw == null ? "" : raw.toString().trim();
            if (value.isEmpty()) {
                diagnostic("touch ACTION_DOWN hit=MMNeat7extView textLength=0");
                return;
            }
            selectedValue = value;
            selectedAt = SystemClock.uptimeMillis();
            diagnostic("touch ACTION_DOWN cached=true textLength=" + value.length()
                    + " view=" + bubble.getClass().getName()
                    + " visited=" + visited[0] + " visibleBubbleCount=" + bubbleCount[0]);
        } catch (Throwable error) {
            diagnostic("touch ACTION_DOWN capture skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /** Reports safe media-locator metadata; never logs the actual path or hash. */
    private static String describeMediaLocator(Object value) {
        if (!(value instanceof String)) return "kind=" + (value == null ? "null" : value.getClass().getSimpleName());
        String locator = ((String) value).trim();
        if (locator.isEmpty()) return "empty";
        boolean absolute = locator.startsWith("/");
        boolean hasSeparator = locator.indexOf('/') >= 0 || locator.indexOf((char) 92) >= 0;
        String lower = locator.toLowerCase(java.util.Locale.ROOT);
        String extension = lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? "jpeg"
                : lower.endsWith(".png") ? "png"
                : lower.endsWith(".webp") ? "webp"
                : lower.endsWith(".mp4") ? "mp4"
                : lower.endsWith(".dat") ? "dat" : "none";
        java.io.File file = absolute ? new java.io.File(locator) : null;
        return "length=" + locator.length() + " absolute=" + absolute
                + " separator=" + hasSeparator + " extension=" + extension
                + " exists=" + (file != null && file.exists())
                + " file=" + (file != null && file.isFile())
                + " readable=" + (file != null && file.canRead())
                + " bytes=" + (file != null && file.isFile() ? file.length() : -1);
    }
    /** Invokes only the known zero-argument ViewModel accessor on the video widget. */
    private static Object invokeNativeNoArg(Object object, String name) {
        if (object == null || name == null) return null;
        for (Class<?> type = object.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            try {
                java.lang.reflect.Method method = type.getDeclaredMethod(name);
                if (method.getParameterTypes().length != 0) return null;
                method.setAccessible(true);
                return method.invoke(object);
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable error) {
                diagnostic("[video-accessor] name=" + name + " failed="
                        + error.getClass().getSimpleName());
                return null;
            }
        }
        return null;
    }

    private static Object readNativeField(Object object, String name) {
        if (object == null) return null;
        for (Class<?> type = object.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            try {
                java.lang.reflect.Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(object);
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable error) {
                return null;
            }
        }
        return null;
    }

    /** Counts visible message text widgets without reading their text or metadata. */
    private static void countVisibleBubbles(View view, int[] count, int[] visited) {
        if (view == null || visited[0]++ >= 2500 || view.getVisibility() != View.VISIBLE) return;
        if (BUBBLE_CLASS.equals(view.getClass().getName())) count[0]++;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                countVisibleBubbles(group.getChildAt(i), count, visited);
            }
        }
    }

    /** Capture directly from the actual WeChat message text view receiving touch. */
    public static void onBubbleTouch(View target, MotionEvent event) {
        if (target == null || event == null
                || event.getActionMasked() != MotionEvent.ACTION_DOWN
                || !BUBBLE_CLASS.equals(target.getClass().getName())
                || !(target instanceof TextView)) return;
        try {
            CharSequence raw = ((TextView) target).getText();
            String value = raw == null ? "" : raw.toString().trim();
            if (value.isEmpty()) {
                diagnostic("bubble ACTION_DOWN received view=" + target.getClass().getName()
                        + " textLength=0");
                return;
            }
            selectedValue = value;
            selectedAt = SystemClock.uptimeMillis();
            diagnostic("bubble ACTION_DOWN cached=true textLength=" + value.length()
                    + " view=" + target.getClass().getName());
        } catch (Throwable error) {
            diagnostic("exact bubble touch capture skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /** Describes view ancestry and screen bounds without reading message content. */
    private static String describeViewPath(View view, int maxLevels) {
        StringBuilder out = new StringBuilder();
        View current = view;
        for (int level = 0; current != null && level < maxLevels; level++) {
            if (level > 0) out.append(">");
            int[] location = new int[2];
            current.getLocationOnScreen(location);
            out.append(current.getClass().getName())
                    .append("@").append(location[0]).append(",").append(location[1])
                    .append(",").append(current.getWidth()).append("x").append(current.getHeight());
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return out.toString();
    }

    /**
     * Read-only media-row probe for image/video messages. It emits view class names,
     * resource entry names, dimensions and tag class names only; never reads message
     * text, file paths, URLs, account identifiers, or tag values.
     */
    private static String describeChatItemTree(View touched) {
        if (touched == null) return "none";
        // Describe the actual hit subtree first. Dumping from the decor root
        // walks unrelated LauncherUI/taskbar children before reaching chat rows.
        StringBuilder out = new StringBuilder("hitSubtree=");
        appendMediaTree(touched, out, new int[]{0});
        out.append(";ancestors=");
        View current = touched;
        for (int level = 0; current != null && level < 12; level++) {
            if (level > 0) out.append(">");
            out.append(current.getClass().getName())
                    .append("@").append(current.getWidth()).append("x")
                    .append(current.getHeight());
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return out.toString();
    }

    private static void appendMediaTree(View view, StringBuilder out, int[] visited) {
        if (view == null || visited[0] >= 180) return;
        visited[0]++;
        if (out.length() > 0) out.append(";");
        out.append(view.getClass().getName());
        int id = view.getId();
        if (id != View.NO_ID) {
            try {
                out.append("#").append(view.getResources().getResourceEntryName(id));
            } catch (Throwable ignored) {
                out.append("#id").append(id);
            }
        }
        int[] location = new int[2];
        try { view.getLocationOnScreen(location); } catch (Throwable ignored) { }
        out.append("@").append(location[0]).append(",").append(location[1])
                .append(":").append(view.getWidth()).append("x").append(view.getHeight())
                .append(view.getVisibility() == View.VISIBLE ? "[V]" : "[H]");
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            out.append("{children=").append(group.getChildCount()).append("}");
            for (int i = 0; i < group.getChildCount() && visited[0] < 180; i++) {
                appendMediaTree(group.getChildAt(i), out, visited);
            }
        }
        // Deliberately omit text, content descriptions, tags and image contents.
    }

    /** Finds the deepest visible view whose on-screen bounds contain the touch. */
    private static View findViewAtScreenPoint(View view, int x, int y, int[] visited) {
        if (view == null || visited[0]++ > 2500 || view.getVisibility() != View.VISIBLE) return null;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        if (x < location[0] || y < location[1]
                || x >= location[0] + view.getWidth()
                || y >= location[1] + view.getHeight()) return null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View found = findViewAtScreenPoint(group.getChildAt(i), x, y, visited);
                if (found != null) return found;
            }
        }
        return view;
    }

    private static TextView findBubbleAtScreenPoint(View view, int x, int y, int[] visited) {
        if (view == null || visited[0]++ > 2500 || view.getVisibility() != View.VISIBLE) return null;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        if (x < location[0] || y < location[1]
                || x >= location[0] + view.getWidth()
                || y >= location[1] + view.getHeight()) return null;
        if (BUBBLE_CLASS.equals(view.getClass().getName()) && view instanceof TextView) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            // Reverse drawing order: the topmost child is the best hit target.
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                TextView found = findBubbleAtScreenPoint(group.getChildAt(i), x, y, visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Remember only the selected message TextView; do not read its contents here. */
    public static void onLongPress(View target) {
        captureFromView(target, "long-press");
        if (target == null) return;
        try {
            // Resolve from the actual long-press receiver, not Activity-level
            // coordinate hit-testing. WeChat 8.0.80 may wrap chat content in
            // a multitask container whose transformed bounds obscure the row.
            Object message = ChatTimestamp.messageForView(target);
            if (message == null) {
                selectedMessage = null;
                selectedMessageType = Integer.MIN_VALUE;
                selectedMessageAt = 0L;
                diagnostic("long-press message resolve miss view="
                        + target.getClass().getName()
                        + " path=" + describeViewPath(target, 10));
                return;
            }
            Object type = readNativeField(message, "field_type");
            Object imagePath = readNativeField(message, "field_imgPath");
            selectedMessage = message;
            selectedMessageType = type instanceof Number
                    ? ((Number) type).intValue() : Integer.MIN_VALUE;
            selectedMessageAt = SystemClock.uptimeMillis();
            diagnostic("long-press message resolved view=" + target.getClass().getName()
                    + " messageClass=" + message.getClass().getName()
                    + " type=" + (type instanceof Number ? type : "unknown")
                    + " imgPathPresent=" + (imagePath instanceof String
                            && !((String) imagePath).isEmpty())
                    + " imgPathLength=" + (imagePath instanceof String
                            ? ((String) imagePath).length() : -1));
            diagnostic("media locator metadata " + describeMediaLocator(imagePath));
        } catch (Throwable error) {
            diagnostic("long-press message resolve skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /**
     * Inject beside the native "收藏" item. Menu visibility must not depend on
     * whether the long-press receiver was the actual text view.
     */
    public static void preparePopup(PopupWindow popup) {
        preparePopup(popup, null);
    }

    /**
     * A PopupWindow shown as a dropdown retains the chat view used as its anchor.
     * In WeChat this is a more reliable association with the pressed message than
     * relying on View.performLongClick dispatch through the Android base class.
     */
    public static void preparePopup(PopupWindow popup, View anchor) {
        if (popup == null) return;
        try {
            View root = popup.getContentView();
            diagnostic("PopupWindow show observed anchor="
                    + (anchor == null ? "null" : anchor.getClass().getName())
                    + " content=" + (root == null ? "null" : root.getClass().getName()));
            captureFromAnchor(anchor);
            if (root != null) prepareMenuRoot(root, popup);
        } catch (Throwable error) {
            diagnostic("popup inspection skipped kind=" + error.getClass().getSimpleName());
        }
    }

    /** Capture the visible text bubble from the actual dropdown anchor, if present. */
    private static void captureFromAnchor(View anchor) {
        captureFromView(anchor, "popup-anchor");
    }

    private static void captureFromView(View source, String via) {
        if (source == null) return;
        try {
            // In WeChat 8.0.80 the long-press callback can pass the message
            // widget itself. MMNeat7extView is not guaranteed to extend
            // android.widget.TextView, so do not search its children first.
            if (BUBBLE_CLASS.equals(source.getClass().getName())) {
                String directValue = readBubbleText(source);
                if (directValue != null && !directValue.trim().isEmpty()) {
                    String value = directValue.trim();
                    selectedValue = value;
                    selectedAt = SystemClock.uptimeMillis();
                    diagnostic("message text cached via=" + via
                            + "-direct-bubble view=" + source.getClass().getName()
                            + " length=" + value.length());
                } else {
                    diagnostic(via + " capture miss: direct message view text unavailable"
                            + " view=" + source.getClass().getName());
                }
                return;
            }
            TextView candidate = findSelectedBubbleText(source);
            if (candidate == null) candidate = findBestTextInTree(source, new TextView[]{null}, new int[]{-1}, new int[]{0});
            if (candidate == null) {
                diagnostic(via + " capture miss: no message text view; root="
                        + source.getClass().getName());
                return;
            }
            CharSequence raw = candidate.getText();
            String value = raw == null ? "" : raw.toString().trim();
            if (value.isEmpty()) {
                diagnostic(via + " capture miss: selected TextView is empty; view="
                        + candidate.getClass().getName());
                return;
            }
            selectedValue = value;
            selectedAt = SystemClock.uptimeMillis();
            diagnostic("message text cached via=" + via
                    + " view=" + candidate.getClass().getName()
                    + " length=" + value.length());
        } catch (Throwable error) {
            android.util.Log.w(TAG, via + " capture skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /** Called from WindowManagerGlobal.addView with the actual PopupDecorView. */
    public static void prepareWindowRoot(View decorRoot) {
        if (decorRoot == null) return;
        try {
            diagnostic("Window root inspection reached root="
                    + decorRoot.getClass().getName()
                    + " children=" + (decorRoot instanceof ViewGroup
                            ? ((ViewGroup) decorRoot).getChildCount() : 0));
            prepareMenuRoot(decorRoot, null);
        } catch (Throwable error) {
            diagnostic("window menu inspection skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    private static void prepareMenuRoot(View root, PopupWindow popup) {
        if (root.findViewWithTag(ITEM_TAG) != null) {
            android.util.Log.d(TAG, "share item already present root=" + root.getClass().getName());
            return;
        }
        TextView favoriteLabel = findFavoriteLabel(root, new int[]{0});
        if (favoriteLabel == null) {
            diagnostic("menu tree inspected but 收藏 label absent root="
                    + root.getClass().getName()
                    + " candidates=" + describeNewMenuLabels(root));
            return;
        }
        diagnostic("favorite menu label matched view="
                + favoriteLabel.getClass().getName() + " id=" + favoriteLabel.getId());
        ViewGroup nativeItem = clickableAncestor(favoriteLabel);
        if (nativeItem == null || !(nativeItem.getParent() instanceof ViewGroup)) {
            diagnostic("收藏 label found but clickable row/container missing"
                    + " labelParent=" + (favoriteLabel.getParent() == null ? "null"
                            : favoriteLabel.getParent().getClass().getName()));
            return;
        }
        ViewGroup parent = (ViewGroup) nativeItem.getParent();
        android.util.Log.i(TAG, "native favorite item resolved item="
                + nativeItem.getClass().getName() + " parent=" + parent.getClass().getName()
                + " index=" + parent.indexOfChild(nativeItem)
                + " clickable=" + nativeItem.isClickable());

        LinearLayout item = new LinearLayout(root.getContext());
        item.setTag(ITEM_TAG);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setMinimumWidth(nativeItem.getMinimumWidth());
        item.setMinimumHeight(nativeItem.getMinimumHeight());
        copyPadding(nativeItem, item);
        Drawable background = nativeItem.getBackground();
        try {
            if (background != null && background.getConstantState() != null) {
                item.setBackground(background.getConstantState()
                        .newDrawable(root.getResources()).mutate());
            }
        } catch (Throwable ignored) { }
        item.setClickable(true);
        item.setFocusable(true);
        item.setEnabled(true);
        item.setContentDescription("分享到朋友圈");

        ImageView icon = new ImageView(root.getContext());
        icon.setImageResource(android.R.drawable.ic_menu_share);
        icon.setColorFilter(favoriteLabel.getCurrentTextColor());
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconSize = dp(root, 24);
        ImageView nativeIcon = findIcon(nativeItem, new int[]{0});
        LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(iconSize, iconSize);
        if (nativeIcon != null && nativeIcon.getLayoutParams() != null) {
            ViewGroup.LayoutParams lp = nativeIcon.getLayoutParams();
            if (lp.width > 0) iconParams.width = lp.width;
            if (lp.height > 0) iconParams.height = lp.height;
        }
        iconParams.gravity = Gravity.CENTER_HORIZONTAL;
        iconParams.bottomMargin = dp(root, 4);
        item.addView(icon, iconParams);

        TextView title = new TextView(root.getContext());
        title.setText("分享到朋友圈");
        title.setTextColor(favoriteLabel.getTextColors());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, favoriteLabel.getTextSize());
        title.setTypeface(favoriteLabel.getTypeface());
        title.setGravity(favoriteLabel.getGravity());
        title.setIncludeFontPadding(favoriteLabel.getIncludeFontPadding());
        title.setMaxLines(1);
        title.setMinHeight(favoriteLabel.getMinimumHeight());
        title.setMinWidth(favoriteLabel.getMinimumWidth());
        title.setPadding(favoriteLabel.getPaddingLeft(), favoriteLabel.getPaddingTop(),
                favoriteLabel.getPaddingRight(), favoriteLabel.getPaddingBottom());
        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.gravity = Gravity.CENTER_HORIZONTAL;
        item.addView(title, titleParams);

        item.setOnClickListener(v -> {
            try { if (popup != null) popup.dismiss(); }
            catch (Throwable ignored) { }
            shareSelected(root);
        });

        ViewGroup.LayoutParams original = nativeItem.getLayoutParams();
        ViewGroup.LayoutParams params;
        if (parent instanceof LinearLayout && original instanceof LinearLayout.LayoutParams) {
            params = new LinearLayout.LayoutParams((LinearLayout.LayoutParams) original);
        } else if (original != null) {
            params = new ViewGroup.LayoutParams(original);
        } else {
            params = new ViewGroup.LayoutParams(
                    nativeItem.getWidth() > 0 ? nativeItem.getWidth() : dp(root, 64),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (params.width == ViewGroup.LayoutParams.WRAP_CONTENT && nativeItem.getWidth() > 0) {
            params.width = nativeItem.getWidth();
        }
        int index = Math.max(0, parent.indexOfChild(nativeItem) + 1);
        parent.addView(item, Math.min(index, parent.getChildCount()), params);
        item.bringToFront();
        diagnostic("menu item inserted root=" + root.getClass().getName()
                + " parent=" + parent.getClass().getName());
    }

    /**
     * Logs only action labels inside the new WeChat context-menu container.
     * The scan is limited to gl5.z3 so chat content outside the menu is never read.
     */
    private static String describeNewMenuLabels(View root) {
        View menu = findMenuContainer(root, new int[]{0});
        if (menu == null) return "gl5.z3=absent";
        StringBuilder out = new StringBuilder("gl5.z3[");
        appendMenuLabels(menu, out, new int[]{0});
        return out.append("]").toString();
    }

    private static View findMenuContainer(View view, int[] visited) {
        if (view == null || visited[0]++ >= 120) return null;
        if ("gl5.z3".equals(view.getClass().getName())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findMenuContainer(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void appendMenuLabels(View view, StringBuilder out, int[] visited) {
        if (view == null || visited[0]++ >= 40) return;
        if (view instanceof TextView) {
            CharSequence label = ((TextView) view).getText();
            out.append(view.getClass().getSimpleName()).append("=")
                    .append(label == null ? "<null>" : label.toString().trim())
                    .append(";");
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                appendMenuLabels(group.getChildAt(i), out, visited);
            }
        }
    }

    private static TextView findFavoriteLabel(View view, int[] visited) {
        if (view == null || visited[0]++ >= 260) return null;
        if (view instanceof TextView) {
            CharSequence value = ((TextView) view).getText();
            if (value != null && "收藏".contentEquals(value.toString().trim())) {
                return (TextView) view;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findFavoriteLabel(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * Copies the extracted MP4 into the host app's MediaStore collection and
     * returns a content:// URI. Because this code executes with WeChat's Context,
     * the row is owned by WeChat and can be opened by its Moments composer.
     */
    private static Uri publishVideoToMediaStore(Context context, File source)
            throws java.io.IOException {
        if (source == null || !source.isFile() || source.length() <= 0L
                || source.length() > 64L * 1024L * 1024L) {
            throw new java.io.IOException("invalid extracted video");
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME,
                "WeChatPlus-" + System.currentTimeMillis() + ".mp4");
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.Video.Media.RELATIVE_PATH,
                    "Movies/WeChatPlus");
            values.put(MediaStore.Video.Media.IS_PENDING, 1);
        }
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        Uri published = context.getContentResolver().insert(collection, values);
        if (published == null) throw new java.io.IOException("MediaStore insert failed");
        boolean complete = false;
        try (FileInputStream input = new FileInputStream(source);
             OutputStream output = context.getContentResolver().openOutputStream(published, "w")) {
            if (output == null) throw new java.io.IOException("MediaStore output unavailable");
            byte[] buffer = new byte[64 * 1024];
            int count;
            long copied = 0L;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
                copied += count;
            }
            output.flush();
            if (copied != source.length()) {
                throw new java.io.IOException("MediaStore size mismatch");
            }
        } catch (Throwable error) {
            try { context.getContentResolver().delete(published, null, null); }
            catch (Throwable ignored) { }
            if (error instanceof java.io.IOException) throw (java.io.IOException) error;
            throw new java.io.IOException("MediaStore copy failed", error);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Video.Media.IS_PENDING, 0);
            int updated = context.getContentResolver().update(published, ready, null, null);
            if (updated <= 0) {
                try { context.getContentResolver().delete(published, null, null); }
                catch (Throwable ignored) { }
                throw new java.io.IOException("MediaStore publish failed");
            }
        }
        complete = true;
        diagnostic("[video-share] content URI published bytes=" + source.length()
                + " authority=" + published.getAuthority());
        return published;
    }

    /** Read the chosen bubble text only after the user taps our menu item. */
    private static void shareSelected(View root) {
        Object message = selectedMessage;
        long messageAgeMs = selectedMessageAt == 0L ? -1L
                : SystemClock.uptimeMillis() - selectedMessageAt;
        if (messageAgeMs < 0L || messageAgeMs > 30000L) {
            selectedMessage = null;
            selectedMessageType = Integer.MIN_VALUE;
            selectedMessageAt = 0L;
            message = null;
        }
        if (message != null) {
            diagnostic("share click has native message cache type=" + selectedMessageType
                    + " ageMs=" + messageAgeMs + " messageClass="
                    + message.getClass().getName());
            diagnostic("share click media locator "
                    + describeMediaLocator(readNativeField(message, "field_imgPath")));
            if (selectedMessageType == 43) {
                File extracted = extractPendingVideo(root.getContext());
                if (extracted == null) {
                    toast(root, "视频源已过期或提取失败，请重新播放视频后再长按分享");
                    return;
                }
                try {
                    // Diagnostic hand-off only: open WeChat's native Moments
                    // composer with the verified local MP4. Never auto-submit.
                    Intent videoIntent = new Intent(Intent.ACTION_SEND);
                    videoIntent.setComponent(new ComponentName("com.tencent.mm",
                            "com.tencent.mm.ui.tools.ShareToTimeLineUI"));
                    videoIntent.setType("video/mp4");
                    Context context = root.getContext();
                    // Publish a readable content:// URI owned by the host WeChat
                    // package. A file:// URI does not provide a reliable cross-process
                    // read grant on modern Android, even when the composer opens.
                    Uri videoUri = publishVideoToMediaStore(context, extracted);
                    videoIntent.putExtra(Intent.EXTRA_STREAM, videoUri);
                    videoIntent.setClipData(ClipData.newUri(
                            context.getContentResolver(), "WeChatPlus video", videoUri));
                    videoIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Context launchContext = context;
                    while (launchContext instanceof ContextWrapper
                            && !(launchContext instanceof Activity)) {
                        Context next = ((ContextWrapper) launchContext).getBaseContext();
                        if (next == launchContext) break;
                        launchContext = next;
                    }
                    android.content.ComponentName resolved = videoIntent.resolveActivity(
                            context.getPackageManager());
                    diagnostic("[video-share] launch preflight"
                            + " context=" + context.getClass().getName()
                            + " launchContext=" + launchContext.getClass().getName()
                            + " isActivity=" + (launchContext instanceof Activity)
                            + " resolved=" + (resolved == null ? "null" : resolved.flattenToShortString())
                            + " mime=video/mp4 bytes=" + extracted.length()
                            + " uriScheme=" + videoUri.getScheme());
                    diagnostic("[video-share] startActivity begin");
                    if (launchContext instanceof Activity) {
                        ((Activity) launchContext).startActivity(videoIntent);
                    } else {
                        context.startActivity(videoIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    }
                    diagnostic("[video-share] startActivity returned"
                            + " autoSubmit=false readGrant=true");
                    toast(root, "已尝试打开朋友圈视频编辑页，请检查页面");
                } catch (Throwable launchError) {
                    diagnostic("[video-share] composer launch failed kind="
                            + launchError.getClass().getName()
                            + " message=" + String.valueOf(launchError.getMessage()));
                    for (StackTraceElement frame : launchError.getStackTrace()) {
                        diagnostic("[video-share] launch stack " + frame.toString());
                        if (frame.getClassName().startsWith("com.tencent.mm")) break;
                    }
                    toast(root, "视频已提取，但微信未能打开视频编辑页");
                }
                return;
            }
            if (selectedMessageType != 1 && selectedMessageType != 0) {
                toast(root, "已识别媒体消息，暂不支持该类型");
                return;
            }
        }
        String text = selectedValue;
        long ageMs = selectedAt == 0L ? -1L : SystemClock.uptimeMillis() - selectedAt;
        if (text == null || text.trim().isEmpty() || ageMs < 0L || ageMs > 30000L) {
            diagnostic("share click rejected: cached=" + (text != null && !text.trim().isEmpty())
                    + " ageMs=" + ageMs + " reason="
                    + (text == null || text.trim().isEmpty() ? "empty" : "expired"));
            toast(root, "请重新长按一条文字消息");
            return;
        }
        diagnostic("share click accepted: textLength=" + text.length() + " ageMs=" + ageMs);
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setComponent(new ComponentName("com.tencent.mm",
                    "com.tencent.mm.ui.tools.ShareToTimeLineUI"));
            // WeChat's Moments receiver expects image/* even for a text-only post.
            // Kdescription carries the caption; Ksnsupload_empty_img marks the
            // intentional no-image case. Keep EXTRA_TEXT for compatibility.
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_TEXT, text);
            intent.putExtra("Kdescription", text);
            intent.putExtra("Ksnsupload_empty_img", true);
            Context context = root.getContext();
            Context launchContext = context;
            while (launchContext instanceof ContextWrapper
                    && !(launchContext instanceof Activity)) {
                Context next = ((ContextWrapper) launchContext).getBaseContext();
                if (next == launchContext) break;
                launchContext = next;
            }
            if (launchContext instanceof Activity) {
                ((Activity) launchContext).startActivity(intent);
            } else {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            android.util.Log.i(TAG, "native Moments composer launch requested textLength="
                    + text.length());
        } catch (Throwable error) {
            android.util.Log.w(TAG, "native Moments composer launch failed kind="
                    + error.getClass().getSimpleName());
            toast(root, "暂时无法打开微信朋友圈编辑页");
        }
    }

    /** Reads the message widget directly, including WeChat's custom non-TextView widget. */
    private static String readBubbleText(View source) {
        if (source instanceof TextView) {
            CharSequence value = ((TextView) source).getText();
            return value == null ? "" : value.toString();
        }

        // MMNeat7extView in this WeChat build is not a TextView and exposes no
        // getText() method. Ask Android's accessibility representation first.
        try {
            AccessibilityNodeInfo node = source.createAccessibilityNodeInfo();
            if (node != null) {
                CharSequence value = node.getText();
                if (value != null && !value.toString().trim().isEmpty()) {
                    String result = value.toString();
                    diagnostic("direct bubble text read via=accessibility length=" + result.length());
                    return result;
                }
                CharSequence description = node.getContentDescription();
                if (description != null && !description.toString().trim().isEmpty()) {
                    String result = description.toString();
                    diagnostic("direct bubble text read via=accessibility-description length=" + result.length());
                    return result;
                }
            }
        } catch (Throwable error) {
            diagnostic("direct bubble accessibility read failed kind="
                    + error.getClass().getSimpleName());
        }

        // Try only conventional, zero-argument text accessors. Do not invoke
        // arbitrary methods on WeChat's view object.
        String[] getterNames = {"getText", "getTextContent", "getPlainText",
                "getTextString", "getContentText", "getSpannableText"};
        Class<?> type = source.getClass();
        while (type != null && type != Object.class) {
            for (String getterName : getterNames) {
                try {
                    java.lang.reflect.Method method = type.getDeclaredMethod(getterName);
                    if (method.getParameterTypes().length != 0) continue;
                    Class<?> resultType = method.getReturnType();
                    if (!CharSequence.class.isAssignableFrom(resultType)
                            && resultType != String.class) continue;
                    method.setAccessible(true);
                    Object value = method.invoke(source);
                    if (value != null && !value.toString().trim().isEmpty()) {
                        String result = value.toString();
                        diagnostic("direct bubble text read via=method:" + getterName
                                + " length=" + result.length());
                        return result;
                    }
                } catch (NoSuchMethodException ignored) {
                } catch (Throwable error) {
                    diagnostic("direct bubble getter failed name=" + getterName
                            + " kind=" + error.getClass().getSimpleName());
                }
            }

            // Some WeChat custom text widgets keep their rendered source in a
            // CharSequence/String field instead of exposing a getter.
            try {
                for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                    Class<?> fieldType = field.getType();
                    if (!CharSequence.class.isAssignableFrom(fieldType)
                            && fieldType != String.class) continue;
                    try {
                        field.setAccessible(true);
                        Object value = field.get(source);
                        if (value != null && !value.toString().trim().isEmpty()) {
                            String result = value.toString();
                            diagnostic("direct bubble text read via=field:"
                                    + type.getSimpleName() + "." + field.getName()
                                    + " length=" + result.length());
                            return result;
                        }
                    } catch (Throwable ignored) { }
                }
            } catch (Throwable ignored) { }
            type = type.getSuperclass();
        }

        diagnostic("direct bubble text unavailable view=" + source.getClass().getName()
                + " accessibility=empty; inspect custom widget internals required");
        return "";
    }

    private static TextView findSelectedBubbleText(View target) {
        View current = target;
        for (int level = 0; current != null && level < 5; level++) {
            TextView found = findBubbleInTree(current, new int[]{0});
            if (found != null) return found;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    /**
     * Fallback for WeChat builds where the pressed row/anchor is not itself the
     * MMNeat7extView. Prefer the longest visible non-menu TextView in that row.
     */
    private static TextView findBestTextInTree(View view, TextView[] best, int[] bestScore, int[] visited) {
        if (view == null || visited[0]++ > 500) return best[0];
        if (view instanceof TextView && view.getVisibility() == View.VISIBLE) {
            TextView textView = (TextView) view;
            CharSequence raw = textView.getText();
            String value = raw == null ? "" : raw.toString().trim();
            if (isEligibleMessageText(value)) {
                int score = value.length();
                String className = view.getClass().getName();
                if (className.contains("Neat") || className.contains("Chatting")) score += 1000;
                if (score > bestScore[0] || best[0] == null) {
                    best[0] = textView;
                    bestScore[0] = score;
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                findBestTextInTree(group.getChildAt(i), best, bestScore, visited);
            }
        }
        return best[0];
    }

    private static boolean isEligibleMessageText(String value) {
        if (value == null || value.isEmpty()) return false;
        switch (value) {
            case "复制": case "转发": case "收藏": case "删除": case "多选":
            case "引用": case "提醒": case "连续朗读": case "翻译": case "搜一搜":
            case "分享到朋友圈": case "撤回": case "编辑":
                return false;
            default:
                return value.length() >= 2;
        }
    }

    private static TextView findBubbleInTree(View view, int[] visited) {
        if (view == null || visited[0]++ >= 120) return null;
        if (view instanceof TextView && BUBBLE_CLASS.equals(view.getClass().getName())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findBubbleInTree(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean insideChatItem(View view) {
        View current = view;
        for (int i = 0; current != null && i < 10; i++) {
            String name = current.getClass().getName();
            if (name.startsWith("com.tencent.mm.ui.chatting.viewitems.")) return true;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static TextView findLabel(View view, String label, int[] visited) {
        if (view == null || visited[0]++ >= 120) return null;
        if (view instanceof TextView && label.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findLabel(group.getChildAt(i), label, visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ViewGroup clickableAncestor(View view) {
        View current = view;
        for (int i = 0; current != null && i < 5; i++) {
            if (current instanceof ViewGroup && current.isClickable()) {
                return (ViewGroup) current;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private static ImageView findIcon(View view, int[] visited) {
        if (view == null || visited[0]++ >= 60) return null;
        if (view instanceof ImageView && ((ImageView) view).getDrawable() != null) {
            return (ImageView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView found = findIcon(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void copyPadding(View from, View to) {
        to.setPadding(from.getPaddingLeft(), from.getPaddingTop(),
                from.getPaddingRight(), from.getPaddingBottom());
    }

    private static int dp(View view, float value) {
        return (int) (view.getResources().getDisplayMetrics().density * value + 0.5f);
    }

    private static void toast(View root, String message) {
        try { Toast.makeText(root.getContext(), message, Toast.LENGTH_SHORT).show(); }
        catch (Throwable ignored) { }
    }

    /** Keeps the inserted item the same measured width as the native template. */
    private static final class MatchedWidthItem extends LinearLayout {
        private final View template;
        private final LinearLayout row;
        MatchedWidthItem(View template, LinearLayout row) {
            super(template.getContext());
            this.template = template;
            this.row = row;
        }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            ViewGroup.LayoutParams own = getLayoutParams();
            if (row.getOrientation() == LinearLayout.HORIZONTAL
                    && template.getParent() == row
                    && own instanceof LinearLayout.LayoutParams
                    && own.width == ViewGroup.LayoutParams.WRAP_CONTENT
                    && ((LinearLayout.LayoutParams) own).weight == 0f
                    && View.MeasureSpec.getMode(widthSpec) != View.MeasureSpec.EXACTLY) {
                int width = template.getMeasuredWidth();
                if (width > 0) {
                    if (View.MeasureSpec.getMode(widthSpec) == View.MeasureSpec.AT_MOST) {
                        width = Math.min(width, View.MeasureSpec.getSize(widthSpec));
                    }
                    if (width > 0) widthSpec = View.MeasureSpec.makeMeasureSpec(
                            width, View.MeasureSpec.EXACTLY);
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }
}
