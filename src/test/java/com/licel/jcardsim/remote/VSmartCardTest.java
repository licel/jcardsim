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
package com.licel.jcardsim.remote;

import com.licel.jcardsim.base.Simulator;
import com.licel.jcardsim.samples.HelloWorldApplet;
import com.licel.jcardsim.utils.ByteUtil;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class VSmartCardTest {
    private static final InetAddress LOCAL = InetAddress.getLoopbackAddress();
    private static final int TIMEOUT = 15000;
    private static final String AID = "010203040506070809";

    @Rule
    public TemporaryFolder files = new TemporaryFolder();

    @Test
    public void testReloaderDisabled() throws IOException {
        Properties cfg = new Properties();
        assertNull(VSmartCard.openReloadSocket(cfg));
        cfg.setProperty(VSmartCard.RELOADER_PORT_PROPERTY, "0");
        assertNull(VSmartCard.openReloadSocket(cfg));
        cfg.setProperty(VSmartCard.RELOADER_PORT_PROPERTY, "-1");
        assertNull(VSmartCard.openReloadSocket(cfg));
    }

    @Test
    public void testReloaderBindsOnlyToLoopback() throws IOException {
        Properties cfg = new Properties();
        cfg.setProperty(VSmartCard.RELOADER_PORT_PROPERTY, Integer.toString(freePort()));
        try (ServerSocket server = VSmartCard.openReloadSocket(cfg)) {
            assertTrue(server.getInetAddress().isLoopbackAddress());
        }
    }

    @Test
    public void testRejectedReloadKeepsSelectedApplet() throws Exception {
        // Stand in for vpcd. Run the card in its own JVM to isolate properties and shutdown hooks.
        try (ServerSocket reader = new ServerSocket(0, 1, LOCAL)) {
            reader.setSoTimeout(250);
            int port = freePort();
            Properties cfg = new Properties();
            cfg.setProperty(VSmartCard.HOST_PROPERTY, LOCAL.getHostAddress());
            cfg.setProperty(VSmartCard.PORT_PROPERTY, Integer.toString(reader.getLocalPort()));
            cfg.setProperty(VSmartCard.RELOADER_PORT_PROPERTY, Integer.toString(port));
            cfg.setProperty(VSmartCard.RELOADER_DELAY_PROPERTY, "0");
            cfg.setProperty("com.licel.jcardsim.card.applet.0.AID", AID);
            cfg.setProperty("com.licel.jcardsim.card.applet.0.Class", HelloWorldApplet.class.getName());
            File first = config(cfg);
            cfg.setProperty(Simulator.ATR_SYSTEM_PROPERTY, "3B 00");
            File second = config(cfg);
            cfg.setProperty(Simulator.ATR_SYSTEM_PROPERTY, "invalid");
            File invalidAtr = config(cfg);
            cfg.setProperty(Simulator.ATR_SYSTEM_PROPERTY, "3B00");
            cfg.setProperty(VSmartCard.RELOADER_DELAY_PROPERTY, "-1");
            File invalidDelay = config(cfg);
            cfg.setProperty(VSmartCard.RELOADER_DELAY_PROPERTY, "0");
            cfg.remove(VSmartCard.PORT_PROPERTY);
            File incomplete = config(cfg);
            cfg.setProperty(VSmartCard.PORT_PROPERTY, "65536");
            File invalid = config(cfg);

            File log = files.newFile("vsmartcard.log");
            Process card = new ProcessBuilder(new File(System.getProperty("java.home"), "bin/java").getPath(),
                    "-cp", System.getProperty("java.class.path"),
                    VSmartCard.class.getName(), first.getAbsolutePath())
                    .redirectErrorStream(true).redirectOutput(log).start();
            try {
                try (Socket link = acceptCard(reader, card)) {
                    link.setSoTimeout(TIMEOUT);
                    assertEquals(AID + "9000", exchange(link, "80B800001009" + AID + "050000020F0F7F"));
                    assertEquals("9000", exchange(link, "00A4040009" + AID));
                    String hello = ByteUtil.hexString("Hello world !".getBytes("US-ASCII")) + "9000";
                    assertEquals(hello, exchange(link, "00010000"));
                    String[] rejected = {"", "\n", "GET / HTTP/1.1\r\n\r\n",
                        first + ".missing\n", incomplete + "\n", invalid + "\n", invalidAtr + "\n",
                        invalidDelay + "\n", first + "\ninvalid\n", "\n0\n", incomplete + "\n0\n"};
                    for (String request : rejected) {
                        send(port, request);
                        assertEquals(request, Simulator.DEFAULT_ATR, exchange(link, "04"));
                        // No reconnect, CREATE or SELECT between requests.
                        assertEquals(hello, exchange(link, "00010000"));
                    }
                    // An idle reloader client must time out without affecting the card.
                    try (Socket idle = new Socket(LOCAL, port)) {
                        idle.setSoTimeout(TIMEOUT);
                        assertEquals(-1, idle.getInputStream().read());
                    }
                    assertEquals(hello, exchange(link, "00010000"));
                    send(port, first + "\r\n0\r\n");
                    assertEquals(-1, link.getInputStream().read());
                }
                VSmartCardReloader.main(new String[]{LOCAL.getHostAddress(), Integer.toString(port),
                        second.getAbsolutePath()});
                try (Socket replacement = acceptCard(reader, card)) {
                    replacement.setSoTimeout(TIMEOUT);
                    assertEquals("3B00", exchange(replacement, "04"));
                    // A normal reload must also work while powered on, reusing the same port.
                    send(port, first + "\n1\n");
                    assertEquals(-1, replacement.getInputStream().read());
                }
                try (Socket restored = acceptCard(reader, card)) {
                    restored.setSoTimeout(TIMEOUT);
                    assertEquals(Simulator.DEFAULT_ATR, exchange(restored, "04"));
                }
            } catch (IOException e) {
                String status = card.isAlive() ? "still running" : "exit code " + card.exitValue();
                throw new AssertionError("VSmartCard I/O failed (" + status + "). " + e + "\n" + logTail(log), e);
            } finally {
                card.destroyForcibly();
                assertTrue(card.waitFor(TIMEOUT, TimeUnit.MILLISECONDS));
            }
        }
    }

    private Socket acceptCard(ServerSocket reader, Process card) throws IOException {
        long start = System.nanoTime();
        while (true) {
            try {
                return reader.accept();
            } catch (SocketTimeoutException e) {
                // Stop waiting as soon as the child exits, including during a reload.
                if (!card.isAlive() || TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) >= TIMEOUT) {
                    throw e;
                }
            }
        }
    }

    private String logTail(File log) throws IOException {
        try (RandomAccessFile output = new RandomAccessFile(log, "r")) {
            long size = output.length();
            byte[] tail = new byte[(int) Math.min(size, 4096)];
            output.seek(size - tail.length);
            output.readFully(tail);
            return new String(tail);
        }
    }

    private int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, LOCAL)) {
            return socket.getLocalPort();
        }
    }

    private File config(Properties cfg) throws IOException {
        File file = files.newFile();
        try (FileOutputStream output = new FileOutputStream(file)) {
            cfg.store(output, null);
        }
        return file;
    }

    private void send(int port, String request) throws IOException {
        try (Socket client = new Socket(LOCAL, port)) {
            client.setSoTimeout(TIMEOUT);
            client.getOutputStream().write(request.getBytes());
            client.shutdownOutput();
            assertEquals(-1, client.getInputStream().read());
        }
    }

    private String exchange(Socket link, String command) throws IOException {
        DataOutputStream out = new DataOutputStream(link.getOutputStream());
        byte[] data = ByteUtil.byteArray(command);
        out.writeShort(data.length);
        out.write(data);
        DataInputStream in = new DataInputStream(link.getInputStream());
        byte[] reply = new byte[in.readUnsignedShort()];
        in.readFully(reply);
        return ByteUtil.hexString(reply);
    }
}
