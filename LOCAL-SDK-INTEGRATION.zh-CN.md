# Java 后端与 C++ SDK 本地联调

本文说明如何让 `mtls-spring-boot` 与同级兄弟仓库 `../mtls-sdk-cpp` 直接联调。

## 推荐目录结构

```text
mtls-sdk/
|-- mtls-sdk-cpp/
`-- mtls-spring-boot/
```

## 1. 生成本地证书

在当前仓库根目录执行：

```powershell
.\generate-certs.ps1
```

这会在 `certs/` 下生成本地开发用的 CA、服务端证书和客户端证书。

## 2. 启动 Java demo 后端

```powershell
.\start-demo-local.ps1
```

如果 `9444` 或 `18080` 被占用，脚本会自动顺延到下一个空闲端口。

## 3. C++ SDK 连接参数

如果你在同级兄弟仓库 `../mtls-sdk-cpp` 中运行 demo 或测试，常见参数如下：

```text
host=localhost
port=9444
ca_cert_path=../mtls-spring-boot/certs/ca.crt
client_cert_path=../mtls-spring-boot/certs/client.crt
client_key_path=../mtls-spring-boot/certs/client.key
enable_protocol_framing=true
```

## 4. 兼容回归测试

在 `mtls-sdk-cpp` 仓库中执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\windows_run_java_backend_compat_tests.ps1
```

脚本默认优先读取 `MTLS_JAVA_BACKEND_ROOT`，否则自动查找同级兄弟目录 `../mtls-spring-boot`。

## 5. Demo 安全说明

- `certs/` 下的证书和私钥仅用于本地开发
- demo 默认 token、admin token、activation code 仅用于本地联调
- 不要把这些默认值直接搬到生产环境
