package io.github.floatingpointmc.fpt.transport;

import io.github.floatingpointmc.fpt.protocol.Protocol;

@FunctionalInterface
public interface ClientTransport {
    void connect(String host, int port, Protocol protocol, ConnectionListener listener) throws InterruptedException;
}
