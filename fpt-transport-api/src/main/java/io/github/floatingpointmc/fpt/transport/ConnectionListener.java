package io.github.floatingpointmc.fpt.transport;

import io.github.floatingpointmc.fpt.protocol.message.Message;

public interface ConnectionListener {
    void onActive(Connection connection);

    void onMessage(Message message);

    void onInactive();
}
