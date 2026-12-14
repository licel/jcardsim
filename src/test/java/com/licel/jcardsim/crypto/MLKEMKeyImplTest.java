/*
 * Copyright 2015-present Licel Corporation.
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
import java.security.SecureRandom;
import java.util.Arrays;
import javacard.security.CryptoException;
import junit.framework.TestCase;
import org.bouncycastle.crypto.CipherParameters;
import org.bouncycastle.crypto.SecretWithEncapsulation;
import org.bouncycastle.crypto.params.MLKEMParameters;
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters;
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters;
import org.bouncycastle.crypto.kems.MLKEMGenerator;
import org.bouncycastle.crypto.kems.MLKEMExtractor;

import static com.licel.jcardsim.crypto.MLKEMPrivateKeyImpl.Form.EXPANDED;
import static com.licel.jcardsim.crypto.MLKEMPrivateKeyImpl.Form.SEED;

/** Public, seed and expanded keys share the same parameter set. */
public class MLKEMKeyImplTest extends TestCase {
    private static final short ZERO = 0;

    public MLKEMKeyImplTest(String testName) {
        super(testName);
    }

    public void testTypeSizeAndEncodingLength() {
        checkLengths(ParameterSet.ML_KEM_512, 512, 800, 1632);
        checkLengths(ParameterSet.ML_KEM_768, 768, 1184, 2400);
        checkLengths(ParameterSet.ML_KEM_1024, 1024, 1568, 3168);
    }

    public void testUninitializedKey() {
        for (ParameterSet set : ParameterSet.values()) {
            for (MLKEMKeyImpl key : keys(set)) {
                assertUnreadable(key);
            }
            try {
                new MLKEMPrivateKeyImpl(set, SEED).getPublicKey(new byte[set.publicBytes], ZERO);
                fail("An empty private key has no public key");
            } catch (CryptoException e) {
                assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
            }
        }
    }

    public void testPublicKeyParameters() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPublicKeyParameters bc = reference(set, 1).getPublicKeyParameters();
            MLKEMPublicKeyImpl key = new MLKEMPublicKeyImpl(set);
            key.setParameters(bc);
            assertTrue(key.isInitialized());
            assertSame(set.bc, key.getParameters().getParameters());
            assertBytes(bc.getEncoded(), encode(key));
            assertBytes(bc.getEncoded(), key.getParameters().getEncoded());
        }
    }

    public void testPrivateKeyParameters() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPrivateKeyParameters bc = reference(set, 2);
            MLKEMPrivateKeyImpl seed = new MLKEMPrivateKeyImpl(set, SEED);
            MLKEMPrivateKeyImpl expanded = new MLKEMPrivateKeyImpl(set, EXPANDED);
            seed.setParameters(bc);
            expanded.setParameters(bc);
            assertBytes(bc.getSeed(), encode(seed));
            assertBytes(bc.getEncoded(), encode(expanded));
            assertBytes(bc.getEncoded(), seed.getParameters().getEncoded());
            assertBytes(bc.getEncoded(), expanded.getParameters().getEncoded());
            assertBytes(bc.getSeed(), encode(seed));
        }
    }

    public void testGetPublicKey() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPrivateKeyParameters bc = reference(set, 3);
            for (MLKEMPrivateKeyImpl key : new MLKEMPrivateKeyImpl[]{
                    new MLKEMPrivateKeyImpl(set, SEED), new MLKEMPrivateKeyImpl(set, EXPANDED)}) {
                key.setParameters(bc);
                byte[] out = new byte[set.publicBytes + 4];
                Arrays.fill(out, (byte) 7);
                assertEquals(3 + set.publicBytes, key.getPublicKey(out, (short) 3));
                assertBytes(bc.getPublicKey(), Arrays.copyOfRange(out, 3, 3 + set.publicBytes));
                assertEquals(7, out[2]);
                assertEquals(7, out[out.length - 1]);
            }
        }
    }

    public void testEncodedOffsetsAndDefensiveCopies() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPrivateKeyParameters bc = reference(set, 4);
            for (MLKEMKeyImpl key : keys(set)) {
                byte[] expected = bytesFor(key, bc);
                byte[] in = new byte[expected.length + 5];
                System.arraycopy(expected, 0, in, 2, expected.length);
                key.setEncoded(in, (short) 2, (short) expected.length);
                Arrays.fill(in, (byte) 42);
                byte[] out = new byte[expected.length + 6];
                Arrays.fill(out, (byte) 7);
                int end = key.getEncoded(out, (short) 4);
                assertEquals(4 + expected.length, end);
                assertBytes(expected, Arrays.copyOfRange(out, 4, end));
                assertEquals(7, out[3]);
                assertEquals(7, out[end]);
                Arrays.fill(out, (byte) 0);
                assertBytes(expected, encode(key));
            }
        }
    }

    public void testLeadingZeroAndAllZeroSeeds() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPrivateKeyImpl key = new MLKEMPrivateKeyImpl(set, SEED);
            byte[] seed = new byte[64];
            for (int i = 0; i < 2; i++) {
                seed[63] = (byte) i;
                key.setEncoded(seed, ZERO, (short) 64);
                assertTrue(key.isInitialized());
                assertBytes(seed, key.getParameters().getSeed());
                assertBytes(seed, encode(key));
            }
        }
    }

    public void testInvalidLengthPreservesKey() {
        for (ParameterSet set : ParameterSet.values()) {
            for (MLKEMKeyImpl key : keys(set)) {
                byte[] original = bytesFor(key, reference(set, 5));
                key.setEncoded(original, ZERO, (short) original.length);
                for (int delta : new int[]{-1, 1}) {
                    byte[] wrong = new byte[original.length + delta];
                    rejectEncoding(key, wrong);
                    assertBytes(original, encode(key));
                }
            }
        }
    }

    public void testInvalidBufferRangePreservesKey() {
        for (ParameterSet set : ParameterSet.values()) {
            for (MLKEMKeyImpl key : keys(set)) {
                byte[] original = bytesFor(key, reference(set, 6));
                key.setEncoded(original, ZERO, (short) original.length);
                for (short off : new short[]{-1, 1}) {
                    try {
                        key.setEncoded(new byte[original.length], off, (short) original.length);
                        fail("Invalid input range");
                    } catch (ArrayIndexOutOfBoundsException expected) {
                        assertBytes(original, encode(key));
                    }
                }
                byte[] out = new byte[original.length];
                try {
                    key.getEncoded(out, (short) 1);
                    fail("Output too small");
                } catch (CryptoException e) {
                    assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
                    assertBytes(new byte[out.length], out);
                }
            }
        }
    }

    public void testInvalidKeyMaterialPreservesKey() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPrivateKeyParameters bc = reference(set, 7);
            MLKEMPublicKeyImpl pub = new MLKEMPublicKeyImpl(set);
            pub.setParameters(bc.getPublicKeyParameters());
            byte[] invalid = new byte[set.publicBytes];
            Arrays.fill(invalid, (byte) 0xff);
            rejectEncoding(pub, invalid);
            assertBytes(bc.getPublicKey(), encode(pub));

            MLKEMPrivateKeyImpl priv = new MLKEMPrivateKeyImpl(set, EXPANDED);
            priv.setParameters(bc);
            byte[] corrupt = bc.getEncoded();
            corrupt[corrupt.length - 64] ^= 1; // Corrupt the recorded hash of ek.
            rejectEncoding(priv, corrupt);
            assertBytes(bc.getEncoded(), encode(priv));
        }
    }

    public void testWrongKeyRole() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPrivateKeyParameters bc = reference(set, 8);
            for (MLKEMKeyImpl key : keys(set)) {
                if (key instanceof MLKEMPublicKeyImpl) rejectParameters(key, bc);
                else rejectParameters(key, bc.getPublicKeyParameters());
                assertFalse(key.isInitialized());
            }
        }
    }

    public void testWrongParameterSetPreservesKey() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPrivateKeyParameters bc = reference(set, 9);
            for (MLKEMKeyImpl key : keys(set)) {
                byte[] original = bytesFor(key, bc);
                key.setEncoded(original, ZERO, (short) original.length);
                for (ParameterSet other : ParameterSet.values()) {
                    if (other == set) continue;
                    MLKEMPrivateKeyParameters wrong = reference(other, 10);
                    if (key instanceof MLKEMPublicKeyImpl) rejectParameters(key, wrong.getPublicKeyParameters());
                    else rejectParameters(key, wrong);
                    assertBytes(original, encode(key));
                }
            }
        }
    }

    public void testExpandedKeyWithoutSeed() {
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPrivateKeyImpl seed = new MLKEMPrivateKeyImpl(set, SEED);
            seed.setParameters(reference(set, 11));
            byte[] original = encode(seed);
            MLKEMPrivateKeyParameters expandedOnly =
                    new MLKEMPrivateKeyParameters(set.bc, reference(set, 12).getEncoded());
            assertNull(expandedOnly.getSeed());
            rejectParameters(seed, expandedOnly);
            assertBytes(original, encode(seed));
        }
    }

    public void testClearKeyAndReinitialize() {
        for (ParameterSet set : ParameterSet.values()) {
            for (MLKEMKeyImpl key : keys(set)) {
                byte[] a = bytesFor(key, reference(set, 13));
                byte[] b = bytesFor(key, reference(set, 14));
                key.setEncoded(a, ZERO, (short) a.length);
                key.clearKey();
                key.clearKey();
                assertUnreadable(key);
                assertEquals(set.size, key.getSize());
                assertEquals(a.length, key.getEncodingLength());
                key.setEncoded(b, ZERO, (short) b.length);
                assertBytes(b, encode(key));
            }
        }
    }

    public void testGetKeyGenerationParameters() {
        // Step 1 is import-only. Change this expectation when KeyPair is wired in.
        SecureRandom random = new SecureRandom();
        for (ParameterSet set : ParameterSet.values()) {
            for (MLKEMKeyImpl key : keys(set)) {
                try {
                    key.getKeyGenerationParameters(random);
                    fail("Key generation is not connected yet");
                } catch (CryptoException e) {
                    assertEquals(CryptoException.NO_SUCH_ALGORITHM, e.getReason());
                }
            }
        }
    }

    public void testMLKEMKeyReuseLoop() throws Exception {
        SecureRandom random = new SecureRandom();
        MLKEMGenerator generator = new MLKEMGenerator(random);
        for (ParameterSet set : ParameterSet.values()) {
            MLKEMPublicKeyImpl pub = new MLKEMPublicKeyImpl(set);
            MLKEMPrivateKeyImpl sk = new MLKEMPrivateKeyImpl(set, SEED);
            MLKEMPrivateKeyImpl dk = new MLKEMPrivateKeyImpl(set, EXPANDED);
            for (int i = 0; i < 1000; i++) {
                MLKEMPrivateKeyParameters bc = reference(set, i);
                sk.setParameters(bc);
                dk.setParameters(bc);
                pub.setParameters(bc.getPublicKeyParameters());
                assertBytes(bc.getPublicKey(), encode(pub));
                SecretWithEncapsulation pair = generator.generateEncapsulated(pub.getParameters());
                try {
                    byte[] ct = pair.getEncapsulation();
                    for (MLKEMPrivateKeyImpl key : new MLKEMPrivateKeyImpl[]{sk, dk}) {
                        byte[] secret = new MLKEMExtractor(key.getParameters()).extractSecret(ct);
                        assertTrue(set + " at iteration " + i + ", length " + key.getEncodingLength(),
                                Arrays.equals(pair.getSecret(), secret));
                    }
                } finally {
                    pair.destroy();
                }
            }
        }
    }

    private static void checkLengths(ParameterSet set, int size, int pub, int priv) {
        MLKEMKeyImpl[] keys = keys(set);
        for (MLKEMKeyImpl key : keys) {
            assertEquals(0x2c, key.getType());
            assertEquals(size, key.getSize());
        }
        assertEquals(pub, keys[0].getEncodingLength());
        assertEquals(64, keys[1].getEncodingLength());
        assertEquals(priv, keys[2].getEncodingLength());
    }

    private static MLKEMKeyImpl[] keys(ParameterSet set) {
        return new MLKEMKeyImpl[]{new MLKEMPublicKeyImpl(set),
                new MLKEMPrivateKeyImpl(set, SEED), new MLKEMPrivateKeyImpl(set, EXPANDED)};
    }

    // Public, deterministic seed fixtures for tests only.
    private static MLKEMPrivateKeyParameters reference(ParameterSet set, int index) {
        byte[] seed = new byte[64];
        for (int i = 0; i < seed.length; i++) seed[i] = (byte) (31 * i + index);
        seed[0] = 0;
        seed[1] = (byte) (index >>> 8);
        return new MLKEMPrivateKeyParameters(set.bc, seed);
    }

    private static byte[] bytesFor(MLKEMKeyImpl key, MLKEMPrivateKeyParameters bc) {
        if (key instanceof MLKEMPublicKeyImpl) return bc.getPublicKey();
        return key.getEncodingLength() == 64 ? bc.getSeed() : bc.getEncoded();
    }

    private static byte[] encode(MLKEMKeyImpl key) {
        byte[] out = new byte[key.getEncodingLength()];
        assertEquals(out.length, key.getEncoded(out, ZERO));
        return out;
    }

    private static void assertBytes(byte[] expected, byte[] actual) {
        assertTrue("Unexpected key bytes", Arrays.equals(expected, actual));
    }

    private static void assertUnreadable(MLKEMKeyImpl key) {
        assertFalse(key.isInitialized());
        try {
            key.getParameters();
            fail("No BC parameters expected");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
        try {
            encode(key);
            fail("No key bytes expected");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
    }

    private static void rejectEncoding(MLKEMKeyImpl key, byte[] invalid) {
        try {
            key.setEncoded(invalid, ZERO, (short) invalid.length);
            fail("Invalid encoding accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
    }

    private static void rejectParameters(MLKEMKeyImpl key, CipherParameters invalid) {
        try {
            key.setParameters(invalid);
            fail("Incompatible BC parameters accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
    }
}
