package com.gzg200101.wechatplus;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.Binder;
import android.provider.OpenableColumns;
import android.util.Log;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Exposes only the currently selected MP4 in the app's private cache.
 * The provider is not exported; access is granted per-URI by the share Intent.
 */
public final class VideoShareProvider extends ContentProvider {
    private static final String TAG = "WeChatPlusVideoShare";
    private static final String FILE_NAME = "selected-video.mp4";

    public interface Logger { void log(String message); }
    private static volatile Logger diagnosticLogger;

    public static void setLogger(Logger logger) { diagnosticLogger = logger; }

    private static void diagnostic(String message) {
        Logger logger = diagnosticLogger;
        if (logger != null) {
            try { logger.log(message); return; } catch (Throwable ignored) { }
        }
        Log.i(TAG, message);
    }

    private String callerPackages() {
        if (getContext() == null) return "context-null";
        String[] names = getContext().getPackageManager()
                .getPackagesForUid(Binder.getCallingUid());
        if (names == null) return "none";
        return java.util.Arrays.toString(names);
    }

    @Override public boolean onCreate() { return true; }

    private boolean isWeChatCaller() {
        if (getContext() == null) return false;
        String[] packages = getContext().getPackageManager()
                .getPackagesForUid(Binder.getCallingUid());
        if (packages == null) return false;
        for (String name : packages) {
            if ("com.tencent.mm".equals(name)) return true;
        }
        return false;
    }

    private String rejectionReason(Uri uri) {
        if (getContext() == null) return "context-null";
        if (!isWeChatCaller()) return "caller-not-wechat";
        if (uri == null) return "uri-null";
        if (!"content".equals(uri.getScheme())) return "scheme";
        if (!(getContext().getPackageName() + ".video-share").equals(uri.getAuthority()))
            return "authority";
        if (uri.getPathSegments().size() != 1
                || !FILE_NAME.equals(uri.getLastPathSegment())) return "path";
        return null;
    }

    private boolean isAllowed(Uri uri) { return rejectionReason(uri) == null; }

    private File selectedVideo() throws FileNotFoundException {
        File dir = new File(getContext().getCacheDir(), "wechatplus-media-test");
        File file = new File(dir, FILE_NAME);
        try {
            String expected = new File(dir, FILE_NAME).getCanonicalPath();
            if (!file.isFile() || !file.canRead()
                    || !expected.equals(file.getCanonicalPath())
                    || file.length() <= 0L || file.length() > 64L * 1024L * 1024L) {
                throw new FileNotFoundException("selected video unavailable");
            }
            return file;
        } catch (java.io.IOException error) {
            FileNotFoundException wrapped = new FileNotFoundException("selected video path invalid");
            wrapped.initCause(error);
            throw wrapped;
        }
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String reject = rejectionReason(uri);
        diagnostic("openFile called uid=" + Binder.getCallingUid()
                + " packages=" + callerPackages() + " mode=" + mode
                + " allowed=" + (reject == null) + " reason=" + reject);
        if (reject != null || !"r".equals(mode)) {
            throw new FileNotFoundException("unsupported video URI or mode");
        }
        File file = selectedVideo();
        diagnostic("openFile success bytes=" + file.length()
                + " readable=" + file.canRead());
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        String reject = rejectionReason(uri);
        diagnostic("getType uid=" + Binder.getCallingUid()
                + " packages=" + callerPackages() + " allowed=" + (reject == null)
                + " reason=" + reject);
        return reject == null ? "video/mp4" : null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        String reject = rejectionReason(uri);
        diagnostic("query uid=" + Binder.getCallingUid()
                + " packages=" + callerPackages() + " allowed=" + (reject == null)
                + " reason=" + reject);
        if (reject != null) return null;
        try {
            File file = selectedVideo();
            String[] columns = projection == null
                    ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
                    : projection;
            MatrixCursor cursor = new MatrixCursor(columns, 1);
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) row[i] = FILE_NAME;
                else if (OpenableColumns.SIZE.equals(columns[i])) row[i] = file.length();
            }
            cursor.addRow(row);
            return cursor;
        } catch (FileNotFoundException error) {
            diagnostic("query unavailable kind=FileNotFoundException");
            return null;
        }
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection,
            String[] selectionArgs) { return 0; }
}
