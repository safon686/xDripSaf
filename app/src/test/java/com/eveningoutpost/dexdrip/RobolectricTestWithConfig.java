package com.eveningoutpost.dexdrip;

import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import com.activeandroid.ActiveAndroid;
import com.activeandroid.Cache;
import com.activeandroid.TableInfo;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;

import okhttp3.OkHttp;

import org.junit.After;
import org.junit.Before;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

/**
 * Abstract config and setup for tests.
 * <p>
 * Starts ActiveAndroid and initiates xdrip with appContext.
 *
 * @author jamorham on 01/10/2017
 * @author Asbjørn Aarrestad, asbjorn@aarrestad.com - 2018.03
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = BuildConfig.targetSDK,
      //  packageName = "com.eveningoutpost.dexdrip",
        application = TestingApplication.class
)
public abstract class RobolectricTestWithConfig {

    @Before
    public void setUp() {
        // The next line can be used to output all logs from test-run to System.out
        // ShadowLog.stream = System.out;

        // okhttp 5 reads its public suffix list from the AAR's assets through the Context that
        // PlatformInitializer supplies at process start. androidx.startup does not run under
        // Robolectric, so supply it here — before anything reads the list, since the failure is cached.
        OkHttp.INSTANCE.initialize(RuntimeEnvironment.getApplication());

        xdrip.checkAppContext(RuntimeEnvironment.application);
        // xdrip keeps the context of the first test of the run, and Pref the preferences of that context, so every
        // preference a test set would reach the tests that run after it. Bind both to this test's application. This
        // has to stay in setUp: a method of its own could run after the setUp of a subclass and wipe what that sets.
        xdrip.setContextAlways(RuntimeEnvironment.application);
        Pref.resetPrefsCacheForTests();
    }

    /**
     * ActiveAndroid keeps its database for the life of the test JVM, not of one test, so whatever a
     * test saved would reach the test that runs after it. Empty every model table once the test and
     * its own tear-down are done. The name differs from the usual {@code tearDown} so that a subclass
     * method of that name does not override this one.
     */
    @After
    public void emptyDatabaseAfterTest() {
        if (!Cache.isInitialized()) {
            return;
        }
        final SQLiteDatabase database = ActiveAndroid.getDatabase();
        database.beginTransaction();
        try {
            // Rows point at each other (a calibration at its sensor). With this pragma SQLite checks
            // the references at commit, when every table is empty, so the order of the deletes is free.
            database.execSQL("PRAGMA defer_foreign_keys = ON");
            for (final TableInfo table : Cache.getTableInfos()) {
                database.execSQL("DELETE FROM " + table.getTableName());
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
        ActiveAndroid.clearCache();
    }

    /** Print all log messages for given tag */
    protected void printLogs(String tag) {
        System.out.println("\n\n============================== Start of '" + tag + "' logs ==============================");
        ShadowLog.getLogsForTag(tag)
                .forEach(log -> System.out.println(logTypeToString(log.type) + ": " + log.msg));
        System.out.println("==============================  End of '" + tag + "' logs  ==============================\n\n");
    }

    private static String logTypeToString(int type) {
        switch (type) {
            case Log.ASSERT:
                return "Assert";
            case Log.DEBUG:
                return "Debug";
            case Log.ERROR:
                return "Error";
            case Log.WARN:
                return "Warn";
            case Log.INFO:
                return "Info";
            case Log.VERBOSE:
                return "Verbose";
            default:
                return "?";
        }
    }
}
