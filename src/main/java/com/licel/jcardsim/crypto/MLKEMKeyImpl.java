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

import java.security.SecureRandom;
import javacard.framework.Util;
import javacard.security.CryptoException;
import javacard.security.Key;
import org.bouncycastle.crypto.params.MLKEMKeyGenerationParameters;
import org.bouncycastle.crypto.params.MLKEMParameters;

/** Common state for internal ML-KEM key objects. */
abstract class MLKEMKeyImpl extends KeyImpl implements EncodableKeyProxy {
    // Kept internal until the preview constants are added to the 3.0.5 API.
    static final byte TYPE_ML_KEM = 0x2C;

    public enum ParameterSet {
        ML_KEM_512 (NamedParameterSpecProxy.PREVIEW_ML_KEM_512, MLKEMParameters.ml_kem_512,   512,  800, 1632),
        ML_KEM_768 (NamedParameterSpecProxy.PREVIEW_ML_KEM_768, MLKEMParameters.ml_kem_768,   768, 1184, 2400),
        ML_KEM_1024(NamedParameterSpecProxy.PREVIEW_ML_KEM_1024, MLKEMParameters.ml_kem_1024, 1024, 1568, 3168);

        final MLKEMParameters bc;
        final short name;
        final short size;
        final short publicBytes;
        final short privateBytes;

        ParameterSet(short name, MLKEMParameters bc, int size, int publicBytes, int privateBytes) {
            this.name = name;
            this.bc = bc;
            this.size = (short) size;
            this.publicBytes = (short) publicBytes;
            this.privateBytes = (short) privateBytes;
        }

        // The transformed factory runs in javacardx.security.pqc.
        public Key createKey(boolean privateKey, boolean seed, byte memory) {
            if (!privateKey) {
                return new MLKEMPublicKeyImpl(this, memory);
            }
            MLKEMPrivateKeyImpl.Form form = seed
                    ? MLKEMPrivateKeyImpl.Form.SEED : MLKEMPrivateKeyImpl.Form.EXPANDED;
            return new MLKEMPrivateKeyImpl(this, form, memory);
        }
    }

    final ParameterSet set;
    private final short encodingLength;
    private final ByteContainer material;

    MLKEMKeyImpl(ParameterSet set, short encodingLength, byte memory) {
        this.type = TYPE_ML_KEM;
        this.size = set.size;
        this.set = set;
        this.encodingLength = encodingLength;
        this.material = new ByteContainer(memory);
    }

    @Override
    public final NamedParameterSpecProxy getParams() {
        return NamedParameterSpecProxy.getInstance(set.name);
    }

    @Override public final boolean isInitialized() { return material.isInitialized(); }
    @Override public final void clearKey() { material.clear(); }
    @Override
    public final short getEncodingLength() { return encodingLength; }

    @Override
    public final short getEncoded(byte[] out, short offset) {
        return (short) (offset + material.getBytes(out, offset));
    }

    @Override
    public final void setEncoded(byte[] in, short offset, short length) {
        if (length != encodingLength) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        if (offset < 0 || offset > in.length - length) {
            throw new ArrayIndexOutOfBoundsException();
        }
        byte[] candidate = new byte[length];
        try {
            Util.arrayCopyNonAtomic(in, offset, candidate, (short) 0, length);
            validateEncoding(candidate);
            material.setBytes(candidate);
        } catch (IllegalArgumentException e) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        } finally {
            Util.arrayFillNonAtomic(candidate, (short) 0, length, (byte) 0);
        }
    }

    abstract void validateEncoding(byte[] candidate);

    final byte[] copyEncoding() {
        if (!isInitialized()) {
            CryptoException.throwIt(CryptoException.UNINITIALIZED_KEY);
        }
        byte[] bytes = new byte[encodingLength];
        material.getBytes(bytes, (short) 0);
        return bytes;
    }

    @Override
    public final MLKEMKeyGenerationParameters getKeyGenerationParameters(SecureRandom random) {
        return new MLKEMKeyGenerationParameters(random, set.bc);
    }
}
