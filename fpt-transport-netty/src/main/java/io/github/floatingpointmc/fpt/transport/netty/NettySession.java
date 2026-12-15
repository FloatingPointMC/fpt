package io.github.floatingpointmc.fpt.transport.netty;

import io.github.floatingpointmc.fpt.codec.VarInt;
import io.github.floatingpointmc.fpt.protocol.*;
import io.github.floatingpointmc.fpt.protocol.message.Message;
import io.github.floatingpointmc.fpt.transport.ConnectionListener;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.util.concurrent.Promise;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

final class NettySession extends SimpleChannelInboundHandler<Message> {
    private static final Logger LOGGER = Logger.getLogger(NettySession.class.getName());
    private final Protocol protocol;
    private final ConnectionListener listener;
    private final Promise<Void> connected;
    private final ScheduledFuture<?> deadline;
    private boolean active;

    NettySession(Channel channel, Protocol protocol, ConnectionListener listener, Promise<Void> connected, int timeout) {
        this.protocol = protocol;
        this.listener = listener;
        this.connected = connected;
        deadline = channel.eventLoop().schedule(() -> {
            if (connected != null) connected.tryFailure(new IOException("FPT handshake timeout"));
            channel.close();
        }, timeout, TimeUnit.MILLISECONDS);
        channel.closeFuture().addListener(done -> {
            deadline.cancel(false);
            if (connected != null) connected.tryFailure(new IOException("Closed during handshake"));
        });
    }

    void install(ChannelPipeline pipeline) {
        MessageDirection inbound = connected == null ? MessageDirection.C2S : MessageDirection.S2C;
        pipeline.addLast(new Handshake(),
                new NettyMessageDecoder(protocol, inbound), new NettyMessageEncoder(protocol), this);
    }

    private final class Handshake extends SimpleChannelInboundHandler<ByteBuf> {
        @Override
        public void channelActive(ChannelHandlerContext ctx) throws Exception {
            if (connected != null) sendHandshake(ctx);
            ctx.fireChannelActive();
        }

        private void sendHandshake(ChannelHandlerContext ctx) throws Exception {
            int identifierSize = protocol.getIdentifier().getBytes(StandardCharsets.UTF_8).length;
            int size = VarInt.varIntSize(identifierSize) + identifierSize + VarInt.varIntSize(protocol.getVersion()) + 33;
            if (size > ProtocolConstants.MAX_PACKET_SIZE) throw new IOException("Handshake too large");
            ByteBuffer packet = ByteBuffer.allocate(VarInt.varIntSize(size) + size);
            VarInt.writeVarInt(packet, size);
            HandshakeCodec.encode(packet, HandshakeCodec.fromProtocol(protocol));
            ctx.writeAndFlush(Unpooled.wrappedBuffer(packet.array())).addListener(ChannelFutureListener.FIRE_EXCEPTION_ON_FAILURE);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, ByteBuf frame) throws Exception {
            if (!ctx.channel().isActive()) return;
            ByteBuffer payload = frame.nioBuffer();
            if (!HandshakeCodec.decode(payload).matches(protocol) || payload.hasRemaining()) {
                throw new IOException("Invalid or incompatible FPT handshake");
            }
            if (connected == null) sendHandshake(ctx);
            ctx.pipeline().remove(this);
            deadline.cancel(false);
            active = true;
            listener.onActive(new NettyConnection(ctx.channel()));
            if (connected != null) connected.trySuccess(null);
        }
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, Message message) {
        if (active && ctx.channel().isActive()) listener.onMessage(message);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        if (active) {
            active = false;
            listener.onInactive();
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        if (connected != null) connected.tryFailure(cause);
        LOGGER.log(active ? Level.WARNING : Level.FINE, "FPT session failed", cause);
        ctx.close();
    }
}
