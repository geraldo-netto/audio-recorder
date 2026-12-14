package io.fieldnote.recorder.ui;

import static io.fieldnote.recorder.ui.RecorderUi.until;
import static org.junit.Assert.*;

import android.Manifest;
import android.app.Instrumentation;
import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.Until;
import io.fieldnote.recorder.R;
import io.fieldnote.recorder.audio.AndroidRecording;
import io.fieldnote.recorder.audio.RecordingFolders;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class FolderTest {
    @Rule public GrantPermissionRule mic = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO);
    @Rule public org.junit.rules.TestRule notifications = android.os.Build.VERSION.SDK_INT >= 33
            ? GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS) : (statement, description) -> statement;

    private final RecorderApp app = ApplicationProvider.getApplicationContext();
    private final UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    private final String name = "FieldnoteTest-" + UUID.randomUUID();
    private final String path = "/sdcard/" + name;

    private Instrumentation.ActivityMonitor initialDirectory;

    @Before public void prepareFixture() throws Exception {
        device.executeShellCommand("mkdir " + path);
        assertEquals(path, device.executeShellCommand("ls -d " + path).trim());
        initialDirectory = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (Intent.ACTION_OPEN_DOCUMENT_TREE.equals(intent.getAction()) && app.folders.selectedLocation() == null) {
                    // Seed the real system picker in this test's private fixture, even on a populated tablet.
                    Uri start = intent.getParcelableExtra(DocumentsContract.EXTRA_INITIAL_URI);
                    assertEquals("primary:Download", DocumentsContract.getDocumentId(start));
                    intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents", "primary:" + name));
                }
                return null;
            }
        };
        InstrumentationRegistry.getInstrumentation().addMonitor(initialDirectory);
    }

    @After public void removeFixture() throws Exception {
        InstrumentationRegistry.getInstrumentation().removeMonitor(initialDirectory);
        device.executeShellCommand("rm -r " + path);
    }

    @Test public void chosenFolderPersistsAndLastTakePlaysAfterReset() throws Exception {
        try (var scene = ActivityScenario.launch(RecorderActivity.class)) {
            pick(scene);
            scene.recreate();
            assertEquals(name, new RecordingFolders(app).title());
            checkAbortedCapture(scene);
            record(scene);
            Uri clip = Uri.parse(app.session.clip.location());
            assertEquals("primary:" + name + "/" + app.session.clip.name(), DocumentsContract.getDocumentId(clip));
            assertEquals(name, app.session.clip.directory());
            tapControl(scene, R.id.default_folder);
            until(scene, () -> !app.choosingFolder && app.folders.selectedLocation() == null);
            assertFalse(app.getContentResolver().getPersistedUriPermissions().get(0).isWritePermission());
            scene.recreate();
            until(scene, () -> app.session.clip != null && clip.toString().equals(app.session.clip.location()));
            checkAudio(clip);
            record(scene);
            assertTrue(app.getContentResolver().getPersistedUriPermissions().isEmpty());
            assertEquals(RecordingFolders.DEFAULT_DIRECTORY, app.session.clip.directory());
            app.getContentResolver().delete(Uri.parse(app.session.clip.location()), null, null);
        }
    }

    private void checkAbortedCapture(ActivityScenario<RecorderActivity> scene) throws Exception {
        until(scene, () -> app.session.loaded);
        var stop = new AtomicBoolean();
        assertThrows(IOException.class, () -> new AndroidRecording(app).capture(
                app.session.profiles, stop::get, p -> stop.set(true)));
        assertEquals("", device.executeShellCommand("ls -A " + path));
    }

    private void checkAudio(Uri clip) throws Exception {
        var player = new MediaPlayer();
        try {
            player.setDataSource(app, clip);
            player.setVolume(0, 0);
            player.prepare();
            assertTrue(player.getDuration() >= 400);
            player.start();
            SystemClock.sleep(250);
            assertTrue(player.getCurrentPosition() > 0);
        } finally {
            player.release();
        }
    }

    private void record(ActivityScenario<RecorderActivity> scene) {
        tapControl(scene, R.id.toggle);
        until(scene, () -> app.session.phase == Session.Phase.RECORDING);
        scene.onActivity(a -> assertFalse(a.findViewById(R.id.folder).isEnabled()));
        SystemClock.sleep(750);
        tapControl(scene, R.id.toggle);
        until(scene, () -> app.session.phase == Session.Phase.IDLE && app.session.clip != null);
        // The library refresh runs asynchronously after publication.
        until(scene, () -> app.folders.title().equals(app.session.clip.directory()));
    }

    @Test public void canceledInvalidAndRevokedSelectionsDoNotRedirectRecordings() throws Exception {
        try (var scene = ActivityScenario.launch(RecorderActivity.class)) {
            pick(scene);
            tapControl(scene, R.id.folder);
            assertTrue(device.wait(Until.hasObject(By.res("android", "button1")), 7000));
            cancelPicker();
            until(scene, () -> name.equals(app.folders.title()));
            Uri tree = Uri.parse(app.folders.selectedLocation());
            scene.onActivity(a -> app.chooseFolder("content://invalid/document/file"));
            until(scene, () -> !app.choosingFolder && !app.session.message.isEmpty());
            assertEquals(tree.toString(), app.folders.selectedLocation());
            app.getContentResolver().releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            assertEquals("", device.executeShellCommand("rmdir " + path));
            tapControl(scene, R.id.toggle);
            until(scene, () -> app.session.phase == Session.Phase.IDLE && app.session.message.contains("folder unavailable"));
            assertNull(app.session.clip);
        }
    }

    private void tapControl(ActivityScenario<RecorderActivity> scene, int id) {
        scene.onActivity(activity -> {
            var control = activity.findViewById(id);
            assertTrue(control.isEnabled());
            assertTrue(control.performClick());
        });
    }

    private void cancelPicker() {
        for (int level = 0; level < 5; level++) {
            device.pressBack();
            if (device.wait(Until.hasObject(By.res(app.getPackageName(), "root")), 1200)) return;
        }
        fail("Folder picker did not return to Fieldnote");
    }

    private void pick(ActivityScenario<RecorderActivity> scene) {
        until(scene, () -> app.session.loaded);
        tapControl(scene, R.id.folder);
        assertTrue("System folder picker", device.wait(Until.hasObject(By.res("android", "button1")), 10000));
        device.waitForIdle();
        var use = device.wait(Until.findObject(By.res("android", "button1").enabled(true)), 7000);
        assertNotNull(use);
        use.click();
        var grant = device.wait(Until.findObject(By.res("android", "button1").text(java.util.regex.Pattern.compile("(?i)allow"))), 7000);
        assertNotNull(grant);
        grant.click();
        until(scene, () -> !app.choosingFolder && name.equals(app.folders.title()));
    }
}
