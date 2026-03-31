# mTLS Netty Spring Boot Starter

基于 Netty + BoringSSL 的 mTLS TCP 服务端 Spring Boot Starter，开箱即用。

## 特性

- TLS 1.3 双向认证
- TLS 1.3 会话票据与会话恢复
- MTPK 二进制协议
- 超过 10KB 自动启用 LZ4 压缩
- `application-data` 协议 ACK
- 可选 `business-ack` 业务回执
- 出站 ACK 超时重发
- 入站重复包去重
- 心跳与空闲超时检测
- 连接防护与 TLS 失败自动封禁
- `PacketListener` 同步/异步业务处理
- 可选 RabbitMQ 桥接
- 静态证书、开发自动生成、Smallstep CA 三种证书模式

## 快速开始

### 1. 添加依赖

```xml
<dependency>
    <groupId>com.lyw.mtls</groupId>
    <artifactId>mtls-spring-boot-starter</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</dependency>
```

### 2. 基础配置

```properties
netty.server.port=8443
netty.server.ssl.certificate=certs/server.crt
netty.server.ssl.private-key=certs/server.key
netty.server.ssl.trust-certificate=certs/ca.crt
netty.server.enable-application-ack=true
netty.server.enable-application-business-ack=true
netty.server.assume-peer-supports-application-ack=false
netty.server.application-ack-timeout-millis=1500
netty.server.application-ack-max-retries=3
```

### 3. 实现业务监听器

```java
@Component
public class MyListener implements PacketListener {

    @Override
    public void onPacket(PacketContext ctx) {
        byte[] request = ctx.payload();
        byte[] response = process(request);
        ctx.reply(response);
    }

    @Override
    public boolean async() {
        return true;
    }
}
```

## ACK 推荐配置

### 客户端先发起，请求-响应场景

推荐配置：

```properties
netty.server.enable-application-ack=true
netty.server.enable-application-business-ack=true
netty.server.assume-peer-supports-application-ack=false
netty.server.application-ack-timeout-millis=1500
netty.server.application-ack-max-retries=3
```

含义：

- 服务端收到 `application-data` 后先回协议 `ack`
- 业务分发成功后再回 `business-ack`
- 服务端发出的 `application-data` 会等待协议 `ack`
- 若超时则按配置重发

### 服务端主动推送场景

如果服务端可能先于客户端发送第一条 `application-data`，并且你确认客户端支持 ACK v3，可开启：

```properties
netty.server.assume-peer-supports-application-ack=true
```

### 兼容旧客户端

如果对端还是旧协议，不支持 ACK 扩展：

```properties
netty.server.enable-application-ack=false
netty.server.enable-application-business-ack=false
```

## ACK 语义

- `ack`：表示对端协议层已经成功解包
- `business-ack`：表示对端业务层已经完成分发
- 只有协议 `ack` 会清理出站 inflight
- `business-ack` 不参与停止重发
- 重复入站包不会重复投递业务层，但会补发必要回执

## 配置项

| 配置项 | 默认值 | 说明 |
|--------|--------|------|
| `netty.server.enabled` | `true` | 是否启用 starter 自动配置 |
| `netty.server.port` | `8443` | TCP 监听端口 |
| `netty.server.business-threads` | `8` | 异步业务线程数 |
| `netty.server.shutdown-timeout-seconds` | `30` | 优雅关闭超时 |
| `netty.server.enable-application-ack` | `true` | 是否启用 `application-data` 协议 ACK |
| `netty.server.enable-application-business-ack` | `false` | 是否启用业务回执 |
| `netty.server.assume-peer-supports-application-ack` | `false` | 服务端主动推送前，是否预设客户端支持 ACK v3 |
| `netty.server.application-ack-timeout-millis` | `1500` | 出站消息等待协议 `ack` 的超时时间 |
| `netty.server.application-ack-max-retries` | `3` | 出站消息最大重试次数，负数表示不限 |
| `netty.server.application-dedup-cache-size` | `4096` | 入站去重表容量 |
| `netty.server.application-dedup-ttl-seconds` | `300` | 入站去重表 TTL |
| `netty.server.ssl.provider` | `static` | `static`、`dev-auto`、`acme` |
| `netty.server.mq.enabled` | `false` | 是否启用 RabbitMQ 桥接 |

## 环境要求

- Java 21+
- Spring Boot 3.5+

## License

Apache License 2.0
