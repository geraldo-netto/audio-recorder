package io.fieldnote.recorder.ui;

import static org.junit.Assert.assertTrue;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import java.util.function.BooleanSupplier;

final class RecorderUi {
    private RecorderUi() {}

    static void until(ActivityScenario<RecorderActivity> scenario, BooleanSupplier predicate) {
        long deadline = SystemClock.elapsedRealtime() + 15000;
        boolean[] satisfied = {false};
        while (!satisfied[0] && SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity(a -> satisfied[0] = predicate.getAsBoolean());
            SystemClock.sleep(30);
        }
        assertTrue("Expected recorder state", satisfied[0]);
    }
}
