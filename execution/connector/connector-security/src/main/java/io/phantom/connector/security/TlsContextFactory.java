package io.phantom.connector.security;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;

/**
 * Constructs strict TLS / mTLS SSLContext instances.
 * Never disables certificate chain or hostname verification.
 */
public final class TlsContextFactory {

    private static final String TLS_PROTOCOL = "TLSv1.3";

    private TlsContextFactory() {
    }

    /**
     * Builds a TLS context using the JVM default truststore (or a custom truststore)
     * and an optional client keystore for mTLS.
     */
    public static SSLContext create(KeyStore trustStore, KeyStore clientKeyStore, char[] keyPassword) {
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(
                    TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore);

            KeyManager[] keyManagers = null;
            if (clientKeyStore != null) {
                KeyManagerFactory kmf = KeyManagerFactory.getInstance(
                        KeyManagerFactory.getDefaultAlgorithm());
                kmf.init(clientKeyStore, keyPassword);
                keyManagers = kmf.getKeyManagers();
            }

            SSLContext context = SSLContext.getInstance(TLS_PROTOCOL);
            context.init(keyManagers, tmf.getTrustManagers(), new SecureRandom());
            return context;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to initialize TLS SSLContext", ex);
        }
    }
}
