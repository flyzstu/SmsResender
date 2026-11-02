# 短信转发 App（SmsForwarder）开发计划

> 项目目标：一个遵循现代 Android 开发规范的短信转发应用。
> 开始时间：2026-10-25 上午；验收时间：当日下午 13:00 左右。

## 一、技术选型（现代 Android 规范）

| 维度 | 选型 | 说明 |
|---|---|---|
| 语言 | Kotlin 2.0 | 全部代码使用 Kotlin |
| UI | Jetpack Compose + Material 3 | 单 Activity、声明式 UI、支持深色模式与动态取色 |
| 架构 | MVVM + Repository + 单向数据流 | ViewModel 暴露 `StateFlow`，UI 只消费状态与事件 |
| 异步 | Kotlin 协程 / Flow | 数据库、网络全部挂起函数化 |
| 持久化 | Room | 短信记录、过滤规则，DAO 返回 `Flow` 实现响应式刷新 |
| 配置 | Jetpack DataStore (Preferences) | 转发 API 配置持久化 |
| 后台任务 | WorkManager | 转发请求入队、断网等待、指数退避自动重试 |
| 网络 | OkHttp | 通用 HTTP API 转发 |
| 依赖管理 | Gradle KTS + Version Catalog (libs.versions.toml) | 现代构建配置 |
| 依赖注入 | 轻量手动 DI（AppContainer） | 规模小，避免注解处理器额外负担 |
| 质量 | JUnit 单元测试（规则匹配、模板渲染） | 核心逻辑纯 JVM 可测 |

## 二、功能需求 → 设计映射

1. **能查看被转发短信**
   - 「消息」页：所有收到短信的时间线，每条带转发状态徽章（待转发 / 已转发 / 转发失败 / 未匹配）。
   - 顶部统计 + 状态筛选（全部/待转发/已转发/失败/未匹配），点击查看详情（完整内容、命中规则、错误信息、服务端响应摘要）。
   - 支持单条重试/手动转发、删除、清空、从系统收件箱导入最近 20 条（便于验收测试）。

2. **能设定过滤规则**
   - 「规则」页：白名单/黑名单两类规则，规则条件 = 发送者关键词 + 内容关键词（均可留空表示不限），支持正则、独立启停。
   - 总开关「转发全部短信」：开启后全部转发（黑名单仍拦截）；关闭后仅转发命中白名单的短信（黑名单始终优先）。

3. **能通过通用 API 转发短信**
   - 「设置」页：自定义 HTTP API（POST/GET/PUT），可配置 URL 模板、请求头（每行 `Key: Value`）、Body 模板。
   - 变量：`{sender}`（发信人）、`{text}`（正文）、`{receiver}`（卡槽手机号）、`{simSlot}`（卡槽）、`{simName}`（卡名）、`{model}`（设备型号）、`{time}`、`{timestamp}`；无别名无后缀；智能上下文转义（JSON/URL/Plain）。
   - 内置预设：通用 JSON、GET 查询、Bark、Server酱、钉钉机器人、飞书机器人。
   - 「发送测试请求」按钮即时验证配置。

4. **能实现全部转发功能**
   - 端到端链路：系统短信广播 `SmsReceiver` → 规则引擎决策 → 存库 → WorkManager 入队 → OkHttp 转发 → 结果回写 → 失败自动重试（指数退避，可配次数）→ 最终失败可发起系统通知并在列表中重试。
   - 断网自动等待网络恢复（NetworkType.CONNECTED 约束）。

## 三、里程碑

| 里程碑 | 内容 | 状态 |
|---|---|---|
| M1 | 工程脚手架：Gradle KTS、版本目录、清单、资源、主题 | ✅ |
| M2 | 数据层：Room 实体/DAO/数据库、DataStore 设置仓库 | ✅ |
| M3 | 核心引擎：规则匹配、模板渲染、HTTP 转发、Worker、SmsReceiver、手动 DI | ✅ |
| M4 | UI：底部导航、消息页、规则页、设置页、权限引导、导入短信 | ✅ |
| M5 | 单元测试：RuleMatcher、TemplateRenderer | ✅ |
| M6 | 构建：安装 JDK17/Gradle，`assembleDebug` 出 APK 并修复问题 | ✅ |
| M7 | 文档：README（构建/使用/验收清单） | ✅ |

## 四、验收标准

- [ ] APK 可构建（`app/build/outputs/apk/debug/app-debug.apk`）
- [ ] 授予短信权限后，收到短信会自动出现在消息列表并按规则转发
- [ ] 规则可增删改查、启停，白/黑名单与「转发全部」逻辑正确（有单元测试佐证）
- [ ] 通用 API 模板渲染正确（JSON/URL 转义有单元测试佐证），测试按钮可验证
- [ ] 失败自动重试并可手动重试；转发状态全程可见
