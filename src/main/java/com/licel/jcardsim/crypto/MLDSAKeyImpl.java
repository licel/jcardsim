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
import java.util.Arrays;
import javacard.security.CryptoException;
import org.bouncycastle.crypto.params.MLDSAKeyGenerationParameters;
import org.bouncycastle.crypto.params.MLDSAParameters;

/** Common state and encoding operations for internal, persistent ML-DSA keys. */
abstract class MLDSAKeyImpl extends KeyImpl {
    // Kept internal until the preview constants are exposed in the Java Card API.
    static final byte TYPE_ML_DSA = 0x2D;

    enum ParameterSet {
        ML_DSA_44(MLDSAParameters.ml_dsa_44, 44, 1312, 2560),
        ML_DSA_65(MLDSAParameters.ml_dsa_65, 65, 1952, 4032),
        ML_DSA_87(MLDSAParameters.ml_dsa_87, 87, 2592, 4896);

        final MLDSAParameters bc;
        final short size;
        final short publicBytes;
        final short privateBytes;

        ParameterSet(MLDSAParameters bc, int size, int publicBytes, int privateBytes) {
            this.bc = bc;
            this.size = (short) size;
            this.publicBytes = (short) publicBytes;
            this.privateBytes = (short) privateBytes;
        }
    }

    final ParameterSet set;
    private final short encodingLength;
    private final ByteContainer material = new ByteContainer();

    MLDSAKeyImpl(ParameterSet set, short encodingLength) {
        this.type = TYPE_ML_DSA;
        this.size = set.size;
        this.set = set;
        this.encodingLength = encodingLength;
    }

    @Override
    public final boolean isInitialized() {
        return material.isInitialized();
    }

    @Override
    public final void clearKey() {
        material.clear();
    }

    public final short getEncodingLength() {
        return encodingLength;
    }

    public final short getEncoded(byte[] out, short offset) {
        // ByteContainer returns a count. EncodableKey returns the next offset.
        return (short) (offset + material.getBytes(out, offset));
    }

    public final void setEncoded(byte[] in, short offset, short length) {
        if (length != encodingLength) {
            throw new CryptoException(CryptoException.ILLEGAL_VALUE);
        }
        // copyOfRange would silently pad a truncated input with zeroes.
        if (offset < 0 || offset > in.length - length) {
            throw new ArrayIndexOutOfBoundsException();
        }
        byte[] candidate = Arrays.copyOfRange(in, offset, offset + length);
        try {
            validateEncoding(candidate);
            material.setBytes(candidate);
        } catch (IllegalArgumentException ex) {
            throw new CryptoException(CryptoException.ILLEGAL_VALUE);
        } finally {
            Arrays.fill(candidate, (byte) 0);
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
