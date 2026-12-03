package com.eveningoutpost.dexdrip.wearintegration;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Date;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;

// Talks to a watch's adb daemon. The key pair lives in the app's private files, so a watch paired
// once keeps accepting this phone until the user removes it from the watch's paired devices.
class WatchAdbConnectionManager extends AbsAdbConnectionManager {

    private static final String DIRECTORY = "watch_adb";
    private static final String KEY_FILE = "private_key.pk8";
    private static final String CERTIFICATE_FILE = "certificate.der";
    private static final long CERTIFICATE_DAYS = 365L * 30;

    private final PrivateKey privateKey;
    private final Certificate certificate;

    WatchAdbConnectionManager(@NonNull Context context) throws Exception {
        final File directory = new File(context.getFilesDir(), DIRECTORY);
        final File keyFile = new File(directory, KEY_FILE);
        final File certificateFile = new File(directory, CERTIFICATE_FILE);
        if (keyFile.isFile() && certificateFile.isFile()) {
            privateKey = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(read(keyFile)));
            certificate = CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(read(certificateFile)));
        } else {
            final KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            final KeyPair keyPair = generator.generateKeyPair();
            final long now = System.currentTimeMillis();
            final X500Name name = new X500Name("CN=xDrip");
            certificate = new JcaX509CertificateConverter().getCertificate(new JcaX509v3CertificateBuilder(
                    name, BigInteger.valueOf(now), new Date(now - TimeUnit.DAYS.toMillis(1)),
                    new Date(now + TimeUnit.DAYS.toMillis(CERTIFICATE_DAYS)), name, keyPair.getPublic())
                    .build(new JcaContentSignerBuilder("SHA256withRSA").build(keyPair.getPrivate())));
            privateKey = keyPair.getPrivate();
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new IOException("Cannot create " + directory);
            }
            // The certificate is written last: a key without it is regenerated on the next start.
            write(keyFile, privateKey.getEncoded());
            write(certificateFile, certificate.getEncoded());
        }
        // Over adb on Wi-Fi (Wear OS 2) the connection waits while the user allows this phone on
        // the watch, so give them time to find the question.
        setTimeout(60, TimeUnit.SECONDS);
    }

    @NonNull
    @Override
    protected PrivateKey getPrivateKey() {
        return privateKey;
    }

    @NonNull
    @Override
    protected Certificate getCertificate() {
        return certificate;
    }

    // Shown in the watch's list of paired devices.
    @NonNull
    @Override
    protected String getDeviceName() {
        return "xDrip on " + Build.MODEL;
    }

    private static byte[] read(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            final byte[] buffer = new byte[(int) file.length()];
            int offset = 0;
            while (offset < buffer.length) {
                final int count = in.read(buffer, offset, buffer.length - offset);
                if (count < 0) throw new IOException("Short read of " + file);
                offset += count;
            }
            return buffer;
        }
    }

    private static void write(File file, byte[] bytes) throws IOException {
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
    }
}
