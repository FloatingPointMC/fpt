package io.github.floatingpointmc.fpt.transport;

@FunctionalInterface
public interface TransportResources {
    TransportProvider configure(TransportProvider provider);
}
