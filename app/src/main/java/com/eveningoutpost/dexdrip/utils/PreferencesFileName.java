package com.eveningoutpost.dexdrip.utils;

import java.io.File;

/**
 * Names of the settings file that a settings export or a backup carries.
 * <p>
 * Android keeps an app's settings in a file named after its application id, and an export or a
 * backup copies that file under the same name. A user who moves from upstream xDrip+ to a build
 * under another application id therefore brings a file named after upstream's id. This class lets
 * an import accept that file, and leaves a build that uses upstream's own id exactly as it was.
 */
public final class PreferencesFileName {

    public static final String UPSTREAM_APPLICATION_ID = "com.eveningoutpost.dexdrip";
    public static final String SUFFIX = "_preferences.xml";

    private PreferencesFileName() {
    }

    /**
     * The name of the file in which the app with this application id keeps its settings.
     */
    public static String of(final String applicationId) {
        return applicationId + SUFFIX;
    }

    /**
     * The settings file to import from in a folder: the app's own when it is there, otherwise the
     * one upstream's app wrote. When neither is there, the app's own path is returned so that the
     * caller reports a missing file the way it always did.
     */
    public static File find(final File folder, final String applicationId) {
        final File own = new File(folder, of(applicationId));
        if (own.isFile()) {
            return own;
        }
        final File upstream = new File(folder, of(UPSTREAM_APPLICATION_ID));
        return upstream.isFile() ? upstream : own;
    }

    /**
     * The name under which a settings file read from a backup belongs in this app: upstream's name
     * becomes the app's own, any other name is left alone.
     */
    public static String toOwn(final String name, final String applicationId) {
        return of(UPSTREAM_APPLICATION_ID).equals(name) ? of(applicationId) : name;
    }
}
