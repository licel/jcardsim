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

/** Cast each key through its actual Preview interface, then access the common encoding API. */
public final class FactoryApplet extends Applet {
    public static void install(byte[] data, short offset, byte length) {
        new FactoryApplet().register();
    }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        byte[] buffer = apdu.getBuffer();
        short name = Util.getShort(buffer, ISO7816.OFFSET_P1);
        if (apdu.setIncomingAndReceive() != 2) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        short attributes = Util.getShort(buffer, ISO7816.OFFSET_CDATA);
        try {
            Key key = PQCKeyFactory.buildKey(name, attributes);
            boolean priv = (attributes & KeyBuilder.ATTR_PRIVATE) != 0;
            EncodableKey encoded;
            if (name == NamedParameterSpec.ML_KEM_512 || name == NamedParameterSpec.ML_KEM_768
                    || name == NamedParameterSpec.ML_KEM_1024) {
                encoded = priv ? (MLKEMPrivateKey) key : (MLKEMPublicKey) key;
            } else {
                encoded = priv ? (MLDSAPrivateKey) key : (MLDSAPublicKey) key;
            }
            if (encoded.isInitialized()) ISOException.throwIt((short) 0x6F03);
            NamedParameterSpec spec = encoded.getParams();
            if (spec != NamedParameterSpec.getInstance(name)) ISOException.throwIt((short) 0x6F04);
            buffer[0] = key.getType();
            Util.setShort(buffer, (short) 1, key.getSize());
            Util.setShort(buffer, (short) 3, encoded.getEncodingLength());
            Util.setShort(buffer, (short) 5, spec.getName());
            apdu.setOutgoingAndSend((short) 0, (short) 7);
        } catch (CryptoException e) {
            ISOException.throwIt((short) (0x6A00 | e.getReason()));
        }
    }
}
