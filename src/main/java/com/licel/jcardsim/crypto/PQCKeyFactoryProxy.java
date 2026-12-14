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

import javacard.framework.JCSystem;
import javacard.security.CryptoException;
import javacard.security.Key;
import javacard.security.PrivateKey;
import javacard.security.PublicKey;

/** Implements the Preview factory without requiring Preview classes at compile time. */
public final class PQCKeyFactoryProxy {
    private static final short PREVIEW_ATTR_PRIVATE = (short) 0x8000;
    private static final short PREVIEW_ATTR_SEED = 0x4000;

    private PQCKeyFactoryProxy() {
    }

    public static Key buildKey(short name, short attributes) throws CryptoException {
        boolean privateKey = (attributes & PREVIEW_ATTR_PRIVATE) != 0;
        boolean seed = (attributes & PREVIEW_ATTR_SEED) != 0;
        int memory = attributes & ~(PREVIEW_ATTR_PRIVATE | PREVIEW_ATTR_SEED);
        if ((seed && !privateKey) || (memory != JCSystem.MEMORY_TYPE_PERSISTENT
                && memory != JCSystem.MEMORY_TYPE_TRANSIENT_RESET
                && memory != JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }

        switch (name) {
            case NamedParameterSpecProxy.PREVIEW_ML_KEM_512:
                return MLKEMKeyImpl.ParameterSet.ML_KEM_512.createKey(privateKey, seed, (byte) memory);
            case NamedParameterSpecProxy.PREVIEW_ML_KEM_768:
                return MLKEMKeyImpl.ParameterSet.ML_KEM_768.createKey(privateKey, seed, (byte) memory);
            case NamedParameterSpecProxy.PREVIEW_ML_KEM_1024:
                return MLKEMKeyImpl.ParameterSet.ML_KEM_1024.createKey(privateKey, seed, (byte) memory);
            case NamedParameterSpecProxy.PREVIEW_ML_DSA_44:
                return MLDSAKeyImpl.ParameterSet.ML_DSA_44.createKey(privateKey, seed, (byte) memory);
            case NamedParameterSpecProxy.PREVIEW_ML_DSA_65:
                return MLDSAKeyImpl.ParameterSet.ML_DSA_65.createKey(privateKey, seed, (byte) memory);
            case NamedParameterSpecProxy.PREVIEW_ML_DSA_87:
                return MLDSAKeyImpl.ParameterSet.ML_DSA_87.createKey(privateKey, seed, (byte) memory);
            default:
                CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                return null;
        }
    }

    public static void generateKeyPair(PublicKey publicKey, PrivateKey privateKey) throws CryptoException {
        if (publicKey.getType() != privateKey.getType() || !KeyPairImpl.isPQCKey(publicKey)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        new KeyPairImpl(publicKey, privateKey).genKeyPair();
    }

    public static void generateKeyPair(PrivateKey seed, PublicKey publicKey, PrivateKey expandedKey)
            throws CryptoException {
        KeyPairImpl.expandPQCSeed(seed, publicKey, expandedKey);
    }
}
