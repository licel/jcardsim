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
import java.util.Arrays;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import javax.tools.ToolProvider;
import javacard.framework.AID;
import javacard.framework.JCSystem;
import javacard.security.AlgorithmParameterSpec;
import javacard.security.CryptoException;
import javacard.security.KeyBuilder;
import javacard.security.NamedParameterSpec;
import javacardx.security.pqc.*;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

/** Compile applets against the SDK alone and install the resulting JAR through jCardSim. */
public class PQCKeyFactoryAppletTest {
    private static final Path API = Path.of(System.getenv("JC_CLASSIC_HOME"), "lib", "api_classic-preview.jar");
    private static final String FACTORY = "javacardx.security.pqc.PQCKeyFactory";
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
                sources.resolve("FactoryApplet.java").toString(), sources.resolve("SeedApplet.java").toString()));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream jar = new JarOutputStream(bytes)) {
            for (String name : new String[]{"preview/FactoryApplet.class", "preview/SeedApplet.class"}) {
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
                    MLDSAPublicKey.class, MLDSAPrivateKey.class, NamedParameterSpec.class, PQCKeyFactory.class}) {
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
        Simulator sim = new Simulator(new SimulatorRuntime());
        AID aid = AIDUtil.create("F0505143460101");
        sim.installApplet(aid, "preview." + name, applets, new byte[0], (short) 0, (byte) 0);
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
}
