package io.fieldnote.recorder.ui;

import android.app.Application;
import android.content.SharedPreferences;
import io.fieldnote.recorder.api.Profile;
import io.fieldnote.recorder.audio.AndroidRecording;
import io.fieldnote.recorder.audio.RecentClips;
import io.fieldnote.recorder.audio.RecordingFolders;
import io.fieldnote.recorder.api.FolderSettings;
import java.io.IOException;
import java.util.List;

public final class RecorderApp extends Application {
    Session session;
    SharedPreferences prefs;
    FolderSettings folders;
    boolean choosingFolder;
    private RecentClips recent;
    private int screens;

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("recorder", MODE_PRIVATE);
        folders = new RecordingFolders(this);
        session = new Session(new AndroidRecording(this), () -> recent.onContentChanged());
        recent = new RecentClips(this, clip -> {
            session.clip = clip;
            session.changed();
        });
        session.discover();
    }

    void show(Runnable render) {
        session.subscribe(render);
        if (++screens == 1) {
            session.clip = null;
            recent.startLoading();
        }
        render.run();
    }

    void hide(Runnable render) {
        session.unsubscribe(render);
        if (--screens == 0) recent.reset();
    }

    void chooseFolder(String location) {
        if (choosingFolder || session.phase != Session.Phase.IDLE) return;
        choosingFolder = true;
        session.changed();
        new Thread(() -> {
            String message = "";
            try {
                folders.select(location);
            } catch (IOException | RuntimeException e) {
                message = getString(io.fieldnote.recorder.R.string.folder_error);
            }
            String result = message;
            session.main.post(() -> {
                choosingFolder = false;
                session.message = result;
                session.changed();
            });
        }, "fieldnote-folder").start();
    }

    void record(List<Profile> profiles) {
        if (choosingFolder) return;
        session.request(profiles, take ->
                startForegroundService(CaptureService.command(this, CaptureService.START, take)));
    }
}
