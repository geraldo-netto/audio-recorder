package io.fieldnote.recorder.audio;

import android.media.MediaCodec;
import android.os.SystemClock;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/**
 * Input timestamps count captured PCM frames. At most one codec input slot is held.
 * Each pass moves every buffered PCM byte and every ready encoded buffer, then sleeps for one period,
 * so the worker wakes about 20 times a second instead of polling the codec.
 */
final class Pump {
    static final long PERIOD_MS = 50;
    private static final long FLUSH_US = 5000;
    private final Input input;
    private final int rate;
    private int slot = -1;
    private long frames;
    private boolean ended;
    private boolean cutoff;

    Pump(Input input, int rate) {
        this.input = input;
        this.rate = rate;
    }

    private boolean feed(boolean stop) throws IOException {
        if (ended) return false;
        if (slot < 0) slot = input.codec.dequeueInputBuffer(0);
        if (slot < 0) return false;
        int bytes = stop ? 0 : input.read(input.codec.getInputBuffer(slot));
        if (bytes == 0 && !stop) return false;
        input.codec.queueInputBuffer(slot, 0, bytes, frames * 1_000_000L / rate,
                stop ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
        frames += bytes / 2;
        slot = -1;
        ended = stop;
        return true;
    }

    private boolean feedAll(boolean stop) throws IOException {
        boolean queued = false;
        while (feed(stop)) queued = true;
        return queued;
    }

    /** Returns true at end of stream; reports through {@code moved} whether any buffer was taken. */
    private boolean drainAll(Output output, long waitUs, boolean[] moved) throws IOException {
        while (true) {
            int event = output.drain(input.codec, waitUs);
            if (event == Output.END) return true;
            if (event == MediaCodec.INFO_TRY_AGAIN_LATER) return false;
            moved[0] = true;
        }
    }

    /** Moves buffered PCM, then cuts the microphone off once stop is requested and queues end of stream. */
    private boolean pass(BooleanSupplier stop) throws IOException {
        boolean queued = !cutoff && feedAll(false);
        if (!cutoff && stop.getAsBoolean()) {
            input.mic.stop();
            cutoff = true;
        }
        return feedAll(cutoff) | queued;
    }

    private static long watch(long progress, boolean moved) throws IOException {
        long now = SystemClock.elapsedRealtime();
        if (moved) return now;
        if (now - progress > 10000) throw new IOException("Audio device stopped responding");
        return progress;
    }

    /** Returns the location of the last published segment. */
    String run(Output output, BooleanSupplier stop) throws IOException {
        long progress = SystemClock.elapsedRealtime();
        boolean[] moved = new boolean[1];
        while (true) {
            moved[0] = pass(stop);
            if (drainAll(output, cutoff ? FLUSH_US : 0, moved)) break;
            progress = watch(progress, moved[0]);
            if (!cutoff) SystemClock.sleep(PERIOD_MS);
        }
        return output.finish(frames);
    }
}
