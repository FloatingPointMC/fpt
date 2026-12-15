import io.github.floatingpointmc.fpt.client.FPTClient;
import io.github.floatingpointmc.fpt.client.FPTClientFactory;
import io.github.floatingpointmc.fpt.protocol.Protocol;
import io.github.floatingpointmc.fpt.protocol.message.Message;
import io.github.floatingpointmc.fpt.protocol.message.impl.C2SMessage;
import io.github.floatingpointmc.fpt.server.FPTServer;
import io.github.floatingpointmc.fpt.server.FPTServerFactory;
import io.github.floatingpointmc.fpt.server.ServerHandler;
import io.github.floatingpointmc.fpt.transport.Connection;
import io.github.floatingpointmc.fpt.transport.TransportProvider;
import io.github.floatingpointmc.fpt.transport.netty.NettyProvider;
import io.github.floatingpointmc.fpt.transport.netty.tcp.TcpTransport;
import io.github.floatingpointmc.fpt.transport.netty.websocket.WebSocketTransport;
import io.netty.handler.ssl.SslContextBuilder;

import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class TransportExample {
    public static class Greeting implements C2SMessage {
        public String text;
    }

    public static void main(String[] args) throws Exception {
        Protocol protocol = Protocol.create("example", 1).registerC2S(Greeting.class);
        for (NettyProvider provider : new NettyProvider[]{new TcpTransport(), new WebSocketTransport("/fpt")}) {
            TransportProvider serverSide = provider;
            TransportProvider clientSide = provider;
            if (args.length == 3) {
                serverSide = provider.tls(SslContextBuilder.forServer(new File(args[0]), new File(args[1])).build());
                clientSide = provider.tls(SslContextBuilder.forClient().trustManager(new File(args[2])).build());
            } else if (args.length != 0) {
                throw new IllegalArgumentException("Expected chain.pem key.pem ca.pem");
            }
            exchange(protocol, serverSide, clientSide);
        }
    }

    private static void exchange(Protocol protocol, TransportProvider serverSide, TransportProvider clientSide) throws Exception {
        CompletableFuture<String> received = new CompletableFuture<>();
        FPTServer server = FPTServerFactory.create("localhost", 0, protocol).transport(serverSide)
                .handler(new ServerHandler() {
                    public void onConnectionActive(FPTServer server, Connection peer) {}
                    public void onConnectionInactive(FPTServer server, Connection peer) {}
                    public void onMessage(FPTServer server, Connection peer, Message message) {
                        received.complete(((Greeting) message).text);
                    }
                }).run();
        try {
            FPTClient client = FPTClientFactory.create("localhost", server.getPort(), protocol)
                    .transport(clientSide).connect();
            try {
                Greeting greeting = new Greeting();
                greeting.text = "Hello over " + clientSide.name();
                client.getConnection().send(greeting);
                System.out.println(received.get(5, TimeUnit.SECONDS));
            } finally {
                client.disconnect();
            }
        } finally {
            server.stop();
        }
    }
}
