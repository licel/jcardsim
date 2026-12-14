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
import java.security.SecureRandom;
import java.security.Security;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.generators.MLDSAKeyPairGenerator;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithRandom;
import org.bouncycastle.crypto.signers.MLDSASigner;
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

/** Exchange keys and pure ML-DSA signatures between Java and jCardSim's BC key bindings. */
public class MLDSAJavaInteropTest {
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
        checkSignatures("ML-DSA-44", ParameterSet.ML_DSA_44, 2420);
    }

    @Test
    public void testJavaMLDSA65Signatures() throws Exception {
        checkSignatures("ML-DSA-65", ParameterSet.ML_DSA_65, 3309);
    }

    @Test
    public void testJavaMLDSA87Signatures() throws Exception {
        checkSignatures("ML-DSA-87", ParameterSet.ML_DSA_87, 4627);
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

    private static void checkSignatures(String algorithm, ParameterSet set, int length) throws Exception {
        KeyFactory factory;
        Signature javaSignature;
        try {
            factory = KeyFactory.getInstance(algorithm);
            javaSignature = Signature.getInstance(algorithm);
        } catch (NoSuchAlgorithmException missing) {
            assumeNoException(algorithm + " signature services unavailable", missing);
            return;
        }

        // Start on the jCardSim side so Java must use the exported keys for real operations.
        SecureRandom random = new SecureRandom();
        MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
        MLDSAKeyPairGenerator generator = new MLDSAKeyPairGenerator();
        generator.init(pub.getKeyGenerationParameters(random));
        AsymmetricCipherKeyPair pair = generator.generateKeyPair();
        pub.setParameters(pair.getPublic());
        PublicKey javaPublic = toJavaPublic(factory, pub);
        MLDSAPublicKeyImpl other = new MLDSAPublicKeyImpl(set);
        other.setParameters(generator.generateKeyPair().getPublic());
        PublicKey otherJavaPublic = toJavaPublic(factory, other);
        byte[] message = {0, 1, 2, 3, (byte) 0xff};
        byte[] changed = message.clone();
        changed[0] ^= 1;

        for (Form form : Form.values()) {
            MLDSAPrivateKeyImpl key = new MLDSAPrivateKeyImpl(set, form);
            key.setParameters(pair.getPrivate());
            PrivateKey javaPrivate = toJavaPrivate(factory, key, form);
            String label = algorithm + " " + form;

            // Java signs with the imported PKCS#8 key. Verify through the jCardSim public key.
            javaSignature.initSign(javaPrivate);
            javaSignature.update(message);
            byte[] fromJava = javaSignature.sign();
            assertEquals(label, length, fromJava.length);
            MLDSASigner verifier = new MLDSASigner();
            verifier.init(false, pub.getParameters());
            assertTrue(label, verify(verifier, message, fromJava));
            assertFalse(label, verify(verifier, changed, fromJava));
            verifier.init(false, other.getParameters());
            assertFalse(label, verify(verifier, message, fromJava));
            verifier.init(false, pub.getParameters());
            fromJava[0] ^= 1;
            assertFalse(label, verify(verifier, message, fromJava));

            // Sign through the jCardSim private key. Java verifies with the imported X.509 key.
            MLDSASigner signer = new MLDSASigner();
            signer.init(true, new ParametersWithRandom(key.getParameters(), random));
            signer.update(message, 0, message.length);
            byte[] fromCard = signer.generateSignature();
            assertEquals(label, length, fromCard.length);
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

    private static boolean verify(MLDSASigner verifier, byte[] message, byte[] signature) {
        verifier.update(message, 0, message.length);
        return verifier.verifySignature(signature);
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
