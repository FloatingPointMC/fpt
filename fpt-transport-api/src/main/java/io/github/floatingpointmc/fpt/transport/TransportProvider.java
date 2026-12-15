package io.github.floatingpointmc.fpt.transport;

import io.github.floatingpointmc.fpt.protocol.Protocol;
import java.util.ServiceLoader;

public interface TransportProvider {
    String name();

    ClientTransport client();

    ServerTransport bind(String host, int port, Protocol protocol) throws InterruptedException;

    static TransportProvider named(String name) {
        for (TransportProvider provider : ServiceLoader.load(TransportProvider.class)) {
            if (provider.name().equals(name)) return provider;
        }
        throw new IllegalStateException("Missing FPT transport provider: " + name);
    }
}
