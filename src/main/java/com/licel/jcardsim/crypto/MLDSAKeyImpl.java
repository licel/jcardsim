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
import org.bouncycastle.crypto.params.MLDSAKeyGenerationParameters;
import org.bouncycastle.crypto.params.MLDSAParameters;

/** Common state and encoding operations for internal ML-DSA keys. */
abstract class MLDSAKeyImpl extends KeyImpl implements EncodableKeyProxy {
    // Kept internal until the preview constants are exposed in the Java Card API.
    static final byte TYPE_ML_DSA = 0x2D;

    public enum ParameterSet {
        ML_DSA_44(NamedParameterSpecProxy.PREVIEW_ML_DSA_44, MLDSAParameters.ml_dsa_44, 44, 1312, 2560, 2420),
        ML_DSA_65(NamedParameterSpecProxy.PREVIEW_ML_DSA_65, MLDSAParameters.ml_dsa_65, 65, 1952, 4032, 3309),
        ML_DSA_87(NamedParameterSpecProxy.PREVIEW_ML_DSA_87, MLDSAParameters.ml_dsa_87, 87, 2592, 4896, 4627);

        final MLDSAParameters bc;
        final short name;
        final short size;
        final short publicBytes;
        final short privateBytes;
        final short signatureBytes;

        ParameterSet(short name, MLDSAParameters bc, int size, int publicBytes, int privateBytes,
                     int signatureBytes) {
            this.name = name;
            this.bc = bc;
            this.size = (short) size;
            this.publicBytes = (short) publicBytes;
            this.privateBytes = (short) privateBytes;
            this.signatureBytes = (short) signatureBytes;
        }

        // The transformed factory runs in javacardx.security.pqc.
        public Key createKey(boolean privateKey, boolean seed, byte memory) {
            if (!privateKey) {
                return new MLDSAPublicKeyImpl(this, memory);
            }
            MLDSAPrivateKeyImpl.Form form = seed
                    ? MLDSAPrivateKeyImpl.Form.SEED : MLDSAPrivateKeyImpl.Form.EXPANDED;
            return new MLDSAPrivateKeyImpl(this, form, memory);
        }
    }

    final ParameterSet set;
    private final short encodingLength;
    private final ByteContainer material;

    MLDSAKeyImpl(ParameterSet set, short encodingLength, byte memory) {
        this.type = TYPE_ML_DSA;
        this.size = set.size;
        this.set = set;
        this.encodingLength = encodingLength;
        this.material = new ByteContainer(memory);
    }

    @Override
    public final NamedParameterSpecProxy getParams() {
        return NamedParameterSpecProxy.getInstance(set.name);
    }

    @Override
    public final boolean isInitialized() {
        return material.isInitialized();
    }

    @Override
    public final void clearKey() {
        material.clear();
    }

    @Override
    public final short getEncodingLength() {
        return encodingLength;
    }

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
        } catch (IllegalArgumentException ex) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        } finally {
            Util.arrayFillNonAtomic(candidate, (short) 0, length, (byte) 0);
        }
    }

    abstract void validateEncoding(byte[] candidate);

    final byte[] copyEncoding() {
        byte[] bytes = new byte[encodingLength];
        material.getBytes(bytes, (short) 0);
        return bytes;
    }

    @Override
    public final MLDSAKeyGenerationParameters getKeyGenerationParameters(SecureRandom random) {
        return new MLDSAKeyGenerationParameters(random, set.bc);
    }
}
