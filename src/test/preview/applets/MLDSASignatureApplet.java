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
import javacardx.crypto.Cipher;
import javacardx.security.pqc.*;

/** Install with the parameter set, cipher and a 32-byte test seed. */
public final class MLDSASignatureApplet extends Applet implements ExtendedLength {
    private final MLDSAPublicKey pub;
    private final MLDSAPrivateKey priv;
    private final Signature signature;

    public static void install(byte[] data, short offset, byte length) {
        if (length != 35) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        new MLDSASignatureApplet(data, offset).register();
    }

    private MLDSASignatureApplet(byte[] data, short offset) {
        short name = Util.getShort(data, offset);
        byte cipher = data[(short) (offset + 2)];
        pub = (MLDSAPublicKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PUBLIC);
        MLDSAPrivateKey seed = (MLDSAPrivateKey) PQCKeyFactory.buildKey(name,
                (short) (KeyBuilder.ATTR_PRIVATE | PQCKeyFactory.ATTR_SEED));
        seed.setEncoded(data, (short) (offset + 3), (short) 32);
        if (cipher == Signature.SIG_CIPHER_ML_DSA_EXPAND_SEED
                || cipher == Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED) {
            priv = seed;
            PQCKeyFactory.generateKeyPair(seed, pub, null);
        } else {
            priv = (MLDSAPrivateKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PRIVATE);
            PQCKeyFactory.generateKeyPair(seed, pub, priv);
            seed.clearKey();
        }
        signature = Signature.getInstance(MessageDigest.ALG_NULL, cipher, Cipher.PAD_NULL, false);
    }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        byte[] buffer = apdu.getBuffer();
        short length = apdu.setIncomingAndReceive();
        if (length != apdu.getIncomingLength()) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        short offset = apdu.getOffsetCdata();
        byte ins = buffer[ISO7816.OFFSET_INS];
        // For 0x34 and 0x36, P1-P2 gives the length of the context preceding the message.
        if (ins == 0x34 || ins == 0x36) {
            short contextLength = Util.getShort(buffer, ISO7816.OFFSET_P1);
            if (contextLength < 0 || contextLength > length) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            try {
                if (ins == 0x34) {
                    signature.init(priv, Signature.MODE_SIGN, buffer, offset, contextLength);
                } else {
                    signature.init(pub, Signature.MODE_VERIFY, buffer, offset, contextLength);
                }
            } catch (CryptoException e) {
                ISOException.throwIt((short) (0x6A00 | e.getReason()));
            }
            offset += contextLength;
            length -= contextLength;
        }
        switch (ins) {
            case 0x30:
                signature.init(priv, Signature.MODE_SIGN);
                // Fall through to the common signing operation.
            case 0x34:
                short written = signature.sign(buffer, offset, length, buffer, (short) 0);
                apdu.setOutgoingAndSend((short) 0, written);
                break;
            case 0x32:
                signature.init(pub, Signature.MODE_VERIFY);
                // Fall through to the common verification operation.
            case 0x36:
                // The command contains the input followed by the full signature.
                short sigLength = signature.getLength();
                if (length < sigLength) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
                short inputLength = (short) (length - sigLength);
                if (!signature.verify(buffer, offset, inputLength, buffer,
                        (short) (offset + inputLength), sigLength)) {
                    ISOException.throwIt(ISO7816.SW_DATA_INVALID);
                }
                break;
            default:
                ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }
}
