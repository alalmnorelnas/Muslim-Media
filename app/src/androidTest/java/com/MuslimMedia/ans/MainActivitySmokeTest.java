package com.MuslimMedia.ans;

import android.view.ViewGroup;

import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class MainActivitySmokeTest {
    @Rule
    public final ActivityScenarioRule<MainActivity> activityRule =
            new ActivityScenarioRule<>(MainActivity.class);

    @Test
    public void mainActivityCreatesItsContentView() {
        activityRule.getScenario().onActivity(activity -> {
            ViewGroup content = activity.findViewById(android.R.id.content);
            assertTrue(content.getChildCount() > 0);
        });
    }
}
