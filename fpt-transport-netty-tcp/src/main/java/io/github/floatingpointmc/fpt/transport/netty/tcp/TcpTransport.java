package io.github.floatingpointmc.fpt.transport.netty.tcp;

import io.github.floatingpointmc.fpt.protocol.ProtocolConstants;
import io.github.floatingpointmc.fpt.transport.netty.NettyFrameDecoder;
import io.github.floatingpointmc.fpt.transport.netty.NettyProvider;
import io.netty.channel.ChannelOption;

public final class TcpTransport extends NettyProvider {
    public TcpTransport() {
        super("tcp", (pipeline, client, host, port, secure, timeout) -> {
            pipeline.channel().config().setOption(ChannelOption.TCP_NODELAY, true);
            pipeline.addLast(new NettyFrameDecoder(ProtocolConstants.MAX_PACKET_SIZE));
        });
    }
}
