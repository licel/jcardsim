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
import org.bouncycastle.crypto.digests.SHAKEDigest;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;

/** A signing key keeps its selected representation across imports and clearKey(). */
final class MLDSAPrivateKeyImpl extends MLDSAKeyImpl implements MLDSAPrivateKeyProxy {
    enum Form { SEED, EXPANDED }

    private static final short SEED_LENGTH = 32;
    private static final int TR_OFFSET = 32 + 32;
    private static final int TR_LENGTH = 64;
    private final Form form;

    MLDSAPrivateKeyImpl(ParameterSet set, Form form) {
        this(set, form, JCSystem.MEMORY_TYPE_PERSISTENT);
    }

    MLDSAPrivateKeyImpl(ParameterSet set, Form form, byte memory) {
        super(set, form == Form.SEED ? SEED_LENGTH : set.privateBytes, memory);
        if (form == null) {
            throw new NullPointerException();
        }
        this.form = form;
    }

    boolean isSeed() {
        return form == Form.SEED;
    }

    @Override
    void validateEncoding(byte[] candidate) {
        // Every 32-byte seed is valid. Defer expansion until getParameters().
        if (form == Form.SEED) {
            return;
        }
        // FIPS 204, Algorithms 6 and 24. Check tr in rho || K || tr || s1 || s2 || t0.
        MLDSAPrivateKeyParameters key = new MLDSAPrivateKeyParameters(set.bc, candidate);
        byte[] pk = key.getPublicKey();
        byte[] tr = new byte[TR_LENGTH];
        SHAKEDigest shake = new SHAKEDigest(256);
        shake.update(pk, 0, pk.length);
        shake.doFinal(tr, 0, tr.length);
        if (!org.bouncycastle.util.Arrays.constantTimeAreEqual(TR_LENGTH, candidate, TR_OFFSET, tr, 0)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
    }

    @Override
    public MLDSAPrivateKeyParameters getParameters() {
        // BC 1.84 retains the seed array. Give it an independent copy it can keep.
        if (form == Form.SEED) {
            return new MLDSAPrivateKeyParameters(set.bc, copyEncoding());
        }
        byte[] raw = copyEncoding();
        try {
            return new MLDSAPrivateKeyParameters(set.bc, raw);
        } finally {
            Util.arrayFillNonAtomic(raw, (short) 0, (short) raw.length, (byte) 0);
        }
    }

    @Override
    public void setParameters(CipherParameters parameters) {
        if (!(parameters instanceof MLDSAPrivateKeyParameters)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        MLDSAPrivateKeyParameters key = (MLDSAPrivateKeyParameters) parameters;
        if (key.getParameters() != set.bc) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        byte[] raw = form == Form.SEED ? key.getSeed() : key.getEncoded();
        // An imported expanded key can lack the original seed.
        if (raw == null) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        try {
            setEncoded(raw, (short) 0, (short) raw.length);
        } finally {
            Util.arrayFillNonAtomic(raw, (short) 0, (short) raw.length, (byte) 0);
        }
    }
}
