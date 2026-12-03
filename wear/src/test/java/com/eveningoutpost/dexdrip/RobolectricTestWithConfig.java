package com.eveningoutpost.dexdrip;

import android.content.Context;

import org.junit.Before;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;

/**
 * Abstract config and setup for tests.
 *
 * Starts ActiveAndroid and initiates xdrip with appContext.
 *
 * @author jamorham on 01/10/2017
 * @author Asbjørn Aarrestad, asbjorn@aarrestad.com - 2018.03
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = BuildConfig.targetSDK,
        //packageName = "com.eveningoutpost.dexdrip",
        application = TestingApplication.class
)
public abstract class RobolectricTestWithConfig {

    @Before
    public void setUp() {
        // Robolectric creates a new application for every test, but xdrip keeps the first context it
        // is given. Point it at this test's application, or settings a test writes through
        // xdrip.getAppContext() are not seen by services the test creates (seen at SDK 24).
        setAppContext(RuntimeEnvironment.getApplication());
    }

    private static void setAppContext(final Context context) {
        try {
            final Field field = xdrip.class.getDeclaredField("context");
            field.setAccessible(true);
            field.set(null, context);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot point xdrip at the test application", e);
        }
    }
}
