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
import javacard.security.KeyAgreement;
import javacard.security.NamedParameterSpec;
import org.junit.Test;
import static org.junit.Assert.*;

public class KeyAgreementPreviewTest {
    @Test
    public void testInitWithParameters() {
        KeyAgreement agreement = KeyAgreement.getInstance(KeyAgreement.ALG_EC_SVDP_DH, false);
        try {
            agreement.init(null, NamedParameterSpec.getInstance(NamedParameterSpec.ML_KEM_768));
            fail("Expected unsupported explicit parameters");
        } catch (CryptoException ex) {
            assertEquals(CryptoException.ILLEGAL_USE, ex.getReason());
        }
    }
}
