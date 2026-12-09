# WeChatPlus

WeChatPlus 是一个面向 Android / LSPosed 的微信增强模块项目。

## 当前版本

- 版本：0.1.0
- Android：minSdk 23，compileSdk 35
- 注入框架：Xposed API 82（可由 LSPosed 加载）
- 目标包名：`com.tencent.mm`

## 当前实现范围

当前提交是**最小可编译骨架**：包含模块入口、微信进程加载日志和一个简单的模块信息页面。尚未实现防撤回、消息时间显示等功能，也没有经过真机验证。

## 自动编译

推送到 `main` 分支后，GitHub Actions 会自动构建 Debug APK。也可以在仓库的 Actions 页面手动运行 Android Build 工作流。

构建完成后，在对应工作流运行记录的 Artifacts 中下载 `WeChatPlus-debug`。

## 风险说明

第三方模块无法保证微信账号不会受到限制。请遵守微信规则，并先使用非重要账号测试。
