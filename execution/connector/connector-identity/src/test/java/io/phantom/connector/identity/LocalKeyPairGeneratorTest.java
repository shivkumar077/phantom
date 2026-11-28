package io.phantom.connector.identity;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class LocalKeyPairGeneratorTest {

    @Test
    void generatesEd25519KeyPairAndConnectorIdentity() {
        LocalKeyPairGenerator generator = new LocalKeyPairGenerator();
        KeyPair keyPair = generator.generateEd25519KeyPair();

        String publicKeyBase64 = generator.encodePublicKeyBase64(keyPair);
        String thumbprint = generator.computePublicKeyThumbprint(keyPair);

        ConnectorIdentity identity = new ConnectorIdentity(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                LocalKeyPairGenerator.DEFAULT_ALGORITHM,
                publicKeyBase64,
                thumbprint
        );

        assertThat(keyPair.getPrivate()).isNotNull();
        assertThat(keyPair.getPublic()).isNotNull();
        assertThat(identity.publicKeyBase64()).isNotBlank();
        assertThat(identity.certificateThumbprint()).hasSize(64);
    }
}
