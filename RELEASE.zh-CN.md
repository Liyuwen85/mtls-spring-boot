# 发布说明

## 版本策略

建议对外采用语义化版本：

- major：starter 或协议存在不兼容变化
- minor：向后兼容的新功能
- patch：向后兼容的问题修复与文档修正

## 建议标签格式

- `spring/v0.1.0`
- `spring/v0.1.1`

## 发布检查清单

1. 确认 Maven 构建和相关测试通过
2. 确认 `README`、`LOCAL-SDK-INTEGRATION`、`CHANGELOG` 已更新
3. 确认 starter 配置项和默认值已经说明
4. 确认 demo-only 默认值仍然有清晰边界
5. 创建 annotated tag
6. 基于 `CHANGELOG.md` 发布 release note

## 当前定位

这个仓库应作为 starter 加参考 demo 后端发布，而不是加固后的生产级零信任服务端。
