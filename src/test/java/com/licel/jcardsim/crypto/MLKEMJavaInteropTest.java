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
import java.lang.reflect.InvocationTargetException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Security;
import javax.crypto.SecretKey;
import org.bouncycastle.crypto.SecretWithEncapsulation;
import org.bouncycastle.crypto.kems.MLKEMExtractor;
import org.bouncycastle.crypto.kems.MLKEMGenerator;
import org.bouncycastle.crypto.params.MLKEMParameters;
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters;
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters;
import org.bouncycastle.crypto.util.PrivateKeyFactory;
import org.bouncycastle.crypto.util.PublicKeyFactory;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assume.assumeNoException;

/** Java's selected KEM provider and the BC lightweight API exchange ciphertexts in both directions. */
public class MLKEMJavaInteropTest {
    private static final short ZERO = 0;

    @Before
    public void checkBCProviderIsAbsent() {
        assertNull("ML-KEM interoperability requires BC to be unregistered as a JCA provider",
                Security.getProvider("BC"));
    }

    @Test
    public void testJavaMLKEM512() throws Exception {
        check("ML-KEM-512", ParameterSet.ML_KEM_512, MLKEMParameters.ml_kem_512);
    }

    @Test
    public void testJavaMLKEM768() throws Exception {
        check("ML-KEM-768", ParameterSet.ML_KEM_768, MLKEMParameters.ml_kem_768);
    }

    @Test
    public void testJavaMLKEM1024() throws Exception {
        check("ML-KEM-1024", ParameterSet.ML_KEM_1024, MLKEMParameters.ml_kem_1024);
    }

    private static void check(String algorithm, ParameterSet set, MLKEMParameters bc) throws Exception {
        // Reflect only the KEM API so the test still compiles on older JDKs.
        Class<?> api;
        Object kem;
        KeyPairGenerator generator;
        try {
            api = Class.forName("javax.crypto.KEM");
            generator = KeyPairGenerator.getInstance(algorithm);
            kem = api.getMethod("getInstance", String.class).invoke(null, algorithm);
        } catch (ClassNotFoundException | NoSuchAlgorithmException missing) {
            assumeNoException(algorithm + " unavailable", missing);
            return;
        } catch (InvocationTargetException e) {
            // Reflection wraps NoSuchAlgorithmException from KEM.getInstance().
            if (!(e.getCause() instanceof NoSuchAlgorithmException)) throw e;
            assumeNoException(algorithm + " unavailable", e.getCause());
            return;
        }
        KeyPair pair = generator.generateKeyPair();
        MLKEMPublicKeyParameters publicParams = (MLKEMPublicKeyParameters)
                PublicKeyFactory.createKey(pair.getPublic().getEncoded());
        MLKEMPrivateKeyParameters privateParams = (MLKEMPrivateKeyParameters)
                PrivateKeyFactory.createKey(pair.getPrivate().getEncoded());
        MLKEMPublicKeyImpl pub = new MLKEMPublicKeyImpl(set);
        load(pub, publicParams.getEncoded());

        // Java encapsulates. Decapsulate with both jCardSim private representations.
        Object enc = api.getMethod("newEncapsulator", PublicKey.class).invoke(kem, pair.getPublic());
        Object result = enc.getClass().getMethod("encapsulate").invoke(enc);
        byte[] ct = (byte[]) result.getClass().getMethod("encapsulation").invoke(result);
        byte[] secret = ((SecretKey) result.getClass().getMethod("key").invoke(result)).getEncoded();
        assertEquals(32, secret.length);
        Object dec = api.getMethod("newDecapsulator", PrivateKey.class).invoke(kem, pair.getPrivate());
        byte[] damaged = ct.clone();
        damaged[0] ^= 1;
        byte[] rejected = decapsulate(dec, damaged);
        assertFalse(MessageDigest.isEqual(secret, rejected));

        MLKEMImpl card = MLKEMImpl.create(set.name, (short) (MLKEMImpl.PREVIEW_MODE_ENCAPSULATION
                | MLKEMImpl.PREVIEW_MODE_DECAPSULATION | MLKEMImpl.PREVIEW_MODE_EXPAND));
        byte[] cardSecret = new byte[card.sharedSecretSize()];
        for (MLKEMPrivateKeyImpl.Form form : MLKEMPrivateKeyImpl.Form.values()) {
            MLKEMPrivateKeyImpl key = new MLKEMPrivateKeyImpl(set, form);
            load(key, form == MLKEMPrivateKeyImpl.Form.SEED
                    ? privateParams.getSeed() : privateParams.getEncoded());
            byte[] derived = new byte[pub.getEncodingLength()];
            assertEquals(derived.length, key.getPublicKey(derived, ZERO));
            assertArrayEquals(encode(pub), derived);
            MLKEMExtractor extractor = new MLKEMExtractor(new MLKEMPrivateKeyParameters(bc, encode(key)));
            assertArrayEquals(algorithm + " " + form, secret, extractor.extractSecret(ct));
            assertArrayEquals("Implicit rejection", rejected, extractor.extractSecret(damaged));

            assertEquals(cardSecret.length, card.decapsulate(key, ct, ZERO, cardSecret, ZERO));
            assertArrayEquals(algorithm + " " + form, secret, cardSecret);
            assertEquals(cardSecret.length, card.decapsulate(key, damaged, ZERO, cardSecret, ZERO));
            assertArrayEquals("Implicit rejection", rejected, cardSecret);
        }

        // Encapsulate with the imported public key. Java decapsulates.
        byte[] cardCipherText = new byte[card.cipherTextSize()];
        assertEquals(cardCipherText.length, card.encapsulate(pub, cardCipherText, ZERO, cardSecret, ZERO));
        assertArrayEquals(cardSecret, decapsulate(dec, cardCipherText));

        MLKEMGenerator encapsulator = new MLKEMGenerator(new SecureRandom());
        SecretWithEncapsulation wrapped = encapsulator.generateEncapsulated(
                new MLKEMPublicKeyParameters(bc, encode(pub)));
        try {
            assertArrayEquals(wrapped.getSecret(), decapsulate(dec, wrapped.getEncapsulation()));
        } finally {
            wrapped.destroy();
        }
    }

    private static byte[] decapsulate(Object dec, byte[] ct) throws Exception {
        SecretKey key = (SecretKey) dec.getClass().getMethod("decapsulate", byte[].class)
                .invoke(dec, (Object) ct);
        return key.getEncoded();
    }

    private static void load(MLKEMKeyImpl key, byte[] raw) {
        key.setEncoded(raw, ZERO, (short) raw.length);
    }

    private static byte[] encode(MLKEMKeyImpl key) {
        byte[] raw = new byte[key.getEncodingLength()];
        assertEquals(raw.length, key.getEncoded(raw, ZERO));
        return raw;
    }
}
