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
package preview;

import javacard.framework.*;
import javacard.security.*;
import javacardx.security.pqc.*;

/** Round-trip synthetic seeds only. This test applet returns the seed to the host. */
public final class SeedApplet extends Applet {
    private static final short ATTRIBUTES = (short) (KeyBuilder.ATTR_PRIVATE
            | PQCKeyFactory.ATTR_SEED | JCSystem.MEMORY_TYPE_PERSISTENT);
    private final MLKEMPrivateKey kem = (MLKEMPrivateKey)
            PQCKeyFactory.buildKey(NamedParameterSpec.ML_KEM_768, ATTRIBUTES);
    private final MLDSAPrivateKey dsa = (MLDSAPrivateKey)
            PQCKeyFactory.buildKey(NamedParameterSpec.ML_DSA_65, ATTRIBUTES);
    private final byte[] publicKey = new byte[1184];

    public static void install(byte[] data, short offset, byte length) {
        new SeedApplet().register();
    }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        byte[] buffer = apdu.getBuffer();
        EncodableKey key = buffer[ISO7816.OFFSET_P1] == 0 ? kem : dsa;
        short length = apdu.setIncomingAndReceive();
        if (length != key.getEncodingLength()) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        key.setEncoded(buffer, ISO7816.OFFSET_CDATA, length);
        if (!key.isInitialized()) ISOException.throwIt((short) 0x6F11);
        if (key == kem && kem.getPublicKey(publicKey, (short) 0) != publicKey.length) {
            ISOException.throwIt((short) 0x6F12);
        }
        Util.arrayFillNonAtomic(buffer, (short) 0, (short) (ISO7816.OFFSET_CDATA + length), (byte) 0);
        short end = key.getEncoded(buffer, (short) 0);
        key.clearKey();
        if (key.isInitialized()) ISOException.throwIt((short) 0x6F13);
        apdu.setOutgoingAndSend((short) 0, end);
    }
}
