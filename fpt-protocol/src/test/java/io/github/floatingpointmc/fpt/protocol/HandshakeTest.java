package io.github.floatingpointmc.fpt.protocol;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;

class HandshakeTest {

    @Test
    void invalidFieldLengthsFailBeforeAllocation() {
        for (byte[] packet : new byte[][]{{1}, {100}, {0, 2, 64}, {0, 2, 0}}) {
            assertThrows(io.github.floatingpointmc.fpt.codec.exceptions.DecodeException.class,
                    () -> HandshakeCodec.decode(ByteBuffer.wrap(packet)));
        }
    }

    @Test
    void handshakeRoundtrip() throws Exception {
        Protocol protocol = Protocol.create("test-app", 2);
        HandshakeMessage original = HandshakeCodec.fromProtocol(protocol);

        ByteBuffer buf = ByteBuffer.allocate(256);
        HandshakeCodec.encode(buf, original);
        buf.flip();

        HandshakeMessage decoded = HandshakeCodec.decode(buf);
        assertEquals(original.identifier(), decoded.identifier());
        assertEquals(original.version(), decoded.version());
        assertEquals(original.fingerprint(), decoded.fingerprint());
    }

    @Test
    void handshakeMatchesSameProtocol() {
        Protocol protocol = Protocol.create("test-app", 2);
        HandshakeMessage handshake = HandshakeCodec.fromProtocol(protocol);
        assertTrue(handshake.matches(protocol));
    }

    @Test
    void handshakeIdentifierMismatch() {
        Protocol server = Protocol.create("server-app", 1);
        Protocol client = Protocol.create("client-app", 1);
        HandshakeMessage clientHandshake = HandshakeCodec.fromProtocol(client);
        assertFalse(clientHandshake.matches(server));
    }

    @Test
    void handshakeVersionMismatch() {
        Protocol server = Protocol.create("app", 1);
        Protocol client = Protocol.create("app", 2);
        HandshakeMessage clientHandshake = HandshakeCodec.fromProtocol(client);
        assertFalse(clientHandshake.matches(server));
    }

    @Test
    void handshakeFingerprintMismatch() {
        Protocol server = Protocol.create().registerC2S(ProtocolTest.MessageA.class);
        Protocol client = Protocol.create().registerC2S(ProtocolTest.MessageB.class);
        HandshakeMessage clientHandshake = HandshakeCodec.fromProtocol(client);
        assertFalse(clientHandshake.matches(server));
    }
}