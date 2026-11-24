package io.fieldnote.recorder.api;

import java.io.IOException;

/** Persistent destination for future takes. Locations are opaque identifiers supplied by the picker. */
public interface FolderSettings {
    String DEFAULT_DIRECTORY = "Music/Fieldnote";

    String title();
    /** Null selects the default directory. */
    String selectedLocation();
    /** Select a writable destination, or reset with null. Rejection preserves the previous choice. */
    void select(String location) throws IOException;
}
