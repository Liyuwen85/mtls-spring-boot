# mTLS Spring Boot Demo

A demo application that shows how to use `mtls-spring-boot-starter` to build an mTLS TCP server.

## What This Demo Includes

- `EchoPacketListener` for sync echo replies
- `LoggingPacketListener` for async business logging
- `PushController` for simple server-initiated text push over HTTPS
- Pre-configured `application.properties`
- Local certificate generation script
- Default ACK request/response profile

## Prerequisites

- Java 21+
- `mtls-spring-boot-starter` installed into the local Maven repository

## Setup

### 1. Install the Starter

```bash
cd ../mtls-spring-boot-starter
mvn install
```

### 2. Generate Test Certificates

```bash
cd certs
bash generate-certs.sh
```

Or switch to dev auto-generation mode:

```properties
netty.server.ssl.provider=dev-auto
```

### 3. Demo ACK Profile

The demo enables this profile by default:

```properties
netty.server.enable-application-ack=true
netty.server.enable-application-business-ack=true
netty.server.assume-peer-supports-application-ack=false
netty.server.application-ack-timeout-millis=1500
netty.server.application-ack-max-retries=3
```

Notes:

- This is the recommended profile when the client sends the first request and the server replies.
- If you add server-initiated push traffic before any inbound `v3` packet is seen, set `netty.server.assume-peer-supports-application-ack=true`.
- For legacy clients, disable both ACK-related switches.

### 4. Run

```bash
mvn spring-boot:run
```

The demo starts:

- TCP `8443` for the mTLS Netty server
- HTTP `18443` for Actuator health

### 5. Health Check

```bash
curl -k https://localhost:18443/actuator/health
```

### 6. Push API

List current TCP clients connected to the Netty server:

```bash
curl -k https://localhost:18443/api/push/clients
```

Broadcast a text packet to all active clients:

```bash
curl -k -X POST https://localhost:18443/api/push/text \
  -H "Content-Type: application/json" \
  -d "{\"message\":\"hello from server\"}"
```

Push a text packet to a specific channel:

```bash
curl -k -X POST https://localhost:18443/api/push/text \
  -H "Content-Type: application/json" \
  -d "{\"channelId\":\"<long-channel-id>\",\"message\":\"hello one client\"}"
```

Related demo properties:

```properties
demo.push.enabled=true
demo.push.max-bytes=65536
```

Notes:

- `channelId` can be copied from `GET /api/push/clients`.
- When ACK tracking is active, the response includes the assigned protocol `packetId`.
- The push API is demo-only and is not intended as a production control plane.

## Project Structure

```text
mtls-spring-boot-demo/
|-- src/main/java/com/example/demo/
|   |-- Application.java
|   `-- listener/
|-- src/main/resources/
|   |-- application.properties
|   `-- logback.xml
`-- certs/
```

## License

Apache License 2.0
