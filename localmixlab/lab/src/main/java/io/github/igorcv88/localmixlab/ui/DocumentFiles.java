package io.github.igorcv88.localmixlab.ui;

import android.content.ContentResolver;
import android.content.UriPermission;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

import io.github.igorcv88.localmixlab.TrackLoader;
import io.github.igorcv88.localmixlab.audio.PcmDecoder;
import io.github.igorcv88.localmixlab.audio.PcmStream;

/** Documents the user picked with the system file picker. */
final class DocumentFiles implements TrackLoader.Files {
    private final ContentResolver resolver;

    DocumentFiles(ContentResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public InputStream bytes(String uri) throws IOException {
        InputStream in = resolver.openInputStream(Uri.parse(uri));
        if (in == null) throw new FileNotFoundException("Provider returned nothing");
        return in;
    }

    @Override
    public PcmStream audio(String uri, double startMs) throws IOException {
        AssetFileDescriptor file = resolver.openAssetFileDescriptor(Uri.parse(uri), "r");
        if (file == null) throw new FileNotFoundException("Provider returned nothing");
        return PcmDecoder.open(file, startMs);
    }

    @Override
    public boolean isGranted(String uri) {
        for (UriPermission permission : resolver.getPersistedUriPermissions()) {
            if (permission.isReadPermission() && permission.getUri().toString().equals(uri)) return true;
        }
        return false;
    }

    String displayName(Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) return cursor.getString(0);
        } catch (RuntimeException providerFailure) {
            // The name is cosmetic.
        }
        return "Audio file";
    }
}
