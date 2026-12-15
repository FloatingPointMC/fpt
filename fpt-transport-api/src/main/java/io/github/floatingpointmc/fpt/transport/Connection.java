package io.github.floatingpointmc.fpt.transport;

import io.github.floatingpointmc.fpt.protocol.message.Message;
import org.jetbrains.annotations.NotNull;

import java.net.SocketAddress;
import java.util.concurrent.CompletionStage;

public interface Connection {
    boolean isActive();

    void send(@NotNull Message message) throws IllegalStateException;

    void close();

    CompletionStage<Void> sendAsync(@NotNull Message message);

    CompletionStage<Void> closeAsync();

    void closeAndWait();

    @NotNull SocketAddress getRemoteAddress();

    @NotNull SocketAddress getLocalAddress();
}
