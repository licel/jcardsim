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
import com.licel.jcardsim.crypto.MLDSAPrivateKeyImpl.Form;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Security;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import javacard.security.Signature;
import org.bouncycastle.crypto.digests.SHAKEDigest;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.util.PrivateKeyFactory;
import org.bouncycastle.crypto.util.PrivateKeyInfoFactory;
import org.bouncycastle.crypto.util.PublicKeyFactory;
import org.bouncycastle.crypto.util.SubjectPublicKeyInfoFactory;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;

/** Exchange ML-DSA keys and signatures between Java and the transformed Java Card API. */
public class MLDSAJavaInteropTest {
    private static final short ZERO = 0;

    @Before
    public void checkBCProviderIsAbsent() {
        assertNull("ML-DSA interoperability requires BC to be unregistered as a JCA provider",
                Security.getProvider("BC"));
    }

    @Test
    public void testJavaMLDSA44Keys() throws Exception {
        checkKeys("ML-DSA-44", ParameterSet.ML_DSA_44);
    }

    @Test
    public void testJavaMLDSA65Keys() throws Exception {
        checkKeys("ML-DSA-65", ParameterSet.ML_DSA_65);
    }

    @Test
    public void testJavaMLDSA87Keys() throws Exception {
        checkKeys("ML-DSA-87", ParameterSet.ML_DSA_87);
    }

    @Test
    public void testJavaMLDSA44Signatures() throws Exception {
        checkSignatures("ML-DSA-44", ParameterSet.ML_DSA_44, 2420, false);
    }

    @Test
    public void testJavaMLDSA65Signatures() throws Exception {
        checkSignatures("ML-DSA-65", ParameterSet.ML_DSA_65, 3309, false);
    }

    @Test
    public void testJavaMLDSA87Signatures() throws Exception {
        checkSignatures("ML-DSA-87", ParameterSet.ML_DSA_87, 4627, false);
    }

    @Test
    public void testJavaMLDSA44ExternalMu() throws Exception {
        checkSignatures("ML-DSA-44", ParameterSet.ML_DSA_44, 2420, true);
    }

    @Test
    public void testJavaMLDSA65ExternalMu() throws Exception {
        checkSignatures("ML-DSA-65", ParameterSet.ML_DSA_65, 3309, true);
    }

    @Test
    public void testJavaMLDSA87ExternalMu() throws Exception {
        checkSignatures("ML-DSA-87", ParameterSet.ML_DSA_87, 4627, true);
    }

    private static void checkKeys(String algorithm, ParameterSet set) throws Exception {
        KeyPairGenerator generator;
        KeyFactory factory;
        try {
            generator = KeyPairGenerator.getInstance(algorithm);
            factory = KeyFactory.getInstance(algorithm);
        } catch (NoSuchAlgorithmException missing) {
            assumeNoException(algorithm + " key services unavailable", missing);
            return;
        }

        // Import a Java-generated pair. Only raw FIPS 204 bytes belong in the key objects.
        KeyPair pair = generator.generateKeyPair();
        MLDSAPublicKeyParameters pk = (MLDSAPublicKeyParameters)
                PublicKeyFactory.createKey(pair.getPublic().getEncoded());
        MLDSAPrivateKeyParameters sk = (MLDSAPrivateKeyParameters)
                PrivateKeyFactory.createKey(pair.getPrivate().getEncoded());
        MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
        pub.setParameters(pk);
        assertArrayEquals(pk.getEncoded(), encode(pub));

        // Convert back through JCA. Compare the key material independently of DER wrapping.
        PublicKey restored = toJavaPublic(factory, pub);
        MLDSAPublicKeyParameters roundTrip = (MLDSAPublicKeyParameters)
                PublicKeyFactory.createKey(restored.getEncoded());
        assertArrayEquals(encode(pub), roundTrip.getEncoded());

        for (Form form : Form.values()) {
            // An expanded-only PKCS#8 key has no seed to recover.
            if (form == Form.SEED && sk.getSeed() == null) continue;
            MLDSAPrivateKeyImpl key = new MLDSAPrivateKeyImpl(set, form);
            key.setParameters(sk);
            assertArrayEquals(form == Form.SEED ? sk.getSeed() : sk.getEncoded(), encode(key));
            assertArrayEquals(encode(pub), key.getParameters().getPublicKey());

            PrivateKey exported = toJavaPrivate(factory, key, form);
            MLDSAPrivateKeyParameters parsed = (MLDSAPrivateKeyParameters)
                    PrivateKeyFactory.createKey(exported.getEncoded());
            assertArrayEquals(sk.getEncoded(), parsed.getEncoded());
            assertArrayEquals(encode(pub), parsed.getPublicKey());
        }
    }

    private static void checkSignatures(String algorithm, ParameterSet set, int length, boolean externalMu)
            throws Exception {
        KeyFactory factory;
        KeyPairGenerator generator;
        java.security.Signature javaSignature;
        try {
            factory = KeyFactory.getInstance(algorithm);
            generator = KeyPairGenerator.getInstance(algorithm);
            javaSignature = java.security.Signature.getInstance(algorithm);
        } catch (NoSuchAlgorithmException missing) {
            assumeNoException(algorithm + " signature services unavailable", missing);
            return;
        }

        // Start on the jCardSim side so Java must use the exported keys for real operations.
        MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
        MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, Form.SEED);
        MLDSAPrivateKeyImpl expanded = new MLDSAPrivateKeyImpl(set, Form.EXPANDED);
        new javacard.security.KeyPair(pub, seed).genKeyPair();
        KeyPairImpl.expandPQCSeed(seed, null, expanded);
        PublicKey javaPublic = toJavaPublic(factory, pub);

        // Use a separate Java-generated key for the negative checks on both sides.
        PublicKey otherJavaPublic = generator.generateKeyPair().getPublic();
        MLDSAPublicKeyImpl other = new MLDSAPublicKeyImpl(set);
        other.setParameters(PublicKeyFactory.createKey(otherJavaPublic.getEncoded()));
        byte[] message = {0, 1, 2, 3, (byte) 0xff};
        byte[] changed = message.clone();
        changed[0] ^= 1;
        byte[] input = externalMu ? calculateMu(encode(pub), message) : message;
        byte[] changedInput = externalMu ? calculateMu(encode(pub), changed) : changed;

        for (Form form : Form.values()) {
            MLDSAPrivateKeyImpl key = form == Form.SEED ? seed : expanded;
            Signature card = externalMu ? MLDSASignatureImplTest.createExternalMuSignature(key.isSeed())
                    : MLDSASignatureImplTest.createSignature(key.isSeed());
            PrivateKey javaPrivate = toJavaPrivate(factory, key, form);
            String label = algorithm + " " + form;

            // Java signs with the imported PKCS#8 key. Verify through the jCardSim public key.
            javaSignature.initSign(javaPrivate);
            javaSignature.update(message);
            byte[] fromJava = javaSignature.sign();
            assertEquals(label, length, fromJava.length);
            card.init(pub, Signature.MODE_VERIFY);
            assertTrue(label, verify(card, input, fromJava));
            assertFalse(label, verify(card, changedInput, fromJava));
            card.init(other, Signature.MODE_VERIFY);
            assertFalse(label, verify(card, input, fromJava));
            card.init(pub, Signature.MODE_VERIFY);
            fromJava[0] ^= 1;
            assertFalse(label, verify(card, input, fromJava));

            // Java always receives the original message, even when the card signs external mu.
            card.init(key, Signature.MODE_SIGN);
            assertEquals(label, length, card.getLength());
            byte[] fromCard = new byte[length];
            assertEquals(label, length, card.sign(input, ZERO, (short) input.length, fromCard, ZERO));
            javaSignature.initVerify(javaPublic);
            javaSignature.update(message);
            assertTrue(label, javaSignature.verify(fromCard));
            javaSignature.update(changed);
            assertFalse(label, javaSignature.verify(fromCard));
            javaSignature.initVerify(otherJavaPublic);
            javaSignature.update(message);
            assertFalse(label, javaSignature.verify(fromCard));
            javaSignature.initVerify(javaPublic);
            fromCard[0] ^= 1;
            javaSignature.update(message);
            assertFalse(label, javaSignature.verify(fromCard));
        }
    }

    private static boolean verify(Signature card, byte[] input, byte[] signature) {
        return card.verify(input, ZERO, (short) input.length, signature, ZERO, (short) signature.length);
    }

    // FIPS 204, pure ML-DSA with an empty context. Compute mu independently of the signer.
    static byte[] calculateMu(byte[] pk, byte[] message) {
        byte[] tr = new byte[64];
        SHAKEDigest shake = new SHAKEDigest(256);
        shake.update(pk, 0, pk.length);
        shake.doFinal(tr, 0, tr.length);
        shake.update(tr, 0, tr.length);
        shake.update((byte) 0); // Pure ML-DSA
        shake.update((byte) 0); // Context length
        shake.update(message, 0, message.length);
        byte[] mu = new byte[64];
        shake.doFinal(mu, 0, mu.length);
        return mu;
    }

    private static PublicKey toJavaPublic(KeyFactory factory, MLDSAPublicKeyImpl key) throws Exception {
        byte[] der = SubjectPublicKeyInfoFactory.createSubjectPublicKeyInfo(key.getParameters()).getEncoded();
        return factory.generatePublic(new X509EncodedKeySpec(der));
    }

    private static PrivateKey toJavaPrivate(KeyFactory factory, MLDSAPrivateKeyImpl key, Form form)
            throws Exception {
        int format = form == Form.SEED ? MLDSAPrivateKeyParameters.SEED_ONLY
                : MLDSAPrivateKeyParameters.EXPANDED_KEY;
        MLDSAPrivateKeyParameters params = key.getParameters().getParametersWithFormat(format);
        byte[] der = PrivateKeyInfoFactory.createPrivateKeyInfo(params).getEncoded();
        return factory.generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static byte[] encode(MLDSAKeyImpl key) {
        byte[] bytes = new byte[key.getEncodingLength()];
        assertEquals(bytes.length, key.getEncoded(bytes, (short) 0));
        return bytes;
    }
}
