package io.fieldnote.recorder.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.swipeUp;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertTrue;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import io.fieldnote.recorder.R;
import java.util.function.BooleanSupplier;

final class RecorderUi {
    private RecorderUi() {}

    static void checkSavedText(String text) {
        onView(withId(R.id.root)).perform(swipeUp());
        onView(withText(text)).check(matches(isDisplayed()));
    }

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
