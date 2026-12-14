package io.fieldnote.recorder.audio;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.CursorLoader;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.provider.DocumentsContract;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.MediaStore.Downloads;
import android.provider.MediaStore.MediaColumns;
import android.provider.MediaStore;
import io.fieldnote.recorder.api.Recording.Clip;
import java.util.function.Consumer;

/** The loader queries off-thread, observes changes, and closes its cursor on reset. */
public final class RecentClips extends CursorLoader {
    private final RecordingFolders folders;
    private final ForceLoadContentObserver documents = new ForceLoadContentObserver();
    private Uri watched;
    private CancellationSignal running;
    private final ForceLoadContentObserver changes = new ForceLoadContentObserver();

    public RecentClips(Context context, Consumer<Clip> changed) {
        super(context, Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                new String[]{MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.RELATIVE_PATH}, MediaColumns.OWNER_PACKAGE_NAME + "=? AND " + MediaColumns.IS_PENDING + "=0",
                new String[]{context.getPackageName()}, MediaColumns._ID + " DESC");
        folders = new RecordingFolders(context);
        registerListener(0, (loader, cursor) -> changed.accept(first(cursor)));
    }

    @Override public Cursor loadInBackground() {
        CancellationSignal signal = new CancellationSignal();
        synchronized (this) {
            if (isLoadInBackgroundCanceled()) signal.cancel();
            running = signal;
        }
        try {
            Clip clip = folders.latest(signal);
            if (clip != null) {
                var row = new MatrixCursor(new String[]{MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.RELATIVE_PATH, "document_uri"}, 1);
                row.addRow(new Object[]{null, clip.name(), clip.directory(), clip.location()});
                return row;
            }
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

    private void watch(Uri tree) {
        if (java.util.Objects.equals(watched, tree)) return;
        var resolver = getContext().getContentResolver();
        if (watched != null) resolver.unregisterContentObserver(documents);
        watched = null;
        if (tree == null) return;
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            resolver.registerContentObserver(children, true, documents);
            watched = tree;
        } catch (SecurityException e) {
            android.util.Log.w("Fieldnote", "Folder access changed", e);
        }
    }

    @Override public void onContentChanged() {
        if (isStarted()) watch(folders.lastTree());
        super.onContentChanged();
    }

    @Override protected void onStartLoading() {
        watch(folders.lastTree());
        getContext().getContentResolver().registerContentObserver(MediaStore.AUTHORITY_URI, true, changes);
        super.onStartLoading();
    }

    @Override protected void onReset() {
        watch(null);
        getContext().getContentResolver().unregisterContentObserver(changes);
        super.onReset();
    }

    private Clip first(Cursor rows) {
        if (rows == null || !rows.moveToFirst()) return null;
        if (rows.getColumnIndex("document_uri") >= 0) return new Clip(rows.getString(3), rows.getString(1), rows.getString(2));
        var uri = ContentUris.withAppendedId(getUri(), rows.getLong(0));
        String directory = java.util.Objects.toString(rows.getString(2), "");
        if (directory.endsWith("/")) directory = directory.substring(0, directory.length() - 1);
        return new Clip(uri.toString(), rows.getString(1), directory);
    }
}
