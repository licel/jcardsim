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

/**
 * Demonstrate ML-DSA context separation with a test key.
 * INS 50 signs a four-byte order number and a four-byte amount. INS 52 verifies the same
 * bytes followed by the signature. P1 selects payment (00) or refund (01).
 * This test applet accepts both operations without checking authorisation.
 */
public final class PaymentContextApplet extends Applet implements ExtendedLength {
    private static final byte SIGN = 0x50;
    private static final byte VERIFY = 0x52;
    private static final short ORDER_LENGTH = 8;
    private final byte[] payment = {'P', 'A', 'Y'};
    private final byte[] refund = {'R', 'E', 'F', 'U', 'N', 'D'};
    private final MLDSAPublicKey publicKey;
    private final MLDSAPrivateKey seed;
    private final Signature signature;

    public static void install(byte[] data, short offset, byte length) {
        new PaymentContextApplet().register();
    }

    private PaymentContextApplet() {
        publicKey = (MLDSAPublicKey) PQCKeyFactory.buildKey(
                NamedParameterSpec.ML_DSA_65, KeyBuilder.ATTR_PUBLIC);
        seed = (MLDSAPrivateKey) PQCKeyFactory.buildKey(NamedParameterSpec.ML_DSA_65,
                (short) (KeyBuilder.ATTR_PRIVATE | PQCKeyFactory.ATTR_SEED));
        PQCKeyFactory.generateKeyPair(publicKey, seed);
        signature = Signature.getInstance(MessageDigest.ALG_NULL,
                Signature.SIG_CIPHER_ML_DSA_EXPAND_SEED, Cipher.PAD_NULL, false);
    }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        byte[] buffer = apdu.getBuffer();
        if (buffer[ISO7816.OFFSET_CLA] != (byte) 0x80) ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        byte ins = buffer[ISO7816.OFFSET_INS];
        if (ins != SIGN && ins != VERIFY) ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        byte p1 = buffer[ISO7816.OFFSET_P1];
        if ((p1 != 0 && p1 != 1) || buffer[ISO7816.OFFSET_P2] != 0) {
            ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
        byte[] context = p1 == 0 ? payment : refund;
        short length = apdu.setIncomingAndReceive();
        if (length != apdu.getIncomingLength()) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        short offset = apdu.getOffsetCdata();
        if (ins == SIGN) {
            if (length != ORDER_LENGTH) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            signature.init(seed, Signature.MODE_SIGN, context, (short) 0, (short) context.length);
            short written = signature.sign(buffer, offset, ORDER_LENGTH, buffer, (short) 0);
            apdu.setOutgoingAndSend((short) 0, written);
        } else {
            signature.init(publicKey, Signature.MODE_VERIFY, context, (short) 0, (short) context.length);
            short size = signature.getLength();
            if (length != ORDER_LENGTH + size) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            if (!signature.verify(buffer, offset, ORDER_LENGTH, buffer, (short) (offset + ORDER_LENGTH), size)) {
                ISOException.throwIt(ISO7816.SW_DATA_INVALID);
            }
        }
    }
}
