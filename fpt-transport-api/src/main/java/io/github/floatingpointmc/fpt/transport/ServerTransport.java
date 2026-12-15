package io.github.floatingpointmc.fpt.transport;

import java.util.function.Supplier;

public interface ServerTransport {
    int getPort();

    boolean isRunning();

    void start(Supplier<ConnectionListener> listeners);

    void stop();
}
