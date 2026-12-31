/*
 *  Copyright (C) 2010-2026 JPEXS
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */
package com.jpexs.decompiler.flash.gui.debugger;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class DebuggerRequestIdTest {

    @DataProvider(name = "replyOrders")
    public Object[][] replyOrders() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "replyOrders")
    public void identifiesResponsesInEitherOrder(boolean reverse) throws Exception {
        BlockingQueue<DebugLoaderDataModified> replies = new LinkedBlockingQueue<>();
        byte[] requested = new byte[]{10, 20};
        DebugAdapter listener = new DebugAdapter() {
            @Override
            public boolean isModifyBytesSupported() {
                return true;
            }

            @Override
            public void onLoaderModifyBytes(String client, byte[] input, String url, DebugLoaderDataModified reply) {
                replies.add(reply);
            }

            @Override
            public byte[] onRequestBytes(String client) {
                return requested;
            }
        };
        try (Connection connection = new Connection(listener, 4)) {
            int swfId = 0x89abcdef;
            int pngId = 1;
            byte[] swf = new byte[]{'F', 'W', 'S'};
            byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G'};
            connection.modify(swfId, swf);
            connection.modify(pngId, png);
            connection.output.writeByte(Debugger.MSG_REQUEST_BYTEARRAY);
            connection.output.writeInt(7);
            connection.output.flush();
            // This third request completes while both loader replies are pending.
            connection.assertResponse(7, requested);
            DebugLoaderDataModified swfReply = replies.poll(5, TimeUnit.SECONDS);
            DebugLoaderDataModified pngReply = replies.poll(5, TimeUnit.SECONDS);
            assertNotNull(swfReply);
            assertNotNull(pngReply);
            byte[] modifiedSwf = new byte[]{'C', 'W', 'S', 42};
            if (reverse) {
                pngReply.dataModified(null);
                swfReply.dataModified(modifiedSwf);
                connection.assertResponse(pngId, png);
                connection.assertResponse(swfId, modifiedSwf);
            } else {
                swfReply.dataModified(modifiedSwf);
                pngReply.dataModified(null);
                connection.assertResponse(swfId, modifiedSwf);
                connection.assertResponse(pngId, png);
            }
        }
    }

    @DataProvider(name = "versions")
    public Object[][] versions() {
        return new Object[][]{{3}, {4}};
    }

    @Test(dataProvider = "versions")
    public void handlesFallbackAndEmptyResponsesIncludingLegacyClients(int minor) throws Exception {
        try (Connection connection = new Connection(new DebugAdapter(), minor)) {
            byte[] original = new byte[]{1, 2, 3};
            connection.modify(123, original);
            connection.assertResponse(123, original);
            connection.output.writeByte(Debugger.MSG_REQUEST_BYTEARRAY);
            if (minor >= 4) {
                connection.output.writeInt(456);
            }
            connection.output.flush();
            connection.assertResponse(456, new byte[0]);
        }
    }

    @Test
    public void keepsConcurrentResponseFramesTogether() throws Exception {
        BlockingQueue<DebugLoaderDataModified> replies = new LinkedBlockingQueue<>();
        DebugAdapter listener = new DebugAdapter() {
            @Override
            public boolean isModifyBytesSupported() {
                return true;
            }

            @Override
            public void onLoaderModifyBytes(String client, byte[] input, String url, DebugLoaderDataModified reply) {
                replies.add(reply);
            }
        };
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try (Connection connection = new Connection(listener, 4)) {
            byte[] first = new byte[128 * 1024];
            byte[] second = new byte[128 * 1024];
            Arrays.fill(first, (byte) 17);
            Arrays.fill(second, (byte) 93);
            for (int i = 0; i < 8; i++) {
                connection.modify(1, new byte[0]);
                connection.modify(2, new byte[0]);
                DebugLoaderDataModified firstReply = replies.poll(5, TimeUnit.SECONDS);
                DebugLoaderDataModified secondReply = replies.poll(5, TimeUnit.SECONDS);
                assertNotNull(firstReply);
                assertNotNull(secondReply);
                CountDownLatch start = new CountDownLatch(1);
                Future<?> a = workers.submit(() -> replyAfter(start, firstReply, first));
                Future<?> b = workers.submit(() -> replyAfter(start, secondReply, second));
                start.countDown();
                int firstId = connection.input.readInt();
                assertTrue(firstId == 1 || firstId == 2);
                connection.assertPayload(firstId == 1 ? first : second);
                connection.assertResponse(firstId == 1 ? 2 : 1, firstId == 1 ? second : first);
                a.get(5, TimeUnit.SECONDS);
                b.get(5, TimeUnit.SECONDS);
            }
        } finally {
            workers.shutdownNow();
        }
    }

    private static void replyAfter(CountDownLatch start, DebugLoaderDataModified reply, byte[] bytes) {
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("Reply workers did not start");
            }
            reply.dataModified(bytes);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        }
    }

    private static class Connection implements AutoCloseable {

        private final Debugger debugger = new Debugger(0);
        private final DebugAdapter listener;
        private final Socket client;
        private final Socket server;
        private final Thread handler;
        private final DataInputStream input;
        private final DataOutputStream output;
        private final boolean requestIds;

        Connection(DebugAdapter listener, int minor) throws Exception {
            this.listener = listener;
            requestIds = minor >= 4;
            // Exercise the real protocol handler without racing server startup
            // or reserving a fixed port. No changes to its visibility are needed.
            try (ServerSocket acceptor = new ServerSocket(0)) {
                client = new Socket("localhost", acceptor.getLocalPort());
                server = acceptor.accept();
            }
            client.setSoTimeout(5000);
            Constructor<?> constructor = Class.forName(Debugger.class.getName() + "$DebugHandler")
                    .getDeclaredConstructor(int.class, Socket.class);
            constructor.setAccessible(true);
            handler = (Thread) constructor.newInstance(0, server);
            debugger.addMessageListener(listener);
            handler.start();
            input = new DataInputStream(client.getInputStream());
            output = new DataOutputStream(client.getOutputStream());
            output.write(("debug.version.major=1;debug.version.minor=" + minor).getBytes(StandardCharsets.UTF_8));
            output.writeByte(0);
            output.writeShort(0);
            output.flush();
        }

        void modify(int requestId, byte[] bytes) throws IOException {
            output.writeByte(Debugger.MSG_LOADER_MODIFY_BYTES);
            if (requestIds) {
                output.writeInt(requestId);
            }
            output.writeShort(0);
            output.writeInt(bytes.length);
            output.write(bytes);
            output.flush();
        }

        void assertResponse(int requestId, byte[] expected) throws IOException {
            if (requestIds) {
                assertEquals(input.readInt(), requestId);
            }
            assertPayload(expected);
        }

        void assertPayload(byte[] expected) throws IOException {
            assertEquals(input.readInt(), expected.length);
            byte[] actual = new byte[expected.length];
            input.readFully(actual);
            assertEquals(actual, expected);
        }

        @Override
        public void close() throws Exception {
            try {
                client.close();
                server.close();
                handler.join(5000);
                assertFalse(handler.isAlive(), "Debugger socket handler did not finish");
            } finally {
                debugger.removeMessageListener(listener);
            }
        }
    }
}
