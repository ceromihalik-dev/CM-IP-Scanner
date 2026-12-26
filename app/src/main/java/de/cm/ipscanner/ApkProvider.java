package de.cm.ipscanner;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;

/** Der Android-Installer erhält genau eine URI mit vorübergehendem Lesezugriff. */
public final class ApkProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://de.cm.ipscanner.updates/verified.apk");
    static final String MIME = "application/vnd.android.package-archive";
    @Override public boolean onCreate() { return true; }
    private File path() { return new File(getContext().getCacheDir(), "updates/verified.apk"); }
    @Override public String getType(Uri uri) { return URI.equals(uri) ? MIME : null; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!URI.equals(uri) || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(path(), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri, String[] fields, String where, String[] args, String order) {
        if (!URI.equals(uri)) return null;
        if (fields == null) fields = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        ArrayList<String> columns = new ArrayList<>();
        ArrayList<Object> row = new ArrayList<>();
        for (String f : fields) {
            if (OpenableColumns.DISPLAY_NAME.equals(f)) { columns.add(f); row.add("CM-IP-Scanner.apk"); }
            if (OpenableColumns.SIZE.equals(f)) { columns.add(f); row.add(path().length()); }
        }
        MatrixCursor results = new MatrixCursor(columns.toArray(new String[0]));
        if (path().isFile()) results.addRow(row);
        return results;
    }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String w, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String w, String[] a) { throw new UnsupportedOperationException(); }
}
