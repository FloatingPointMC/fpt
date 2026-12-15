package io.github.floatingpointmc.fpt.server;

import io.github.floatingpointmc.fpt.protocol.Protocol;
import io.github.floatingpointmc.fpt.transport.TransportProvider;
import io.github.floatingpointmc.fpt.transport.TransportResources;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class FPTServerFactory {
    private final @NotNull String host;
    private final int port;
    private final @NotNull Protocol protocol;
    private final TransportResources resources;
    private final List<ServerHandler> handlers = new ArrayList<>();
    private TransportProvider provider;
    private @Nullable FPTServer runtime;

    public FPTServerFactory transport(TransportProvider provider) {
        if (runtime != null) throw new IllegalStateException("Server is already running");
        this.provider = java.util.Objects.requireNonNull(provider);
        return this;
    }

    public static @NotNull FPTServerFactory create(@NotNull String host, int port) {
        return create(host, port, Protocol.create());
    }

    public static @NotNull FPTServerFactory create(@NotNull String host, int port, @NotNull Protocol protocol) {
        return new FPTServerFactory(host, port, protocol, transport -> transport);
    }

    public static @NotNull FPTServerFactory create(@NotNull String host, int port, @NotNull TransportResources resources) {
        return create(host, port, Protocol.create(), resources);
    }

    public static @NotNull FPTServerFactory create(@NotNull String host, int port,
                                                   @NotNull Protocol protocol,
                                                   @NotNull TransportResources resources) {
        return new FPTServerFactory(host, port, protocol, resources);
    }

    public @NotNull FPTServerFactory handler(ServerHandler @NotNull ... handler) {
        if (runtime != null) {
            throw new IllegalStateException("Cannot set messenger after server has started");
        }
        Collections.addAll(this.handlers, handler);
        return this;
    }

    public @NotNull FPTServer run() {
        if (runtime != null) {
            throw new IllegalStateException("Server is already running");
        }
        TransportProvider selected = provider == null ? TransportProvider.named("tcp") : provider;
        try {
            runtime = new FPTServer(resources.configure(selected).bind(host, port, protocol));
            try {
                runtime.start(handlers);
            } catch (RuntimeException | Error failure) {
                runtime.stop();
                runtime = null;
                throw failure;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Failed to start server", e);
        }
        return runtime;
    }
}