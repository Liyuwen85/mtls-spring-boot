package com.lyw.mtls.server;

import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.util.concurrent.GlobalEventExecutor;
import org.springframework.context.annotation.Bean;

public class NettyBeanConfig {

    @Bean
    public ChannelGroup clientChannels() {
        return new DefaultChannelGroup(GlobalEventExecutor.INSTANCE);
    }
}
