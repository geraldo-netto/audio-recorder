package io.fieldnote.recorder.audio;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.IOException;
import io.fieldnote.recorder.api.FolderSettings;
import io.fieldnote.recorder.api.Recording.Clip;

/** App-owned destination preference and the last published document's grant. */
public final class RecordingFolders implements FolderSettings {
    private static final int READ = Intent.FLAG_GRANT_READ_URI_PERMISSION;
    private static final int WRITE = Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private final ContentResolver resolver;
    private final SharedPreferences prefs;

    public RecordingFolders(Context context) {
        resolver = context.getContentResolver();
        prefs = context.getSharedPreferences("recording-folders", Context.MODE_PRIVATE);
    }

    @Override public String title() { return prefs.getString("title", DEFAULT_DIRECTORY); }

    @Override public String selectedLocation() { return prefs.getString("tree", null); }

    Uri selected() {
        String value = selectedLocation();
        return value == null ? null : Uri.parse(value);
    }

    @Override public void select(String location) throws IOException {
        Uri tree = location == null ? null : Uri.parse(location);
        var edit = prefs.edit();
        if (tree == null) {
            edit.remove("tree").remove("title");
        } else {
            String name = writableName(tree);
            resolver.takePersistableUriPermission(tree, READ | WRITE);
            edit.putString("tree", tree.toString()).putString("title", name);
        }
        edit.apply();
        releaseUnusedGrants();
    }

    static Uri directory(Uri tree) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
    }

    private String writableName(Uri tree) throws IOException {
        if (!DocumentsContract.isTreeUri(tree)) throw new IOException("Expected a folder");
        String[] fields = {Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS};
        try (Cursor row = resolver.query(directory(tree), fields, null, null, null)) {
            if (row == null || !row.moveToFirst()) throw new IOException("Folder unavailable");
            if ((row.getInt(1) & Document.FLAG_DIR_SUPPORTS_CREATE) == 0) throw new IOException("Read-only folder");
            return folderLabel(tree, row.getString(0));
        }
    }

    private String folderLabel(Uri tree, String displayName) {
        if (!"com.android.externalstorage.documents".equals(tree.getAuthority())) return displayName;
        String id = DocumentsContract.getTreeDocumentId(tree);
        if (!id.startsWith("primary:")) return id;
        String path = id.substring("primary:".length());
        return path.isEmpty() ? displayName : path;
    }

    void published(Uri tree, String location) {
        var edit = prefs.edit();
        if (tree == null) edit.remove("last").remove("last-tree").remove("last-title");
        else edit.putString("last", location).putString("last-tree", tree.toString()).putString("last-title", title());
        edit.apply();
        releaseUnusedGrants();
    }

    private void releaseUnusedGrants() {
        String current = selectedLocation();
        String last = prefs.getString("last-tree", "");
        for (var grant : resolver.getPersistedUriPermissions()) {
            Uri uri = grant.getUri();
            if (uri.toString().equals(current)) continue;
            int flags = grant.isWritePermission() ? WRITE : 0;
            if (grant.isReadPermission() && !uri.toString().equals(last)) flags |= READ;
            if (flags == 0) continue;
            try {
                resolver.releasePersistableUriPermission(uri, flags);
            } catch (SecurityException e) {
                android.util.Log.w("Fieldnote", "Folder grant already unavailable", e);
            }
        }
    }

    Uri lastTree() {
        String tree = prefs.getString("last-tree", null);
        return tree == null ? null : Uri.parse(tree);
    }

    Clip latest(CancellationSignal signal) {
        String location = prefs.getString("last", null);
        if (location == null) return null;
        try (Cursor row = resolver.query(Uri.parse(location), new String[]{Document.COLUMN_DISPLAY_NAME},
                null, null, null, signal)) {
            if (row != null && row.moveToFirst())
                return new Clip(location, row.getString(0), prefs.getString("last-title", ""));
        } catch (SecurityException | IllegalArgumentException e) {
            android.util.Log.w("Fieldnote", "Last document unavailable", e);
        }
        return null;
    }
}
