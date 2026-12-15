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
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.zip.GZIPInputStream;
import javacard.security.Signature;
import junit.framework.TestCase;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithContext;
import org.bouncycastle.crypto.signers.MLDSASigner;

import static com.licel.jcardsim.crypto.MLDSAPrivateKeyImpl.Form.EXPANDED;
import static com.licel.jcardsim.crypto.MLDSAPrivateKeyImpl.Form.SEED;

/** FIPS 204 cases from the NIST ACVP projections identified in the README. */
public class MLDSAKeyVectorsTest extends TestCase {
    private static final short ZERO = 0;

    public MLDSAKeyVectorsTest(String testName) {
        super(testName);
    }

    public void testSeedExpansionVectors() throws Exception {
        runCases("keygen", 25);
    }

    public void testMessageVerificationVectors() throws Exception {
        runCases("verify", 15);
    }

    public void testExternalMuVerificationVectors() throws Exception {
        runCases("mu", 15);
    }

    private void runCases(String operation, int expectedPerSet) throws Exception {
        InputStream resource = getClass().getResourceAsStream("mldsa.tsv.gz");
        assertNotNull("Missing ML-DSA test resource", resource);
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
                    else checkVerification(set, r);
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
        MLDSAPrivateKeyImpl seed = new MLDSAPrivateKeyImpl(set, SEED);
        MLDSAPrivateKeyImpl expanded = new MLDSAPrivateKeyImpl(set, EXPANDED);
        load(seed, r[4]);
        MLDSAPrivateKeyParameters params = seed.getParameters();
        MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
        pub.setParameters(params.getPublicKeyParameters());
        expanded.setParameters(params);

        byte[] pk = new byte[set.publicBytes];
        byte[] sk = new byte[set.privateBytes];
        assertEquals(pk.length, pub.getEncoded(pk, ZERO));
        assertEquals(sk.length, expanded.getEncoded(sk, ZERO));
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        assertTrue("pk digest", Arrays.equals(hex(r[5]), sha256.digest(pk)));
        assertTrue("sk digest", Arrays.equals(hex(r[6]), sha256.digest(sk)));
        assertTrue("Derived public key", Arrays.equals(pk, expanded.getParameters().getPublicKey()));
    }

    private void checkVerification(ParameterSet set, String[] r) {
        MLDSAPublicKeyImpl pub = new MLDSAPublicKeyImpl(set);
        load(pub, r[4]);
        byte[] context = hex(r[5]);
        byte[] input = hex(r[6]);
        byte[] signature = hex(r[7]);
        MLDSASigner verifier = new MLDSASigner();
        verifier.init(false, new ParametersWithContext(pub.getParameters(), context));
        boolean valid;
        if ("mu".equals(r[3])) {
            assertEquals(0, context.length);
            assertEquals(64, input.length);
            valid = verifier.verifyMuSignature(input, signature);
            for (int i = 0; i < 2; i++) {
                Signature card = MLDSASignatureImplTest.createExternalMuSignature(i == 1);
                card.init(pub, Signature.MODE_VERIFY);
                assertEquals(r[8], Boolean.toString(card.verify(input, ZERO, (short) input.length,
                        signature, ZERO, (short) signature.length)));
            }
        } else {
            verifier.update(input, 0, input.length);
            valid = verifier.verifySignature(signature);
            for (int i = 0; i < 2; i++) {
                Signature card = MLDSASignatureImplTest.createSignature(i == 1);
                card.init(pub, Signature.MODE_VERIFY, context, ZERO, (short) context.length);
                assertEquals(r[8], Boolean.toString(card.verify(input, ZERO, (short) input.length,
                        signature, ZERO, (short) signature.length)));
            }
        }
        assertEquals(r[8], Boolean.toString(valid));
    }

    private static void load(MLDSAKeyImpl key, String encoded) {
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
