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
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters;

/** Stores the raw FIPS 203 encapsulation key ek. */
final class MLKEMPublicKeyImpl extends MLKEMKeyImpl implements MLKEMPublicKeyProxy {
    MLKEMPublicKeyImpl(ParameterSet set) {
        this(set, JCSystem.MEMORY_TYPE_PERSISTENT);
    }

    MLKEMPublicKeyImpl(ParameterSet set, byte memory) {
        super(set, set.publicBytes, memory);
    }

    @Override void validateEncoding(byte[] candidate) {
        new MLKEMPublicKeyParameters(set.bc, candidate);
    }

    @Override public MLKEMPublicKeyParameters getParameters() {
        return new MLKEMPublicKeyParameters(set.bc, copyEncoding());
    }

    @Override public void setParameters(CipherParameters parameters) {
        if (!(parameters instanceof MLKEMPublicKeyParameters))
            throw new CryptoException(CryptoException.ILLEGAL_VALUE);
        MLKEMPublicKeyParameters key = (MLKEMPublicKeyParameters) parameters;
        if (key.getParameters() != set.bc)
            throw new CryptoException(CryptoException.ILLEGAL_VALUE);
        byte[] ek = key.getEncoded();
        setEncoded(ek, (short) 0, (short) ek.length);
    }
}
