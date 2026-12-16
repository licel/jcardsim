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

import com.licel.jcardsim.crypto.MLDSAKeyImpl.ParameterSet;
import com.licel.jcardsim.crypto.MLDSAPrivateKeyImpl.Form;
import java.util.Arrays;
import javacard.security.CryptoException;
import javacard.security.Key;
import javacard.security.KeyPair;
import javacard.security.MessageDigest;
import javacard.security.Signature;
import javacardx.crypto.Cipher;
import junit.framework.TestCase;
import org.bouncycastle.crypto.signers.MLDSASigner;

/** Exercise the transformed Java Card Signature API with both SDK profiles. */
public class MLDSASignatureImplTest extends TestCase {
    private static final byte PREVIEW_SIG_CIPHER_ML_DSA = 0x15;
    private static final byte PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU = 0x16;
    private static final byte PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED = 0x17;
    private static final byte PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED = 0x18;
    private static final short ZERO = 0;

    private static Signature createSignature() {
        return createSignature(false);
    }

    static Signature createSignature(boolean expandSeed) {
        byte cipher = expandSeed ? PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED : PREVIEW_SIG_CIPHER_ML_DSA;
        return Signature.getInstance(MessageDigest.ALG_NULL, cipher, Cipher.PAD_NULL, false);
    }

    private static KeyPair generate(ParameterSet set) {
        KeyPair pair = new KeyPair(new MLDSAPublicKeyImpl(set), new MLDSAPrivateKeyImpl(set, Form.EXPANDED));
        pair.genKeyPair();
        return pair;
    }

    public void testExpandedKeys() {
        checkSignature(ParameterSet.ML_DSA_44, (short) 2420);
        checkSignature(ParameterSet.ML_DSA_65, (short) 3309);
        checkSignature(ParameterSet.ML_DSA_87, (short) 4627);
    }

    private static void checkSignature(ParameterSet set, short length) {
        KeyPair pair = generate(set);
        Signature signature = createSignature();
        assertEquals(0, signature.getAlgorithm());
        assertEquals(MessageDigest.ALG_NULL, signature.getMessageDigestAlgorithm());
        assertEquals(PREVIEW_SIG_CIPHER_ML_DSA, signature.getCipherAlgorithm());
        assertEquals(Cipher.PAD_NULL, signature.getPaddingAlgorithm());

        byte[] message = {9, 1, 2, 3, 4, 9};
        byte[] out = new byte[length + 2];
        out[0] = 7;
        out[length + 1] = 8;
        signature.init(pair.getPrivate(), Signature.MODE_SIGN);
        assertEquals(length, signature.getLength());
        signature.update(message, (short) 1, (short) 2);
        assertEquals(length, signature.sign(message, (short) 3, (short) 2, out, (short) 1));
        assertEquals(7, out[0]);
        assertEquals(8, out[length + 1]);

        signature.init(pair.getPublic(), Signature.MODE_VERIFY);
        assertEquals(length, signature.getLength());
        assertTrue(signature.verify(message, (short) 1, (short) 4, out, (short) 1, length));
        signature.update(message, (short) 1, (short) 1);
        assertTrue(signature.verify(message, (short) 2, (short) 3, out, (short) 1, length));
        assertFalse(signature.verify(message, ZERO, (short) 4, out, (short) 1, length));
        assertFalse(signature.verify(message, (short) 1, (short) 4, out, (short) 1, (short) (length - 1)));
        out[1] ^= 1;
        assertFalse(signature.verify(message, (short) 1, (short) 4, out, (short) 1, length));
        out[1] ^= 1;
        pair.genKeyPair();
        signature.init(pair.getPublic(), Signature.MODE_VERIFY);
        assertFalse(signature.verify(message, (short) 1, (short) 4, out, (short) 1, length));
    }

    public void testSigningRandomnessAfterInit() {
        KeyPair pair = generate(ParameterSet.ML_DSA_65);
        Signature signature = createSignature();
        byte[] message = {1, 2, 3, 4};
        short length = (short) message.length;

        signature.init(pair.getPrivate(), Signature.MODE_SIGN);
        short size = signature.getLength();
        byte[] first = new byte[size];
        byte[] second = new byte[size];
        assertEquals(size, signature.sign(message, ZERO, length, first, ZERO));

        // Reinitialising the signer must not restart the same random sequence.
        signature.init(pair.getPrivate(), Signature.MODE_SIGN);
        assertEquals(size, signature.sign(message, ZERO, length, second, ZERO));

        signature.init(pair.getPublic(), Signature.MODE_VERIFY);
        assertTrue(signature.verify(message, ZERO, length, first, ZERO, size));
        assertTrue(signature.verify(message, ZERO, length, second, ZERO, size));
        assertFalse("Repeated ML-DSA signature after init", Arrays.equals(first, second));
    }

    public void testExpandSeed() {
        checkExpandSeed(ParameterSet.ML_DSA_44, (short) 2420);
        checkExpandSeed(ParameterSet.ML_DSA_65, (short) 3309);
        checkExpandSeed(ParameterSet.ML_DSA_87, (short) 4627);
    }

    private static void checkExpandSeed(ParameterSet set, short length) {
        MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
        MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, Form.SEED);
        MLDSAPrivateKeyImpl expanded = new MLDSAPrivateKeyImpl(set, Form.EXPANDED);
        new KeyPair(pub, seed).genKeyPair();
        byte[] original = seed.copyEncoding();
        assertEquals(32, original.length);
        rejectInit(seed, Signature.MODE_SIGN, CryptoException.ILLEGAL_USE);

        Signature signature = createSignature(true);
        assertEquals(PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED, signature.getCipherAlgorithm());
        signature.init(seed, Signature.MODE_SIGN);
        assertEquals(length, signature.getLength());
        byte[] message = {1, 2, 3, 4};
        byte[] out = new byte[length];
        signature.update(message, ZERO, (short) 2);
        assertEquals(length, signature.sign(message, (short) 2, (short) 2, out, ZERO));
        assertTrue(Arrays.equals(original, seed.copyEncoding()));

        Signature verifier = createSignature();
        verifier.init(pub, Signature.MODE_VERIFY);
        assertTrue(verifier.verify(message, ZERO, (short) message.length, out, ZERO, length));

        // The expansion-capable variant also accepts an already expanded private key.
        KeyPairImpl.expandPQCSeed(seed, null, expanded);
        signature.init(expanded, Signature.MODE_SIGN);
        assertEquals(length, signature.sign(message, ZERO, (short) message.length, out, ZERO));
        signature.init(pub, Signature.MODE_VERIFY);
        assertTrue(signature.verify(message, ZERO, (short) message.length, out, ZERO, length));
        out[0] ^= 1;
        assertFalse(signature.verify(message, ZERO, (short) message.length, out, ZERO, length));
    }

    public void testExpandSeedKeyState() {
        MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(ParameterSet.ML_DSA_44, Form.SEED);
        Signature signer = createSignature(true);
        try {
            signer.init(seed, Signature.MODE_SIGN);
            fail("Uninitialized seed accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
        seed.setEncoded(new byte[32], ZERO, (short) 32);
        signer.init(seed, Signature.MODE_SIGN);
        byte[] out = new byte[signer.getLength()];
        seed.clearKey();
        try {
            signer.sign(new byte[0], ZERO, ZERO, out, ZERO);
            fail("Signed with a cleared seed");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
    }

    static Signature createExternalMuSignature(boolean expandSeed) {
        byte cipher = expandSeed ? PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED
                : PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU;
        return Signature.getInstance(MessageDigest.ALG_NULL, cipher, Cipher.PAD_NULL, false);
    }

    public void testExternalMu() throws Exception {
        checkExternalMu(ParameterSet.ML_DSA_44, (short) 2420);
        checkExternalMu(ParameterSet.ML_DSA_65, (short) 3309);
        checkExternalMu(ParameterSet.ML_DSA_87, (short) 4627);
    }

    private static void checkExternalMu(ParameterSet set, short length) throws Exception {
        MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
        MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, Form.SEED);
        MLDSAPrivateKeyImpl expanded = new MLDSAPrivateKeyImpl(set, Form.EXPANDED);
        new KeyPair(pub, seed).genKeyPair();
        byte[] original = seed.copyEncoding();
        KeyPairImpl.expandPQCSeed(seed, null, expanded);

        // Compute the representative for this public key and message outside Signature.
        byte[] message = {1, 2, 3, 4};
        MLDSASigner calculator = new MLDSASigner();
        calculator.init(false, pub.getParameters());
        calculator.update(message, 0, message.length);
        byte[] mu = calculator.generateMu();
        assertEquals(64, mu.length);
        byte[] input = new byte[66];
        System.arraycopy(mu, 0, input, 1, mu.length);
        byte[] out = new byte[length + 2];
        Signature plain = createSignature();
        Signature external = createExternalMuSignature(false);
        Signature withSeed = createExternalMuSignature(true);
        assertEquals(PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU, external.getCipherAlgorithm());
        assertEquals(PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED, withSeed.getCipherAlgorithm());
        try {
            external.init(seed, Signature.MODE_SIGN);
            fail("Seed accepted without expansion");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_USE, e.getReason());
        }

        // A signature over external mu must verify against the original message.
        Signature[] signers = {external, withSeed, withSeed};
        MLDSAPrivateKeyImpl[] keys = {expanded, expanded, seed};
        plain.init(pub, Signature.MODE_VERIFY);
        for (int i = 0; i < signers.length; i++) {
            signers[i].init(keys[i], Signature.MODE_SIGN);
            assertEquals(length, signers[i].getLength());
            assertEquals(length, signers[i].sign(input, (short) 1, (short) 64, out, (short) 1));
            assertTrue(plain.verify(message, ZERO, (short) message.length, out, (short) 1, length));
        }
        assertTrue(Arrays.equals(original, seed.copyEncoding()));

        // Verify an ordinary signature through both external-mu variants.
        plain.init(expanded, Signature.MODE_SIGN);
        assertEquals(length, plain.sign(message, ZERO, (short) message.length, out, (short) 1));
        Signature[] verifiers = {external, withSeed};
        for (int i = 0; i < verifiers.length; i++) {
            Signature verifier = verifiers[i];
            verifier.init(pub, Signature.MODE_VERIFY);
            assertTrue(verifier.verify(mu, ZERO, (short) 64, out, (short) 1, length));
            input[1] ^= 1;
            assertFalse(verifier.verify(input, (short) 1, (short) 64, out, (short) 1, length));
            input[1] ^= 1;
            assertTrue(verifier.verify(input, (short) 1, (short) 64, out, (short) 1, length));
        }
    }

    public void testExternalMuRestrictions() {
        KeyPair pair = generate(ParameterSet.ML_DSA_44);
        checkExternalMuRestrictions(createExternalMuSignature(false), pair);
        checkExternalMuRestrictions(createExternalMuSignature(true), pair);
    }

    private static void checkExternalMuRestrictions(Signature signature, KeyPair pair) {
        byte[] input = new byte[65];
        short[] invalidLengths = {0, 63, 65};
        try {
            signature.init(pair.getPrivate(), Signature.MODE_SIGN, input, ZERO, (short) 1);
            fail("Separate context accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
        signature.init(pair.getPrivate(), Signature.MODE_SIGN);
        byte[] out = new byte[signature.getLength()];
        try {
            signature.update(input, ZERO, (short) 64);
            fail("Streaming accepted for external mu");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_USE, e.getReason());
        }
        for (int i = 0; i < invalidLengths.length; i++) {
            try {
                signature.sign(input, ZERO, invalidLengths[i], out, ZERO);
                fail("Invalid mu length accepted for signing");
            } catch (CryptoException e) {
                assertEquals(CryptoException.ILLEGAL_USE, e.getReason());
            }
        }
        short n = signature.sign(input, ZERO, (short) 64, out, ZERO);
        signature.init(pair.getPublic(), Signature.MODE_VERIFY);
        for (int i = 0; i < invalidLengths.length; i++) {
            try {
                signature.verify(input, ZERO, invalidLengths[i], out, ZERO, n);
                fail("Invalid mu length accepted for verification");
            } catch (CryptoException e) {
                assertEquals(CryptoException.ILLEGAL_USE, e.getReason());
            }
        }
        assertTrue(signature.verify(input, ZERO, (short) 64, out, ZERO, n));
    }

    public void testContext() {
        checkContext(ParameterSet.ML_DSA_44);
        checkContext(ParameterSet.ML_DSA_65);
        checkContext(ParameterSet.ML_DSA_87);
    }

    private static void checkContext(ParameterSet set) {
        MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
        MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, Form.SEED);
        MLDSAPrivateKeyImpl expanded = new MLDSAPrivateKeyImpl(set, Form.EXPANDED);
        new KeyPair(pub, seed).genKeyPair();
        KeyPairImpl.expandPQCSeed(seed, null, expanded);

        byte[] message = {1, 2, 3, 4};
        byte[] out = new byte[set.signatureBytes];
        short[] lengths = {0, 1, 254, 255};
        MLDSAPrivateKeyImpl[] keys = {expanded, seed};
        for (int i = 0; i < keys.length; i++) {
            Signature signer = createSignature(keys[i].isSeed());
            Signature verifier = createSignature(keys[i].isSeed());
            for (int j = 0; j < lengths.length; j++) {
                short len = lengths[j];
                byte[] context = new byte[len];
                for (int k = 0; k < len; k++) context[k] = (byte) (k + 1);
                byte[] buffer = new byte[len + 2];
                System.arraycopy(context, 0, buffer, 1, len);
                signer.init(keys[i], Signature.MODE_SIGN, buffer, (short) 1, len);
                Arrays.fill(buffer, (byte) 0);
                signer.update(message, ZERO, (short) 2);
                short n = signer.sign(message, (short) 2, (short) 2, out, ZERO);

                verifier.init(pub, Signature.MODE_VERIFY, context, ZERO, len);
                verifier.update(message, ZERO, (short) 1);
                assertTrue(verifier.verify(message, (short) 1, (short) 3, out, ZERO, n));
                // Verification must now use the empty context.
                assertEquals(len == 0, verifier.verify(message, ZERO, (short) message.length, out, ZERO, n));
            }
        }
    }

    public void testContextReset() {
        KeyPair pair = generate(ParameterSet.ML_DSA_44);
        Signature signer = createSignature();
        Signature verifier = createSignature();
        byte[] message = {1, 2, 3};
        short length = (short) message.length;
        byte[] context = {4, 5};
        signer.init(pair.getPrivate(), Signature.MODE_SIGN, context, ZERO, (short) 2);
        byte[] contextual = new byte[signer.getLength()];
        byte[] plain = new byte[signer.getLength()];
        short n = signer.sign(message, ZERO, length, contextual, ZERO);
        assertEquals(n, signer.sign(message, ZERO, length, plain, ZERO));

        // The second signature and the operation after a mismatch use the default context.
        context[1] ^= 1;
        verifier.init(pair.getPublic(), Signature.MODE_VERIFY, context, ZERO, (short) 2);
        assertFalse(verifier.verify(message, ZERO, length, contextual, ZERO, n));
        assertTrue(verifier.verify(message, ZERO, length, plain, ZERO, n));
        verifier.init(pair.getPublic(), Signature.MODE_VERIFY);
        assertTrue(verifier.verify(message, ZERO, length, plain, ZERO, n));

        // Explicit reinitialization must discard both the context and any partial message.
        signer.init(pair.getPrivate(), Signature.MODE_SIGN, context, ZERO, (short) 2);
        signer.update(message, ZERO, length);
        signer.init(pair.getPrivate(), Signature.MODE_SIGN);
        n = signer.sign(message, ZERO, length, plain, ZERO);
        assertTrue(verifier.verify(message, ZERO, length, plain, ZERO, n));
    }

    public void testInvalidContext() {
        KeyPair pair = generate(ParameterSet.ML_DSA_44);
        rejectContext(createSignature(), pair.getPrivate(), Signature.MODE_SIGN,
                (short) -1, CryptoException.ILLEGAL_VALUE);
        rejectContext(createSignature(true), pair.getPublic(), Signature.MODE_VERIFY,
                (short) 256, CryptoException.ILLEGAL_VALUE);
        rejectContext(createSignature(), pair.getPublic(), Signature.MODE_SIGN,
                (short) 1, CryptoException.ILLEGAL_VALUE);
        MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(ParameterSet.ML_DSA_44, Form.SEED);
        rejectContext(createSignature(true), seed, Signature.MODE_SIGN,
                (short) 1, CryptoException.UNINITIALIZED_KEY);
        seed.setEncoded(new byte[32], ZERO, (short) 32);
        rejectContext(createSignature(), seed, Signature.MODE_SIGN,
                (short) 1, CryptoException.ILLEGAL_USE);
        rejectContext(createExternalMuSignature(false), pair.getPublic(), Signature.MODE_VERIFY,
                ZERO, CryptoException.ILLEGAL_VALUE);
        rejectContext(createExternalMuSignature(true), pair.getPublic(), Signature.MODE_VERIFY,
                ZERO, CryptoException.ILLEGAL_VALUE);
    }

    private static void rejectContext(Signature signature, Key key, byte mode, short len, short reason) {
        try {
            signature.init(key, mode, new byte[256], ZERO, len);
            fail("Invalid context initialization accepted");
        } catch (CryptoException e) {
            assertEquals(reason, e.getReason());
        }
    }

    public void testRepeatedOperations() {
        KeyPair pair = generate(ParameterSet.ML_DSA_65);
        Signature signer = createSignature();
        Signature verifier = createSignature();
        signer.init(pair.getPrivate(), Signature.MODE_SIGN);
        verifier.init(pair.getPublic(), Signature.MODE_VERIFY);
        byte[] out = new byte[signer.getLength()];
        byte[] message = {1, 2, 3};
        short length = (short) message.length;
        short n = signer.sign(message, ZERO, length, out, ZERO);
        assertTrue(verifier.verify(message, ZERO, length, out, ZERO, n));

        // Sign an empty message with the same objects, without another init().
        n = signer.sign(message, ZERO, ZERO, out, ZERO);
        assertFalse(verifier.verify(message, ZERO, length, out, ZERO, n));
        assertTrue(verifier.verify(message, ZERO, ZERO, out, ZERO, n));
    }

    public void testInvalidAlgorithms() {
        try {
            Signature.getInstance(MessageDigest.ALG_SHA_256, PREVIEW_SIG_CIPHER_ML_DSA, Cipher.PAD_NULL, false);
            fail("Separate digest accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.NO_SUCH_ALGORITHM, e.getReason());
        }
        try {
            Signature.getInstance(MessageDigest.ALG_NULL, PREVIEW_SIG_CIPHER_ML_DSA, Cipher.PAD_PKCS1, false);
            fail("Padding accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.NO_SUCH_ALGORITHM, e.getReason());
        }
    }

    public void testInvalidKeysAndModes() {
        ParameterSet set = ParameterSet.ML_DSA_44;
        KeyPair pair = generate(set);
        MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, Form.SEED);
        rejectInit(seed, Signature.MODE_SIGN, CryptoException.UNINITIALIZED_KEY);
        seed.setEncoded(new byte[32], ZERO, (short) 32);
        rejectInit(seed, Signature.MODE_SIGN, CryptoException.ILLEGAL_USE);
        rejectInit(pair.getPublic(), Signature.MODE_SIGN, CryptoException.ILLEGAL_VALUE);
        rejectInit(pair.getPrivate(), Signature.MODE_VERIFY, CryptoException.ILLEGAL_VALUE);
        rejectInit(pair.getPublic(), (byte) 9, CryptoException.ILLEGAL_VALUE);
        KeyPair ec = new KeyPair(KeyPair.ALG_EC_FP, (short) 256);
        ec.genKeyPair();
        rejectInit(ec.getPrivate(), Signature.MODE_SIGN, CryptoException.ILLEGAL_VALUE);
        rejectInit(ec.getPublic(), Signature.MODE_VERIFY, CryptoException.ILLEGAL_VALUE);
    }

    private static void rejectInit(Key key, byte mode, short reason) {
        try {
            createSignature().init(key, mode);
            fail("Invalid key or mode accepted");
        } catch (CryptoException e) {
            assertEquals(reason, e.getReason());
        }
    }

    public void testSignAndVerifyBeforeInit() {
        Signature signature = createSignature();
        byte[] message = {1};
        byte[] out = new byte[2420];
        try {
            signature.sign(message, ZERO, (short) 1, out, ZERO);
            fail("Sign before init");
        } catch (CryptoException e) {
            assertEquals(CryptoException.INVALID_INIT, e.getReason());
        }
        try {
            signature.verify(message, ZERO, (short) 1, out, ZERO, (short) out.length);
            fail("Verify before init");
        } catch (CryptoException e) {
            assertEquals(CryptoException.INVALID_INIT, e.getReason());
        }
    }

    public void testOperationState() {
        KeyPair pair = generate(ParameterSet.ML_DSA_44);
        Signature signature = createSignature();
        byte[] message = {1};
        try {
            signature.getLength();
            fail("Length available before init");
        } catch (CryptoException e) {
            assertEquals(CryptoException.INVALID_INIT, e.getReason());
        }
        signature.init(pair.getPrivate(), Signature.MODE_SIGN);
        byte[] out = new byte[signature.getLength()];
        try {
            signature.verify(message, ZERO, (short) 1, out, ZERO, (short) out.length);
            fail("Verify in sign mode");
        } catch (CryptoException e) {
            assertEquals(CryptoException.INVALID_INIT, e.getReason());
        }
        pair.getPrivate().clearKey();
        try {
            signature.sign(message, ZERO, (short) 1, out, ZERO);
            fail("Signed with a cleared key");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
        signature.init(pair.getPublic(), Signature.MODE_VERIFY);
        try {
            signature.sign(message, ZERO, (short) 1, out, ZERO);
            fail("Sign in verify mode");
        } catch (CryptoException e) {
            assertEquals(CryptoException.INVALID_INIT, e.getReason());
        }
        pair.getPublic().clearKey();
        try {
            signature.verify(message, ZERO, (short) 1, out, ZERO, (short) out.length);
            fail("Verified with a cleared key");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
        try {
            signature.update(message, ZERO, (short) 1);
            fail("Accepted a cleared verification key");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
    }

    public void testPrecomputedDigestRejected() {
        KeyPair pair = generate(ParameterSet.ML_DSA_44);
        checkPrecomputedDigestRejected(createSignature(), pair);
        checkPrecomputedDigestRejected(createExternalMuSignature(false), pair);
        checkPrecomputedDigestRejected(createExternalMuSignature(true), pair);
    }

    private static void checkPrecomputedDigestRejected(Signature signature, KeyPair pair) {
        signature.init(pair.getPrivate(), Signature.MODE_SIGN);
        byte[] out = new byte[signature.getLength()];
        byte[] hash = new byte[64];
        try {
            signature.setInitialDigest(hash, ZERO, (short) hash.length, hash, ZERO, (short) 1);
            fail("Initial digest accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_USE, e.getReason());
        }
        try {
            signature.signPreComputedHash(hash, ZERO, (short) hash.length, out, ZERO);
            fail("Precomputed hash accepted for signing");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_USE, e.getReason());
        }
        signature.init(pair.getPublic(), Signature.MODE_VERIFY);
        try {
            signature.verifyPreComputedHash(hash, ZERO, (short) hash.length, out, ZERO, (short) out.length);
            fail("Precomputed hash accepted for verification");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_USE, e.getReason());
        }
    }
}
