package io.github.floatingpointmc.fpt.transport.netty;

import io.github.floatingpointmc.fpt.protocol.Protocol;
import io.github.floatingpointmc.fpt.transport.*;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslHandler;
import io.netty.util.concurrent.GlobalEventExecutor;
import io.netty.util.concurrent.Promise;

import javax.net.ssl.SSLParameters;
import java.net.InetSocketAddress;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class NettyProvider implements TransportProvider {
    public interface Pipeline {
        void install(ChannelPipeline pipeline, boolean client, String host, int port, boolean secure, int timeout) throws Exception;
    }

    private final String name;
    private final Pipeline pipeline;
    private final EventGroup shared;
    private final SslContext tls;
    private final int timeout;

    public NettyProvider(String name, Pipeline pipeline) {
        this(name, pipeline, null, null, 10000);
    }

    private NettyProvider(String name, Pipeline pipeline, EventGroup shared, SslContext tls, int timeout) {
        this.name = name;
        this.pipeline = pipeline;
        this.shared = shared;
        this.tls = tls;
        this.timeout = timeout;
    }

    @Override
    public String name() {
        return name;
    }

    public NettyProvider eventGroup(EventGroup group) {
        return new NettyProvider(name, pipeline, Objects.requireNonNull(group), tls, timeout);
    }

    public NettyProvider tls(SslContext context) {
        return new NettyProvider(name, pipeline, shared, Objects.requireNonNull(context), timeout);
    }

    public NettyProvider timeoutMillis(int millis) {
        if (millis <= 0) throw new IllegalArgumentException("Timeout must be positive");
        return new NettyProvider(name, pipeline, shared, tls, millis);
    }

    private EventGroup acquire(boolean client) {
        if (tls != null && tls.isClient() != client) throw new IllegalArgumentException("Wrong TLS context role");
        return shared == null ? EventGroup.nio() : shared;
    }

    private void init(Channel channel, String host, int port, Protocol protocol, ConnectionListener listener,
                      Promise<Void> connected) throws Exception {
        boolean client = connected != null;
        if (tls != null) {
            SslHandler ssl = client ? tls.newHandler(channel.alloc(), host, port) : tls.newHandler(channel.alloc());
            if (client) {
                SSLParameters parameters = ssl.engine().getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.engine().setSSLParameters(parameters);
            }
            ssl.setHandshakeTimeoutMillis(timeout);
            channel.pipeline().addLast(ssl);
        }
        pipeline.install(channel.pipeline(), client, host, port, tls != null, timeout);
        new NettySession(channel, protocol, listener, connected, timeout).install(channel.pipeline());
    }

    @Override
    public ClientTransport client() {
        return (host, port, protocol, listener) -> {
            EventGroup group = acquire(true);
            ChannelFuture attempt = null;
            boolean success = false;
            try {
                Promise<Void> ready = group.workerGroup().next().newPromise();
                attempt = new Bootstrap().group(group.workerGroup()).channel(NioSocketChannel.class)
                        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, timeout)
                        .handler(new ChannelInitializer<Channel>() {
                            @Override
                            protected void initChannel(Channel channel) throws Exception {
                                init(channel, host, port, protocol, listener, ready);
                            }
                        }).connect(host, port);
                if (shared == null) attempt.channel().closeFuture().addListener(done -> group.close());
                if (!attempt.await(timeout, TimeUnit.MILLISECONDS)) throw new IllegalStateException("Connect timeout");
                if (!attempt.isSuccess()) throw new IllegalStateException("Connect failed", attempt.cause());
                if (!ready.await(timeout, TimeUnit.MILLISECONDS)) throw new IllegalStateException("Handshake timeout");
                if (!ready.isSuccess()) throw new IllegalStateException("Handshake failed", ready.cause());
                success = true;
            } finally {
                if (!success) {
                    if (attempt != null) attempt.channel().close();
                    else if (shared == null) group.close();
                }
            }
        };
    }

    @Override
    public ServerTransport bind(String host, int port, Protocol protocol) throws InterruptedException {
        EventGroup group = acquire(false);
        Binding binding = new Binding();
        boolean success = false;
        try {
            ChannelFuture bound = new ServerBootstrap().group(group.bossGroup(), group.workerGroup())
                    .channel(NioServerSocketChannel.class)
                    .option(ChannelOption.AUTO_READ, false)
                    .option(ChannelOption.SO_BACKLOG, 128)
                    .childOption(ChannelOption.SO_KEEPALIVE, true)
                    .childHandler(new ChannelInitializer<Channel>() {
                        @Override
                        protected void initChannel(Channel channel) throws Exception {
                            binding.children.add(channel);
                            init(channel, host, port, protocol, binding.listeners.get(), null);
                        }
                    }).bind(host, port);
            binding.channel = bound.channel();
            binding.channel.closeFuture().addListener(done -> {
                binding.children.close();
                if (shared == null) group.close();
            });
            if (!bound.await().isSuccess()) throw new IllegalStateException("Bind failed", bound.cause());
            success = true;
            return binding;
        } finally {
            if (!success) {
                if (binding.channel != null) binding.channel.close();
                else if (shared == null) group.close();
            }
        }
    }

    private static final class Binding implements ServerTransport {
        final ChannelGroup children = new DefaultChannelGroup(GlobalEventExecutor.INSTANCE, true);
        volatile Supplier<ConnectionListener> listeners;
        Channel channel;

        @Override
        public int getPort() {
            return ((InetSocketAddress) channel.localAddress()).getPort();
        }

        @Override
        public boolean isRunning() {
            return channel.isActive();
        }

        @Override
        public synchronized void start(Supplier<ConnectionListener> listeners) {
            if (this.listeners != null) throw new IllegalStateException("Already started");
            this.listeners = Objects.requireNonNull(listeners);
            channel.config().setAutoRead(true);
        }

        @Override
        public void stop() {
            ChannelFuture closed = channel.close();
            if (!channel.eventLoop().inEventLoop()) closed.awaitUninterruptibly();
            children.close();
        }
    }
}
