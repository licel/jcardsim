/*
 * Copyright 2018 Joyent, Inc
 * Copyright 2020 The University of Queensland
 * Copyright 2013-present Licel LLC.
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

import com.licel.jcardsim.base.CardManager;
import com.licel.jcardsim.base.Simulator;
import static com.licel.jcardsim.base.Simulator.ATR_SYSTEM_PROPERTY;
import static com.licel.jcardsim.base.Simulator.DEFAULT_ATR;
import com.licel.jcardsim.base.SimulatorRuntime;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.InvalidParameterException;
import java.util.Enumeration;
import java.util.Properties;

/**
 * VSmartCard Card Implementation.
 * The reloader is disabled by default. Set {@code com.licel.jcardsim.vsmartcard.reloader.port}
 * to a positive port to accept reloads on loopback. Enable only on a trusted host:
 * local clients can select the replacement configuration file.
 * Both reload and power-off (flag 0) require a readable configuration file
 * specifying its own VSmartCard host and port. Power-off leaves the listener
 * available for the next reload.
 *
 * @author alex@cooperi.net
 */
public class VSmartCard {
    static final String HOST_PROPERTY = "com.licel.jcardsim.vsmartcard.host";
    static final String PORT_PROPERTY = "com.licel.jcardsim.vsmartcard.port";
    static final String RELOADER_PORT_PROPERTY = "com.licel.jcardsim.vsmartcard.reloader.port";
    static final String RELOADER_PORT_DEFAULT = "0";
    static final String RELOADER_DELAY_PROPERTY = "com.licel.jcardsim.vsmartcard.reloader.delay";
    static final String RELOADER_DELAY_DEFAULT = "1000"; //milisec
    
    Simulator sim;
    ReloadThread reloader;
    
    public VSmartCard(String host, int port) throws IOException {
        VSmartCardTCPProtocol driverProtocol = new VSmartCardTCPProtocol();
        driverProtocol.connect(host, port);
        startThread(driverProtocol);
    }

    static public void main(String args[]) throws Exception {
        if (args.length !=1) {
            System.out.println("Usage: java com.licel.jcardsim.remote.VSmartCard <jcardsim.cfg>");
            System.exit(-1);
        }
        Properties cfg;
        try {
            cfg = loadConfig(new File(args[0]));
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Unable to load configuration " + args[0] + " due to: " + e.getMessage());
            System.exit(-1);
            return;
        }
        start(cfg);
    }

    private static Properties loadConfig(File file) throws IOException {
        Properties cfg = new Properties();
        try (FileInputStream fis = new FileInputStream(file)) {
            cfg.load(fis);
        }
        return cfg;
    }

    private static void start(Properties cfg) throws IOException {
        System.setProperty(ATR_SYSTEM_PROPERTY, cfg.getProperty(ATR_SYSTEM_PROPERTY, DEFAULT_ATR));
        System.setProperty(RELOADER_PORT_PROPERTY, cfg.getProperty(RELOADER_PORT_PROPERTY, RELOADER_PORT_DEFAULT));
        System.setProperty(RELOADER_DELAY_PROPERTY, cfg.getProperty(RELOADER_DELAY_PROPERTY, RELOADER_DELAY_DEFAULT));
        
        final Enumeration<?> keys = cfg.propertyNames();
        while (keys.hasMoreElements()) {
            String propertyName = (String) keys.nextElement();
            System.setProperty(propertyName, cfg.getProperty(propertyName));
        }
        
        String host = System.getProperty(HOST_PROPERTY);
        if (host == null) {
            throw new InvalidParameterException("Missing value for property: " + HOST_PROPERTY);
        }

        String port = System.getProperty(PORT_PROPERTY);
        if (port == null) {
            throw new InvalidParameterException("Missing value for property: " + PORT_PROPERTY);
        }

        new VSmartCard(host, Integer.parseInt(port));
    }

    private void startThread(VSmartCardTCPProtocol driverProtocol) throws IOException {
        System.out.println("Trying to load an instance of com.licel.globalplatform.GpSimulatorRuntime");
        SimulatorRuntime simRuntime;
        try {
            simRuntime = (SimulatorRuntime)Class.forName("com.licel.globalplatform.GpSimulatorRuntime").newInstance();
            System.out.println("Succesfully loaded the instance!");
        } catch (Throwable ex) {
            ex.printStackTrace(System.err);
            System.out.println("Failed to load the instance! Will use the default SimulatorRuntime");
            simRuntime = new SimulatorRuntime();
        }
        sim = new Simulator(simRuntime);
        
        final IOThread ioThread = new IOThread(sim, driverProtocol);
        ShutDownHook hook = new ShutDownHook(ioThread);
        Runtime.getRuntime().addShutdownHook(hook);
        try {
            ServerSocket server = openReloadSocket(System.getProperties());
            if (server != null) {
                reloader = new ReloadThread(hook, server);
                reloader.start();
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Unable to start VSmartCard reloader: " + e.getMessage());
        }
        ioThread.start();
    }

    static ServerSocket openReloadSocket(Properties cfg) throws IOException {
        int port = Integer.parseInt(cfg.getProperty(RELOADER_PORT_PROPERTY, RELOADER_PORT_DEFAULT));
        if (port <= 0) {
            return null;
        }
        return new ServerSocket(port, 0, InetAddress.getLoopbackAddress());
    }

    static class ShutDownHook extends Thread {
        IOThread ioThread;

        public ShutDownHook(IOThread ioThread) {
            this.ioThread = ioThread;
        }

        public void run() {
            ioThread.isRunning = false;
            System.out.println("Shutdown connections");
            ioThread.driverProtocol.disconnect();
        }
    }

    static class ReloadThread extends Thread {
        private static final int READ_TIMEOUT_MS = 2000;
        private static final int MAX_LINE_LENGTH = 4096;
        private final ShutDownHook hook;
        private final ServerSocket server;

        ReloadThread(ShutDownHook hook, ServerSocket server) {
            this.hook = hook;
            this.server = server;
        }

        // Bound input even when a client never finishes a line.
        private static String readLine(BufferedReader reader) throws IOException {
            StringBuilder line = new StringBuilder();
            int ch;
            while ((ch = reader.read()) != -1 && ch != '\n') {
                if (line.length() >= MAX_LINE_LENGTH) {
                    throw new IOException("Reload line too long");
                }
                line.append((char) ch);
            }
            if (ch == -1 && line.length() == 0) {
                return null;
            }
            if (line.length() > 0 && line.charAt(line.length() - 1) == '\r') {
                line.setLength(line.length() - 1);
            }
            return line.toString();
        }

        private static Properties readConfig(String path) throws IOException {
            if (path == null || path.trim().isEmpty()) {
                throw new IOException("Missing configuration path");
            }
            File file = new File(path);
            if (!file.isFile() || !file.canRead()) {
                throw new IOException("Unreadable configuration file");
            }

            // Validate the replacement without inheriting the running card's properties.
            Properties cfg = loadConfig(file);
            int port = Integer.parseInt(cfg.getProperty(PORT_PROPERTY));
            int reloadPort = Integer.parseInt(cfg.getProperty(RELOADER_PORT_PROPERTY, RELOADER_PORT_DEFAULT));
            int delay = Integer.parseInt(cfg.getProperty(RELOADER_DELAY_PROPERTY, RELOADER_DELAY_DEFAULT));
            String atr = cfg.getProperty(ATR_SYSTEM_PROPERTY, DEFAULT_ATR).replaceAll("[ \t\r\n]", "");
            if (cfg.getProperty(HOST_PROPERTY, "").trim().isEmpty() || port < 1 || port > 65535
                    || reloadPort > 65535 || delay < 0 || cfg.containsKey("")
                    || atr.length() % 2 != 0 || !atr.matches("[a-fA-F0-9]+")) {
                throw new IOException("Invalid VSmartCard configuration");
            }
            return cfg;
        }

        @Override
        public void run() {
            try {
                Properties cfg;
                // Keep listening across rejected requests and explicit power-off commands.
                try (ServerSocket listener = server) {
                    int delay = Integer.parseInt(System.getProperty(RELOADER_DELAY_PROPERTY, RELOADER_DELAY_DEFAULT));
                    if (delay < 0) {
                        throw new IOException("Invalid reloader delay");
                    }
                    while (true) {
                        String flag;
                        Socket client = listener.accept();
                        try (Socket socket = client) {
                            socket.setSoTimeout(READ_TIMEOUT_MS);
                            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                            String path = readLine(reader);
                            flag = readLine(reader);
                            if (flag != null && !"0".equals(flag) && !"1".equals(flag)) {
                                continue;
                            }
                            cfg = readConfig(path);
                        } catch (IOException | IllegalArgumentException | SecurityException e) {
                            // Bad input or a timeout affects only the requesting client.
                            continue;
                        }

                        // A previous power-off may already have removed this card.
                        if (Runtime.getRuntime().removeShutdownHook(hook)) {
                            hook.run();
                            Thread.sleep(delay);
                        }
                        if (!"0".equals(flag)) {
                            break;
                        }
                    }
                }
                // Release the listener before the replacement binds the same port.
                VSmartCard.start(cfg);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | IllegalArgumentException e) {
                System.err.println("VSmartCard reload failed: " + e.getMessage());
            }
        }
    }

    static class IOThread extends Thread {
        VSmartCardTCPProtocol driverProtocol;
        Simulator sim;
        volatile boolean isRunning;

        public IOThread(Simulator sim, VSmartCardTCPProtocol driverProtocol) {
            this.sim = sim;
            this.driverProtocol = driverProtocol;
            isRunning = true;
        }

        @Override
        public void run() {
            while (isRunning) {
                try {
                    int cmd = driverProtocol.readCommand();
                    switch (cmd) {
                        case VSmartCardTCPProtocol.POWER_ON:
                        case VSmartCardTCPProtocol.RESET:
                            sim.reset();
                            break;
                        case VSmartCardTCPProtocol.GET_ATR:
                            driverProtocol.writeData(sim.getATR());
                            break;
                        case VSmartCardTCPProtocol.APDU:
                            final byte[] apdu = driverProtocol.readData();
                            final byte[] reply = CardManager.dispatchApdu(sim, apdu);
                            driverProtocol.writeData(reply);
                            break;
                    }
                } catch (Exception e) {
                    e.printStackTrace(System.err);
                } catch (Throwable e) {
                    e.printStackTrace(System.err);
                    throw e;
                }
            }
        }
    }

}
