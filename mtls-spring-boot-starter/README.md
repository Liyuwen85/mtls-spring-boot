# mTLS Netty Spring Boot Starter

A Spring Boot starter that provides a production-ready mTLS TCP server powered by Netty and BoringSSL.

## Features

- TLS 1.3 mutual authentication with BoringSSL
- TLS 1.3 session tickets and session resumption
- Binary MTPK protocol framing
- LZ4 compression for payloads larger than 10KB
- Protocol-level `application-data` ACK
- Optional `business-ack` receipt after business dispatch completes
- Outbound ACK timeout and resend
- Inbound duplicate packet deduplication
- Heartbeat and idle timeout handling
- Connection guard with blacklist, rate limit, and TLS failure auto-ban
- `PacketListener` sync/async business dispatch
- Optional RabbitMQ bridge
- Static SSL, dev auto-generation, and Smallstep CA modes

## Quick Start

### 1. Add Dependency

```xml
<dependency>
    <groupId>com.lyw.mtls</groupId>
    <artifactId>mtls-spring-boot-starter</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</dependency>
```

### 2. Configure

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

### 3. Implement PacketListener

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

## Application ACK Profiles

### Request/Response Profile

Recommended when the client sends the first packet and the server mostly replies:

```properties
netty.server.enable-application-ack=true
netty.server.enable-application-business-ack=true
netty.server.assume-peer-supports-application-ack=false
netty.server.application-ack-timeout-millis=1500
netty.server.application-ack-max-retries=3
```

Behavior:

- The server sends protocol `ack` as soon as inbound `application-data` is decoded.
- The server sends `business-ack` after business dispatch completes successfully.
- Outbound `application-data` waits for protocol `ack` and is resent on timeout.
- Only protocol `ack` clears inflight resend state.

### Server-Push Profile

If the server may send the first `application-data` packet before it has observed any peer `v3` traffic, enable:

```properties
netty.server.assume-peer-supports-application-ack=true
```

Use this only when you know the client supports ACK framing `v3`.

### Legacy Compatibility Profile

For older clients that do not support ACK framing:

```properties
netty.server.enable-application-ack=false
netty.server.enable-application-business-ack=false
```

## ACK Semantics

- `ack` means the peer protocol layer has successfully decoded the packet.
- `business-ack` means the peer has completed business-layer dispatch for that packet.
- Outbound resend is driven only by missing protocol `ack`.
- Duplicate inbound packets are not redispatched to business logic, but the necessary receipts are resent.

## SSL Certificate Modes

### Static Files

```properties
netty.server.ssl.provider=static
netty.server.ssl.certificate=certs/server.crt
netty.server.ssl.private-key=certs/server.key
netty.server.ssl.trust-certificate=certs/ca.crt
```

### Dev Auto-Generation

```properties
netty.server.ssl.provider=dev-auto
```

### Smallstep CA

```properties
netty.server.ssl.provider=acme
netty.server.ssl.acme.ca-url=https://step-ca.internal
netty.server.ssl.acme.root-ca=certs/step-root-ca.crt
netty.server.ssl.acme.subject=mtls-server.example.com
netty.server.ssl.acme.provisioner=acme
netty.server.ssl.acme.renew-before-days=7
```

## RabbitMQ Bridge

```properties
netty.server.mq.enabled=true
netty.server.mq.node-id=node-1
spring.rabbitmq.host=localhost
```

## Configuration Reference

| Property | Default | Description |
|----------|---------|-------------|
| `netty.server.enabled` | `true` | Enable or disable starter auto-configuration |
| `netty.server.port` | `8443` | TCP listen port |
| `netty.server.business-threads` | `8` | Async business thread count |
| `netty.server.shutdown-timeout-seconds` | `30` | Graceful shutdown timeout |
| `netty.server.enable-application-ack` | `true` | Enable protocol ACK for `application-data` |
| `netty.server.enable-application-business-ack` | `false` | Enable `business-ack` receipts |
| `netty.server.assume-peer-supports-application-ack` | `false` | Pre-assume peer ACK v3 support for server-initiated push |
| `netty.server.application-ack-timeout-millis` | `1500` | Outbound ACK timeout in milliseconds |
| `netty.server.application-ack-max-retries` | `3` | Maximum resend attempts; negative means unlimited |
| `netty.server.application-dedup-cache-size` | `4096` | Inbound dedup cache size |
| `netty.server.application-dedup-ttl-seconds` | `300` | Inbound dedup retention in seconds |
| `netty.server.ssl.provider` | `static` | `static`, `dev-auto`, or `acme` |
| `netty.server.mq.enabled` | `false` | Enable RabbitMQ bridge |

## Requirements

- Java 21+
- Spring Boot 3.5+

## License

Apache License 2.0
