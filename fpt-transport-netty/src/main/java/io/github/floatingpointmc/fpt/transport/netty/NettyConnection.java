package io.github.floatingpointmc.fpt.transport.netty;

import io.github.floatingpointmc.fpt.protocol.message.Message;
import io.github.floatingpointmc.fpt.transport.Connection;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.net.SocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

final class NettyConnection implements Connection {
    private final Channel channel;
    @Getter private final SocketAddress remoteAddress;
    @Getter private final SocketAddress localAddress;

    NettyConnection(Channel channel) {
        this.channel = channel;
        remoteAddress = channel.remoteAddress();
        localAddress = channel.localAddress();
    }

    @Override
    public boolean isActive() {
        return channel.isActive();
    }

    @Override
    public void send(@NotNull Message message) {
        if (!isActive()) throw new IllegalStateException("Connection is closed");
        channel.writeAndFlush(message).addListener(ChannelFutureListener.FIRE_EXCEPTION_ON_FAILURE);
    }

    @Override
    public CompletionStage<Void> sendAsync(@NotNull Message message) {
        return completion(channel.writeAndFlush(message));
    }

    @Override
    public void close() {
        channel.close();
    }

    @Override
    public CompletionStage<Void> closeAsync() {
        return completion(channel.close());
    }

    @Override
    public void closeAndWait() {
        ChannelFuture closed = channel.close();
        if (!channel.eventLoop().inEventLoop()) closed.awaitUninterruptibly();
    }

    private static CompletionStage<Void> completion(ChannelFuture operation) {
        CompletableFuture<Void> result = new CompletableFuture<>();
        operation.addListener(done -> {
            if (done.isSuccess()) result.complete(null);
            else result.completeExceptionally(done.cause());
        });
        return result;
    }
}
