package io.github.floatingpointmc.fpt.server;

import io.github.floatingpointmc.fpt.client.*;
import io.github.floatingpointmc.fpt.codec.Fixed32Codec;
import io.github.floatingpointmc.fpt.protocol.Protocol;
import io.github.floatingpointmc.fpt.protocol.message.Message;
import io.github.floatingpointmc.fpt.protocol.message.impl.C2SMessage;
import io.github.floatingpointmc.fpt.protocol.message.impl.S2CMessage;
import io.github.floatingpointmc.fpt.transport.*;
import io.github.floatingpointmc.fpt.transport.netty.NettyProvider;
import io.github.floatingpointmc.fpt.transport.netty.tcp.TcpTransport;
import io.github.floatingpointmc.fpt.transport.netty.websocket.WebSocketTransport;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.util.SelfSignedCertificate;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TransportTest {
    public static class Request implements C2SMessage {
        public int number;
        public String text;
    }

    public static class Reply implements S2CMessage {
        public int number;
        public String text;
    }

    private static final Protocol PROTOCOL = Protocol.create("loopback", 3)
            .codec(Protocol.create().codec().put(Integer.class, Fixed32Codec.INSTANCE))
            .registerC2S(Request.class).registerS2C(Reply.class);

    @Test
    void sameProtocolOverBothProviders() throws Exception {
        for (TransportProvider provider : new TransportProvider[]{new TcpTransport(), new WebSocketTransport("/chat")}) {
            roundTrip(provider, provider);
        }
    }

    @Test
    void tlsAndWss() throws Exception {
        SelfSignedCertificate certificate = new SelfSignedCertificate("localhost");
        try {
            for (NettyProvider provider : new NettyProvider[]{new TcpTransport(), new WebSocketTransport()}) {
                roundTrip(provider.tls(SslContextBuilder.forServer(certificate.key(), certificate.cert()).build()),
                        provider.tls(SslContextBuilder.forClient().trustManager(certificate.cert()).build()));
            }
        } finally {
            certificate.delete();
        }
    }

    private void roundTrip(TransportProvider serverProvider, TransportProvider clientProvider) throws Exception {
        BlockingQueue<Reply> replies = new LinkedBlockingQueue<>();
        CountDownLatch inactive = new CountDownLatch(1);
        FPTServer server = FPTServerFactory.create("localhost", 0, PROTOCOL).transport(serverProvider)
                .handler(new ServerHandler() {
                    public void onConnectionActive(FPTServer server, Connection connection) {}
                    public void onConnectionInactive(FPTServer server, Connection connection) { inactive.countDown(); }
                    public void onMessage(FPTServer server, Connection connection, Message message) {
                        Request request = (Request) message;
                        Reply reply = new Reply();
                        reply.number = request.number;
                        reply.text = request.text;
                        connection.send(reply);
                    }
                }).run();
        try {
            FPTClient client = FPTClientFactory.create("localhost", server.getPort(), PROTOCOL).transport(clientProvider)
                    .handler(new ClientHandler() {
                        public void onConnectionActive(FPTClient client, Connection connection) {}
                        public void onConnectionInactive(FPTClient client, Connection connection) {}
                        public void onMessage(FPTClient client, Connection connection, Message message) {
                            replies.add((Reply) message);
                        }
                    }).connect();
            try {
                CompletableFuture<?>[] writes = new CompletableFuture<?>[32];
                for (int index = 0; index < writes.length; index++) {
                    Request request = new Request();
                    request.number = -index;
                    request.text = "message-" + index;
                    writes[index] = client.getConnection().sendAsync(request).toCompletableFuture();
                }
                CompletableFuture.allOf(writes).get(5, TimeUnit.SECONDS);
                for (int index = 0; index < writes.length; index++) {
                    Reply reply = replies.poll(5, TimeUnit.SECONDS);
                    assertNotNull(reply);
                    assertEquals(-index, reply.number);
                    assertEquals("message-" + index, reply.text);
                }
                assertEquals(1, server.getConnections().size());
                client.getConnection().closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
                assertTrue(inactive.await(5, TimeUnit.SECONDS));
                assertTrue(server.getConnections().isEmpty());
            } finally {
                client.disconnect();
            }
        } finally {
            server.stop();
        }
    }

    @Test
    void upgradeAndProtocolAreIndependentGates() {
        AtomicInteger activations = new AtomicInteger();
        FPTServer server = FPTServerFactory.create("localhost", 0, PROTOCOL)
                .transport(TransportProvider.named("websocket")).handler(new ServerHandler() {
                    public void onConnectionActive(FPTServer server, Connection connection) { activations.incrementAndGet(); }
                    public void onConnectionInactive(FPTServer server, Connection connection) {}
                    public void onMessage(FPTServer server, Connection connection, Message message) {}
                }).run();
        try {
            assertThrows(IllegalStateException.class, () -> FPTClientFactory.create("localhost", server.getPort(), PROTOCOL)
                    .transport(new WebSocketTransport("/wrong")).connect());
            assertThrows(IllegalStateException.class, () -> FPTClientFactory.create("localhost", server.getPort(),
                    Protocol.create("loopback", 3)).transport(new WebSocketTransport()).connect());
            assertEquals(0, activations.get());
        } finally {
            server.stop();
        }
    }

    @Test
    void silentPeerTimesOut() throws Exception {
        try (ServerSocket silent = new ServerSocket(0)) {
            assertThrows(IllegalStateException.class, () -> FPTClientFactory.create("127.0.0.1", silent.getLocalPort())
                    .transport(new WebSocketTransport().timeoutMillis(500)).connect());
        }
    }
}
