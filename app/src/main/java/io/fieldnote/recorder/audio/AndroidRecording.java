package io.fieldnote.recorder.audio;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import io.fieldnote.recorder.api.Profile;
import io.fieldnote.recorder.api.Recording;
import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class AndroidRecording implements Recording {
    private final ContentResolver resolver;

    private final RecordingFolders folders;

    public AndroidRecording(Context context) {
        resolver = context.getContentResolver();
        folders = new RecordingFolders(context);
    }

    @Override public List<Profile> profiles() {
        return Catalog.read();
    }

    @Override public String capture(List<Profile> candidates, BooleanSupplier stop, Consumer<Profile> started)
            throws IOException {
        // The worker owns this thread for the whole take; audio priority keeps reads ahead of UI work.
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
        Uri tree = folders.selected();
        Exception last = null;
        for (Profile p : candidates) {
            if (stop.getAsBoolean()) throw new IOException("Recording canceled");
            Input input;
            try {
                input = Input.open(p);
            } catch (IllegalStateException | IllegalArgumentException | IOException e) {
                last = e;
                continue;
            }
            try (input; var output = new Output(() -> create(tree, p.format()), p.format(), Output.SEGMENT_US,
                    location -> folders.published(tree, location))) {
                started.accept(p);
                return new Pump(input, p.rate()).run(output, stop);
            }
        }
        throw new IOException("Microphone or selected encoder unavailable", last);
    }

    private TakeFile create(Uri tree, Profile.Format format) throws IOException {
        if (tree == null) return Destination.create(resolver, format);
        try {
            return DocumentTake.create(resolver, tree, format);
        } catch (SecurityException | IOException | IllegalArgumentException e) {
            throw new IOException("Recording folder unavailable. Choose a writable folder", e);
        }
    }
}
