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

import com.licel.jcardsim.crypto.MLKEMKeyImpl.ParameterSet;
import java.security.SecureRandom;
import javacard.framework.Util;
import javacard.security.CryptoException;
import javacard.security.PrivateKey;
import javacard.security.PublicKey;
import javacard.security.SecretKey;
import javax.security.auth.DestroyFailedException;
import org.bouncycastle.crypto.SecretWithEncapsulation;
import org.bouncycastle.crypto.kems.MLKEMExtractor;
import org.bouncycastle.crypto.kems.MLKEMGenerator;
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters;

/** ML-KEM operations for the Java Card Preview API. */
public abstract class MLKEMImpl extends KEMProxy {
    static final short PREVIEW_MODE_ENCAPSULATION = 1;
    static final short PREVIEW_MODE_DECAPSULATION = 2;
    static final short PREVIEW_MODE_EXPAND = 0x1000;

    private final ParameterSet set;
    private final boolean expand;
    private transient MLKEMGenerator generator;

    private MLKEMImpl(ParameterSet set, boolean expand) {
        this.set = set;
        this.expand = expand;
    }

    // Only the interfaces requested by the applet may be exposed by the factory.
    private static final class Encapsulation extends MLKEMImpl implements Encapsulator {
        Encapsulation(ParameterSet set) {
            super(set, false);
        }
    }

    private static final class Decapsulation extends MLKEMImpl implements Decapsulator {
        Decapsulation(ParameterSet set, boolean expand) {
            super(set, expand);
        }
    }

    private static final class Both extends MLKEMImpl implements Encapsulator, Decapsulator {
        Both(ParameterSet set, boolean expand) {
            super(set, expand);
        }
    }

    /** Called from the transformed KEM factory in javacardx.crypto.kem. */
    public static MLKEMImpl create(short name, short mode) {
        boolean expand = (mode & PREVIEW_MODE_EXPAND) != 0;
        for (ParameterSet set : ParameterSet.values()) {
            if (set.name != name) {
                continue;
            }
            switch (mode) {
                case PREVIEW_MODE_ENCAPSULATION:
                    return new Encapsulation(set);
                case PREVIEW_MODE_DECAPSULATION:
                case PREVIEW_MODE_DECAPSULATION | PREVIEW_MODE_EXPAND:
                    return new Decapsulation(set, expand);
                case PREVIEW_MODE_ENCAPSULATION | PREVIEW_MODE_DECAPSULATION:
                case PREVIEW_MODE_ENCAPSULATION | PREVIEW_MODE_DECAPSULATION | PREVIEW_MODE_EXPAND:
                    return new Both(set, expand);
                default:
                    throw new CryptoException(CryptoException.ILLEGAL_VALUE);
            }
        }
        throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);
    }

    public short sharedSecretSize() {
        return (short) (set.bc.getSessionKeySize() / 8);
    }

    public short cipherTextSize() {
        return (short) set.bc.getEncapsulationLength();
    }

    public short encapsulate(byte[] encKey, short keyOffset, short keyLength, byte[] cipherText,
            short cipherTextOffset, byte[] sharedSecret, short secretOffset) {
        return encapsulate(decode(encKey, keyOffset, keyLength), cipherText, cipherTextOffset,
                sharedSecret, secretOffset);
    }

    public short encapsulate(byte[] encKey, short keyOffset, short keyLength, byte[] cipherText,
            short cipherTextOffset, SecretKey sharedSecret, short from, short to) {
        return encapsulate(decode(encKey, keyOffset, keyLength), cipherText, cipherTextOffset,
                sharedSecret, from, to);
    }

    public short encapsulate(PublicKey publicKey, byte[] cipherText, short cipherTextOffset,
            byte[] sharedSecret, short secretOffset) {
        checkBuffer(sharedSecret, secretOffset, sharedSecretSize());
        if (cipherText == sharedSecret && cipherTextOffset < secretOffset + sharedSecretSize()
                && secretOffset < cipherTextOffset + cipherTextSize()) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        copySecret(generate(publicKey, cipherText, cipherTextOffset), sharedSecret, secretOffset);
        return cipherTextSize();
    }

    public short encapsulate(PublicKey publicKey, byte[] cipherText, short cipherTextOffset,
            SecretKey sharedSecret, short from, short to) {
        checkDestination(sharedSecret, from, to);
        setSecret(generate(publicKey, cipherText, cipherTextOffset), sharedSecret, from, to);
        return cipherTextSize();
    }

    public short decapsulate(PrivateKey privateKey, byte[] cipherText, short cipherTextOffset,
            byte[] sharedSecret, short secretOffset) {
        checkBuffer(sharedSecret, secretOffset, sharedSecretSize());
        copySecret(extract(privateKey, cipherText, cipherTextOffset), sharedSecret, secretOffset);
        return sharedSecretSize();
    }

    public short decapsulate(PrivateKey privateKey, byte[] cipherText, short cipherTextOffset,
            SecretKey sharedSecret, short from, short to) {
        checkDestination(sharedSecret, from, to);
        setSecret(extract(privateKey, cipherText, cipherTextOffset), sharedSecret, from, to);
        return (short) (to - from);
    }

    private void checkDestination(SecretKey key, short from, short to) {
        if (!(key instanceof SymmetricKeyImpl) || from < 0 || from >= to
                || to > sharedSecretSize() || (to - from) * 8 != key.getSize()) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
    }

    private static void copySecret(byte[] secret, byte[] buffer, short offset) {
        try {
            Util.arrayCopyNonAtomic(secret, (short) 0, buffer, offset, (short) secret.length);
        } finally {
            Util.arrayFillNonAtomic(secret, (short) 0, (short) secret.length, (byte) 0);
        }
    }

    private static void setSecret(byte[] secret, SecretKey key, short from, short to) {
        try {
            ((SymmetricKeyImpl) key).setKey(secret, from, (short) (to - from));
        } finally {
            Util.arrayFillNonAtomic(secret, (short) 0, (short) secret.length, (byte) 0);
        }
    }

    private MLKEMPublicKeyImpl decode(byte[] encKey, short offset, short length) {
        MLKEMPublicKeyImpl key = new MLKEMPublicKeyImpl(set);
        key.setEncoded(encKey, offset, length);
        return key;
    }

    private static void checkBuffer(byte[] buffer, short offset, short length) {
        if (offset < 0 || offset > buffer.length - length) {
            throw new ArrayIndexOutOfBoundsException();
        }
    }

    private byte[] generate(PublicKey publicKey, byte[] cipherText, short offset) {
        if (!(this instanceof Encapsulator)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        if (!(publicKey instanceof MLKEMPublicKeyImpl) || ((MLKEMPublicKeyImpl) publicKey).set != set) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        MLKEMPublicKeyParameters key = ((MLKEMPublicKeyImpl) publicKey).getParameters();
        checkBuffer(cipherText, offset, cipherTextSize());
        if (generator == null) {
            // SecureRandomNullProvider requires an explicit seed, also after applet restoration.
            SecureRandom random = new SecureRandomNullProvider();
            random.setSeed(SecureRandom.getSeed(32));
            generator = new MLKEMGenerator(random);
        }
        SecretWithEncapsulation result = generator.generateEncapsulated(key);
        try {
            Util.arrayCopyNonAtomic(result.getEncapsulation(), (short) 0, cipherText, offset, cipherTextSize());
            return result.getSecret();
        } finally {
            try {
                result.destroy();
            } catch (DestroyFailedException e) {
                CryptoException.throwIt(CryptoException.ILLEGAL_USE);
            }
        }
    }

    private byte[] extract(PrivateKey privateKey, byte[] cipherText, short offset) {
        if (!(this instanceof Decapsulator)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        if (!(privateKey instanceof MLKEMPrivateKeyImpl)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        MLKEMPrivateKeyImpl key = (MLKEMPrivateKeyImpl) privateKey;
        if (key.set != set || (key.isSeed() && !expand)
                || offset < 0 || offset > cipherText.length - cipherTextSize()) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        // getParameters() expands a seed without changing the private key object.
        MLKEMExtractor extractor = new MLKEMExtractor(key.getParameters());
        if (offset == 0 && cipherText.length == cipherTextSize()) {
            return extractor.extractSecret(cipherText);
        }
        byte[] input = new byte[cipherTextSize()];
        Util.arrayCopyNonAtomic(cipherText, offset, input, (short) 0, (short) input.length);
        return extractor.extractSecret(input);
    }
}
