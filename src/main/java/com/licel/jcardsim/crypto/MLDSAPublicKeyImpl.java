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
import org.bouncycastle.crypto.CipherParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;

/** Stores the raw ML-DSA verification key pk. */
final class MLDSAPublicKeyImpl extends MLDSAKeyImpl implements MLDSAPublicKeyProxy {
    MLDSAPublicKeyImpl(ParameterSet set) {
        this(set, JCSystem.MEMORY_TYPE_PERSISTENT);
    }

    MLDSAPublicKeyImpl(ParameterSet set, byte memory) {
        super(set, set.publicBytes, memory);
    }

    @Override
    void validateEncoding(byte[] candidate) {
        new MLDSAPublicKeyParameters(set.bc, candidate);
    }

    @Override
    public MLDSAPublicKeyParameters getParameters() {
        return new MLDSAPublicKeyParameters(set.bc, copyEncoding());
    }

    @Override
    public void setParameters(CipherParameters parameters) {
        if (!(parameters instanceof MLDSAPublicKeyParameters)) {
            throw new CryptoException(CryptoException.ILLEGAL_VALUE);
        }
        MLDSAPublicKeyParameters key = (MLDSAPublicKeyParameters) parameters;
        if (key.getParameters() != set.bc) {
            throw new CryptoException(CryptoException.ILLEGAL_VALUE);
        }
        byte[] pk = key.getEncoded();
        setEncoded(pk, (short) 0, (short) pk.length);
    }
}
