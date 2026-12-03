package com.eveningoutpost.dexdrip.wearintegration;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import android.content.Context;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.io.File;

public class WatchInstallerTest extends RobolectricTestWithConfig {

    private Context context;

    @Before
    @Override
    public void setUp() {
        super.setUp();
        context = RuntimeEnvironment.getApplication();
        deleteKeys();
    }

    @Test
    public void parseAddressReadsHostAndPort() {
        final WatchInstaller.Address address = WatchInstaller.parseAddress(" 192.168.1.20:37155 ");
        assertThat(address.host).isEqualTo("192.168.1.20");
        assertThat(address.port).isEqualTo(37155);
    }

    @Test
    public void parseAddressReadsBracketedIpv6() {
        final WatchInstaller.Address address = WatchInstaller.parseAddress("[fe80::1]:5555");
        assertThat(address.host).isEqualTo("fe80::1");
        assertThat(address.port).isEqualTo(5555);
    }

    @Test
    public void parseAddressRejectsWhatIsNotHostAndPort() {
        for (String text : new String[]{null, "", "192.168.1.20", "192.168.1.20:", ":5555", "[]:5555",
                "192.168.1.20:port", "192.168.1.20:0", "192.168.1.20:65536"}) {
            assertThrows(text, IllegalArgumentException.class, () -> WatchInstaller.parseAddress(text));
        }
    }

    @Test
    public void installSucceedsOnlyWhenTheWatchSaysSuccess() {
        assertThat(WatchInstaller.isInstallSuccess("Success\n")).isTrue();
        assertThat(WatchInstaller.isInstallSuccess("Performing Streamed Install\nSuccess")).isTrue();
        assertThat(WatchInstaller.isInstallSuccess("Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]")).isFalse();
        assertThat(WatchInstaller.isInstallSuccess("")).isFalse();
        assertThat(WatchInstaller.isInstallSuccess(null)).isFalse();
    }

    // A watch that was paired once must keep recognising the phone, so the key has to survive.
    @Test
    public void keyIsKeptBetweenConnections() throws Exception {
        final byte[] first = new WatchAdbConnectionManager(context).getCertificate().getEncoded();
        final byte[] second = new WatchAdbConnectionManager(context).getCertificate().getEncoded();
        assertThat(second).isEqualTo(first);
    }

    @Test
    public void keyIsRenewedWhenItsCertificateIsMissing() throws Exception {
        final byte[] first = new WatchAdbConnectionManager(context).getCertificate().getEncoded();
        assertThat(new File(context.getFilesDir(), "watch_adb/certificate.der").delete()).isTrue();
        final byte[] second = new WatchAdbConnectionManager(context).getCertificate().getEncoded();
        assertThat(second).isNotEqualTo(first);
    }

    private void deleteKeys() {
        final File directory = new File(context.getFilesDir(), "watch_adb");
        final File[] files = directory.listFiles();
        if (files != null) {
            for (File file : files) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}
