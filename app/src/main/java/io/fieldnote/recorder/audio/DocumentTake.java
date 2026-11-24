package io.fieldnote.recorder.audio;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import io.fieldnote.recorder.api.Profile;
import java.io.IOException;

final class DocumentTake implements TakeFile {
    private final ContentResolver resolver;
    private final Uri document;
    private boolean settled;

    private DocumentTake(ContentResolver resolver, Uri document) {
        this.resolver = resolver;
        this.document = document;
    }

    static DocumentTake create(ContentResolver resolver, Uri tree, Profile.Format format) throws IOException {
        Uri document = DocumentsContract.createDocument(resolver, RecordingFolders.directory(tree),
                Destination.mime(format), Destination.filename(format));
        if (document == null) throw new IOException("Cannot create the recording in this folder");
        return new DocumentTake(resolver, document);
    }

    @Override public ParcelFileDescriptor open() throws IOException {
        var fd = resolver.openFileDescriptor(document, "rw");
        if (fd == null) throw new IOException("Cannot write to the recording folder");
        return fd;
    }

    @Override public String publish() {
        settled = true;
        return document.toString();
    }

    @Override public void close() throws IOException {
        if (settled) return;
        boolean removed = DocumentsContract.deleteDocument(resolver, document);
        if (!removed) throw new IOException("Cannot remove the unfinished recording");
        settled = true;
    }
}
