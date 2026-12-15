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
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.zip.GZIPInputStream;
import javacard.security.CryptoException;
import junit.framework.TestCase;
import org.bouncycastle.crypto.kems.MLKEMExtractor;
import org.bouncycastle.crypto.kems.MLKEMGenerator;
import org.bouncycastle.crypto.prng.FixedSecureRandom;

import static com.licel.jcardsim.crypto.MLKEMPrivateKeyImpl.Form.EXPANDED;
import static com.licel.jcardsim.crypto.MLKEMPrivateKeyImpl.Form.SEED;

/** FIPS 203 vectors from usnistgov/ACVP-Server at 975de31eb83d87039ec88934fdc47d8c312b892d. */
public class MLKEMKeyVectorsTest extends TestCase {
    private static final short ZERO = 0;

    public MLKEMKeyVectorsTest(String testName) {
        super(testName);
    }

    public void testSeedExpansionVectors() throws Exception {
        runCases("keygen", 25);
    }

    public void testPublicKeyValidationVectors() throws Exception {
        runCases("publiccheck", 10);
    }

    public void testPrivateKeyValidationVectors() throws Exception {
        runCases("privatecheck", 10);
    }

    public void testEncapsulationVectors() throws Exception {
        runCases("encap", 25);
    }

    public void testDecapsulationVectors() throws Exception {
        runCases("decap", 10);
    }

    private void runCases(String operation, int expectedPerSet) throws Exception {
        InputStream resource = getClass().getResourceAsStream("mlkem.tsv.gz");
        assertNotNull("Missing ML-KEM test resource", resource);
        EnumMap<ParameterSet, Integer> counts = new EnumMap<ParameterSet, Integer>(ParameterSet.class);
        HashSet<String> seen = new HashSet<String>();
        for (ParameterSet set : ParameterSet.values()) counts.put(set, 0);
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(resource), StandardCharsets.US_ASCII))) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] r = line.split("\t", -1);
                if (!operation.equals(r[3])) continue;
                ParameterSet set = ParameterSet.valueOf(r[0]);
                String id = set + " " + operation + " group " + r[1] + " case " + r[2];
                assertTrue("Duplicate " + id, seen.add(id));
                try {
                    if ("keygen".equals(operation)) checkExpansion(set, r);
                    else if ("encap".equals(operation)) checkEncapsulation(set, r);
                    else if ("decap".equals(operation)) checkDecapsulation(set, r);
                    else checkValidation(set, r);
                } catch (AssertionError | Exception failure) {
                    throw new AssertionError(id, failure);
                }
                counts.put(set, counts.get(set) + 1);
            }
        }
        for (ParameterSet set : ParameterSet.values())
            assertEquals(set + " " + operation, expectedPerSet, counts.get(set).intValue());
    }

    private void checkExpansion(ParameterSet set, String[] r) throws Exception {
        MLKEMPrivateKeyImpl seed = new MLKEMPrivateKeyImpl(set, SEED);
        MLKEMPrivateKeyImpl expanded = new MLKEMPrivateKeyImpl(set, EXPANDED);
        load(seed, r[4]);
        byte[] ek = new byte[set.publicBytes];
        assertEquals(ek.length, seed.getPublicKey(ek, ZERO));
        expanded.setParameters(seed.getParameters());
        byte[] dk = new byte[set.privateBytes];
        assertEquals(dk.length, expanded.getEncoded(dk, ZERO));
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        assertTrue("ek digest", Arrays.equals(hex(r[5]), sha256.digest(ek)));
        assertTrue("dk digest", Arrays.equals(hex(r[6]), sha256.digest(dk)));
    }

    private void checkEncapsulation(ParameterSet set, String[] r) throws Exception {
        byte[] ek = hex(r[4]);
        byte[] m = hex(r[5]);
        byte[] expectedCipherText = hex(r[6]);
        byte[] expectedSecret = hex(r[7]);
        assertEquals(32, m.length);
        MLKEMPublicKeyImpl pub = new MLKEMPublicKeyImpl(set);
        pub.setEncoded(ek, ZERO, (short) ek.length);
        MLKEMImpl kem = MLKEMImpl.create(set.name, MLKEMImpl.PREVIEW_MODE_ENCAPSULATION);

        // Supply the same ACVP randomness m to both overloads on this test instance only.
        Field generator = MLKEMImpl.class.getDeclaredField("generator");
        generator.setAccessible(true);
        for (int i = 0; i < 2; i++) {
            FixedSecureRandom random = new FixedSecureRandom(m);
            generator.set(kem, new MLKEMGenerator(random));
            byte[] cipherText = new byte[kem.cipherTextSize()];
            byte[] secret = new byte[kem.sharedSecretSize()];
            short written = i == 0 ? kem.encapsulate(pub, cipherText, ZERO, secret, ZERO)
                    : kem.encapsulate(ek, ZERO, (short) ek.length, cipherText, ZERO, secret, ZERO);
            assertEquals(expectedCipherText.length, written);
            assertTrue("Unused ACVP randomness", random.isExhausted());
            assertTrue("Ciphertext", Arrays.equals(expectedCipherText, cipherText));
            assertTrue("Shared secret", Arrays.equals(expectedSecret, secret));
        }
    }

    private void checkDecapsulation(ParameterSet set, String[] r) {
        MLKEMPrivateKeyImpl key = new MLKEMPrivateKeyImpl(set, EXPANDED);
        load(key, r[4]);
        byte[] actual = new MLKEMExtractor(key.getParameters()).extractSecret(hex(r[5]));
        assertTrue("Shared secret", Arrays.equals(hex(r[6]), actual));

        MLKEMImpl kem = MLKEMImpl.create(set.name, MLKEMImpl.PREVIEW_MODE_DECAPSULATION);
        byte[] shared = new byte[kem.sharedSecretSize()];
        assertEquals(shared.length, kem.decapsulate(key, hex(r[5]), ZERO, shared, ZERO));
        assertTrue("ML-KEM decapsulation", Arrays.equals(hex(r[6]), shared));
    }

    private void checkValidation(ParameterSet set, String[] r) {
        MLKEMKeyImpl key = "publiccheck".equals(r[3])
                ? new MLKEMPublicKeyImpl(set) : new MLKEMPrivateKeyImpl(set, EXPANDED);
        if ("true".equals(r[5])) {
            load(key, r[4]);
            assertTrue(key.isInitialized());
        } else {
            assertEquals("false", r[5]);
            try {
                load(key, r[4]);
                fail("Invalid key accepted");
            } catch (CryptoException e) {
                assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
                assertFalse(key.isInitialized());
            }
        }
    }

    private static void load(MLKEMKeyImpl key, String encoded) {
        byte[] bytes = hex(encoded);
        key.setEncoded(bytes, ZERO, (short) bytes.length);
    }

    private static byte[] hex(String s) {
        assertEquals("Odd number of hex digits", 0, s.length() % 2);
        byte[] bytes = new byte[s.length() / 2];
        for (int i = 0; i < bytes.length; i++)
            bytes[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return bytes;
    }
}
