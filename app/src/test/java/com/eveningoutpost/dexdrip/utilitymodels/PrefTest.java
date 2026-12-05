package com.eveningoutpost.dexdrip.utilitymodels;

import androidx.preference.PreferenceManager;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;

import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.Assert.assertThat;

/**
 * Created by jamorham on 22/01/2018.
 */

public class PrefTest extends RobolectricTestWithConfig {

    private static final String LEAK_KEY = "pref_test_leak";

    /**
     * Pref reads the preferences of the application of the test that runs, not those of the first test of the run.
     */
    @Test
    public void test_prefsAreThoseOfTheCurrentApplication() {
        assertThat("current application's preferences", Pref.getInstance(),
                is(sameInstance(PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.application))));
    }

    /**
     * This test and the next do the same: each expects the preference unset and then sets it. Whichever runs second
     * would find it set if what one test stored reached the tests after it.
     */
    @Test
    public void test_preferenceOfAnotherTest_notSeen_one() {
        assertLeakKeyUnsetThenSetIt();
    }

    @Test
    public void test_preferenceOfAnotherTest_notSeen_two() {
        assertLeakKeyUnsetThenSetIt();
    }

    private static void assertLeakKeyUnsetThenSetIt() {
        assertThat("not left by another test", Pref.isPreferenceSet(LEAK_KEY), is(false));
        Pref.setString(LEAK_KEY, "set");
    }

    @Test
    public void test_PrefTest() {

        // test getStringToInt

        assertThat("empty defaults", Pref.getStringToInt("text-integer", 300), is(300));

        Pref.setString("text-integer", "123");
        assertThat("set correctly", Pref.getStringToInt("text-integer", 300), is(123));

        Pref.setString("text-integer", "ouch");
        assertThat("bad string defaults", Pref.getStringToInt("text-integer", 300), is(300));

        Pref.setString("text-integer", "");
        assertThat("empty string defaults", Pref.getStringToInt("text-integer", 300), is(300));

    }

}
