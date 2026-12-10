package net.fahmed.gameupdater;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** Hands one downloaded APK to the phone's installer as a content:// URI. */
public class ApkProvider extends ContentProvider {

    static final String AUTHORITY = "net.fahmed.gameupdater.apks";

    static Uri uriFor(String fileName) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath("apk")
                .appendPath(fileName)
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        java.util.List<String> seg = uri.getPathSegments();
        if (seg.size() != 2 || !"apk".equals(seg.get(0))) {
            throw new FileNotFoundException("unknown path " + uri);
        }
        File dir = Downloads.dir(getContext());
        File f = new File(dir, seg.get(1));
        try {
            String base = dir.getCanonicalPath();
            if (!f.getCanonicalPath().startsWith(base)) throw new FileNotFoundException("outside " + uri);
        } catch (java.io.IOException e) {
            throw new FileNotFoundException("bad path " + uri);
        }
        if (!f.exists()) throw new FileNotFoundException("missing " + uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
