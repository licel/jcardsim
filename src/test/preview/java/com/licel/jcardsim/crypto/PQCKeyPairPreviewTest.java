/*
 * Copyright 2026-present Licel Corporation.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.licel.jcardsim.crypto;

import java.security.SecureRandom;
import java.util.Arrays;
import javacard.security.CryptoException;
import javacard.security.Key;
import javacard.security.KeyBuilder;
import javacard.security.KeyPair;
import javacard.security.NamedParameterSpec;
import javacard.security.PrivateKey;
import javacard.security.PublicKey;
import javacardx.security.pqc.EncodableKey;
import javacardx.security.pqc.PQCKeyFactory;
import junit.framework.TestCase;

/** Verify both factory overloads and legacy generation using the transformed Preview API. */
public class PQCKeyPairPreviewTest extends TestCase {
    private static final short[] NAMES = {
        NamedParameterSpec.ML_KEM_512, NamedParameterSpec.ML_KEM_768, NamedParameterSpec.ML_KEM_1024,
        NamedParameterSpec.ML_DSA_44, NamedParameterSpec.ML_DSA_65, NamedParameterSpec.ML_DSA_87
    };

    public void testFactoryKeys() {
        for (int i = 0; i < NAMES.length; i++) {
            short name = NAMES[i];
            PublicKey pub = (PublicKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PUBLIC);
            PrivateKey seed = (PrivateKey) PQCKeyFactory.buildKey(name,
                    (short) (KeyBuilder.ATTR_PRIVATE | PQCKeyFactory.ATTR_SEED));
            PrivateKey expanded = (PrivateKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PRIVATE);

            PQCKeyFactory.generateKeyPair(pub, seed);
            byte[] originalPublic = encoding(pub, name);
            byte[] originalSeed = encoding(seed, name);
            pub.clearKey();
            assertFalse(expanded.isInitialized());

            PQCKeyFactory.generateKeyPair(seed, pub, expanded);
            assertTrue(Arrays.equals(originalPublic, encoding(pub, name)));
            assertTrue(Arrays.equals(originalSeed, encoding(seed, name)));
            byte[] originalExpanded = encoding(expanded, name);
            assertTrue(originalExpanded.length > originalSeed.length);

            pub.clearKey();
            expanded.clearKey();
            PQCKeyFactory.generateKeyPair(seed, pub, null);
            assertTrue(Arrays.equals(originalPublic, encoding(pub, name)));
            assertFalse(expanded.isInitialized());
            PQCKeyFactory.generateKeyPair(seed, null, expanded);
            assertTrue(Arrays.equals(originalExpanded, encoding(expanded, name)));

            new KeyPair(pub, seed).genKeyPair();
            byte[] regenerated = encoding(pub, name);
            pub.clearKey();
            PQCKeyFactory.generateKeyPair(seed, pub, expanded);
            assertTrue(Arrays.equals(regenerated, encoding(pub, name)));

            pub.clearKey();
            expanded.clearKey();
            PQCKeyFactory.generateKeyPair(pub, expanded);
            assertTrue(pub.isInitialized());
            assertTrue(expanded.isInitialized());
        }
    }

    public void testFactoryExpansionWithDifferentSeeds() {
        SecureRandom random = new SecureRandom();
        for (int i = 0; i < NAMES.length; i++) {
            short name = NAMES[i];
            PublicKey pub = (PublicKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PUBLIC);
            PrivateKey seed = (PrivateKey) PQCKeyFactory.buildKey(name,
                    (short) (KeyBuilder.ATTR_PRIVATE | PQCKeyFactory.ATTR_SEED));
            PrivateKey expanded = (PrivateKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PRIVATE);
            EncodableKey input = (EncodableKey) seed;
            short length = input.getEncodingLength();

            byte[] first = random.generateSeed(length);
            input.setEncoded(first, (short) 0, length);
            PQCKeyFactory.generateKeyPair(seed, pub, expanded);
            assertTrue(Arrays.equals(first, encoding(seed, name)));
            byte[] originalPublic = encoding(pub, name);
            byte[] originalExpanded = encoding(expanded, name);

            byte[] second = random.generateSeed(length);
            input.setEncoded(second, (short) 0, length);
            PQCKeyFactory.generateKeyPair(seed, pub, expanded);
            assertTrue(Arrays.equals(second, encoding(seed, name)));
            assertFalse(Arrays.equals(originalPublic, encoding(pub, name)));
            assertFalse(Arrays.equals(originalExpanded, encoding(expanded, name)));
        }
    }

    public void testInvalidFactoryKeys() {
        PublicKey pub = (PublicKey) PQCKeyFactory.buildKey(NamedParameterSpec.ML_KEM_768, KeyBuilder.ATTR_PUBLIC);
        PrivateKey priv = (PrivateKey) PQCKeyFactory.buildKey(NamedParameterSpec.ML_DSA_65, KeyBuilder.ATTR_PRIVATE);
        try {
            PQCKeyFactory.generateKeyPair(null, priv);
            fail("Missing public key accepted");
        } catch (NullPointerException expected) {
            // Expected.
        }
        try {
            PQCKeyFactory.generateKeyPair(pub, null);
            fail("Missing private key accepted");
        } catch (NullPointerException expected) {
            // Expected.
        }
        try {
            PQCKeyFactory.generateKeyPair(pub, priv);
            fail("Mixed PQC algorithms accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
        KeyPair classic = new KeyPair(KeyPair.ALG_EC_FP, (short) 256);
        try {
            PQCKeyFactory.generateKeyPair(classic.getPublic(), classic.getPrivate());
            fail("Classic pair accepted by PQC factory");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
    }

    private static byte[] encoding(Key key, short name) {
        EncodableKey encoded = (EncodableKey) key;
        assertTrue(encoded.isInitialized());
        assertSame(NamedParameterSpec.getInstance(name), encoded.getParams());
        byte[] bytes = new byte[encoded.getEncodingLength()];
        assertEquals(bytes.length, encoded.getEncoded(bytes, (short) 0));
        return bytes;
    }
}
