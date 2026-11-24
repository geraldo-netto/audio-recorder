package io.fieldnote.recorder.audio;

import android.os.ParcelFileDescriptor;
import java.io.IOException;

/** Worker-owned output. Publish after closing the descriptor. Close discards an unfinished take. */
interface TakeFile extends AutoCloseable {
    ParcelFileDescriptor open() throws IOException;
    String publish() throws IOException;
    @Override void close() throws IOException;
}
