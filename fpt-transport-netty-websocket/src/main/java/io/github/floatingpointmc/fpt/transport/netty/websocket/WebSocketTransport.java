package io.github.floatingpointmc.fpt.transport.netty.websocket;

import io.github.floatingpointmc.fpt.codec.VarInt;
import io.github.floatingpointmc.fpt.protocol.ProtocolConstants;
import io.github.floatingpointmc.fpt.transport.netty.NettyProvider;
import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import io.netty.handler.codec.MessageToMessageCodec;
import io.netty.handler.codec.http.*;
import io.netty.handler.codec.http.websocketx.*;

import java.net.URI;
import java.nio.ByteBuffer;
import java.util.List;

public final class WebSocketTransport extends NettyProvider {
    private static final int FRAME_LIMIT = ProtocolConstants.MAX_PACKET_SIZE + 5;

    public WebSocketTransport() {
        this("/fpt");
    }

    public WebSocketTransport(String path) {
        super("websocket", (pipeline, client, host, port, secure, timeout) -> {
            if (client) {
                URI uri = new URI(secure ? "wss" : "ws", null, host, port, path, null, null);
                pipeline.addLast(new HttpClientCodec(), new HttpObjectAggregator(65536),
                        new WebSocketClientProtocolHandler(WebSocketClientProtocolConfig.newBuilder()
                                .webSocketUri(uri).version(WebSocketVersion.V13).performMasking(true)
                                .handshakeTimeoutMillis(timeout).forceCloseTimeoutMillis(timeout)
                                .maxFramePayloadLength(FRAME_LIMIT).build()));
            } else {
                pipeline.addLast(new HttpServerCodec(), new HttpObjectAggregator(65536),
                        new WebSocketServerProtocolHandler(WebSocketServerProtocolConfig.newBuilder()
                                .websocketPath(path).handshakeTimeoutMillis(timeout).forceCloseTimeoutMillis(timeout)
                                .maxFramePayloadLength(FRAME_LIMIT).build()));
            }
            pipeline.addLast(new WebSocketFrameAggregator(FRAME_LIMIT), new BinaryPackets());
        });
        if (!path.startsWith("/") || !path.equals(URI.create(path).getPath()) || !path.equals(URI.create(path).toASCIIString())) {
            throw new IllegalArgumentException("Expected an absolute WebSocket path without query or fragment");
        }
    }

    static final class BinaryPackets extends MessageToMessageCodec<Object, ByteBuf> {
        private boolean upgraded;

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            // Only the successful HTTP upgrade makes the FPT pipeline active.
        }

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception {
            if (event == WebSocketClientProtocolHandler.ClientHandshakeStateEvent.HANDSHAKE_COMPLETE
                    || event instanceof WebSocketServerProtocolHandler.HandshakeComplete) {
                upgraded = true;
                ctx.fireChannelActive();
            }
            ctx.fireUserEventTriggered(event);
        }

        @Override
        protected void encode(ChannelHandlerContext ctx, ByteBuf packet, List<Object> out) {
            if (!upgraded) throw new IllegalStateException("HTTP upgrade not complete");
            out.add(new BinaryWebSocketFrame(packet.retain()));
        }

        @Override
        protected void decode(ChannelHandlerContext ctx, Object input, List<Object> out) throws Exception {
            if (!upgraded) {
                ctx.writeAndFlush(new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.NOT_FOUND))
                        .addListener(ChannelFutureListener.CLOSE);
                return;
            }
            if (!(input instanceof BinaryWebSocketFrame)) {
                ctx.writeAndFlush(new CloseWebSocketFrame(1003, "Expected binary FPT packet"))
                        .addListener(ChannelFutureListener.CLOSE);
                return;
            }
            ByteBuf content = ((BinaryWebSocketFrame) input).content();
            ByteBuffer prefix = content.nioBuffer(content.readerIndex(), Math.min(5, content.readableBytes()));
            int size = VarInt.readVarInt(prefix);
            if (size <= 0 || size > ProtocolConstants.MAX_PACKET_SIZE || prefix.position() != VarInt.varIntSize(size)
                    || size != content.readableBytes() - prefix.position()) {
                throw new IllegalArgumentException("Invalid FPT packet length");
            }
            out.add(content.skipBytes(prefix.position()).readRetainedSlice(size));
        }
    }
}
