package io.github.floatingpointmc.fpt.client;

import io.github.floatingpointmc.fpt.protocol.Protocol;
import io.github.floatingpointmc.fpt.protocol.message.Message;
import io.github.floatingpointmc.fpt.transport.*;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class FPTClientFactory {
    public static final Protocol DEFAULT_PROTOCOL = Protocol.create();
    private final @NotNull String host;
    private final int port;
    private final @NotNull Protocol protocol;
    private final TransportResources resources;
    private final List<ClientHandler> handlers = new ArrayList<>();
    private TransportProvider provider;
    private @Nullable FPTClient runtime;

    public static @NotNull FPTClientFactory create(@NotNull String host, int port) {
        return create(host, port, DEFAULT_PROTOCOL);
    }

    public static @NotNull FPTClientFactory create(@NotNull String host, int port, @NotNull Protocol protocol) {
        return new FPTClientFactory(host, port, protocol, transport -> transport);
    }

    public static @NotNull FPTClientFactory create(@NotNull String host, int port, @NotNull TransportResources resources) {
        return create(host, port, DEFAULT_PROTOCOL, resources);
    }

    public static @NotNull FPTClientFactory create(@NotNull String host, int port,
                                                   @NotNull Protocol protocol,
                                                   @NotNull TransportResources resources) {
        return new FPTClientFactory(host, port, protocol, resources);
    }

    public FPTClientFactory transport(TransportProvider provider) {
        if (runtime != null) throw new IllegalStateException("Client is already connected");
        this.provider = java.util.Objects.requireNonNull(provider);
        return this;
    }

    public @NotNull FPTClientFactory handler(ClientHandler @NotNull ... handler) {
        if (runtime != null) {
            throw new IllegalStateException("Cannot set messenger after client has connected");
        }
        Collections.addAll(this.handlers, handler);
        return this;
    }

    public @NotNull FPTClient connect() {
        if (runtime != null) {
            throw new IllegalStateException("Client is already connected");
        }
        TransportProvider selected = provider == null ? TransportProvider.named("tcp") : provider;
        Session session = new Session();
        try {
            resources.configure(selected).client().connect(host, port, protocol, session);
            runtime = java.util.Objects.requireNonNull(session.client, "Transport did not activate client");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Failed to connect", e);
        }
        return runtime;
    }

    private final class Session implements ConnectionListener {
        private FPTClient client;

        @Override
        public void onActive(Connection connection) {
            client = new FPTClient(new ServerConnection(connection));
            handlers.forEach(handler -> handler.onConnectionActive(client, client.getConnection()));
        }

        @Override
        public void onMessage(Message message) {
            handlers.forEach(handler -> handler.onMessage(client, client.getConnection(), message));
        }

        @Override
        public void onInactive() {
            handlers.forEach(handler -> handler.onConnectionInactive(client, client.getConnection()));
        }
    }
}