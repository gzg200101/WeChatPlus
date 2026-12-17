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

    private boolean isAllowed(Uri uri) {
        return isWeChatCaller()
                && uri != null
                && "content".equals(uri.getScheme())
                && getContext() != null
                && (getContext().getPackageName() + ".video-share").equals(uri.getAuthority())
                && uri.getPathSegments().size() == 1
                && FILE_NAME.equals(uri.getLastPathSegment());
    }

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
        if (!isAllowed(uri) || !"r".equals(mode)) {
            throw new FileNotFoundException("unsupported video URI or mode");
        }
        File file = selectedVideo();
        Log.i(TAG, "openFile granted-read request bytes=" + file.length());
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        return isAllowed(uri) ? "video/mp4" : null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        if (!isAllowed(uri)) return null;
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
            Log.w(TAG, "query unavailable");
            return null;
        }
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection,
            String[] selectionArgs) { return 0; }
}
