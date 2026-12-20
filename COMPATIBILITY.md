# Android 播放兼容性

本次核对以 clickingStage 0.12.0 和 [Clickling 1.1.0](https://github.com/yayameowmeow/clickling/tree/b5808dbd7b0a6a47f95baea1dc8aaa6a146d7e95) 为准。表格记录了源代码的接入范围。自动测试覆盖的项目列在下方，未逐包验证 BUG Clicker 的行为。

| 范围 | Android 已接入 | 差异或缺口 |
| --- | --- | --- |
| 导入与选择 | core 的 .cvclk 导入、多个角色、删除角色、作者信息、按角色保存部件开关 | 单文件上限 32 MiB，未接独立 .cvpart、编辑和导出。包中存在某字段并不代表播放器会用到它 |
| 图像和动作 | 图层顺序、头身姿势与过渡、呼吸、眨眼、按下和松开、长按抖动、提起摆动、落地、摸头、挂件与骨骼部件 | 未接 eyes.rs 的视线跟随、离席睡眠和唤醒。支持角色缩放，未提供镜像和锁定菜单 |
| 摸头 | petOn、petArea、实体像素判定、表情、fx.rs 粒子与自定义图片 | 预览和悬浮窗均可直接左右来回滑动，无需长按。普通点击沿用 press / release，没有额外的连点阈值 |
| 台词 | lines、patLines、idleLines，顺序和防重复选取、摸头间隔、待机计时 | 使用 Android 文本框，未接完整气泡主题、装饰图片、自带字体、逐条样式、语音时长同步及提醒队列。分段文本合并显示 |
| 音乐律动 | 播放音频采集或 Visualizer、Clickling FFT 与六频段分析、Android 端节拍追踪、可选 BeatNet 神经网络（仅播放音频模式）、beatMotion、眨眼、部件与挂件联动 | 检测范围 50～220 BPM。重音不规律时不会强制跟拍。播放器可能限制采集，Visualizer 可能影响音效 |
| 角色声音 | 无 | 按下、松开、待机音效、台词配音、变调和音量控制尚未接入 |
| 输入与悬浮 | 点击、上滑提起后自由拖动、左右滑动摸头、固定大小画布 | 桌面全局键鼠反应、径向菜单、像素级窗口穿透未接入。Android 15 及以上仅中央矩形接收触摸，外缘允许透传。较早系统的透明边缘可能接收触摸 |
| 桌面工具 | 同一时间选择一个角色悬浮 | 无多角色同时悬浮、提醒、轮换、录制、工作室和全局设置面板 |

### 对照入口

- scripts/prepare.cjs 选取上游 pet.rs 中的动画、事件和绘制方法。native/events.inc 与 native/state.inc 实现 Android 的事件入口和状态。审核升级时应检查源代码范围以及替换结果。
- native/library.rs 负责导入、角色选择和部件可见性。android/java/Lab.java 和 Player.java 负责手势、窗口和气泡。
- 在 ARM64 Android 上运行 `sh scripts/build.sh smoke` 可检查手势方向与锁定、临时生成的双角色包、部件默认值与切换、删除与恢复、待机和摸头台词计时、180 帧运动、摸头表情与粒子状态。系统触摸分发与实际 GPU 绘制需要另行实机检查。

### 悬浮窗触摸

Android 会按整个悬浮窗的不透明度检查穿过透明空白处的触摸。在 Android 15 及以上，应用默认按系统的 [getMaximumObscuringOpacityForTouch](https://developer.android.com/reference/android/hardware/input/InputManager#getMaximumObscuringOpacityForTouch()) 限制窗口不透明度，所以悬浮角色会比预览稍透。可在「悬浮窗设置」调整不透明度，超过默认值可能再次触发系统提示。应用不修改系统设置。下层应用仍可自行拒绝被遮挡的触摸，多个悬浮窗重叠也可能影响触摸。
