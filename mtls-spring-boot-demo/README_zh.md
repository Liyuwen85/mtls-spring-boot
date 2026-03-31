# mTLS Spring Boot Demo

这是一个演示工程，用来展示如何基于 `mtls-spring-boot-starter` 快速搭建 mTLS TCP 服务端。

## 演示内容

- `EchoPacketListener`：同步 echo 回包示例
- `LoggingPacketListener`：异步业务日志示例
- `PushController`：通过 HTTPS 触发服务端主动文本推送
- 预配置好的 `application.properties`
- 本地证书生成脚本
- 默认启用 ACK 请求/响应配置

## 前置条件

- Java 21+
- 已将 `mtls-spring-boot-starter` 安装到本地 Maven 仓库

## 使用步骤

### 1. 安装 Starter

```bash
cd ../mtls-spring-boot-starter
mvn install
```

### 2. 生成测试证书

```bash
cd certs
bash generate-certs.sh
```

或者改用开发自动生成模式：

```properties
netty.server.ssl.provider=dev-auto
```

### 3. Demo 默认 ACK 配置

当前 demo 默认启用：

```properties
netty.server.enable-application-ack=true
netty.server.enable-application-business-ack=true
netty.server.assume-peer-supports-application-ack=false
netty.server.application-ack-timeout-millis=1500
netty.server.application-ack-max-retries=3
```

说明：

- 适合客户端先发请求、服务端回包的模式。
- 如果你要增加“服务端主动发送第一条业务消息”的场景，建议改成：

```properties
netty.server.assume-peer-supports-application-ack=true
```

- 如果要兼容旧客户端，可关闭：

```properties
netty.server.enable-application-ack=false
netty.server.enable-application-business-ack=false
```

### 4. 启动

```bash
mvn spring-boot:run
```

启动后监听：

- TCP `8443`：mTLS Netty 服务端
- HTTP `18443`：Actuator 健康检查和 demo push 接口

### 5. 健康检查

```bash
curl -k https://localhost:18443/actuator/health
```

### 6. Push API

查看当前已连接到 Netty TCP 服务端的客户端列表：

```bash
curl -k https://localhost:18443/api/push/clients
```

向所有活跃客户端广播一条文本消息：

```bash
curl -k -X POST https://localhost:18443/api/push/text \
  -H "Content-Type: application/json" \
  -d "{\"message\":\"hello from server\"}"
```

向指定连接通道发送文本消息：

```bash
curl -k -X POST https://localhost:18443/api/push/text \
  -H "Content-Type: application/json" \
  -d "{\"channelId\":\"<long-channel-id>\",\"message\":\"hello one client\"}"
```

相关 demo 配置：

```properties
demo.push.enabled=true
demo.push.max-bytes=65536
```

说明：

- `channelId` 可以从 `GET /api/push/clients` 的返回结果中复制。
- 当 ACK 跟踪启用时，响应中会返回协议层 `packetId`。
- 这个 push API 仅用于 demo 测试，不建议直接当作生产控制面。

## 工程结构

```text
mtls-spring-boot-demo/
|-- src/main/java/com/example/demo/
|   |-- Application.java
|   |-- listener/
|   `-- push/
|-- src/main/resources/
|   |-- application.properties
|   `-- logback.xml
`-- certs/
```

## License

Apache License 2.0
