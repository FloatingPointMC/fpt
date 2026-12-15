package io.github.floatingpointmc.fpt.transport.netty;

import io.github.floatingpointmc.fpt.codec.exceptions.EncodeException;
import io.github.floatingpointmc.fpt.codec.MessageCoder;
import io.github.floatingpointmc.fpt.protocol.message.Message;
import io.github.floatingpointmc.fpt.protocol.Protocol;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageEncoder;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

import java.util.List;

@RequiredArgsConstructor
public final class NettyMessageEncoder extends MessageToMessageEncoder<Message> {

    private final @NotNull Protocol protocol;

    @Override
    protected void encode(ChannelHandlerContext ctx, Message msg, List<Object> out) throws EncodeException {
        out.add(Unpooled.wrappedBuffer(MessageCoder.encode(protocol, msg)));
    }
}