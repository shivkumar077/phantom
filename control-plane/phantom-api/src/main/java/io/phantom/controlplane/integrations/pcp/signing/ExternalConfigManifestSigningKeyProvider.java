package io.phantom.controlplane.integrations.pcp.signing;

import io.phantom.controlplane.integrations.pcp.config.PcpProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * Loads the Ed25519 signing key from externalized configuration.
 * Never generates ephemeral keys on restart and never logs key material.
 */
@Component
@ConditionalOnMissingBean(ManifestSigningKeyProvider.class)
public class ExternalConfigManifestSigningKeyProvider implements ManifestSigningKeyProvider {

    private final PcpProperties properties;

    public ExternalConfigManifestSigningKeyProvider(PcpProperties properties) {
        this.properties = properties;
    }

    @Override
    public String currentKeyId() {
        return properties.signingKeyId();
    }

    @Override
    public PrivateKey currentPrivateKey() {
        String base64 = properties.signingPrivateKeyBase64();
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("PHANTOM_PCP_SIGNING_PRIVATE_KEY_BASE64 is not configured");
        }
        try {
            byte[] der = Base64.getDecoder().decode(base64.trim());
            return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("Failed to decode Ed25519 manifest signing key", ex);
        }
    }
}
