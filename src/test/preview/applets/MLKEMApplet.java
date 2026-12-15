/*
 * Copyright 2026-present Licel Corporation.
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
import javacardx.apdu.ExtendedLength;
import javacardx.crypto.kem.KEM;
import javacardx.security.pqc.*;

/** Test only. Install with a parameter set, KEM mode and a 64-byte test seed. */
public final class MLKEMApplet extends Applet implements ExtendedLength {
    private final MLKEMPublicKey pub;
    private final MLKEMPrivateKey seed;
    private final MLKEMPrivateKey expanded;
    private final KEM kem;

    public static void install(byte[] data, short offset, byte length) {
        if (length != 68) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        new MLKEMApplet(data, offset).register();
    }

    private MLKEMApplet(byte[] data, short offset) {
        short name = Util.getShort(data, offset);
        short mode = Util.getShort(data, (short) (offset + 2));
        pub = (MLKEMPublicKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PUBLIC);
        seed = (MLKEMPrivateKey) PQCKeyFactory.buildKey(name,
                (short) (KeyBuilder.ATTR_PRIVATE | PQCKeyFactory.ATTR_SEED));
        expanded = (MLKEMPrivateKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PRIVATE);
        seed.setEncoded(data, (short) (offset + 4), (short) 64);
        PQCKeyFactory.generateKeyPair(seed, pub, expanded);
        kem = KEM.getInstance(KEM.ALG_ML_KEM, pub.getParams(), mode);
        if ((kem instanceof KEM.Encapsulator) != ((mode & KEM.MODE_ENCAPSULATION) != 0)
                || (kem instanceof KEM.Decapsulator) != ((mode & KEM.MODE_DECAPSULATION) != 0)) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        byte[] buffer = apdu.getBuffer();
        try {
            switch (buffer[ISO7816.OFFSET_INS]) {
                case 0x40:
                    // Return the test secret after the ciphertext for comparison by the host.
                    KEM.Encapsulator enc = (KEM.Encapsulator) kem;
                    short n = enc.encapsulate(pub, buffer, (short) 0, buffer, enc.cipherTextSize());
                    apdu.setOutgoingAndSend((short) 0, (short) (n + enc.sharedSecretSize()));
                    break;
                case 0x42:
                    KEM.Decapsulator dec = (KEM.Decapsulator) kem;
                    if (apdu.setIncomingAndReceive() != dec.cipherTextSize()) {
                        ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
                    }
                    MLKEMPrivateKey key = buffer[ISO7816.OFFSET_P1] == 0 ? expanded : seed;
                    short length = dec.decapsulate(key, buffer, apdu.getOffsetCdata(), buffer, (short) 0);
                    apdu.setOutgoingAndSend((short) 0, length);
                    break;
                default:
                    ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
            }
        } catch (CryptoException e) {
            ISOException.throwIt((short) (0x6A00 | e.getReason()));
        }
    }
}
