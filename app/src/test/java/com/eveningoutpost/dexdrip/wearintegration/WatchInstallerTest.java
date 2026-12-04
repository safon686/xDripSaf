package com.eveningoutpost.dexdrip.wearintegration;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import android.content.Context;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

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

    // libadb-android's pairing can wait for a watch that has already accepted it. The caller must
    // get its answer within the limit, and the call left behind must not hold the process.
    @Test
    public void aCallThatBlocksEndsWithTimeoutAndLeavesADaemonThread() throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicReference<Thread> worker = new AtomicReference<>();
        try {
            final long begin = System.nanoTime();
            assertThrows(TimeoutException.class, () -> WatchInstaller.callWithin(100, () -> {
                worker.set(Thread.currentThread());
                started.countDown();
                awaitIgnoringInterrupts(release);
                return null;
            }));
            final long waitedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin);
            assertThat(waitedMillis).isLessThan(5000L);
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(worker.get().isDaemon()).isTrue();
        } finally {
            release.countDown();
        }
        worker.get().join(5000);
        assertThat(worker.get().isAlive()).isFalse();
    }

    @Test
    public void aCallThatFinishesInTimeReturnsWithoutError() throws Exception {
        final AtomicBoolean ran = new AtomicBoolean();
        WatchInstaller.callWithin(5000, () -> ran.getAndSet(true));
        assertThat(ran.get()).isTrue();
    }

    @Test
    public void aCallThatFailsPassesItsExceptionOn() {
        final IOException failure = new IOException("refused");
        final IOException thrown = assertThrows(IOException.class,
                () -> WatchInstaller.callWithin(5000, () -> {
                    throw failure;
                }));
        assertThat(thrown).isSameInstanceAs(failure);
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

    // A blocking socket read does not react to an interrupt either.
    private static void awaitIgnoringInterrupts(CountDownLatch latch) {
        while (latch.getCount() > 0) {
            try {
                latch.await();
            } catch (InterruptedException ignored) {
                // keep waiting
            }
        }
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
