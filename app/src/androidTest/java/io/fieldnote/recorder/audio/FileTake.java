package io.fieldnote.recorder.audio;

import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.IOException;

/** Stands in for a storage row so container tests can inspect each segment without shared storage. */
final class FileTake implements TakeFile {
    interface Opener {
        ParcelFileDescriptor open() throws IOException;
    }

    private final Opener opener;
    private final String label;

    FileTake(Opener opener, String label) {
        this.opener = opener;
        this.label = label;
    }

    FileTake(File file) {
        this(() -> ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE
                | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE), file.toString());
    }

    @Override public ParcelFileDescriptor open() throws IOException { return opener.open(); }

    @Override public String publish() { return label; }

    @Override public void close() {}
}
