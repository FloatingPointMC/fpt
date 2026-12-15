package io.github.floatingpointmc.fpt.server;

import io.github.floatingpointmc.fpt.codec.MessageCoder;
import io.github.floatingpointmc.fpt.codec.VarInt;
import io.github.floatingpointmc.fpt.protocol.HandshakeCodec;
import io.github.floatingpointmc.fpt.protocol.Protocol;
import io.github.floatingpointmc.fpt.protocol.message.Message;
import io.github.floatingpointmc.fpt.transport.Connection;
import io.github.floatingpointmc.fpt.transport.netty.websocket.WebSocketTransport;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class WireTest {
    private final Protocol protocol = Protocol.create().registerC2S(LoopbackTest.ChatMessage.class);
    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
    private final FPTServerFactory factory = FPTServerFactory.create("127.0.0.1", 0, protocol).handler(new ServerHandler() {
        public void onConnectionActive(FPTServer server, Connection connection) { events.add("active"); }
        public void onConnectionInactive(FPTServer server, Connection connection) { events.add("inactive"); }
        public void onMessage(FPTServer server, Connection connection, Message message) {
            events.add(((LoopbackTest.ChatMessage) message).text);
        }
    });

    private byte[] handshake() throws Exception {
        ByteBuffer packet = ByteBuffer.allocate(128);
        packet.position(1);
        HandshakeCodec.encode(packet, HandshakeCodec.fromProtocol(protocol));
        int length = packet.position();
        packet.rewind();
        VarInt.writeVarInt(packet, length - 1);
        return Arrays.copyOf(packet.array(), length);
    }

    @Test
    void tcpSplitAndCoalescedPacketsAndReset() throws Exception {
        FPTServer server = factory.run();
        try (Socket socket = new Socket("127.0.0.1", server.getPort())) {
            socket.setSoTimeout(3000);
            OutputStream output = socket.getOutputStream();
            output.write(handshake());
            byte[] response = new byte[handshake().length];
            new DataInputStream(socket.getInputStream()).readFully(response);
            assertArrayEquals(handshake(), response);
            assertEquals("active", events.poll(3, TimeUnit.SECONDS));
            LoopbackTest.ChatMessage message = new LoopbackTest.ChatMessage();
            message.text = new String(new char[128]).replace('\0', 'a');
            byte[] packet = MessageCoder.encode(protocol, message);
            output.write(packet, 0, 1);
            assertNull(events.poll(100, TimeUnit.MILLISECONDS));
            ByteArrayOutputStream combined = new ByteArrayOutputStream();
            combined.write(packet, 1, packet.length - 1);
            combined.write(packet);
            output.write(combined.toByteArray());
            assertEquals(message.text, events.poll(3, TimeUnit.SECONDS));
            assertEquals(message.text, events.poll(3, TimeUnit.SECONDS));
            socket.setSoLinger(true, 0);
            socket.close();
            assertEquals("inactive", events.poll(3, TimeUnit.SECONDS));
            assertTrue(server.getConnections().isEmpty());
        } finally {
            server.stop();
        }
    }

    @Test
    void fragmentedBinaryPingPongAndClose() throws Exception {
        FPTServer server = factory.transport(new WebSocketTransport()).run();
        try (Socket socket = upgrade(server)) {
            DataInputStream input = new DataInputStream(socket.getInputStream());
            byte[] hello = handshake();
            frame(socket, 0x02, Arrays.copyOf(hello, 2));
            frame(socket, 0x89, new byte[]{42});
            assertArrayEquals(new byte[]{42}, readFrame(input, 0x8A));
            assertTrue(events.isEmpty());
            frame(socket, 0x80, Arrays.copyOfRange(hello, 2, hello.length));
            assertArrayEquals(hello, readFrame(input, 0x82));
            assertEquals("active", events.poll(3, TimeUnit.SECONDS));
            frame(socket, 0x88, new byte[]{3, (byte) 232});
            readFrame(input, 0x88);
            assertEquals("inactive", events.poll(3, TimeUnit.SECONDS));
        } finally {
            server.stop();
        }
    }

    @Test
    void textAndInvalidPacketLengthAreRejected() throws Exception {
        FPTServer server = factory.transport(new WebSocketTransport()).run();
        try {
            for (int opcode : new int[]{0x81, 0x82}) {
                try (Socket socket = upgrade(server)) {
                    frame(socket, opcode, new byte[]{12, 42});
                    readFrame(new DataInputStream(socket.getInputStream()), 0x88);
                }
            }
            assertTrue(events.isEmpty());
        } finally {
            server.stop();
        }
    }

    private Socket upgrade(FPTServer server) throws IOException {
        Socket socket = new Socket("127.0.0.1", server.getPort());
        socket.setSoTimeout(3000);
        String request = "GET /fpt HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n";
        socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
        StringBuilder response = new StringBuilder();
        DataInputStream input = new DataInputStream(socket.getInputStream());
        while (!response.toString().endsWith("\r\n\r\n")) response.append((char) input.readUnsignedByte());
        assertTrue(response.toString().startsWith("HTTP/1.1 101"));
        return socket;
    }

    private static void frame(Socket socket, int opcode, byte[] data) throws IOException {
        DataOutputStream output = new DataOutputStream(socket.getOutputStream());
        output.writeByte(opcode);
        output.writeByte(128 | data.length);
        output.writeInt(0x01020304);
        for (int index = 0; index < data.length; index++) output.writeByte(data[index] ^ (1 + index % 4));
    }

    private static byte[] readFrame(DataInputStream input, int opcode) throws IOException {
        assertEquals(opcode, input.readUnsignedByte());
        byte[] data = new byte[input.readUnsignedByte()];
        input.readFully(data);
        return data;
    }
}
