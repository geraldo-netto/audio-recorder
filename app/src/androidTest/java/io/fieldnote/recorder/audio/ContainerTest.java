package io.fieldnote.recorder.audio;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.MediaStore.Downloads;
import android.provider.MediaStore.MediaColumns;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import io.fieldnote.recorder.api.Profile;
import java.io.File;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.function.Consumer;
import org.junit.Test;

/** Isolates container finalization from microphone and lock-screen state using silent PCM. */
public class ContainerTest {
    @Test public void eachAdvertisedFormatMuxesReadableSamples() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        var formats = EnumSet.noneOf(Profile.Format.class);
        for (var profile : Catalog.read()) {
            if (!formats.add(profile.format())) continue;
            File clip = File.createTempFile("fieldnote-container", ".audio", app.getCacheDir());
            try {
                encode(clip, profile);
                verify(clip, profile);
            } finally {
                assertTrue(clip.delete());
            }
        }
        assertFalse(formats.isEmpty());
        var result = new android.os.Bundle();
        result.putString("stream", "Verified containers for " + formats + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(0, result);
    }

    // FN-12: the last-recording query returns at most one row from a populated library.
    @Test public void latestQueryReturnsOnlyTheNewestOwnedFile() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        var resolver = app.getContentResolver();
        Uri first = insertAudio(app);
        try {
            Uri second = insertAudio(app);
            var loader = library(app);
            try (var rows = loader.loadInBackground()) {
                assertEquals(1, rows.getCount());
                assertTrue(rows.moveToFirst());
                assertEquals(android.content.ContentUris.parseId(second), rows.getLong(0));
            } finally {
                resolver.delete(second, null, null);
            }
        } finally {
            resolver.delete(first, null, null);
        }
    }

    // FN-14: the media provider can lose a mounted volume between screen refreshes.
    @Test public void missingStorageCanRecoverOnTheNextQuery() {
        Context app = ApplicationProvider.getApplicationContext();
        var loader = library(app);
        var collection = loader.getUri();
        loader.setUri(Downloads.getContentUri("fieldnote_missing"));
        try (var unavailable = loader.loadInBackground()) {
            assertTrue(unavailable == null || unavailable.getCount() == 0);
        }
        loader.setUri(collection);
        try (var available = loader.loadInBackground()) {
            assertNotNull(available);
        }
    }

    @Test public void revokedLastDocumentDoesNotHideTheMediaLibrary() {
        Context app = ApplicationProvider.getApplicationContext();
        var folders = new RecordingFolders(app);
        var tree = android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Music");
        Uri clip = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, "primary:Music/no-access.m4a");
        folders.published(tree, clip.toString());
        Uri owned = insertAudio(app);
        try (var rows = library(app).loadInBackground()) {
            assertTrue(rows.moveToFirst());
            assertEquals(android.content.ContentUris.parseId(owned), rows.getLong(0));
        } finally {
            app.getContentResolver().delete(owned, null, null);
            folders.published(null, owned.toString());
        }
    }

    private RecentClips library(Context app) {
        var loader = new java.util.concurrent.atomic.AtomicReference<RecentClips>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> loader.set(new RecentClips(app, ignored -> {})));
        return loader.get();
    }

    private Uri insertAudio(Context app) {
        var values = new ContentValues();
        values.put(MediaColumns.DISPLAY_NAME, "Fieldnote-test-" + java.util.UUID.randomUUID() + ".m4a");
        values.put(MediaColumns.MIME_TYPE, "audio/mp4");
        return app.getContentResolver().insert(Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
    }

    // FN-13: publication identifies the saved row independently of provider filename changes.
    @Test public void publicationReturnsTheUriOfTheRenamedPendingRow() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        var resolver = app.getContentResolver();
        var collection = Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        try (var destination = Destination.create(resolver, Profile.Format.AAC);
             var rows = resolver.query(MediaStore.setIncludePending(collection), new String[]{MediaColumns._ID},
                     MediaColumns.IS_PENDING + "=1 AND " + MediaColumns.OWNER_PACKAGE_NAME + "=?", new String[]{app.getPackageName()},
                     MediaColumns._ID + " DESC")) {
            assertTrue(rows.moveToFirst());
            var uri = android.content.ContentUris.withAppendedId(collection, rows.getLong(0));
            try {
                var profile = Catalog.read().stream().filter(p -> p.format() == Profile.Format.AAC).findFirst().get();
                encodeTake(new FileTake(destination::open, "pending"), profile);
                var rename = new ContentValues();
                rename.put(MediaColumns.DISPLAY_NAME, "Renamed-" + java.util.UUID.randomUUID() + ".m4a");
                assertEquals(1, resolver.update(uri, rename, null, null));
                assertEquals(uri.toString(), destination.publish());
            } finally {
                resolver.delete(uri, null, null);
            }
        }
    }

    // FN-16: a killed process loses at most the open segment; each published segment is a standalone file.
    @Test public void longTakesRotateIntoReadableSegments() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        var formats = EnumSet.noneOf(Profile.Format.class);
        for (var profile : Catalog.read()) {
            if (!formats.add(profile.format())) continue;
            var files = new ArrayList<File>();
            var published = new ArrayList<String>();
            try {
                Output.Segments segments = () -> {
                    File clip = File.createTempFile("fieldnote-segment", ".audio", app.getCacheDir());
                    files.add(clip);
                    return new FileTake(clip);
                };
                String last = encode(segments, profile, 50_000, published::add);
                assertTrue("Segments for " + profile.format(), published.size() >= 2);
                assertEquals(files.size(), published.size());
                assertEquals(published.get(published.size() - 1), last);
                for (File clip : files) verify(clip, profile);
            } finally {
                files.forEach(File::delete);
            }
        }
        assertFalse(formats.isEmpty());
    }

    private void encode(File clip, Profile p) throws Exception {
        encodeTake(new FileTake(clip), p);
    }

    private void encodeTake(TakeFile take, Profile p) throws Exception {
        encode(() -> take, p, Output.SEGMENT_US, location -> {});
    }

    private String encode(Output.Segments segments, Profile p, long length, Consumer<String> published) throws Exception {
        MediaCodec encoder = MediaCodec.createByCodecName(p.encoder());
        try (var output = new Output(segments, p.format(), length, published)) {
            encoder.configure(Formats.encoder(p), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            return feedAndDrain(encoder, output, p.rate());
        } finally {
            encoder.release();
        }
    }

    private String feedAndDrain(MediaCodec encoder, Output output, int rate) throws Exception {
        int chunks = 0;
        long deadline = SystemClock.elapsedRealtime() + 10000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (chunks <= 16 && feed(encoder, chunks, rate)) chunks++;
            if (output.drain(encoder, 5000) == Output.END) return output.finish(16L * 480);
        }
        fail("Encoder did not produce end-of-stream");
        return null;
    }

    private boolean feed(MediaCodec encoder, int chunks, int rate) {
        int slot = encoder.dequeueInputBuffer(0);
        if (slot < 0) return false;
        int size = chunks == 16 ? 0 : 960;
        encoder.getInputBuffer(slot).put(new byte[size]);
        encoder.queueInputBuffer(slot, 0, size, chunks * 480_000_000L / rate,
                size == 0 ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
        return true;
    }

    private void verify(File clip, Profile p) throws Exception {
        var extractor = new MediaExtractor();
        try {
            extractor.setDataSource(clip.toString());
            assertEquals(1, extractor.getTrackCount());
            var actual = extractor.getTrackFormat(0);
            assertEquals(Formats.mime(p.format()), actual.getString(MediaFormat.KEY_MIME));
            assertEquals(p.rate(), actual.getInteger(MediaFormat.KEY_SAMPLE_RATE));
            extractor.selectTrack(0);
            assertTrue(extractor.getSampleSize() > 0);
        } finally {
            extractor.release();
        }
    }
}
