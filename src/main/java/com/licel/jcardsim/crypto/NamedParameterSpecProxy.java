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

import javacard.security.CryptoException;

/** The six named parameter sets supported by the PQC key factory. */
public final class NamedParameterSpecProxy implements AlgorithmParameterSpecProxy {
    static final short PREVIEW_ML_KEM_512 = 0x0501;
    static final short PREVIEW_ML_KEM_768 = 0x0502;
    static final short PREVIEW_ML_KEM_1024 = 0x0503;
    static final short PREVIEW_ML_DSA_44 = 0x0701;
    static final short PREVIEW_ML_DSA_65 = 0x0702;
    static final short PREVIEW_ML_DSA_87 = 0x0703;

    private final short name;
    private static final NamedParameterSpecProxy[] PARAMETERS = {
        new NamedParameterSpecProxy(PREVIEW_ML_KEM_512),
        new NamedParameterSpecProxy(PREVIEW_ML_KEM_768),
        new NamedParameterSpecProxy(PREVIEW_ML_KEM_1024),
        new NamedParameterSpecProxy(PREVIEW_ML_DSA_44),
        new NamedParameterSpecProxy(PREVIEW_ML_DSA_65),
        new NamedParameterSpecProxy(PREVIEW_ML_DSA_87)
    };

    private NamedParameterSpecProxy(short name) {
        this.name = name;
    }

    public static final NamedParameterSpecProxy getInstance(short name) throws CryptoException {
        for (NamedParameterSpecProxy params : PARAMETERS) {
            if (params.name == name) {
                return params;
            }
        }
        throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);
    }

    public final short getName() {
        return name;
    }
}
