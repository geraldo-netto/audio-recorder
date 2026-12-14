package io.fieldnote.recorder.audio;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.ParcelFileDescriptor;
import io.fieldnote.recorder.api.Profile;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.function.Consumer;

/**
 * Owns the muxer of the current segment. A codec output buffer is borrowed only until its synchronous write returns.
 * A take is split into segments of at most {@code length} microseconds so a killed process loses only the last one.
 */
final class Output implements AutoCloseable {
    static final int END = Integer.MIN_VALUE;
    static final long SEGMENT_US = 5 * 60 * 1_000_000L;

    /** Creates the pending file for the next segment. */
    interface Segments {
        TakeFile next() throws IOException;
    }

    private final Segments segments;
    private final int container;
    private final long length;
    private final Consumer<String> published;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private TakeFile file;
    private ParcelFileDescriptor fd;
    private MediaMuxer muxer;
    private MediaFormat format;
    private int track = -1;
    private long start;
    private boolean written;
    private boolean sealed;
    private String last;

    Output(Segments segments, Profile.Format kind, long length, Consumer<String> published) throws IOException {
        this.segments = segments;
        this.container = Formats.container(kind);
        this.length = length;
        this.published = published;
        open();
    }

    private void open() throws IOException {
        file = segments.next();
        fd = file.open();
        muxer = new MediaMuxer(fd.getFileDescriptor(), container);
        written = false;
        if (format != null) begin();
    }

    private void begin() {
        track = muxer.addTrack(format);
        muxer.start();
    }

    int drain(MediaCodec codec, long waitUs) throws IOException {
        int slot = codec.dequeueOutputBuffer(info, waitUs);
        if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            format = codec.getOutputFormat();
            begin();
        }
        if (slot < 0) return slot;
        try {
            if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0)
                write(codec.getOutputBuffer(slot));
            return (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ? END : slot;
        } finally {
            codec.releaseOutputBuffer(slot, false);
        }
    }

    private void write(ByteBuffer data) throws IOException {
        long at = info.presentationTimeUs;
        if (written && at - start >= length) {
            seal();
            open();
        }
        if (!written) start = at;
        info.presentationTimeUs = at - start;
        muxer.writeSampleData(track, data, info);
        written = true;
    }

    /** Finalizes and publishes the current segment, after the muxer and descriptor have both closed. */
    private void seal() throws IOException {
        muxer.stop();
        sealed = true;
        close();
    }

    /** Returns the location of the last published segment. */
    String finish(long frames) throws IOException {
        if (!written || frames == 0) throw new IOException("Recording was too short to save");
        seal();
        return last;
    }

    @Override public void close() throws IOException {
        try {
            if (muxer != null) muxer.release();
        } finally {
            muxer = null;
            closeFile();
        }
    }

    private void closeFile() throws IOException {
        try {
            if (fd != null) fd.close();
        } finally {
            fd = null;
            settle();
        }
    }

    /** Publishes a finalized segment; an unfinished one is discarded by its file. */
    private void settle() throws IOException {
        var take = file;
        file = null;
        if (take == null) return;
        try (take) {
            if (!sealed) return;
            sealed = false;
            last = take.publish();
            published.accept(last);
        }
    }
}
