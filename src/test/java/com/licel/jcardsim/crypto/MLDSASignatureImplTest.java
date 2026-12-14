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

/** Exercise the transformed Java Card Signature API with both SDK profiles. */
public class MLDSASignatureImplTest extends TestCase {
    private static final byte PREVIEW_SIG_CIPHER_ML_DSA = 0x15;
    private static final byte PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED = 0x17;
    private static final short ZERO = 0;

    private static Signature createSignature() {
        return Signature.getInstance(MessageDigest.ALG_NULL, PREVIEW_SIG_CIPHER_ML_DSA, Cipher.PAD_NULL, false);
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

        Signature signature = Signature.getInstance(MessageDigest.ALG_NULL,
                PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED, Cipher.PAD_NULL, false);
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
        Signature signer = Signature.getInstance(MessageDigest.ALG_NULL,
                PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED, Cipher.PAD_NULL, false);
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
        Signature signature = createSignature();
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
