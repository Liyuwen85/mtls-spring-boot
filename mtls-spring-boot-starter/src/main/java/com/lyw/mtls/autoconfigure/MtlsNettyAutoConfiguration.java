package com.lyw.mtls.autoconfigure;

import com.lyw.mtls.server.NettyBeanConfig;
import com.lyw.mtls.server.NettyServerConfig;
import com.lyw.mtls.server.NettyServerHealthIndicator;
import com.lyw.mtls.server.NettyTcpServer;
import com.lyw.mtls.server.guard.ConnectionGuard;
import com.lyw.mtls.server.handler.ServerChannelInitializer;
import com.lyw.mtls.server.mq.MqBridgeConfig;
import com.lyw.mtls.server.mq.MqBridgeListener;
import com.lyw.mtls.server.mq.MqBridgeResponseConsumer;
import com.lyw.mtls.server.protocol.PacketDispatcher;
import com.lyw.mtls.server.protocol.PacketListener;
import com.lyw.mtls.server.ssl.*;
import io.netty.channel.group.ChannelGroup;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.util.List;

/**
 * mTLS Netty 服务器自动配置入口。
 *
 * <p>通过 {@code netty.server.enabled=true}（默认）激活，
 * 自动注册 Netty TCP 服务器、协议编解码、心跳、连接防护等全部组件。
 * MQ 桥接通过 {@code netty.server.mq.enabled=true} 单独控制。
 */
@AutoConfiguration
@ConditionalOnProperty(name = "netty.server.enabled", matchIfMissing = true)
@EnableConfigurationProperties(NettyServerConfig.class)
@Import({NettyBeanConfig.class, MqBridgeConfig.class,
        MqBridgeListener.class, MqBridgeResponseConsumer.class})
public class MtlsNettyAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "netty.server.ssl.provider", havingValue = "static", matchIfMissing = true)
    public SslCertificateProvider staticSslProvider(NettyServerConfig config) {
        return new StaticFileSslProvider(config.getSsl());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "netty.server.ssl.provider", havingValue = "dev-auto")
    public SslCertificateProvider devAutoSslProvider(NettyServerConfig config) {
        return new DevAutoGenSslProvider(config);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "netty.server.ssl.provider", havingValue = "acme")
    public SslCertificateProvider acmeSslProvider(NettyServerConfig config) {
        return new AcmeStepCaSslProvider(config);
    }

    @Bean
    @ConditionalOnMissingBean
    public SslContextFactory sslContextFactory(SslCertificateProvider provider) {
        return new SslContextFactory(provider);
    }

    @Bean
    @ConditionalOnProperty(name = "netty.server.ssl.provider", havingValue = "acme")
    public SslContextReloader sslContextReloader(SslContextFactory sslContextFactory,
                                                  SslCertificateProvider provider) {
        SslContextReloader reloader = new SslContextReloader(sslContextFactory, (AcmeStepCaSslProvider) provider);
        reloader.start();
        return reloader;
    }

    @Bean
    @ConditionalOnMissingBean
    public ConnectionGuard connectionGuard(NettyServerConfig config) {
        return new ConnectionGuard(config);
    }

    @Bean
    @ConditionalOnMissingBean
    public PacketDispatcher packetDispatcher(List<PacketListener> listeners,
                                             NettyServerConfig config) {
        return new PacketDispatcher(listeners, config);
    }

    @Bean
    @ConditionalOnMissingBean
    public ServerChannelInitializer serverChannelInitializer(
            SslContextFactory sslContextFactory,
            PacketDispatcher packetDispatcher,
            ChannelGroup clientChannels,
            ConnectionGuard connectionGuard,
            NettyServerConfig config) throws Exception {
        return new ServerChannelInitializer(sslContextFactory, packetDispatcher,
                clientChannels, connectionGuard, config);
    }

    @Bean
    @ConditionalOnMissingBean
    public NettyTcpServer nettyTcpServer(NettyServerConfig config,
                                         ServerChannelInitializer initializer,
                                         ChannelGroup clientChannels) {
        return new NettyTcpServer(config, initializer, clientChannels);
    }

    @Bean
    @ConditionalOnMissingBean
    public NettyServerHealthIndicator nettyServerHealthIndicator(NettyTcpServer server) {
        return new NettyServerHealthIndicator(server);
    }
}
