package com.liskovsoft.smartyoutubetv2.tv.homecontent;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;

public final class FeaturedCoverProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        List<String> path = uri.getPathSegments();
        if (!"r".equals(mode) || path.size() != 2 || !"v1".equals(path.get(0)) || getContext() == null) {
            throw new FileNotFoundException();
        }
        byte[] image = FeaturedCatalogue.get().image(path.get(1));
        if (image == null) {
            throw new FileNotFoundException();
        }
        File file = null;
        try {
            file = File.createTempFile("featured-cover-", null, getContext().getCacheDir());
            try (FileOutputStream output = new FileOutputStream(file)) {
                output.write(image);
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException error) {
            throw new FileNotFoundException("Featured cover unavailable");
        } finally {
            if (file != null) {
                file.delete();
            }
        }
    }

    @Override public String getType(Uri uri) { return "image/*"; }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
}
