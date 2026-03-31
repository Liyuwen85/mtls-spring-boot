# mtls-spring-boot v0.1.0 发布说明

发布日期：2026 年 3 月 31 日

## 概要

这是 `mtls-spring-boot` 的首个公开版本。它是“企业级零信任体系通信框架”的服务端侧实现。

## 主要亮点

- 可复用的 Spring Boot mTLS TCP 服务端 starter
- 用于本地联调的参考 demo 后端
- TLS 1.3 双向认证支持
- 应用层 ACK、重发、去重与可选业务回执语义
- 分帧、压缩、心跳与服务端主动推送支持
- 证书申请、续签、恢复、激活码等 demo 流程
- 本地证书生成脚本与本地启动脚本
- 可与 `mtls-sdk-c++` 形成配套联调路径

## 本次发布包含

- `mtls-spring-boot-starter`
- `mtls-spring-boot-demo`
- 本地 SDK 联调说明
- 发布与仓库治理文档
- 本地开发与验证辅助脚本

## 兼容性说明

- 配套客户端仓库为 `mtls-sdk-c++`
- 推荐本地目录结构为同级兄弟仓库：
  `../mtls-sdk-cpp` 和 `../mtls-spring-boot`
- demo 模块主要用于互通验证与参考使用
- 本地证书按需生成，不作为发布资产直接提交

## 已知限制

- 这个仓库是 starter 加参考后端，不是加固后的生产级零信任服务端
- demo enrollment token、activation code、admin issuance 都属于本地开发默认值
- 真正生产环境仍需要独立完成安全加固、密钥管理与运维控制

## 升级说明

- 这是首个公开版本，因此不存在旧的公开版本升级路径
- 建议首个标签使用 `spring/v0.1.0`
