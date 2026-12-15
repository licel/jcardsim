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

import com.licel.jcardsim.crypto.MLKEMKeyImpl.ParameterSet;
import com.licel.jcardsim.crypto.MLKEMPrivateKeyImpl.Form;
import java.util.Arrays;
import javacard.security.AESKey;
import javacard.security.CryptoException;
import javacard.security.KeyBuilder;
import junit.framework.TestCase;
import org.bouncycastle.crypto.kems.MLKEMExtractor;

import static com.licel.jcardsim.crypto.MLKEMImpl.PREVIEW_MODE_ENCAPSULATION;
import static com.licel.jcardsim.crypto.MLKEMImpl.PREVIEW_MODE_DECAPSULATION;
import static com.licel.jcardsim.crypto.MLKEMImpl.PREVIEW_MODE_EXPAND;

public class MLKEMImplTest extends TestCase {
    private static final short ZERO = 0;
    private static final short ONE = 1;
    private static final short BOTH = PREVIEW_MODE_ENCAPSULATION | PREVIEW_MODE_DECAPSULATION;

    public void testEncapsulationAndDecapsulation() {
        checkOperations(ParameterSet.ML_KEM_512, 768);
        checkOperations(ParameterSet.ML_KEM_768, 1088);
        checkOperations(ParameterSet.ML_KEM_1024, 1568);
    }

    private void checkOperations(ParameterSet set, int size) {
        MLKEMPublicKeyImpl pub = new MLKEMPublicKeyImpl(set);
        MLKEMPrivateKeyImpl seed = new MLKEMPrivateKeyImpl(set, Form.SEED);
        MLKEMPrivateKeyImpl expanded = new MLKEMPrivateKeyImpl(set, Form.EXPANDED);
        byte[] rawSeed = new byte[64];
        for (int i = 0; i < rawSeed.length; i++) rawSeed[i] = (byte) i;
        seed.setEncoded(rawSeed, ZERO, (short) rawSeed.length);
        KeyPairImpl.expandPQCSeed(seed, pub, expanded);

        MLKEMImpl enc = MLKEMImpl.create(set.name, PREVIEW_MODE_ENCAPSULATION);
        MLKEMImpl dec = MLKEMImpl.create(set.name, PREVIEW_MODE_DECAPSULATION);
        MLKEMImpl both = MLKEMImpl.create(set.name, (short) (BOTH | PREVIEW_MODE_EXPAND));
        assertEquals(size, enc.cipherTextSize());
        assertEquals(size, dec.cipherTextSize());
        assertEquals(32, both.sharedSecretSize());
        byte[] ct = new byte[size + 2];
        byte[] secret = new byte[34];
        byte[] recovered = new byte[34];
        Arrays.fill(ct, (byte) 0x55);
        assertEquals(size, enc.encapsulate(pub, ct, ONE, secret, ONE));
        assertEquals(0x55, ct[0]);
        assertEquals(0x55, ct[size + 1]);
        assertEquals(32, dec.decapsulate(expanded, ct, ONE, recovered, ONE));
        assertTrue(Arrays.equals(secret, recovered));
        assertEquals(32, both.decapsulate(seed, ct, ONE, recovered, ONE));
        assertTrue(Arrays.equals(secret, recovered));
        try {
            dec.decapsulate(seed, ct, ONE, recovered, ONE);
            fail("Seed accepted without MODE_EXPAND");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }

        byte[] encoded = new byte[set.publicBytes + 2];
        pub.getEncoded(encoded, ONE);
        byte[] previous = ct.clone();
        assertEquals(size, both.encapsulate(encoded, ONE, set.publicBytes, ct, ONE, secret, ONE));
        assertFalse("Repeated encapsulation across instances", Arrays.equals(previous, ct));
        assertEquals(32, both.decapsulate(expanded, ct, ONE, recovered, ONE));
        assertTrue(Arrays.equals(secret, recovered));
        previous = ct.clone();
        assertEquals(size, both.encapsulate(pub, ct, ONE, secret, ONE));
        assertFalse("Repeated encapsulation on the same instance", Arrays.equals(previous, ct));

        // Select a non-zero slice of the shared secret for a Java Card AES key.
        AESKey aes = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
        byte[] actual = new byte[16];
        short from = 3;
        short to = 19;
        assertEquals(16, both.decapsulate(seed, ct, ONE, aes, from, to));
        aes.getKey(actual, ZERO);
        assertTrue(Arrays.equals(Arrays.copyOfRange(secret, 1 + from, 1 + to), actual));

        MLKEMExtractor extractor = new MLKEMExtractor(expanded.getParameters());
        for (int i = 0; i < 2; i++) {
            aes.clearKey();
            short written = i == 0 ? enc.encapsulate(pub, ct, ONE, aes, from, to)
                    : enc.encapsulate(encoded, ONE, set.publicBytes, ct, ONE, aes, from, to);
            assertEquals(size, written);
            assertTrue(aes.isInitialized());
            byte[] expected = extractor.extractSecret(Arrays.copyOfRange(ct, 1, size + 1));
            aes.getKey(actual, ZERO);
            assertTrue(Arrays.equals(Arrays.copyOfRange(expected, from, to), actual));
        }
        byte[] after = new byte[64];
        seed.getEncoded(after, ZERO);
        assertTrue("Seed changed", Arrays.equals(rawSeed, after));
    }

    public void testOutputBuffers() {
        ParameterSet set = ParameterSet.ML_KEM_512;
        MLKEMImpl kem = MLKEMImpl.create(set.name, BOTH);
        MLKEMPublicKeyImpl pub = new MLKEMPublicKeyImpl(set);
        MLKEMPrivateKeyImpl priv = new MLKEMPrivateKeyImpl(set, Form.EXPANDED);
        new javacard.security.KeyPair(pub, priv).genKeyPair();
        short size = kem.cipherTextSize();
        byte[] buffer = new byte[size + 32];
        try {
            kem.encapsulate(pub, buffer, ZERO, buffer, (short) (size - 1));
            fail("Overlapping outputs");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
        try {
            kem.encapsulate(pub, buffer, ZERO, new byte[31], ZERO);
            fail("Short secret buffer");
        } catch (ArrayIndexOutOfBoundsException expected) {
            assertTrue(Arrays.equals(new byte[buffer.length], buffer));
        }
        assertEquals(size, kem.encapsulate(pub, buffer, ZERO, buffer, size));
        assertEquals(32, kem.decapsulate(priv, buffer, ZERO, buffer, ZERO));
        assertTrue(Arrays.equals(Arrays.copyOfRange(buffer, size, buffer.length), Arrays.copyOf(buffer, 32)));
    }

    public void testInvalidKeysAndBuffers() {
        ParameterSet set = ParameterSet.ML_KEM_512;
        MLKEMImpl kem = MLKEMImpl.create(set.name, BOTH);
        MLKEMPublicKeyImpl pub = new MLKEMPublicKeyImpl(set);
        MLKEMPrivateKeyImpl priv = new MLKEMPrivateKeyImpl(set, Form.EXPANDED);
        byte[] ct = new byte[kem.cipherTextSize()];
        byte[] secret = new byte[kem.sharedSecretSize()];
        try {
            kem.encapsulate(pub, ct, ZERO, secret, ZERO);
            fail("Uninitialized public key");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
        try {
            kem.decapsulate(priv, ct, ZERO, secret, ZERO);
            fail("Uninitialized private key");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
        new javacard.security.KeyPair(pub, priv).genKeyPair();
        MLKEMImpl other = MLKEMImpl.create(ParameterSet.ML_KEM_768.name, BOTH);
        byte[] longer = new byte[other.cipherTextSize()];
        try {
            other.encapsulate(pub, longer, ZERO, secret, ZERO);
            fail("Wrong public key parameters");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
        try {
            other.decapsulate(priv, longer, ZERO, secret, ZERO);
            fail("Wrong private key parameters");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
        byte[] invalid = new byte[set.publicBytes];
        Arrays.fill(invalid, (byte) 0xff);
        for (short n = (short) (set.publicBytes - 1); n <= set.publicBytes; n++) {
            try {
                kem.encapsulate(invalid, ZERO, n, ct, ZERO, secret, ZERO);
                fail("Invalid encoded public key");
            } catch (CryptoException e) {
                assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
            }
        }
        try {
            kem.decapsulate(priv, ct, ONE, secret, ZERO);
            fail("Truncated ciphertext");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
        AESKey key = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
        short[][] ranges = {{-1, 15}, {5, 3}, {17, 33}, {0, 15}};
        for (int i = 0; i < ranges.length; i++) {
            try {
                kem.encapsulate(pub, ct, ZERO, key, ranges[i][0], ranges[i][1]);
                fail("Invalid secret range for encapsulation");
            } catch (CryptoException e) {
                assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
            }
            try {
                kem.decapsulate(priv, ct, ZERO, key, ranges[i][0], ranges[i][1]);
                fail("Invalid secret range for decapsulation");
            } catch (CryptoException e) {
                assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
            }
        }
        assertFalse(key.isInitialized());
        assertTrue(Arrays.equals(new byte[ct.length], ct));
    }
}
