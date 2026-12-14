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

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import javacard.framework.JCSystem;
import javacard.security.CryptoException;
import javacard.security.Key;
import javacard.security.KeyPair;
import javacard.security.PrivateKey;
import javacard.security.PublicKey;
import junit.framework.TestCase;
import org.bouncycastle.crypto.SecretWithEncapsulation;
import org.bouncycastle.crypto.kems.MLKEMExtractor;
import org.bouncycastle.crypto.kems.MLKEMGenerator;
import org.bouncycastle.crypto.signers.MLDSASigner;
import org.bouncycastle.util.encoders.Hex;

/** Both profiles use the same six parameter sets and the existing ACVP fixtures. */
public class PQCKeyPairImplTest extends TestCase {
    private static final byte MEMORY = JCSystem.MEMORY_TYPE_PERSISTENT;
    private static final short ZERO = 0;
    private static final MLKEMKeyImpl.ParameterSet[] KEM_SETS = MLKEMKeyImpl.ParameterSet.values();
    private static final MLDSAKeyImpl.ParameterSet[] DSA_SETS = MLDSAKeyImpl.ParameterSet.values();

    private static final class Keys {
        final PublicKey pub;
        final PrivateKey seed;
        final PrivateKey expanded;

        Keys(MLKEMKeyImpl.ParameterSet set) {
            pub = (PublicKey) set.createKey(false, false, MEMORY);
            seed = (PrivateKey) set.createKey(true, true, MEMORY);
            expanded = (PrivateKey) set.createKey(true, false, MEMORY);
        }

        Keys(MLDSAKeyImpl.ParameterSet set) {
            pub = (PublicKey) set.createKey(false, false, MEMORY);
            seed = (PrivateKey) set.createKey(true, true, MEMORY);
            expanded = (PrivateKey) set.createKey(true, false, MEMORY);
        }
    }

    public void testFreshMLKEM() throws Exception {
        for (int i = 0; i < KEM_SETS.length; i++) {
            MLKEMKeyImpl.ParameterSet set = KEM_SETS[i];
            Keys keys = new Keys(set);
            PrivateKey[] privateKeys = {keys.seed, keys.expanded};
            for (int j = 0; j < privateKeys.length; j++) {
                PrivateKey key = privateKeys[j];
                checkFresh(keys.pub, key);
                MLKEMGenerator kem = new MLKEMGenerator(new SecureRandom());
                SecretWithEncapsulation secret = kem.generateEncapsulated(
                        ((MLKEMPublicKeyImpl) keys.pub).getParameters());
                try {
                    MLKEMExtractor extractor = new MLKEMExtractor(((MLKEMPrivateKeyImpl) key).getParameters());
                    assertTrue(Arrays.equals(secret.getSecret(), extractor.extractSecret(secret.getEncapsulation())));
                } finally {
                    secret.destroy();
                }
            }
        }
    }

    public void testFreshMLDSA() throws Exception {
        byte[] message = {1, 2, 3, 4};
        for (int i = 0; i < DSA_SETS.length; i++) {
            MLDSAKeyImpl.ParameterSet set = DSA_SETS[i];
            Keys keys = new Keys(set);
            PrivateKey[] privateKeys = {keys.seed, keys.expanded};
            for (int j = 0; j < privateKeys.length; j++) {
                PrivateKey key = privateKeys[j];
                checkFresh(keys.pub, key);
                MLDSASigner signer = new MLDSASigner();
                signer.init(true, ((MLDSAPrivateKeyImpl) key).getParameters());
                signer.update(message, 0, message.length);
                byte[] signature = signer.generateSignature();
                MLDSASigner verifier = new MLDSASigner();
                verifier.init(false, ((MLDSAPublicKeyImpl) keys.pub).getParameters());
                verifier.update(message, 0, message.length);
                assertTrue(verifier.verifySignature(signature));
            }
        }
    }

    private static void checkFresh(PublicKey pub, PrivateKey priv) {
        KeyPair pair = new KeyPair(pub, priv);
        assertSame(pub, pair.getPublic());
        assertSame(priv, pair.getPrivate());
        pair.genKeyPair();
        assertTrue(pub.isInitialized());
        assertTrue(priv.isInitialized());
        byte[] first = encoded(pub);
        pair.genKeyPair();
        byte[] second = encoded(pub);
        assertFalse(Arrays.equals(first, second));
        assertSame(pub, pair.getPublic());
        assertSame(priv, pair.getPrivate());

        byte[] derived = priv instanceof MLKEMPrivateKeyImpl
                ? ((MLKEMPrivateKeyImpl) priv).getParameters().getPublicKey()
                : ((MLDSAPrivateKeyImpl) priv).getParameters().getPublicKey();
        assertTrue(Arrays.equals(derived, second));
    }

    public void testIndependentMLKEMKeyPairs() {
        for (int i = 0; i < KEM_SETS.length; i++) {
            MLKEMKeyImpl.ParameterSet set = KEM_SETS[i];
            checkIndependentPairs(set.name(), new Keys(set));
        }
    }

    public void testIndependentMLDSAKeyPairs() {
        for (int i = 0; i < DSA_SETS.length; i++) {
            MLDSAKeyImpl.ParameterSet set = DSA_SETS[i];
            checkIndependentPairs(set.name(), new Keys(set));
        }
    }

    private static void checkIndependentPairs(String name, Keys keys) {
        SecureRandom seedSource = new SecureRandom();
        PrivateKey[] privateKeys = {keys.seed, keys.expanded};
        for (int j = 0; j < privateKeys.length; j++) {
            PrivateKey key = privateKeys[j];
            KeyPairImpl pair = new KeyPairImpl(keys.pub, key);
            KeyPairImpl other = new KeyPairImpl(keys.pub, key);
            // Seed the two existing generators independently before first use.
            pair.rnd.setSeed(seedSource.generateSeed(32));
            other.rnd.setSeed(seedSource.generateSeed(32));

            pair.genKeyPair();
            byte[] first = encoded(keys.pub);
            pair.genKeyPair();
            byte[] second = encoded(keys.pub);
            other.genKeyPair();
            byte[] third = encoded(keys.pub);
            assertFalse(name + " repeated the first key across instances", Arrays.equals(first, third));
            assertFalse(name + " repeated the second key across instances", Arrays.equals(second, third));
        }
    }

    public void testMLKEMExpansionVectors() throws Exception {
        for (int i = 0; i < KEM_SETS.length; i++) {
            MLKEMKeyImpl.ParameterSet set = KEM_SETS[i];
            checkVectors("mlkem.tsv.gz", set.name(), new Keys(set));
        }
    }

    public void testMLDSAExpansionVectors() throws Exception {
        for (int i = 0; i < DSA_SETS.length; i++) {
            MLDSAKeyImpl.ParameterSet set = DSA_SETS[i];
            checkVectors("mldsa.tsv.gz", set.name(), new Keys(set));
        }
    }

    private void checkVectors(String resource, String setName, Keys keys) throws Exception {
        int count = 0;
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        InputStream stream = getClass().getResourceAsStream(resource);
        assertNotNull(resource, stream);
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(stream), "US-ASCII"));
            String line;
            while ((line = reader.readLine()) != null) {
                String[] r = line.split("\t");
                if (!setName.equals(r[0]) || !"keygen".equals(r[3])) continue;
                String id = setName + " case " + r[2];
                byte[] seed = Hex.decode(r[4]);
                if (keys.seed instanceof MLKEMPrivateKeyImpl) {
                    ((MLKEMPrivateKeyImpl) keys.seed).setEncoded(seed, ZERO, (short) seed.length);
                } else {
                    ((MLDSAPrivateKeyImpl) keys.seed).setEncoded(seed, ZERO, (short) seed.length);
                }
                KeyPairImpl.expandPQCSeed(keys.seed, keys.pub, keys.expanded);
                assertTrue(id, Arrays.equals(seed, encoded(keys.seed)));
                assertTrue(id, Arrays.equals(Hex.decode(r[5]), sha256.digest(encoded(keys.pub))));
                assertTrue(id, Arrays.equals(Hex.decode(r[6]), sha256.digest(encoded(keys.expanded))));
                count++;
            }
        } finally {
            if (reader != null) {
                reader.close();
            } else {
                stream.close();
            }
        }
        assertEquals(setName, 25, count);
    }

    public void testOptionalDestinations() {
        for (int i = 0; i < KEM_SETS.length; i++) {
            checkOptional(new Keys(KEM_SETS[i]));
        }
        for (int i = 0; i < DSA_SETS.length; i++) {
            checkOptional(new Keys(DSA_SETS[i]));
        }
    }

    private static void checkOptional(Keys keys) {
        new KeyPair(keys.pub, keys.seed).genKeyPair();
        byte[] seed = encoded(keys.seed);
        byte[] pub = encoded(keys.pub);
        keys.pub.clearKey();
        KeyPairImpl.expandPQCSeed(keys.seed, keys.pub, null);
        assertFalse(keys.expanded.isInitialized());
        assertTrue(Arrays.equals(pub, encoded(keys.pub)));
        assertTrue(Arrays.equals(seed, encoded(keys.seed)));
        keys.pub.clearKey();
        KeyPairImpl.expandPQCSeed(keys.seed, null, keys.expanded);
        assertFalse(keys.pub.isInitialized());
        byte[] expanded = encoded(keys.expanded);
        KeyPairImpl.expandPQCSeed(keys.seed, keys.pub, keys.expanded);
        assertTrue(Arrays.equals(pub, encoded(keys.pub)));
        assertTrue(Arrays.equals(expanded, encoded(keys.expanded)));
        assertTrue(Arrays.equals(seed, encoded(keys.seed)));
    }

    public void testRejectMixedPairs() {
        KeyPair classic = new KeyPair(KeyPair.ALG_EC_FP, (short) 256);
        Keys keys = new Keys(MLDSAKeyImpl.ParameterSet.ML_DSA_44);
        rejectKeyPair(classic.getPublic(), keys.seed);
        rejectKeyPair(keys.pub, classic.getPrivate());
    }

    public void testNullPrivateKeyForm() {
        try {
            new MLKEMPrivateKeyImpl(MLKEMKeyImpl.ParameterSet.ML_KEM_768, null);
            fail("Missing ML-KEM key form accepted");
        } catch (NullPointerException expected) {
            // Expected.
        }
        try {
            new MLDSAPrivateKeyImpl(MLDSAKeyImpl.ParameterSet.ML_DSA_65, null);
            fail("Missing ML-DSA key form accepted");
        } catch (NullPointerException expected) {
            // Expected.
        }
    }

    public void testMissingSeed() {
        Keys kem = new Keys(MLKEMKeyImpl.ParameterSet.ML_KEM_768);
        try {
            KeyPairImpl.expandPQCSeed(null, kem.pub, kem.expanded);
            fail("Missing seed accepted");
        } catch (NullPointerException expected) {
            // Expected.
        }
        try {
            KeyPairImpl.expandPQCSeed(kem.seed, kem.pub, kem.expanded);
            fail("Uninitialized seed accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
    }

    public void testInvalidInputsLeaveExistingValuesIntact() {
        Keys kem = new Keys(MLKEMKeyImpl.ParameterSet.ML_KEM_768);
        Keys other = new Keys(MLKEMKeyImpl.ParameterSet.ML_KEM_512);
        Keys dsa = new Keys(MLDSAKeyImpl.ParameterSet.ML_DSA_65);
        rejectKeyPair(kem.pub, dsa.seed);
        rejectKeyPair(kem.pub, other.expanded);

        new KeyPair(kem.pub, kem.seed).genKeyPair();
        KeyPairImpl.expandPQCSeed(kem.seed, kem.pub, kem.expanded);
        byte[] pub = encoded(kem.pub);
        byte[] seed = encoded(kem.seed);
        byte[] expanded = encoded(kem.expanded);
        try {
            new KeyPair(kem.pub, dsa.seed).genKeyPair();
            fail("Mismatched key algorithms accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
        try {
            new KeyPair(kem.pub, other.expanded).genKeyPair();
            fail("Mismatched parameter sets accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
        rejectExpansion(kem.seed, null, null);
        rejectExpansion(kem.expanded, kem.pub, null);
        rejectExpansion(kem.seed, kem.pub, kem.seed);
        Keys second = new Keys(MLKEMKeyImpl.ParameterSet.ML_KEM_768);
        rejectExpansion(kem.seed, kem.pub, second.seed);
        rejectExpansion(kem.seed, kem.pub, other.expanded);
        rejectExpansion(kem.seed, dsa.pub, kem.expanded);
        assertTrue(Arrays.equals(pub, encoded(kem.pub)));
        assertTrue(Arrays.equals(seed, encoded(kem.seed)));
        assertTrue(Arrays.equals(expanded, encoded(kem.expanded)));
    }

    private static void rejectKeyPair(PublicKey pub, PrivateKey priv) {
        try {
            new KeyPair(pub, priv);
            fail("Incompatible key pair accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
    }

    private static void rejectExpansion(PrivateKey seed, PublicKey pub, PrivateKey expanded) {
        try {
            KeyPairImpl.expandPQCSeed(seed, pub, expanded);
            fail("Invalid seed expansion accepted");
        } catch (CryptoException e) {
            assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
        }
    }

    private static byte[] encoded(Key key) {
        assertTrue(key.isInitialized());
        return key instanceof MLKEMKeyImpl ? ((MLKEMKeyImpl) key).copyEncoding()
                : ((MLDSAKeyImpl) key).copyEncoding();
    }
}
