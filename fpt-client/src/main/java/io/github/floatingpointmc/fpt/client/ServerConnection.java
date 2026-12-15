package io.github.floatingpointmc.fpt.client;

import io.github.floatingpointmc.fpt.transport.Connection;
import lombok.experimental.Delegate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class ServerConnection implements Connection {
    @Delegate private final Connection connection;
}
