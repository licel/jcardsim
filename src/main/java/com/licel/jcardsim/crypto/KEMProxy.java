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

import javacard.security.CryptoException;
import javacard.security.PrivateKey;
import javacard.security.PublicKey;
import javacard.security.SecretKey;

/** KEM factory and interfaces for builds without the Preview API. */
public abstract class KEMProxy {
    static final short PREVIEW_ALG_ML_KEM = 2;

    // The SDK stub has a private constructor. MLKEMImpl needs subclass access.
    protected KEMProxy() {
    }

    public static KEMProxy getInstance(short algorithm, AlgorithmParameterSpecProxy params, short mode) {
        if (algorithm != PREVIEW_ALG_ML_KEM || !(params instanceof NamedParameterSpecProxy)) {
            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
        }
        return MLKEMImpl.create(((NamedParameterSpecProxy) params).getName(), mode);
    }

    public interface Encapsulator {
        short sharedSecretSize();
        short cipherTextSize();
        short encapsulate(byte[] encKey, short keyOffset, short keyLength, byte[] cipherText,
                short cipherTextOffset, byte[] sharedSecret, short secretOffset) throws CryptoException;
        short encapsulate(byte[] encKey, short keyOffset, short keyLength, byte[] cipherText,
                short cipherTextOffset, SecretKey sharedSecret, short from, short to) throws CryptoException;
        short encapsulate(PublicKey publicKey, byte[] cipherText, short cipherTextOffset,
                byte[] sharedSecret, short secretOffset) throws CryptoException;
        short encapsulate(PublicKey publicKey, byte[] cipherText, short cipherTextOffset,
                SecretKey sharedSecret, short from, short to) throws CryptoException;
    }

    public interface Decapsulator {
        short sharedSecretSize();
        short cipherTextSize();
        short decapsulate(PrivateKey privateKey, byte[] cipherText, short cipherTextOffset,
                byte[] sharedSecret, short secretOffset) throws CryptoException;
        short decapsulate(PrivateKey privateKey, byte[] cipherText, short cipherTextOffset,
                SecretKey sharedSecret, short from, short to) throws CryptoException;
    }
}
