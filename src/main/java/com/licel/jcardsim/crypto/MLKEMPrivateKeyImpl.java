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
import javacard.framework.Util;
import javacard.security.CryptoException;
import org.bouncycastle.crypto.CipherParameters;
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters;

/** The primary representation is fixed for the key object's lifetime. */
final class MLKEMPrivateKeyImpl extends MLKEMKeyImpl implements MLKEMPrivateKeyProxy {
    enum Form { SEED, EXPANDED }

    private final Form form;

    MLKEMPrivateKeyImpl(ParameterSet set, Form form) {
        this(set, form, JCSystem.MEMORY_TYPE_PERSISTENT);
    }

    MLKEMPrivateKeyImpl(ParameterSet set, Form form, byte memory) {
        super(set, form == Form.SEED ? (short) 64 : set.privateBytes, memory);
        if (form == null) {
            throw new NullPointerException();
        }
        this.form = form;
    }

    boolean isSeed() {
        return form == Form.SEED;
    }

    @Override void validateEncoding(byte[] candidate) {
        // Every 64-byte d || z is a valid seed. Defer expansion until use.
        if (form == Form.EXPANDED) new MLKEMPrivateKeyParameters(set.bc, candidate);
    }

    @Override public MLKEMPrivateKeyParameters getParameters() {
        byte[] raw = copyEncoding();
        try {
            return new MLKEMPrivateKeyParameters(set.bc, raw);
        } finally {
            Util.arrayFillNonAtomic(raw, (short) 0, (short) raw.length, (byte) 0);
        }
    }

    @Override public void setParameters(CipherParameters parameters) {
        if (!(parameters instanceof MLKEMPrivateKeyParameters)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        MLKEMPrivateKeyParameters key = (MLKEMPrivateKeyParameters) parameters;
        if (key.getParameters() != set.bc) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        byte[] raw = form == Form.SEED ? key.getSeed() : key.getEncoded();
        // An imported expanded key does not necessarily carry its original seed.
        if (raw == null) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        try {
            setEncoded(raw, (short) 0, (short) raw.length);
        } finally {
            Util.arrayFillNonAtomic(raw, (short) 0, (short) raw.length, (byte) 0);
        }
    }

    @Override
    public short getPublicKey(byte[] out, short offset) {
        byte[] ek = getParameters().getPublicKey();
        return Util.arrayCopyNonAtomic(ek, (short) 0, out, offset, (short) ek.length);
    }
}
