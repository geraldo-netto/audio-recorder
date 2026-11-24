package io.fieldnote.recorder.audio;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import io.fieldnote.recorder.api.Profile;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** The row stays pending until the muxer and descriptor have both closed. */
final class Destination implements TakeFile {
    private final ContentResolver resolver;
    private final Uri uri;
    private boolean published;

    private Destination(ContentResolver resolver, Uri uri) {
        this.resolver = resolver;
        this.uri = uri;
    }

    static String filename(Profile.Format kind) {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss-SSS"));
        return "Fieldnote " + stamp + (kind == Profile.Format.AAC ? ".m4a" : ".ogg");
    }

    static String mime(Profile.Format kind) {
        return kind == Profile.Format.AAC ? "audio/mp4" : "audio/ogg";
    }

    static Destination create(ContentResolver resolver, Profile.Format kind) throws IOException {
        var values = new ContentValues();
        values.put(MediaStore.Audio.Media.DISPLAY_NAME, filename(kind));
        values.put(MediaStore.Audio.Media.MIME_TYPE, mime(kind));
        values.put(MediaStore.Audio.Media.RELATIVE_PATH, io.fieldnote.recorder.api.FolderSettings.DEFAULT_DIRECTORY + "/");
        values.put(MediaStore.Audio.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (uri == null) throw new IOException("Audio storage unavailable");
        return new Destination(resolver, uri);
    }

    @Override public ParcelFileDescriptor open() throws IOException {
        var fd = resolver.openFileDescriptor(uri, "rw");
        if (fd == null) throw new IOException("Could not open the recording");
        return fd;
    }

    @Override public String publish() throws IOException {
        var values = new ContentValues();
        values.put(MediaStore.Audio.Media.IS_PENDING, 0);
        if (resolver.update(uri, values, null, null) != 1) throw new IOException("Could not publish recording");
        published = true;
        return uri.toString();
    }

    @Override public void close() {
        if (!published) resolver.delete(uri, null, null);
    }
}
