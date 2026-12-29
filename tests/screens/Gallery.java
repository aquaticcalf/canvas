package dev.bloodnative.tour;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.*;

/** Stands in for the phone's gallery and keeps what is saved to it. */
public class Gallery extends ContentProvider {
    static final Map<String, File> saved = new LinkedHashMap<>();
    static final List<File> files = new ArrayList<>();
    @Override public boolean onCreate() { saved.clear(); files.clear(); return true; }
    @Override public synchronized Uri insert(Uri to, ContentValues v) {
        try { File f = File.createTempFile("saved", ""); files.add(f); saved.put(v.getAsString("_display_name"), f); return ContentUris.withAppendedId(to, files.size()); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }
    @Override public ParcelFileDescriptor openFile(Uri at, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(files.get((int) ContentUris.parseId(at) - 1), ParcelFileDescriptor.parseMode(mode));
    }
    @Override public int update(Uri at, ContentValues v, String w, String[] a) { return 1; }
    @Override public int delete(Uri at, String w, String[] a) { return 0; }
    @Override public String getType(Uri at) { return null; }
    @Override public Cursor query(Uri at, String[] p, String s, String[] a, String o) { return null; }
}
