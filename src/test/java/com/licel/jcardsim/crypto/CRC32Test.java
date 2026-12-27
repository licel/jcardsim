/*
 * Copyright 2011-present Licel LLC.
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

import javacard.security.Checksum;
import javacard.security.CryptoException;
import junit.framework.TestCase;
import org.bouncycastle.util.Arrays;
import org.bouncycastle.util.Pack;
import org.bouncycastle.util.encoders.Hex;
import java.util.zip.CRC32;

/**
 * Test for <code>CRC32</code>
 * Test data from NXP JCOP31-36 JavaCard
 */
public class CRC32Test extends TestCase {

    // etalon msg
    String MESSAGE = "C46A3D01F5494013F9DFF3C5392C64";
    // etalon crc
//    String CRC = "7C6277D0";
    String CRC = "C6A5A2E4";

    public CRC32Test(String testName) {
        super(testName);
    }

    protected void setUp() throws Exception {
        super.setUp();
    }

    protected void tearDown() throws Exception {
        super.tearDown();
    }

    /**
     * Test of of class CRC16.
     */
    public void testCrc32() {
        System.out.println("test crc32");
        Checksum crcEngine = Checksum.getInstance(Checksum.ALG_ISO3309_CRC32, false);
        byte[] crc = new byte[4];
        byte[] msg = Hex.decode(MESSAGE);
        crcEngine.doFinal(msg, (short) 0, (short) msg.length, crc, (short) 0);
        assertEquals(true, Arrays.areEqual(Hex.decode(CRC), crc));
    }

    public void testCrc32EverySplit() {
        Checksum engine = Checksum.getInstance(Checksum.ALG_ISO3309_CRC32, false);
        byte[] msg = Hex.decode(MESSAGE);
        byte[] expected = Hex.decode(CRC);
        byte[] crc = new byte[4];
        for (short split = 0; split <= msg.length; split++) {
            engine.update(msg, (short) 0, split);
            assertEquals(4, engine.doFinal(msg, split, (short) (msg.length - split), crc, (short) 0));
            assertTrue("Split at byte " + split, Arrays.areEqual(expected, crc));
        }
    }

    public void testCrc32ByteByByte() {
        Checksum engine = Checksum.getInstance(Checksum.ALG_ISO3309_CRC32, false);
        byte[] msg = Hex.decode(MESSAGE);
        byte[] crc = new byte[4];
        CRC32 reference = new CRC32();
        reference.update(msg, 0, msg.length);
        engine.init(Hex.decode("FFFFFFFF"), (short) 0, (short) 4);
        for (short i = 0; i < msg.length; i++) {
            engine.update(msg, i, (short) 1);
        }
        engine.doFinal(msg, (short) 0, (short) 0, crc, (short) 0);
        assertEquals(reference.getValue(), Pack.bigEndianToInt(crc, 0) & 0xFFFFFFFFL);
    }

    public void testCrc32EmptyUpdateAndReset() {
        Checksum engine = Checksum.getInstance(Checksum.ALG_ISO3309_CRC32, false);
        byte[] empty = new byte[0];
        byte[] crc = Hex.decode("A5000000005A");
        // A single set bit makes an extra bit reversal visible even with no input.
        engine.init(Hex.decode("0080000000"), (short) 1, (short) 4);
        engine.update(empty, (short) 0, (short) 0);
        assertEquals(4, engine.doFinal(empty, (short) 0, (short) 0, crc, (short) 1));
        assertTrue(Arrays.areEqual(Hex.decode("A5FFFFFFFE5A"), crc));
        engine.doFinal(empty, (short) 0, (short) 0, crc, (short) 1);
        assertTrue(Arrays.areEqual(Hex.decode("A5FFFFFFFF5A"), crc));
    }

    public void testCrc32InvalidInitialLength() {
        Checksum engine = Checksum.getInstance(Checksum.ALG_ISO3309_CRC32, false);
        assertEquals(Checksum.ALG_ISO3309_CRC32, engine.getAlgorithm());
        byte[] initial = new byte[5];
        for (short length = 3; length <= 5; length += 2) {
            try {
                engine.init(initial, (short) 0, length);
                fail("Accepted initial checksum length " + length);
            } catch (CryptoException e) {
                assertEquals(CryptoException.ILLEGAL_VALUE, e.getReason());
            }
        }
    }
}
