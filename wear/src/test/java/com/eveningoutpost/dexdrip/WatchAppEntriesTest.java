package com.eveningoutpost.dexdrip;

import static com.google.common.truth.Truth.assertThat;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.preference.Preference;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

// What the watch lists show for the app, which depends on the application id the app was built with:
// upstream's id keeps upstream's names and icon, any other id gets the fork's, so that both apps can
// be told apart on one watch. CI builds and tests both ids.
public class WatchAppEntriesTest extends RobolectricTestWithConfig {

    private static final String UPSTREAM_ID = "com.eveningoutpost.dexdrip";
    private static final String FORK_NAME = "xDripSaf";

    private Context context;

    @Before
    public void useTheApplicationContext() {
        context = RuntimeEnvironment.getApplication();
    }

    private static boolean upstreamId() {
        return BuildConfig.APPLICATION_ID.equals(UPSTREAM_ID);
    }

    private String string(final int id) {
        return context.getString(id);
    }

    @Test
    public void listNamesFollowTheApplicationId() {
        if (upstreamId()) {
            assertThat(string(R.string.app_name)).isEqualTo("XDrip Prefs.");
            assertThat(string(R.string.label_xdrip)).isEqualTo("XDrip");
            assertThat(string(R.string.label_xdrip_large)).isEqualTo("XDrip(Large)");
            assertThat(string(R.string.label_xdrip_big_chart)).isEqualTo("XDrip(BigChart)");
            assertThat(string(R.string.label_xdrip_circle)).isEqualTo("XDrip(Circle)");
            assertThat(string(R.string.label_xdrip_snooze)).isEqualTo("Snooze Alert");
            assertThat(string(R.string.label_xdrip_complication)).isEqualTo("xDrip Complication Provider");
        } else {
            final int[] names = {R.string.app_name, R.string.label_xdrip, R.string.label_xdrip_large,
                    R.string.label_xdrip_big_chart, R.string.label_xdrip_circle, R.string.label_xdrip_snooze,
                    R.string.label_xdrip_complication};
            final Set<String> seen = new HashSet<>();
            for (final int name : names) {
                assertThat(string(name)).startsWith(FORK_NAME);
                seen.add(string(name));
            }
            // "xDripSaf" is the app list entry and the first watch face; every other name is its own
            assertThat(seen).hasSize(names.length - 1);
        }
    }

    @Test
    public void everyEntryTheWatchListsCarriesTheBuildsNameAndIcon() throws PackageManager.NameNotFoundException {
        final PackageManager packages = context.getPackageManager();
        final String pkg = context.getPackageName();

        assertThat(service(".Home").labelRes).isEqualTo(R.string.label_xdrip);
        assertThat(service(".LargeHome").labelRes).isEqualTo(R.string.label_xdrip_large);
        assertThat(service(".BIGChart").labelRes).isEqualTo(R.string.label_xdrip_big_chart);
        assertThat(service(".CircleWatchface").labelRes).isEqualTo(R.string.label_xdrip_circle);
        assertThat(service(".services.CustomComplicationProviderService").labelRes)
                .isEqualTo(R.string.label_xdrip_complication);

        final int icon = upstreamId() ? R.drawable.ic_icon : R.drawable.ic_icon_saf;
        assertThat(context.getApplicationInfo().icon).isEqualTo(icon);
        for (final String activity : new String[]{".NWPreferences", ".QuickSnooze"}) {
            assertThat(packages.getActivityInfo(new ComponentName(pkg, "com.eveningoutpost.dexdrip" + activity), 0).icon)
                    .isEqualTo(icon);
        }
    }

    @Test
    public void onlySettingsAndQuickSnoozeAreInTheAppList() {
        // The activities left out of the app list are reached from the settings screen, the watch
        // face menu and the phone. QuickSnooze stays: it is meant to be bound to a button.
        assertThat(launcherActivities()).containsExactly(
                "com.eveningoutpost.dexdrip.NWPreferences", "com.eveningoutpost.dexdrip.QuickSnooze");
    }

    @Test
    public void activitiesLeftOutOfTheAppListCanStillBeStartedByName() throws PackageManager.NameNotFoundException {
        for (final String name : new String[]{"KeypadInputActivity", "Simulation"}) {
            final ActivityInfo info = context.getPackageManager().getActivityInfo(
                    new ComponentName(context.getPackageName(), "com.eveningoutpost.dexdrip." + name), 0);
            assertThat(info.exported).isTrue();
        }
    }

    @Test
    public void settingsScreenOpensTheActivitiesLeftOutOfTheAppList() {
        final NWPreferences settings = Robolectric.buildActivity(NWPreferences.class).create().get();

        assertOpens(settings.findPreference("open_keypad_treatment"), KeypadInputActivity.class);
        assertOpens(settings.findPreference("open_spoken_treatment"), Simulation.class);
    }

    @Test
    public void notificationChannelNamesAreEnglishByDefault() {
        assertLatin(R.string.glucose_level_notifications, R.string.other_alert_notifications,
                R.string.general_notifications);
    }

    @Test
    @Config(qualifiers = "ru")
    public void notificationChannelNamesAreRussianInRussian() {
        assertCyrillic(R.string.glucose_level_notifications, R.string.other_alert_notifications,
                R.string.general_notifications);
    }

    private ServiceInfo service(final String name) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getServiceInfo(
                new ComponentName(context.getPackageName(), "com.eveningoutpost.dexdrip" + name), 0);
    }

    private Set<String> launcherActivities() {
        final Intent launcher = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(context.getPackageName());
        final List<ResolveInfo> entries = context.getPackageManager().queryIntentActivities(launcher, 0);
        final Set<String> names = new HashSet<>();
        for (final ResolveInfo entry : entries) {
            names.add(entry.activityInfo.name);
        }
        return names;
    }

    private void assertOpens(final Preference preference, final Class<?> activity) {
        assertThat(preference).isNotNull();
        final ComponentName target = preference.getIntent().getComponent();
        assertThat(target.getClassName()).isEqualTo(activity.getName());
        assertThat(target.getPackageName()).isEqualTo(context.getPackageName());
    }

    private void assertLatin(final int... ids) {
        for (final int id : ids) {
            assertThat(Character.UnicodeScript.of(string(id).codePointAt(0))).isEqualTo(Character.UnicodeScript.LATIN);
        }
    }

    private void assertCyrillic(final int... ids) {
        for (final int id : ids) {
            assertThat(Character.UnicodeScript.of(string(id).codePointAt(0))).isEqualTo(Character.UnicodeScript.CYRILLIC);
        }
    }
}
