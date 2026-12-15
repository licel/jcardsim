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
package com.licel.jcardsim.crypto;

import com.licel.jcardsim.base.Simulator;
import com.licel.jcardsim.samples.HelloWorldApplet;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.AID;
import javacard.framework.JCSystem;
import javacard.security.CryptoException;
import junit.framework.TestCase;

import java.math.BigInteger;

public class ByteContainerTest extends TestCase {
    public ByteContainerTest(String name) {
        super(name);
    }

    public void testPositiveIntegerWithLeadingZero() {
        BigInteger expected = new BigInteger("4720643197658441292834747278018339");
        assertTrue(expected.toByteArray()[0] == 0);
        checkRoundTrip(expected);
    }

    public void testPositiveIntegerWithoutLeadingZero() {
        BigInteger expected = new BigInteger("5192296858534827689835882578830703");
        assertTrue(expected.toByteArray()[0] != 0);
        checkRoundTrip(expected);
    }

    public void testZero() {
        BigInteger expected = new BigInteger("0");
        assertTrue(expected.toByteArray()[0] == 0);
        checkRoundTrip(expected);
    }

    public void testNegativeNumber() {
        BigInteger expected = new BigInteger("-123");

        try {
            new ByteContainer().setBigInteger(expected);
            fail("No exception");
        }
        catch (IllegalArgumentException ignore) {
        }

        try {
            new ByteContainer(expected);
            fail("No exception");
        }
        catch (IllegalArgumentException ignore) {
        }
    }

    public void testClearOnReset() {
        Simulator simulator = new Simulator();
        ByteContainer persistent = new ByteContainer(JCSystem.MEMORY_TYPE_PERSISTENT);
        ByteContainer reset = new ByteContainer(JCSystem.MEMORY_TYPE_TRANSIENT_RESET);
        ByteContainer deselect = new ByteContainer(JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT);
        persistent.setBigInteger(BigInteger.ONE);
        reset.setBigInteger(BigInteger.ONE);
        deselect.setBigInteger(BigInteger.ONE);

        simulator.reset();

        assertEquals(BigInteger.ONE, persistent.getBigInteger());
        checkCleared(reset);
        checkCleared(deselect);
    }

    public void testClearOnDeselect() {
        Simulator simulator = new Simulator();
        AID aid = AIDUtil.create("0102030405");
        simulator.installApplet(aid, HelloWorldApplet.class);
        assertTrue(simulator.selectApplet(aid));
        ByteContainer persistent = new ByteContainer(JCSystem.MEMORY_TYPE_PERSISTENT);
        ByteContainer reset = new ByteContainer(JCSystem.MEMORY_TYPE_TRANSIENT_RESET);
        ByteContainer deselect = new ByteContainer(JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT);
        persistent.setBigInteger(BigInteger.ONE);
        reset.setBigInteger(BigInteger.ONE);
        deselect.setBigInteger(BigInteger.ONE);

        // Reselecting the applet triggers deselection first.
        assertTrue(simulator.selectApplet(aid));

        assertEquals(BigInteger.ONE, persistent.getBigInteger());
        assertEquals(BigInteger.ONE, reset.getBigInteger());
        checkCleared(deselect);
    }

    public void testClearAndReloadZeroBytes() {
        ByteContainer container = new ByteContainer(JCSystem.MEMORY_TYPE_TRANSIENT_RESET);
        checkCleared(container);
        container.setBytes(new byte[32]);
        assertTrue(container.isInitialized());
        container.clear();
        checkCleared(container);
        container.setBytes(new byte[64]);
        assertTrue(container.isInitialized());
        assertEquals(64, container.getBytes(JCSystem.CLEAR_ON_RESET).length);
        assertEquals(BigInteger.ZERO, container.getBigInteger());
    }

    private void checkCleared(ByteContainer container) {
        assertFalse(container.isInitialized());
        try {
            container.getBigInteger();
            fail("Read integer from cleared container");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
        try {
            container.getBytes(JCSystem.CLEAR_ON_RESET);
            fail("Read bytes from cleared container");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
        try {
            container.getBytes(new byte[64], (short) 0);
            fail("Copied bytes from cleared container");
        } catch (CryptoException e) {
            assertEquals(CryptoException.UNINITIALIZED_KEY, e.getReason());
        }
    }

    private void checkRoundTrip(BigInteger expected) {
        ByteContainer byteContainer = new ByteContainer();
        byteContainer.setBigInteger(expected);
        assertEquals(expected, byteContainer.getBigInteger());

        assertEquals(expected, new ByteContainer(expected).getBigInteger());
    }
}
