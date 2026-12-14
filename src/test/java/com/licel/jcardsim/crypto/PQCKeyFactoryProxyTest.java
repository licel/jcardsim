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

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import javacard.framework.JCSystem;
import javacard.security.CryptoException;
import javacard.security.Key;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercise the same key factory in both API builds. */
public class PQCKeyFactoryProxyTest {
    private static final int PRIVATE = 0x8000;
    private static final int SEED = 0x4000;
    private static Method buildKey;
    private static boolean preview;

    @BeforeClass
    public static void findFactory() throws Exception {
        Class<?> factory;
        try {
            factory = Class.forName("javacardx.security.pqc.PQCKeyFactory");
            preview = true;
        } catch (ClassNotFoundException classic) {
            factory = Class.forName("com.licel.jcardsim.crypto.PQCKeyFactoryProxy");
        }
        buildKey = factory.getMethod("buildKey", short.class, short.class);
    }

    private Key build(int name, int attrs) throws Exception {
        try {
            return (Key) buildKey.invoke(null, (short) name, (short) attrs);
        } catch (InvocationTargetException ex) {
            throw (Exception) ex.getCause();
        }
    }

    @Test
    public void testMLKEMKeys() throws Exception {
        checkFamily(0x0501, 512, MLKEMPublicKeyImpl.class, MLKEMPrivateKeyImpl.class, 1632, 64);
        checkFamily(0x0502, 768, MLKEMPublicKeyImpl.class, MLKEMPrivateKeyImpl.class, 2400, 64);
        checkFamily(0x0503, 1024, MLKEMPublicKeyImpl.class, MLKEMPrivateKeyImpl.class, 3168, 64);
    }

    @Test
    public void testMLDSAKeys() throws Exception {
        checkFamily(0x0701, 44, MLDSAPublicKeyImpl.class, MLDSAPrivateKeyImpl.class, 2560, 32);
        checkFamily(0x0702, 65, MLDSAPublicKeyImpl.class, MLDSAPrivateKeyImpl.class, 4032, 32);
        checkFamily(0x0703, 87, MLDSAPublicKeyImpl.class, MLDSAPrivateKeyImpl.class, 4896, 32);
    }

    private void checkFamily(int name, int size, Class<?> pub, Class<?> priv, int expanded, int seed) throws Exception {
        Key publicKey = build(name, 0);
        assertEquals(pub, publicKey.getClass());
        assertEquals(size, publicKey.getSize());
        assertFalse(publicKey.isInitialized());
        for (int flag : new int[]{0, SEED}) {
            Key key = build(name, PRIVATE | flag);
            assertEquals(priv, key.getClass());
            assertEquals(size, key.getSize());
            short length = (short) priv.getMethod("getEncodingLength").invoke(key);
            assertEquals(flag == 0 ? expanded : seed, length);
            assertFalse(key.isInitialized());
        }
    }

    @Test
    public void testInterfaceBindings() throws Exception {
        for (Class<?> key : new Class<?>[]{MLKEMPublicKeyImpl.class, MLKEMPrivateKeyImpl.class,
                MLDSAPublicKeyImpl.class, MLDSAPrivateKeyImpl.class}) {
            String type = key.getSimpleName().replace("Impl", "");
            String pkg = preview ? "javacardx.security.pqc." : "com.licel.jcardsim.crypto.";
            String suffix = preview ? "" : "Proxy";
            assertTrue(Class.forName(pkg + type + suffix).isAssignableFrom(key));
            assertTrue(Class.forName(pkg + "EncodableKey" + suffix).isAssignableFrom(key));
            assertEquals(preview ? "javacard.security.NamedParameterSpec"
                    : "com.licel.jcardsim.crypto.NamedParameterSpecProxy", key.getMethod("getParams").getReturnType().getName());
        }
    }

    @Test
    public void testInvalidAttributes() throws Exception {
        for (int attrs : new int[]{SEED, 3, 4, 0x0100, PRIVATE | 0x2000, PRIVATE | SEED | 3}) {
            reject(0x0501, attrs, CryptoException.ILLEGAL_VALUE);
        }
    }

    @Test
    public void testInvalidParameterName() throws Exception {
        for (int name : new int[]{0, 768, 65, 0x0504, 0x0704, 0xffff}) {
            reject(name, 0, CryptoException.NO_SUCH_ALGORITHM);
        }
    }

    private void reject(int name, int attrs, short reason) throws Exception {
        try {
            build(name, attrs);
            fail("Accepted name " + name + " and attributes " + attrs);
        } catch (CryptoException ex) {
            assertEquals(reason, ex.getReason());
        }
    }

    @Test
    public void testExplicitClearForAllMemoryTypes() throws Exception {
        for (byte memory : new byte[]{JCSystem.MEMORY_TYPE_PERSISTENT,
                JCSystem.MEMORY_TYPE_TRANSIENT_RESET, JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT}) {
            MLKEMPrivateKeyImpl kem = (MLKEMPrivateKeyImpl) build(0x0502, PRIVATE | SEED | memory);
            MLDSAPrivateKeyImpl dsa = (MLDSAPrivateKeyImpl) build(0x0702, PRIVATE | SEED | memory);
            kem.setEncoded(new byte[64], (short) 0, (short) 64);
            dsa.setEncoded(new byte[32], (short) 0, (short) 32);
            assertTrue(kem.isInitialized());
            assertTrue(dsa.isInitialized());
            kem.clearKey();
            dsa.clearKey();
            assertFalse(kem.isInitialized());
            assertFalse(dsa.isInitialized());
        }
    }
}
