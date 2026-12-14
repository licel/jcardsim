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

import com.licel.jcardsim.crypto.MLDSAKeyImpl.ParameterSet;
import java.security.SecureRandom;
import java.util.Arrays;
import javacard.security.CryptoException;
import junit.framework.TestCase;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.CipherParameters;
import org.bouncycastle.crypto.generators.MLDSAKeyPairGenerator;
import org.bouncycastle.crypto.params.MLDSAKeyGenerationParameters;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithContext;
import org.bouncycastle.crypto.params.ParametersWithRandom;
import org.bouncycastle.crypto.signers.MLDSASigner;

import static com.licel.jcardsim.crypto.MLDSAPrivateKeyImpl.Form.EXPANDED;
import static com.licel.jcardsim.crypto.MLDSAPrivateKeyImpl.Form.SEED;

/** Public, seed and expanded keys share the same parameter set. */
public class MLDSAKeyImplTest extends TestCase {
    private static final short ZERO = 0;

    public MLDSAKeyImplTest(String testName) {
        super(testName);
    }

    public void testTypeSizeAndEncodingLength() {
        checkLengths(ParameterSet.ML_DSA_44, 44, 1312, 2560);
        checkLengths(ParameterSet.ML_DSA_65, 65, 1952, 4032);
        checkLengths(ParameterSet.ML_DSA_87, 87, 2592, 4896);
    }

    public void testUninitializedKey() {
        for (ParameterSet set : ParameterSet.values()) {
            for (MLDSAKeyImpl key : keys(set)) {
                assertUnreadable(key);
            }
        }
    }

    public void testGetKeyGenerationParameters() {
        SecureRandom random = new SecureRandom();
        for (ParameterSet set : ParameterSet.values()) {
            for (MLDSAKeyImpl key : keys(set)) {
                MLDSAKeyGenerationParameters params = key.getKeyGenerationParameters(random);
                assertSame(set.bc, params.getParameters());
                assertSame(random, params.getRandom());
                assertFalse(key.isInitialized());
            }
        }
    }

    public void testPublicKeyParameters() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPublicKeyParameters bc = reference(set, 1).getPublicKeyParameters();
            MLDSAPublicKeyImpl key = new MLDSAPublicKeyImpl(set);
            key.setParameters(bc);
            assertTrue(key.isInitialized());
            assertSame(set.bc, key.getParameters().getParameters());
            assertBytes(bc.getEncoded(), encode(key));
            assertBytes(bc.getEncoded(), key.getParameters().getEncoded());
        }
    }

    public void testPrivateKeyParameters() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyParameters bc = reference(set, 2);
            MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, SEED);
            MLDSAPrivateKeyImpl expanded = new MLDSAPrivateKeyImpl(set, EXPANDED);
            seed.setParameters(bc);
            expanded.setParameters(bc);
            assertBytes(bc.getSeed(), encode(seed));
            assertBytes(bc.getEncoded(), encode(expanded));
            assertBytes(bc.getEncoded(), seed.getParameters().getEncoded());
            assertBytes(bc.getEncoded(), expanded.getParameters().getEncoded());
            assertBytes(bc.getSeed(), encode(seed));
        }
    }

    public void testPublicKeyFromBothPrivateForms() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyParameters bc = reference(set, 3);
            for (MLDSAPrivateKeyImpl.Form form : MLDSAPrivateKeyImpl.Form.values()) {
                MLDSAPrivateKeyImpl key = new MLDSAPrivateKeyImpl(set, form);
                key.setParameters(bc);
                MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
                pub.setParameters(key.getParameters().getPublicKeyParameters());
                assertBytes(bc.getPublicKey(), encode(pub));
            }
        }
    }

    public void testEncodedOffsetsAndDefensiveCopies() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyParameters bc = reference(set, 4);
            for (MLDSAKeyImpl key : keys(set)) {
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
            MLDSAPrivateKeyImpl key = new MLDSAPrivateKeyImpl(set, SEED);
            byte[] seed = new byte[32];
            for (int i = 0; i < 2; i++) {
                seed[31] = (byte) i;
                key.setEncoded(seed, ZERO, (short) 32);
                assertTrue(key.isInitialized());
                assertBytes(seed, key.getParameters().getSeed());
                assertBytes(seed, encode(key));
            }
        }
    }

    public void testSeedParametersSurviveClearAndReload() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyImpl source = new MLDSAPrivateKeyImpl(set, SEED);
            MLDSAPrivateKeyParameters original = reference(set, 17);
            byte[] expected = original.getSeed();
            source.setParameters(original);
            MLDSAPrivateKeyParameters snapshot = source.getParameters();
            source.clearKey();
            source.setParameters(reference(set, 18));
            assertBytes(expected, snapshot.getSeed());
            MLDSAPrivateKeyImpl target = new MLDSAPrivateKeyImpl(set, SEED);
            target.setParameters(snapshot);
            assertBytes(expected, encode(target));
            assertBytes(original.getPublicKey(), target.getParameters().getPublicKey());
            assertBytes(expected, snapshot.getSeed());
        }
    }

    public void testInvalidLengthPreservesKey() {
        for (ParameterSet set : ParameterSet.values()) {
            for (MLDSAKeyImpl key : keys(set)) {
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
            for (MLDSAKeyImpl key : keys(set)) {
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

    public void testCorruptPublicKeyHashPreservesExpandedKey() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyParameters bc = reference(set, 7);
            MLDSAPrivateKeyImpl key = new MLDSAPrivateKeyImpl(set, EXPANDED);
            key.setParameters(bc);
            byte[] corrupt = bc.getEncoded();
            corrupt[64] ^= 1; // First byte of tr in the expanded secret key.
            rejectEncoding(key, corrupt);
            assertBytes(bc.getEncoded(), encode(key));
            key.clearKey();
            rejectEncoding(key, corrupt);
            assertUnreadable(key);
        }
    }

    public void testWrongKeyRole() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyParameters bc = reference(set, 8);
            for (MLDSAKeyImpl key : keys(set)) {
                if (key instanceof MLDSAPublicKeyImpl) rejectParameters(key, bc);
                else rejectParameters(key, bc.getPublicKeyParameters());
                assertFalse(key.isInitialized());
            }
        }
    }

    public void testWrongParameterSetPreservesKey() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyParameters bc = reference(set, 9);
            for (MLDSAKeyImpl key : keys(set)) {
                byte[] original = bytesFor(key, bc);
                key.setEncoded(original, ZERO, (short) original.length);
                for (ParameterSet other : ParameterSet.values()) {
                    if (other == set) continue;
                    MLDSAPrivateKeyParameters wrong = reference(other, 10);
                    if (key instanceof MLDSAPublicKeyImpl) rejectParameters(key, wrong.getPublicKeyParameters());
                    else rejectParameters(key, wrong);
                    assertBytes(original, encode(key));
                }
            }
        }
    }

    public void testExpandedKeyWithoutSeed() {
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, SEED);
            seed.setParameters(reference(set, 11));
            byte[] original = encode(seed);
            MLDSAPrivateKeyParameters expandedOnly =
                    new MLDSAPrivateKeyParameters(set.bc, reference(set, 12).getEncoded());
            assertNull(expandedOnly.getSeed());
            rejectParameters(seed, expandedOnly);
            assertBytes(original, encode(seed));
        }
    }

    public void testClearKeyAndReinitialize() {
        for (ParameterSet set : ParameterSet.values()) {
            for (MLDSAKeyImpl key : keys(set)) {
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

    public void testRejectHashMLDSAParameters() {
        // Equal encoding lengths cannot distinguish pure ML-DSA from HashML-DSA.
        MLDSAPrivateKeyParameters other = new MLDSAPrivateKeyParameters(
                MLDSAParameters.ml_dsa_44_with_sha512, new byte[32]);
        for (MLDSAKeyImpl key : keys(ParameterSet.ML_DSA_44)) {
            if (key instanceof MLDSAPublicKeyImpl) rejectParameters(key, other.getPublicKeyParameters());
            else rejectParameters(key, other);
            assertFalse(key.isInitialized());
        }
    }

    public void testSignAndVerifyWithContext() throws Exception {
        SecureRandom random = new SecureRandom();
        byte[] context = {1, 2, 3};
        byte[] message = {4, 5, 6};
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPrivateKeyParameters bc = reference(set, 15);
            MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
            pub.setParameters(bc.getPublicKeyParameters());
            MLDSAPublicKeyImpl other = new MLDSAPublicKeyImpl(set);
            other.setParameters(reference(set, 16).getPublicKeyParameters());
            for (MLDSAPrivateKeyImpl.Form form : MLDSAPrivateKeyImpl.Form.values()) {
                MLDSAPrivateKeyImpl key = new MLDSAPrivateKeyImpl(set, form);
                key.setParameters(bc);
                byte[] sig = sign(key, message, context, random);
                assertTrue(verify(pub, message, context, sig));
                assertFalse(verify(other, message, context, sig));
                assertFalse(verify(pub, new byte[]{4, 5, 7}, context, sig));
                assertFalse(verify(pub, message, new byte[]{1, 2, 4}, sig));
                sig[0] ^= 1;
                assertFalse(verify(pub, message, context, sig));
                assertBytes(bytesFor(key, bc), encode(key));
            }
        }
    }

    public void testMLDSAKeyReuseLoop() throws Exception {
        SecureRandom random = new SecureRandom();
        byte[] context = new byte[0];
        for (ParameterSet set : ParameterSet.values()) {
            MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
            MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, SEED);
            MLDSAPrivateKeyImpl expanded = new MLDSAPrivateKeyImpl(set, EXPANDED);
            MLDSAKeyPairGenerator generator = new MLDSAKeyPairGenerator();
            generator.init(pub.getKeyGenerationParameters(random));
            for (int i = 0; i < 1000; i++) {
                AsymmetricCipherKeyPair pair = generator.generateKeyPair();
                pub.setParameters(pair.getPublic());
                seed.setParameters(pair.getPrivate());
                expanded.setParameters(pair.getPrivate());
                byte[] message = {(byte) (i >>> 8), (byte) i};
                MLDSAPrivateKeyImpl signingKey = (i & 1) == 0 ? seed : expanded;
                byte[] sig = sign(signingKey, message, context, random);
                assertTrue(set + " at iteration " + i, verify(pub, message, context, sig));
            }
        }
    }

    // Only the tests use BC signing. The Java Card Signature adapter is a later step.
    private static byte[] sign(MLDSAPrivateKeyImpl key, byte[] msg, byte[] ctx,
                               SecureRandom random) throws Exception {
        MLDSASigner signer = new MLDSASigner();
        signer.init(true, new ParametersWithContext(
                new ParametersWithRandom(key.getParameters(), random), ctx));
        signer.update(msg, 0, msg.length);
        return signer.generateSignature();
    }

    private static boolean verify(MLDSAPublicKeyImpl key, byte[] msg, byte[] ctx, byte[] sig) {
        MLDSASigner verifier = new MLDSASigner();
        verifier.init(false, new ParametersWithContext(key.getParameters(), ctx));
        verifier.update(msg, 0, msg.length);
        return verifier.verifySignature(sig);
    }

    private static void checkLengths(ParameterSet set, int size, int pub, int priv) {
        MLDSAKeyImpl[] keys = keys(set);
        for (MLDSAKeyImpl key : keys) {
            assertEquals(0x2d, key.getType());
            assertEquals(size, key.getSize());
        }
        assertEquals(pub, keys[0].getEncodingLength());
        assertEquals(32, keys[1].getEncodingLength());
        assertEquals(priv, keys[2].getEncodingLength());
    }

    private static MLDSAKeyImpl[] keys(ParameterSet set) {
        return new MLDSAKeyImpl[]{new MLDSAPublicKeyImpl(set),
                new MLDSAPrivateKeyImpl(set, SEED), new MLDSAPrivateKeyImpl(set, EXPANDED)};
    }

    // Public, deterministic seed fixtures for tests only.
    private static MLDSAPrivateKeyParameters reference(ParameterSet set, int index) {
        byte[] seed = new byte[32];
        for (int i = 0; i < seed.length; i++) seed[i] = (byte) (31 * i + index);
        seed[0] = 0;
        seed[1] = (byte) (index >>> 8);
        return new MLDSAPrivateKeyParameters(set.bc, seed);
    }

    private static byte[] bytesFor(MLDSAKeyImpl key, MLDSAPrivateKeyParameters bc) {
        if (key instanceof MLDSAPublicKeyImpl) return bc.getPublicKey();
        return key.getEncodingLength() == 32 ? bc.getSeed() : bc.getEncoded();
    }

    private static byte[] encode(MLDSAKeyImpl key) {
        byte[] out = new byte[key.getEncodingLength()];
        assertEquals(out.length, key.getEncoded(out, ZERO));
        return out;
    }

    private static void assertBytes(byte[] expected, byte[] actual) {
        assertTrue("Unexpected key bytes", Arrays.equals(expected, actual));
    }

    private static void assertUnreadable(MLDSAKeyImpl key) {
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

    private static void rejectEncoding(MLDSAKeyImpl key, byte[] invalid) {
        try {
            key.setEncoded(invalid, ZERO, (short) invalid.length);
            fail("Invalid encoding accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
    }

    private static void rejectParameters(MLDSAKeyImpl key, CipherParameters invalid) {
        try {
            key.setParameters(invalid);
            fail("Incompatible BC parameters accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
    }
}
