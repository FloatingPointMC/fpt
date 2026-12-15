package io.github.floatingpointmc.fpt.transport.netty;

import io.github.floatingpointmc.fpt.codec.exceptions.DecodeException;
import io.github.floatingpointmc.fpt.codec.MessageCoder;
import io.github.floatingpointmc.fpt.protocol.message.Message;
import io.github.floatingpointmc.fpt.protocol.MessageDirection;
import io.github.floatingpointmc.fpt.protocol.Protocol;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageDecoder;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;
import java.util.List;

@RequiredArgsConstructor
public final class NettyMessageDecoder extends MessageToMessageDecoder<ByteBuf> {

    private final @NotNull Protocol protocol;
    private final @NotNull MessageDirection direction;

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf msg, List<Object> out) throws DecodeException {
        ByteBuffer buffer = msg.nioBuffer();
        Message message = MessageCoder.decode(protocol, direction, buffer);
        if (buffer.hasRemaining()) throw new DecodeException("Trailing message bytes");
        out.add(message);
    }
}