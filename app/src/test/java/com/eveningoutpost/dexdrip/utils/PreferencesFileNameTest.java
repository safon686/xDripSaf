package com.eveningoutpost.dexdrip.utils;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;

/**
 * Tests for {@link PreferencesFileName}, which decides which exported settings file an import reads
 * and under which name a backed up settings file is restored.
 */
public class PreferencesFileNameTest {

    private static final String FORK_ID = "com.xdripsaf.app";
    private static final String UPSTREAM_ID = "com.eveningoutpost.dexdrip";

    @Rule
    public final TemporaryFolder directory = new TemporaryFolder();

    private File create(final String name) throws IOException {
        final File file = directory.newFile(name);
        assertThat(file.exists()).isTrue();
        return file;
    }

    // -- name --

    @Test
    public void of_isTheApplicationIdWithTheSuffix() {
        assertWithMessage("fork's name").that(PreferencesFileName.of(FORK_ID))
                .isEqualTo("com.xdripsaf.app_preferences.xml");
        assertWithMessage("upstream's name").that(PreferencesFileName.of(UPSTREAM_ID))
                .isEqualTo("com.eveningoutpost.dexdrip_preferences.xml");
    }

    // -- find, in a build with its own application id --

    @Test
    public void find_ownFileOnly_returnsOwnFile() throws IOException {
        // :: Setup
        final File own = create("com.xdripsaf.app_preferences.xml");

        // :: Verify
        assertThat(PreferencesFileName.find(directory.getRoot(), FORK_ID)).isEqualTo(own);
    }

    @Test
    public void find_upstreamFileOnly_returnsUpstreamFile() throws IOException {
        // :: Setup
        final File upstream = create("com.eveningoutpost.dexdrip_preferences.xml");

        // :: Verify
        assertThat(PreferencesFileName.find(directory.getRoot(), FORK_ID)).isEqualTo(upstream);
    }

    @Test
    public void find_neitherFile_returnsOwnPathWhichDoesNotExist() {
        // :: Act
        final File found = PreferencesFileName.find(directory.getRoot(), FORK_ID);

        // :: Verify
        assertThat(found).isEqualTo(new File(directory.getRoot(), "com.xdripsaf.app_preferences.xml"));
        assertThat(found.exists()).isFalse();
    }

    @Test
    public void find_bothFiles_prefersOwnFile() throws IOException {
        // :: Setup
        create("com.eveningoutpost.dexdrip_preferences.xml");
        final File own = create("com.xdripsaf.app_preferences.xml");

        // :: Verify
        assertThat(PreferencesFileName.find(directory.getRoot(), FORK_ID)).isEqualTo(own);
    }

    @Test
    public void find_folderThatDoesNotExist_returnsOwnPathWhichDoesNotExist() {
        // :: Setup
        final File missing = new File(directory.getRoot(), "not-there");

        // :: Act
        final File found = PreferencesFileName.find(missing, FORK_ID);

        // :: Verify
        assertThat(found).isEqualTo(new File(missing, "com.xdripsaf.app_preferences.xml"));
    }

    @Test
    public void find_ownNameIsAFolder_fallsBackToUpstreamFile() throws IOException {
        // :: Setup
        assertThat(directory.newFolder("com.xdripsaf.app_preferences.xml").isDirectory()).isTrue();
        final File upstream = create("com.eveningoutpost.dexdrip_preferences.xml");

        // :: Verify
        assertThat(PreferencesFileName.find(directory.getRoot(), FORK_ID)).isEqualTo(upstream);
    }

    // -- find, in a build that uses upstream's application id: nothing changes --

    @Test
    public void find_upstreamBuildWithItsFile_returnsThatFile() throws IOException {
        // :: Setup
        final File own = create("com.eveningoutpost.dexdrip_preferences.xml");

        // :: Verify
        assertThat(PreferencesFileName.find(directory.getRoot(), UPSTREAM_ID)).isEqualTo(own);
    }

    @Test
    public void find_upstreamBuildWithoutItsFile_returnsItsPathWhichDoesNotExist() throws IOException {
        // :: Setup
        create("com.xdripsaf.app_preferences.xml");

        // :: Act
        final File found = PreferencesFileName.find(directory.getRoot(), UPSTREAM_ID);

        // :: Verify
        assertThat(found).isEqualTo(new File(directory.getRoot(), "com.eveningoutpost.dexdrip_preferences.xml"));
        assertThat(found.exists()).isFalse();
    }

    // -- toOwn --

    @Test
    public void toOwn_upstreamName_becomesTheForksName() {
        assertThat(PreferencesFileName.toOwn("com.eveningoutpost.dexdrip_preferences.xml", FORK_ID))
                .isEqualTo("com.xdripsaf.app_preferences.xml");
    }

    @Test
    public void toOwn_ownName_isLeftAlone() {
        assertThat(PreferencesFileName.toOwn("com.xdripsaf.app_preferences.xml", FORK_ID))
                .isEqualTo("com.xdripsaf.app_preferences.xml");
    }

    @Test
    public void toOwn_otherName_isLeftAlone() {
        assertThat(PreferencesFileName.toOwn("DexDrip.db", FORK_ID)).isEqualTo("DexDrip.db");
        assertThat(PreferencesFileName.toOwn("other.app_preferences.xml", FORK_ID))
                .isEqualTo("other.app_preferences.xml");
    }

    @Test
    public void toOwn_upstreamBuild_changesNothing() {
        assertThat(PreferencesFileName.toOwn("com.eveningoutpost.dexdrip_preferences.xml", UPSTREAM_ID))
                .isEqualTo("com.eveningoutpost.dexdrip_preferences.xml");
        assertThat(PreferencesFileName.toOwn("com.xdripsaf.app_preferences.xml", UPSTREAM_ID))
                .isEqualTo("com.xdripsaf.app_preferences.xml");
    }
}
