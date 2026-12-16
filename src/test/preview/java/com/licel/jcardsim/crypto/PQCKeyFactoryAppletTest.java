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

import com.licel.jcardsim.base.Simulator;
import com.licel.jcardsim.base.SimulatorRuntime;
import com.licel.jcardsim.utils.AIDUtil;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.Security;
import java.util.Arrays;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import javax.tools.ToolProvider;
import javacard.framework.AID;
import javacard.framework.ISO7816;
import javacard.framework.JCSystem;
import javacard.security.AlgorithmParameterSpec;
import javacard.security.CryptoException;
import javacard.security.KeyBuilder;
import javacard.security.NamedParameterSpec;
import javacard.security.Signature;
import javacardx.crypto.kem.KEM;
import javacardx.security.pqc.*;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.bouncycastle.crypto.util.PrivateKeyFactory;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

/** Compile applets against the SDK alone and install the resulting JAR through jCardSim. */
public class PQCKeyFactoryAppletTest {
    private static final Path API = Path.of(System.getenv("JC_CLASSIC_HOME"), "lib", "api_classic-preview.jar");
    private static final String FACTORY = "javacardx.security.pqc.PQCKeyFactory";
    private static final byte[] ML_DSA_CIPHERS = {
        Signature.SIG_CIPHER_ML_DSA, Signature.SIG_CIPHER_ML_DSA_EXPAND_SEED,
        Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU, Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED
    };
    private static byte[] applets;

    @BeforeClass
    public static void compileApplets() throws Exception {
        Path sources = Path.of("src/test/preview/applets");
        Path classes = Files.createTempDirectory(Path.of("target"), "preview-applets-");
        assertTrue("Missing preview SDK " + API, Files.isRegularFile(API));
        assertNotNull("The preview applet tests require a JDK", ToolProvider.getSystemJavaCompiler());
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-proc:none", "-source", "8", "-target", "8", "-Xlint:-options",
                "-classpath", API.toString(), "-d", classes.toString(),
                sources.resolve("FactoryApplet.java").toString(), sources.resolve("SeedApplet.java").toString(),
                sources.resolve("PaymentContextApplet.java").toString(),
                sources.resolve("MLDSASignatureApplet.java").toString(), sources.resolve("MLKEMApplet.java").toString()));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream jar = new JarOutputStream(bytes)) {
            for (String name : new String[]{"preview/FactoryApplet.class", "preview/SeedApplet.class",
                    "preview/PaymentContextApplet.class", "preview/MLDSASignatureApplet.class",
                    "preview/MLKEMApplet.class"}) {
                jar.putNextEntry(new JarEntry(name));
                Files.copy(classes.resolve(name), jar);
                jar.closeEntry();
            }
        }
        applets = bytes.toByteArray();
    }

    @Test
    public void testFactoryWasTransformed() throws Exception {
        try (URLClassLoader sdk = new URLClassLoader(new URL[]{API.toUri().toURL()}, null)) {
            Class<?> stub = sdk.loadClass(FACTORY);
            assertNull(stub.getMethod("buildKey", short.class, short.class)
                    .invoke(null, NamedParameterSpec.ML_KEM_768, KeyBuilder.ATTR_PUBLIC));
        }
        assertTrue(PQCKeyFactory.buildKey(NamedParameterSpec.ML_KEM_768, KeyBuilder.ATTR_PUBLIC)
                instanceof MLKEMPublicKeyImpl);
    }

    @Test
    public void testSDKInterfacesArePreserved() throws Exception {
        ClassLoader loader = Simulator.class.getClassLoader();
        URL simulator = Simulator.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader sdk = new URLClassLoader(new URL[]{API.toUri().toURL()}, null)) {
            for (Class<?> type : new Class<?>[]{EncodableKey.class, MLKEMPublicKey.class, MLKEMPrivateKey.class,
                    MLDSAPublicKey.class, MLDSAPrivateKey.class, NamedParameterSpec.class, PQCKeyFactory.class,
                    AlgorithmParameterSpec.class, KEM.class, KEM.Encapsulator.class, KEM.Decapsulator.class}) {
                assertEquals(simulator, type.getProtectionDomain().getCodeSource().getLocation());
                String proxy = "com/licel/jcardsim/crypto/" + type.getSimpleName() + "Proxy.class";
                assertNull(proxy, loader.getResource(proxy));
                if (!type.isInterface()) continue;
                Class<?> originalType = sdk.loadClass(type.getName());
                assertEquals(originalType.getModifiers(), type.getModifiers());
                assertEquals(Arrays.toString(originalType.getInterfaces()), Arrays.toString(type.getInterfaces()));
                assertArrayEquals(methods(originalType), methods(type));
                // Maven Shade reorders the constant pool when packaging the JAR.
                // Before shading, even the interface class files must match the SDK.
                if (Files.isDirectory(Path.of(simulator.toURI()))) {
                    String path = type.getName().replace('.', '/') + ".class";
                    try (InputStream original = sdk.getResourceAsStream(path);
                         InputStream actual = loader.getResourceAsStream(path)) {
                        assertArrayEquals(path, original.readAllBytes(), actual.readAllBytes());
                    }
                }
            }
        }
    }

    private String[] methods(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).map(Method::toGenericString).sorted().toArray(String[]::new);
    }

    @Test
    public void testNamedParameterSpecBinding() throws Exception {
        assertSame(NamedParameterSpec.class, MLKEMKeyImpl.class.getMethod("getParams").getReturnType());
        assertSame(NamedParameterSpec.class, MLDSAKeyImpl.class.getMethod("getParams").getReturnType());
        for (short name : new short[]{NamedParameterSpec.ML_KEM_512, NamedParameterSpec.ML_KEM_768,
                NamedParameterSpec.ML_KEM_1024, NamedParameterSpec.ML_DSA_44,
                NamedParameterSpec.ML_DSA_65, NamedParameterSpec.ML_DSA_87}) {
            AlgorithmParameterSpec params = NamedParameterSpec.getInstance(name);
            assertEquals(name, ((NamedParameterSpec) params).getName());
            for (short attrs : new short[]{KeyBuilder.ATTR_PUBLIC, KeyBuilder.ATTR_PRIVATE}) {
                EncodableKey key = (EncodableKey) PQCKeyFactory.buildKey(name, attrs);
                assertSame(params, key.getParams());
                key.clearKey();
                assertSame(params, key.getParams());
            }
        }
        try {
            NamedParameterSpec.getInstance((short) 0);
            fail("Unknown name accepted");
        } catch (CryptoException ex) {
            assertEquals(CryptoException.NO_SUCH_ALGORITHM, ex.getReason());
        }
    }

    private Simulator install(String name) {
        return install(name, new byte[0]);
    }

    private Simulator install(String name, byte[] params) {
        Simulator sim = new Simulator(new SimulatorRuntime());
        AID aid = AIDUtil.create("F0505143460101");
        sim.installApplet(aid, "preview." + name, applets, params, (short) 0, (byte) params.length);
        assertTrue(sim.selectApplet(aid));
        return sim;
    }

    private byte[] build(Simulator sim, short name, int attributes) {
        return sim.transmitCommand(new byte[]{(byte) 0x80, 0x10, (byte) (name >> 8), (byte) name,
                2, (byte) (attributes >> 8), (byte) attributes, 7});
    }

    @Test
    public void testFactoryApplet() {
        Simulator sim = install("FactoryApplet");
        checkKeys(sim, NamedParameterSpec.ML_KEM_512, KeyBuilder.TYPE_ML_KEM, 512, 800, 1632, 64);
        checkKeys(sim, NamedParameterSpec.ML_KEM_768, KeyBuilder.TYPE_ML_KEM, 768, 1184, 2400, 64);
        checkKeys(sim, NamedParameterSpec.ML_KEM_1024, KeyBuilder.TYPE_ML_KEM, 1024, 1568, 3168, 64);
        checkKeys(sim, NamedParameterSpec.ML_DSA_44, KeyBuilder.TYPE_ML_DSA, 44, 1312, 2560, 32);
        checkKeys(sim, NamedParameterSpec.ML_DSA_65, KeyBuilder.TYPE_ML_DSA, 65, 1952, 4032, 32);
        checkKeys(sim, NamedParameterSpec.ML_DSA_87, KeyBuilder.TYPE_ML_DSA, 87, 2592, 4896, 32);
    }

    private void checkKeys(Simulator sim, short name, byte type, int size, int pub, int priv, int seed) {
        for (byte memory : new byte[]{JCSystem.MEMORY_TYPE_PERSISTENT, JCSystem.MEMORY_TYPE_TRANSIENT_RESET,
                JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT}) {
            for (int form : new int[]{KeyBuilder.ATTR_PUBLIC, KeyBuilder.ATTR_PRIVATE,
                    KeyBuilder.ATTR_PRIVATE | PQCKeyFactory.ATTR_SEED}) {
                int length = form == KeyBuilder.ATTR_PUBLIC ? pub : form == KeyBuilder.ATTR_PRIVATE ? priv : seed;
                assertArrayEquals("name " + name + " form " + form + " memory " + memory,
                        new byte[]{type, (byte) (size >> 8), (byte) size, (byte) (length >> 8), (byte) length,
                                (byte) (name >> 8), (byte) name, (byte) 0x90, 0}, build(sim, name, form | memory));
            }
        }
    }

    @Test
    public void testFactoryErrors() {
        Simulator sim = install("FactoryApplet");
        assertArrayEquals(new byte[]{0x6A, CryptoException.ILLEGAL_VALUE},
                build(sim, NamedParameterSpec.ML_DSA_44, PQCKeyFactory.ATTR_SEED));
        assertArrayEquals(new byte[]{0x6A, CryptoException.NO_SUCH_ALGORITHM},
                build(sim, (short) 768, KeyBuilder.ATTR_PUBLIC));
    }

    @Test
    public void testSeedApplet() {
        Simulator sim = install("SeedApplet");
        for (byte algorithm = 0; algorithm < 2; algorithm++) {
            int length = algorithm == 0 ? 64 : 32;
            byte[] command = new byte[6 + length];
            command[0] = (byte) 0x80;
            command[1] = 0x20;
            command[2] = algorithm;
            command[4] = command[command.length - 1] = (byte) length;
            for (int i = 0; i < length; i++) command[5 + i] = (byte) (i + 1);
            byte[] expected = Arrays.copyOfRange(command, 5, 5 + length + 2);
            expected[length] = (byte) 0x90;
            assertArrayEquals(expected, sim.transmitCommand(command));
        }
    }

    @Test
    public void testMLKEMApplet() {
        checkKEM(NamedParameterSpec.ML_KEM_512, 768);
        checkKEM(NamedParameterSpec.ML_KEM_768, 1088);
        checkKEM(NamedParameterSpec.ML_KEM_1024, 1568);
    }

    private Simulator installKEM(short name, short mode) {
        byte[] data = new byte[68];
        data[0] = (byte) (name >> 8);
        data[1] = (byte) name;
        data[2] = (byte) (mode >> 8);
        data[3] = (byte) mode;
        for (int i = 4; i < data.length; i++) data[i] = (byte) i;
        return install("MLKEMApplet", data);
    }

    private void checkKEM(short name, int size) {
        short both = KEM.MODE_ENCAPSULATION | KEM.MODE_DECAPSULATION;
        Simulator sender = installKEM(name, KEM.MODE_ENCAPSULATION);
        for (short mode : new short[]{KEM.MODE_DECAPSULATION, KEM.MODE_DECAPSULATION | KEM.MODE_EXPAND,
                both, (short) (both | KEM.MODE_EXPAND)}) {
            Simulator receiver = installKEM(name, mode);
            Simulator enc = (mode & KEM.MODE_ENCAPSULATION) == 0 ? sender : receiver;
            CommandAPDU command = new CommandAPDU(0x80, 0x40, 0, 0, size + 32);
            ResponseAPDU response = new ResponseAPDU(enc.transmitCommand(command.getBytes()));
            assertEquals(0x9000, response.getSW());
            assertEquals(size + 32, response.getNr());
            byte[] ct = Arrays.copyOf(response.getData(), size);
            byte[] expected = Arrays.copyOfRange(response.getData(), size, size + 32);
            for (int seed = 0; seed < 2; seed++) {
                command = new CommandAPDU(0x80, 0x42, seed, 0, ct, 32);
                response = new ResponseAPDU(receiver.transmitCommand(command.getBytes()));
                if (seed == 1 && (mode & KEM.MODE_EXPAND) == 0) {
                    assertEquals(0x6A00 | CryptoException.ILLEGAL_VALUE, response.getSW());
                } else {
                    assertEquals(0x9000, response.getSW());
                    assertArrayEquals(expected, response.getData());
                }
            }
        }
    }

    @Test
    public void testKEMFactoryErrors() {
        NamedParameterSpec params = NamedParameterSpec.getInstance(NamedParameterSpec.ML_KEM_768);
        rejectKEM(KEM.ALG_DHKEM, params, KEM.MODE_ENCAPSULATION, CryptoException.NO_SUCH_ALGORITHM);
        rejectKEM(KEM.ALG_ML_KEM, NamedParameterSpec.getInstance(NamedParameterSpec.ML_DSA_44),
                KEM.MODE_ENCAPSULATION, CryptoException.NO_SUCH_ALGORITHM);
        for (short mode : new short[]{0, KEM.MODE_EXPAND, KEM.MODE_EXPAND | KEM.MODE_ENCAPSULATION, 5}) {
            rejectKEM(KEM.ALG_ML_KEM, params, mode, CryptoException.ILLEGAL_VALUE);
        }
    }

    private void rejectKEM(short algorithm, AlgorithmParameterSpec params, short mode, short reason) {
        try {
            KEM.getInstance(algorithm, params, mode);
            fail("Unsupported KEM configuration accepted");
        } catch (CryptoException e) {
            assertEquals(reason, e.getReason());
        }
    }

    @Test
    public void testMLDSASignatureApplet() {
        checkSignatures(NamedParameterSpec.ML_DSA_44, 2420);
        checkSignatures(NamedParameterSpec.ML_DSA_65, 3309);
        checkSignatures(NamedParameterSpec.ML_DSA_87, 4627);
    }

    private void checkSignatures(short name, int length) {
        byte[] seed = new byte[32];
        for (int i = 0; i < seed.length; i++) seed[i] = (byte) (i + 1);
        for (int i = 0; i < ML_DSA_CIPHERS.length; i++) {
            byte cipher = ML_DSA_CIPHERS[i];
            Simulator sim = installSignatureApplet(name, cipher, seed);
            byte[] input = new byte[isExternalMu(cipher) ? 64 : 5];
            byte[] signature = sign(sim, input, length);
            assertEquals(0x9000, verify(sim, input, signature));
            input[0] ^= 1;
            assertEquals(ISO7816.SW_DATA_INVALID, verify(sim, input, signature));
            input[0] ^= 1;
            signature[0] ^= 1;
            assertEquals(ISO7816.SW_DATA_INVALID, verify(sim, input, signature));
        }
    }

    @Test
    public void testPaymentAndRefundContexts() {
        Simulator sim = install("PaymentContextApplet");
        final int pay = 0;
        final int refund = 1;
        // Order 42, amount 1,234 pence. Both values are four-byte big-endian integers.
        byte[] order = {0, 0, 0, 42, 0, 0, 0x04, (byte) 0xD2};
        byte[] payment = signOrder(sim, pay, order);

        // Use the same signature for all three checks.
        assertEquals(0x9000, verifyOrder(sim, pay, payment));
        assertEquals(ISO7816.SW_DATA_INVALID, verifyOrder(sim, refund, payment));
        payment[7]++; // Change only the amount to 1,235 pence.
        assertEquals(ISO7816.SW_DATA_INVALID, verifyOrder(sim, pay, payment));

        // A genuine refund must verify only as a refund.
        byte[] signedRefund = signOrder(sim, refund, order);
        assertEquals(0x9000, verifyOrder(sim, refund, signedRefund));
        assertEquals(ISO7816.SW_DATA_INVALID, verifyOrder(sim, pay, signedRefund));
    }

    private byte[] signOrder(Simulator sim, int purpose, byte[] order) {
        CommandAPDU command = new CommandAPDU(0x80, 0x50, purpose, 0, order, 3309);
        ResponseAPDU signed = new ResponseAPDU(sim.transmitCommand(command.getBytes()));
        assertEquals(0x9000, signed.getSW());
        assertEquals(3309, signed.getNr());
        byte[] data = Arrays.copyOf(order, order.length + signed.getNr());
        System.arraycopy(signed.getData(), 0, data, order.length, signed.getNr());
        return data;
    }

    private int verifyOrder(Simulator sim, int purpose, byte[] data) {
        CommandAPDU verify = new CommandAPDU(0x80, 0x52, purpose, 0, data);
        return new ResponseAPDU(sim.transmitCommand(verify.getBytes())).getSW();
    }

    @Test
    public void testMLDSAContextApplet() {
        checkContext(NamedParameterSpec.ML_DSA_44, 2420);
        checkContext(NamedParameterSpec.ML_DSA_65, 3309);
        checkContext(NamedParameterSpec.ML_DSA_87, 4627);
    }

    private void checkContext(short name, int length) {
        byte[] message = {0, 1, 2, 3, (byte) 0xff};
        for (byte cipher : ML_DSA_CIPHERS) {
            if (isExternalMu(cipher)) continue;
            Simulator sim = installSignatureApplet(name, cipher, new byte[32]);
            for (int n : new int[]{0, 1, 255}) {
                byte[] input = new byte[n + message.length];
                for (int i = 0; i < n; i++) input[i] = (byte) (i + 1);
                System.arraycopy(message, 0, input, n, message.length);
                ResponseAPDU signed = contextCommand(sim, 0x34, n, input, length);
                assertEquals(0x9000, signed.getSW());
                assertEquals(length, signed.getNr());
                byte[] signature = signed.getData();
                byte[] data = Arrays.copyOf(input, input.length + length);
                System.arraycopy(signature, 0, data, input.length, length);
                assertEquals(0x9000, contextCommand(sim, 0x36, n, data, 0).getSW());
                assertEquals(n == 0 ? 0x9000 : ISO7816.SW_DATA_INVALID, verify(sim, message, signature));
                if (n != 0) {
                    // A context is not a prefix of the signed message.
                    assertEquals(ISO7816.SW_DATA_INVALID, verify(sim, input, signature));
                    data[n - 1] ^= 1;
                    assertEquals(ISO7816.SW_DATA_INVALID, contextCommand(sim, 0x36, n, data, 0).getSW());
                }
            }
        }
    }

    @Test
    public void testMLDSAContextAppletErrors() {
        for (byte cipher : ML_DSA_CIPHERS) {
            Simulator sim = installSignatureApplet(NamedParameterSpec.ML_DSA_44, cipher, new byte[32]);
            int n = isExternalMu(cipher) ? 1 : 256;
            byte[] input = new byte[n + 64];
            assertEquals(0x6A00 | CryptoException.ILLEGAL_VALUE, contextCommand(sim, 0x34, n, input, 2420).getSW());
            assertEquals(0x6A00 | CryptoException.ILLEGAL_VALUE, contextCommand(sim, 0x36, n,
                    new byte[input.length + 2420], 0).getSW());
            assertEquals(ISO7816.SW_WRONG_LENGTH, contextCommand(sim, 0x34, 2, new byte[1], 2420).getSW());
        }
    }

    private ResponseAPDU contextCommand(Simulator sim, int ins, int contextLength, byte[] data, int ne) {
        CommandAPDU command = new CommandAPDU(0x80, ins, contextLength >> 8, contextLength & 0xff, data, ne);
        return new ResponseAPDU(sim.transmitCommand(command.getBytes()));
    }

    @Test
    public void testJavaMLDSA44Applet() throws Exception {
        checkJavaSignatures("ML-DSA-44", NamedParameterSpec.ML_DSA_44, 2420);
    }

    @Test
    public void testJavaMLDSA65Applet() throws Exception {
        checkJavaSignatures("ML-DSA-65", NamedParameterSpec.ML_DSA_65, 3309);
    }

    @Test
    public void testJavaMLDSA87Applet() throws Exception {
        checkJavaSignatures("ML-DSA-87", NamedParameterSpec.ML_DSA_87, 4627);
    }

    private void checkJavaSignatures(String algorithm, short name, int length) throws Exception {
        assertNull("BC must be unregistered for interoperability tests", Security.getProvider("BC"));
        KeyPairGenerator generator;
        java.security.Signature javaSignature;
        try {
            generator = KeyPairGenerator.getInstance(algorithm);
            javaSignature = java.security.Signature.getInstance(algorithm);
        } catch (NoSuchAlgorithmException missing) {
            assumeNoException(algorithm + " unavailable", missing);
            return;
        }
        KeyPair pair = generator.generateKeyPair();
        MLDSAPrivateKeyParameters key = (MLDSAPrivateKeyParameters)
                PrivateKeyFactory.createKey(pair.getPrivate().getEncoded());
        // The test applet imports a seed. Expanded-only encodings cannot supply one.
        byte[] seed = key.getSeed();
        assumeTrue(algorithm + " provider does not export a seed", seed != null);
        assertEquals(32, seed.length);
        byte[] message = {0, 1, 2, 3, (byte) 0xff};
        byte[] mu = MLDSAJavaInteropTest.calculateMu(key.getPublicKey(), message);
        javaSignature.initSign(pair.getPrivate());
        javaSignature.update(message);
        byte[] fromJava = javaSignature.sign();
        javaSignature.initVerify(pair.getPublic());
        for (int i = 0; i < ML_DSA_CIPHERS.length; i++) {
            byte cipher = ML_DSA_CIPHERS[i];
            Simulator sim = installSignatureApplet(name, cipher, seed);
            byte[] input = isExternalMu(cipher) ? mu : message;
            assertEquals(0x9000, verify(sim, input, fromJava));
            byte[] fromCard = sign(sim, input, length);
            javaSignature.update(message);
            assertTrue(algorithm, javaSignature.verify(fromCard));
        }
    }

    private boolean isExternalMu(byte cipher) {
        return cipher == Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU
                || cipher == Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED;
    }

    private Simulator installSignatureApplet(short name, byte cipher, byte[] seed) {
        byte[] params = new byte[35];
        params[0] = (byte) (name >> 8);
        params[1] = (byte) name;
        params[2] = cipher;
        System.arraycopy(seed, 0, params, 3, seed.length);
        return install("MLDSASignatureApplet", params);
    }

    private byte[] sign(Simulator sim, byte[] input, int length) {
        CommandAPDU command = new CommandAPDU(0x80, 0x30, 0, 0, input, length);
        ResponseAPDU response = new ResponseAPDU(sim.transmitCommand(command.getBytes()));
        assertEquals(0x9000, response.getSW());
        assertEquals(length, response.getNr());
        return response.getData();
    }

    private int verify(Simulator sim, byte[] input, byte[] signature) {
        byte[] data = Arrays.copyOf(input, input.length + signature.length);
        System.arraycopy(signature, 0, data, input.length, signature.length);
        CommandAPDU command = new CommandAPDU(0x80, 0x32, 0, 0, data);
        return new ResponseAPDU(sim.transmitCommand(command.getBytes())).getSW();
    }
}
