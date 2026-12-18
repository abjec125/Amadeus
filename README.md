# Amadeus

一个面向类原生 Android 的 LSPosed 模块。在 [NativeComplements](https://github.com/AIXINJUELUOAI/NativeComplements) 的基础上，加入了长按识屏、类澎湃小窗等功能，并把管理界面重新设计成简洁的 Material You 风格。

> 本项目是 [NativeComplements](https://github.com/AIXINJUELUOAI/NativeComplements) 的 fork，遵循其 Apache-2.0 协议。修改与新增部分见 [NOTICE.md](NOTICE.md)。

---

## 功能

### 长按识屏
- 长按图片/文字触发识别，可选**系统原生识屏**或**模块内置识屏**两种方案。
- 长按时长 0.1–5 秒可调，灵敏度四档（低 / 中 / 高 / 极高）。
- 可拦截应用长按菜单、长按后弹出建议按钮、关闭长按振动。
- 支持排除指定应用；识屏面板关闭后自动返回原应用。
- 可在小黑盒等第三方 App 内使用（在 LSPosed 中勾选对应作用域）。

### 小窗 / 多任务
- 基于系统 freeform 的真实任务小窗，提供类澎湃小窗的使用体验。
- 角落热区呼出、小白条上划触发；拖动把手移动、双击还原全屏、右下角缩放。
- 触发限制：横屏/键盘禁用、指定应用禁用。
- 诊断与恢复：后端连接状态、测试与恢复入口。

### 桌面 / 多任务
- **全铺桌面**：所有已安装 App 自动铺到原生桌面（保留壁纸、Dock、搜索栏与日期组件），按包名去重、不重复添加。
- **多选编辑**：桌面图标批量选中、移动与整理。
- **Dock 栏**：实时毛玻璃 / 液态玻璃、高度与颜色可调。
- **多任务**：最近任务「全部清除」按钮位置、底部距离可调。

### 锁屏 / 系统界面
- **锁屏快捷方式**：相机快捷方式的「长按 / 点一下」切换。
- **电源键亮屏动画起点**：自定义「从电源键向外扩散」亮屏动画的扩散原点（屏幕长边百分比），附可视化预览。
- **音量条高度**：开关 + 滑块自由调整类原生音量条的垂直位置，视觉与触摸命中同步跟随。

### Amadeus 互传
- 在系统分享面板选择「Amadeus 互传」发送文件；用通知栏磁贴「电话微波炉（暂定）」一键开启接收。
- 兼容互传联盟协议，可与小米 / OPPO / vivo 等接入互传联盟的设备互通。
- 接收进度以状态栏胶囊通知显示，「选择设备」页为透明浮层。

### KSU 防冻模块
- 首次启动检测到 KernelSU 防冻模块缺失时弹窗引导，同意后自动安装（`amadeus_antifreeze`）。

### 其他
- 管理界面：主页状态、设置、关于。
- 支持深色模式跟随系统、动态取色、模块背景（桌面壁纸 / 自定义壁纸）。
- 主页显示 Root 授权状态、Hook 类型、框架版本等设备信息。
- 热重载：不重启即可重新载入当前 hook 配置。

---

## 安装要求

- 设备已 **root**，并安装支持现代 libxposed API（101+）的 **LSPosed（Zygisk）**。
- 主要针对 **Android 17 / API 37** 类原生系统适配；最低安装 Android 14，但能安装不代表所有功能可用。
- 不同 ROM 的系统接口有差异，不保证所有机型可用。

## 安装步骤

1. 安装本项目的 APK。
2. 在 LSPosed 中启用 **Amadeus** 模块。
3. 勾选作用域：至少需要 `system`（系统框架）与 `android`；识屏需要在目标 App（如微信、小黑盒）中生效则勾选对应包名。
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
- **Amadeus 互传**功能基于 [kmod-midori/CatShare](https://github.com/kmod-midori/CatShare) 与 [HotKids/EasyShare](https://github.com/HotKids/EasyShare) 两个开源项目的代码实现（均为 MIT，版权归原作者 Midori Kochiya 所有），在其基础上适配了 Root 获取 P2P MAC、胶囊进度通知与透明选设备页。感谢原作者与贡献者。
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
