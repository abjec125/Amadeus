# Amadeus

一个面向类原生 Android 的 LSPosed 模块。在 [NativeComplements](https://github.com/AIXINJUELUOAI/NativeComplements) 的基础上，加入了长按识屏、类澎湃小窗、全铺桌面与多选编辑、Dock 栏等功能，并把管理界面重新设计成简洁的 Material You 风格。

> 本项目是 [NativeComplements](https://github.com/AIXINJUELUOAI/NativeComplements) 的 fork，遵循其 Apache-2.0 协议。修改与新增部分见 [NOTICE.md](NOTICE.md)。

---

## 功能

### 长按识屏
- 长按图片/文字触发识别，可选**系统原生识屏**或**模块内置识屏**两种方案。
- 长按时长 0.1–5 秒可调，灵敏度四档（低 / 中 / 高 / 极高）。
- 可拦截应用长按菜单、长按后弹出建议按钮、关闭长按振动。
- 支持排除指定应用；识屏面板关闭后自动返回原应用。
- 可在小黑盒等第三方 App 内使用（在 LSPosed 中勾选对应作用域）。

### 桌面
- **全铺桌面**：可将所有已安装应用自动铺满桌面主页，按网格排列、左右滑动翻页，无需逐个从抽屉拖出；通过 shell/adb 等方式新装的应用也会自动添加到桌面。
- **抽屉模式开关**：可关闭抽屉模式，去掉上划进入 All Apps 抽屉的入口。
- **多选编辑**：长按桌面空白处进入多选，勾选后支持全选、批量移出桌面与批量卸载；移出桌面仅在抽屉模式下可用，防止误操作。可用"长按编辑"开关控制是否启用。
- **多任务清除按钮**：自定义"全部清除"按钮，支持移到底部、常驻显示、水平居中，以及文字、尺寸与毛玻璃背景调节。

### Dock 栏
- 在桌面底部显示可自定义的 Dock 栏。
- 支持实时高斯模糊（壁纸滚动时实时跟随）与液态玻璃效果（顶部高光 + 边缘描边）。
- 托盘高度、圆角、不透明度与底色均可调节。

### 小窗
- 基于系统 freeform 的真实任务小窗，提供类澎湃小窗的使用体验。
- 角落热区呼出、小白条上划触发；拖动把手移动、双击还原全屏、右下角缩放。
- 触发限制：横屏/键盘禁用、指定应用禁用。
- 诊断与恢复：后端连接状态、测试与恢复入口。

### 锁屏
- 锁屏相机快捷方式：通过"覆盖系统触发方式"与"长按触发"开关，自由切换锁屏相机图标是长按触发还是单击直接打开。

### 其他
- 管理界面：主页状态、设置、关于。
- 支持深色模式跟随系统、动态取色。
- 主页显示 Root 授权状态、Hook 类型、框架版本等设备信息。

---

## 安装要求

- 设备已 **root**，并安装支持现代 libxposed API（101+）的 **LSPosed（Zygisk）**。
- 主要针对 **Android 17 / API 37** 类原生系统适配；最低安装 Android 14，但能安装不代表所有功能可用。
- 不同 ROM 的系统接口有差异，不保证所有机型可用。

## 安装步骤

1. 安装本项目的 APK。
2. 在 LSPosed 中启用 **Amadeus** 模块。
3. 勾选作用域：至少需要 `system`（系统框架）与 `android`；识屏需要在目标 App（如微信、小黑盒）中生效则勾选对应包名；桌面 / Dock 栏 / 多任务功能需要勾选系统桌面（如 `com.google.android.apps.nexuslauncher`）。
4. **重启手机**，让 hook 注入。
5. 打开 Amadeus，按需开启功能。

> 更新模块后同样需要重启。升级请使用相同签名的 APK，不要先卸载，以免丢失设置。

---

## 构建

```bash
./gradlew :app:assembleWindowDebug
```

产物位于 `app/build/outputs/apk/window/debug/`。需要 Android SDK 与 JDK 环境。

---

## 致谢

- 本项目 fork 自 [AIXINJUELUOAI/NativeComplements](https://github.com/AIXINJUELUOAI/NativeComplements)（Apache-2.0）。
- 小窗的部分尺寸常量与手势阈值的设计参考了 [SunOS-Project / Nameless-AOSP](https://github.com/SunOS-Project/android_sun-sdk)（Apache-2.0），详见 [NOTICE.md](NOTICE.md)。
- 图标使用 Google Material Symbols Rounded（Apache-2.0）。

完整第三方声明与来源链接见 [NOTICE.md](NOTICE.md)。

---

## 许可

本项目遵循 **Apache License 2.0**。你可以自由使用、修改、分发，包括商业用途，但需要：

- 保留本项目的 LICENSE 与 NOTICE 文件；
- 在修改过的文件中标注修改说明；
- 不得使用原作者或贡献者的名义为衍生项目背书。

详见 [LICENSE](LICENSE)。
