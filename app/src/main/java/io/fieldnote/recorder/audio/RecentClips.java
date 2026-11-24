package io.fieldnote.recorder.audio;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.CursorLoader;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.MediaStore.Audio.Media;
import android.provider.MediaStore;
import io.fieldnote.recorder.api.Recording.Clip;
import java.util.function.Consumer;

/** The loader queries off-thread, observes changes, and closes its cursor on reset. */
public final class RecentClips extends CursorLoader {
    private CancellationSignal running;
    private final ForceLoadContentObserver changes = new ForceLoadContentObserver();

    public RecentClips(Context context, Consumer<Clip> changed) {
        super(context, Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                new String[]{Media._ID, Media.DISPLAY_NAME, Media.RELATIVE_PATH}, Media.OWNER_PACKAGE_NAME + "=? AND " + Media.IS_PENDING + "=0",
                new String[]{context.getPackageName()}, Media._ID + " DESC");
        registerListener(0, (loader, cursor) -> changed.accept(first(cursor)));
    }

    @Override public Cursor loadInBackground() {
        CancellationSignal signal = new CancellationSignal();
        synchronized (this) {
            if (isLoadInBackgroundCanceled()) signal.cancel();
            running = signal;
        }
        try {
            return getContext().getContentResolver().query(queryUri(), getProjection(), queryOptions(), signal);
        } catch (IllegalArgumentException | SecurityException e) {
            android.util.Log.w("Fieldnote", "Recording library unavailable", e);
            return null;
        } finally {
            synchronized (this) { running = null; }
        }
    }

    @Override public synchronized void cancelLoadInBackground() {
        super.cancelLoadInBackground();
        if (running != null) running.cancel();
    }

    private Uri queryUri() {
        // Android 10's MediaProvider reads its row limit from the collection URI.
        return Build.VERSION.SDK_INT == 29 ? getUri().buildUpon().appendQueryParameter("limit", "1").build() : getUri();
    }

    private Bundle queryOptions() {
        var options = new Bundle();
        options.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, getSelection());
        options.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, getSelectionArgs());
        options.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, getSortOrder());
        options.putInt(ContentResolver.QUERY_ARG_LIMIT, 1);
        return options;
    }

    @Override protected void onStartLoading() {
        getContext().getContentResolver().registerContentObserver(MediaStore.AUTHORITY_URI, true, changes);
        super.onStartLoading();
    }

    @Override protected void onReset() {
        getContext().getContentResolver().unregisterContentObserver(changes);
        super.onReset();
    }

    private Clip first(Cursor rows) {
        if (rows == null || !rows.moveToFirst()) return null;
        var uri = ContentUris.withAppendedId(getUri(), rows.getLong(0));
        String directory = java.util.Objects.toString(rows.getString(2), "");
        if (directory.endsWith("/")) directory = directory.substring(0, directory.length() - 1);
        return new Clip(uri.toString(), rows.getString(1), directory);
    }
}
