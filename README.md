# SmsResender 短信转发

一个遵循现代 Android 开发规范的短信转发 App：收到短信后按过滤规则通过通用 HTTP API 转发到任意服务端（Webhook / Bark / Server酱 / 钉钉 / 飞书等）。

开发计划见 [PLAN.md](PLAN.md)。

## 功能

- **查看被转发短信**：消息页展示所有到达短信，带转发状态（待转发 / 已转发 / 转发失败 / 未匹配）、统计与筛选；详情含完整内容、命中规则、错误信息与服务端响应；支持重试、手动转发、删除、清空、从系统收件箱导入最近 20 条。
- **过滤规则**：白名单 / 黑名单两类规则；条件 = 发送者关键词 + 内容关键词（可留空=不限），支持正则（忽略大小写，保存时校验）；可单独启停；总开关「转发全部短信」开启后全转（黑名单仍拦截），关闭后仅转发命中白名单的短信。
- **通用 API 转发**：自定义 HTTP 方法（POST/GET/PUT）、URL 模板、请求头、Body 模板；8 个标准变量：`{sender}`（发信人）、`{text}`（短信正文）、`{receiver}`（卡槽手机号）、`{simSlot}`（卡槽编号）、`{simName}`（卡槽名）、`{model}`（设备型号）、`{time}`（接收时间）、`{timestamp}`（时间戳）；智能上下文转义（JSON 自动转义双引号及内联换行、URL 自动编码、普通文本原样替换）；内置常用预设一键填入；「发送测试」即时验证。
- **完整转发链路**：系统短信广播 → 规则决策 → 入库 → 支持「goAsync 即时转发」与「默认 WorkManager 队列调度」双模式（等待网络 + 指数退避自动重试，可配 1~8 次）→ 结果回写 → 最终失败可发系统通知并手动重试。

## 技术栈

Kotlin 2.0 · Jetpack Compose + Material 3（单 Activity、动态取色、深色模式）· MVVM + StateFlow 单向数据流 · Room · DataStore · WorkManager · OkHttp · 协程/Flow · Version Catalog · 手动 DI · JUnit 单元测试

## 构建与安装

要求 JDK 17+ 与 Android SDK（compileSdk 35）。也可以直接用 Android Studio 打开本项目。

```bash
./gradlew :app:assembleDebug        # 或在 Android Studio 中 Run
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

安装到已连接的设备/模拟器：

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

## 使用步骤（验收清单）

1. 安装并启动 App，在「消息」页点击**授予**短信及电话权限（RECEIVE_SMS / READ_SMS / READ_PHONE_STATE / READ_PHONE_NUMBERS）。
2. 在「设置」页配置转发 API（或点预设一键填入，替换其中的 Key/Token），点**发送测试**确认服务端收到，再点**保存设置**。
3. 验证转发：无需真实短信也可测试——「消息」页右上角**导入**按钮会从系统收件箱导入最近 20 条并走完整转发链路；真实短信到达时同样自动触发。
4. 验证规则：在「规则」页添加白名单（如内容关键词 `验证码`）后关闭「转发全部」，导入/接收短信，只有命中的会被转发，未命中的标记为「未匹配」；黑名单命中的标记同样不转发。
5. 验证重试：把 URL 改成一个不可达地址，转发失败后会自动重试（消息详情可见尝试次数与错误信息），失败结束有系统通知；改回正确 URL 后在详情里点**重试转发**即可补发。

## 注意事项

- App 安装后需**成功启动过一次**，系统才会向其投递短信广播（Android 对停用态应用的限制）。
- 部分国产 ROM（MIUI/EMUI 等）需在系统设置中允许本 App **后台自启动、无限制省电**，否则息屏后广播可能被拦截。
- 无需设为默认短信应用；`SMS_RECEIVED` 广播对所有持权应用可见。

## 项目结构

```
app/src/main/java/com/example/smsforwarder/
├── MainActivity.kt / SmsForwarderApp.kt     # 单 Activity 入口、Application
├── di/AppContainer.kt                       # 手动 DI 容器 + 收件入口 + 入队
├── data/
│   ├── db/{Entities,Daos,AppDatabase}.kt    # Room：消息表、规则表
│   ├── SettingsRepository.kt                # DataStore：转发配置
│   └── model/Model.kt                       # ForwardStatus / RuleType
├── core/
│   ├── RuleMatcher.kt                       # 白/黑名单规则决策（纯 Kotlin，可测）
│   ├── TemplateRenderer.kt                  # 占位符模板渲染（纯 Kotlin，可测）
│   ├── HttpForwarder.kt                     # 通用 HTTP 转发
│   └── ForwardEngine.kt                     # 执行转发并回写状态
├── sms/SmsReceiver.kt                       # SMS_RECEIVED 广播接收
├── work/ForwardWorker.kt                    # WorkManager 转发任务（重试）
├── notify/FailureNotifier.kt                # 失败系统通知
└── ui/
    ├── SmsApp.kt                            # 底部导航 + ViewModel 工厂
    ├── home/                                # 消息页：列表/筛选/详情/导入
    ├── rules/                               # 规则页：增删改查/启停/转发全部
    ├── settings/                            # 设置页：API 配置/预设/测试
    └── theme/                               # Material 3 主题
app/src/test/                                # RuleMatcher / TemplateRenderer 单元测试
```
