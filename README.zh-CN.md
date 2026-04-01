# mtls-spring-boot

这是“企业级零信任体系通信框架”的服务端侧 Spring Boot 工作区。

它包含：

- 可复用的 Spring Boot starter
- 用于本地联调的参考 demo 后端
- 本地证书生成脚本
- 精简后的联调与发布文档

[English README](README.md)  
[本地联调说明](LOCAL-SDK-INTEGRATION.zh-CN.md)  
[发布说明](RELEASE.zh-CN.md)  
[变更记录](CHANGELOG.md)

[相关工程: mtls-sdk-cpp](https://github.com/Liyuwen85/mtls-sdk-cpp)

## 仓库结构

- `mtls-spring-boot-starter/`：可复用的 Spring Boot starter
- `mtls-spring-boot-demo/`：基于 starter 的参考 demo 后端
- `certs/`：本地开发证书目录
- `start-demo-local.ps1` / `start-demo-local.cmd`：本地启动脚本

## 仓库定位

这个仓库是“企业级零信任体系通信框架”的服务端侧参考实现。

它主要用于：

- 与 `mtls-sdk-c++` 本地联调
- 协议验证
- ACK 互通测试
- 短期证书申请实验
- 参考实现学习

它不是完整的生产级零信任平台。

## 快速开始

```powershell
.\generate-certs.ps1
.\mvnw.cmd -q -DskipTests package
.\start-demo-local.ps1
```

如果证书缺失，启动脚本会自动生成本地开发证书。

## 默认端口

- TCP mTLS 服务端：`9444`
- HTTPS 管理与 enrollment 端口：`18080` 或下一个空闲端口

## 与 SDK 的配套关系

推荐目录结构：

```text
mtls-sdk/
|-- mtls-sdk-cpp/
`-- mtls-spring-boot/
```

这样 `mtls-sdk-c++` 中的 Java 后端兼容脚本会自动找到这个兄弟仓库。

## Demo 安全边界

- demo enrollment token 和 activation code 仅用于本地开发
- `certs/` 下生成的证书和私钥不能用于生产
- demo push API 和 admin issuance 只是参考能力，不是加固后的生产控制面

## 模块文档

- [Starter README](mtls-spring-boot-starter/README.md)
- [Starter 中文说明](mtls-spring-boot-starter/README_zh.md)
- [Demo README](mtls-spring-boot-demo/README.md)
- [Demo 中文说明](mtls-spring-boot-demo/README_zh.md)
- [本地联调说明](LOCAL-SDK-INTEGRATION.zh-CN.md)

## 联系方式

如需技术交流或合作沟通：`doveyh@foxmail.com`

## 许可证

采用 Apache-2.0，见 [LICENSE](LICENSE)。
