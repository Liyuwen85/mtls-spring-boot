package com.lyw.mtls.server.protocol;

import com.lyw.mtls.server.NettyServerConfig;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PacketDispatcherTest {

    private PacketDispatcher dispatcher;
    private final List<String> callLog = new CopyOnWriteArrayList<>();

    private final PacketListener syncListener = new PacketListener() {
        @Override
        public void onPacket(PacketContext ctx) {
            callLog.add("sync:" + new String(ctx.payload()));
        }
    };

    private final PacketListener asyncListener = new PacketListener() {
        @Override
        public void onPacket(PacketContext ctx) {
            callLog.add("async:" + new String(ctx.payload()));
        }

        @Override
        public boolean async() {
            return true;
        }
    };

    @BeforeEach
    void setUp() {
        NettyServerConfig config = new NettyServerConfig();
        config.setBusinessThreads(2);
        dispatcher = new PacketDispatcher(List.of(syncListener, asyncListener), config);
    }

    @AfterEach
    void tearDown() {
        dispatcher.shutdown();
    }

    @Test
    void syncListenerCalledOnCallerThread() {
        EmbeddedChannel channel = new EmbeddedChannel();
        ChannelHandlerContext ctx = channel.pipeline().firstContext();
        Packet packet = new Packet(PacketType.APPLICATION_DATA, "test".getBytes());

        dispatcher.dispatch(new PacketContext(packet, ctx));

        // Sync listener should have been called immediately
        assertTrue(callLog.contains("sync:test"));
        channel.finish();
    }

    @Test
    void asyncListenerCalledOnSeparateThread() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        PacketListener asyncWithLatch = new PacketListener() {
            @Override
            public void onPacket(PacketContext ctx) {
                callLog.add("async-latch:" + new String(ctx.payload()));
                latch.countDown();
            }

            @Override
            public boolean async() {
                return true;
            }
        };

        NettyServerConfig config = new NettyServerConfig();
        config.setBusinessThreads(2);
        PacketDispatcher d = new PacketDispatcher(List.of(asyncWithLatch), config);

        EmbeddedChannel channel = new EmbeddedChannel();
        ChannelHandlerContext ctx = channel.pipeline().firstContext();
        d.dispatch(new PacketContext(new Packet(PacketType.APPLICATION_DATA, "hello".getBytes()), ctx));

        assertTrue(latch.await(3, TimeUnit.SECONDS));
        assertTrue(callLog.contains("async-latch:hello"));

        d.shutdown();
        channel.finish();
    }

    @Test
    void listenerExceptionDoesNotAffectOthers() {
        PacketListener badListener = ctx -> {
            throw new RuntimeException("boom");
        };
        PacketListener goodListener = ctx -> callLog.add("good:" + new String(ctx.payload()));

        NettyServerConfig config = new NettyServerConfig();
        config.setBusinessThreads(2);
        PacketDispatcher d = new PacketDispatcher(List.of(badListener, goodListener), config);

        EmbeddedChannel channel = new EmbeddedChannel();
        ChannelHandlerContext ctx = channel.pipeline().firstContext();

        assertDoesNotThrow(() ->
                d.dispatch(new PacketContext(new Packet(PacketType.APPLICATION_DATA, "ok".getBytes()), ctx)));
        assertTrue(callLog.contains("good:ok"));

        d.shutdown();
        channel.finish();
    }
}
