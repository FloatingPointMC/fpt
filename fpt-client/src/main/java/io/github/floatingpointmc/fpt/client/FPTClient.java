package io.github.floatingpointmc.fpt.client;

import io.github.floatingpointmc.fpt.transport.Connection;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class FPTClient {
    @Getter private final Connection connection;

    public boolean isConnected() {
        return connection.isActive();
    }

    public void disconnect() {
        connection.closeAndWait();
    }
}
