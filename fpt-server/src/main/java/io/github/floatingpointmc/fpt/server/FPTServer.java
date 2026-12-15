package io.github.floatingpointmc.fpt.server;

import io.github.floatingpointmc.fpt.transport.Connection;
import io.github.floatingpointmc.fpt.transport.ServerTransport;
import io.github.floatingpointmc.fpt.transport.ConnectionListener;
import io.github.floatingpointmc.fpt.protocol.message.Message;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class FPTServer {
    private final Set<Connection> connections = new CopyOnWriteArraySet<>();
    private final ServerTransport transport;

    void start(List<ServerHandler> handlers) {
        transport.start(() -> new ConnectionListener() {
            private Connection connection;

            @Override
            public void onActive(Connection peer) {
                connection = new ClientConnection(peer);
                connections.add(connection);
                handlers.forEach(handler -> handler.onConnectionActive(FPTServer.this, connection));
            }

            @Override
            public void onMessage(Message message) {
                handlers.forEach(handler -> handler.onMessage(FPTServer.this, connection, message));
            }

            @Override
            public void onInactive() {
                connections.remove(connection);
                handlers.forEach(handler -> handler.onConnectionInactive(FPTServer.this, connection));
            }
        });
    }

    public void stop() {
        transport.stop();
    }

    public boolean isRunning() {
        return transport.isRunning();
    }

    public int getPort() {
        return transport.getPort();
    }

    @Unmodifiable
    public @NotNull Set<Connection> getConnections() {
        return Collections.unmodifiableSet(connections);
    }
}