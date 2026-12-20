# clickingStage

[English](README.en.md)

在 Android 上预览和悬浮播放 BUG Clicker 的 `.cvclk` 角色包。项目通过 Git 子模块引用 [Clickling 1.1.0](https://github.com/yayameowmeow/clickling/tree/b5808dbd7b0a6a47f95baea1dc8aaa6a146d7e95)，由社区独立维护。

[查看功能接入与兼容性清单](COMPATIBILITY.md)

## 使用

点主页顶部的地球按钮，在简体中文和 English 之间循环切换。按钮显示下一种语言。首次启动默认跟随系统，切换后会记住选择。切换时直接更新文字，保留当前角色和悬浮窗。角色包自带的名称、台词和使用说明保留原文。

支持 ARM64、Android 10 及以上、OpenGL ES 3.0。首次启动会加载 Sproutling。点「导入.cvclk」选择本机文件（上限 32 MiB）。也可在文件管理器中点开 `.cvclk`，选择 clickingStage。若系统提供「始终」选项，可将其设为默认。部分文件管理器只传递文件编号，系统无法识别扩展名时请用应用内导入。点「选择角色」切换已导入的角色，点「显示部件」调整当前角色的可见部件或恢复默认值。

- 点「选择角色」可切换角色。向左滑动角色条目可显示「删除」，向右滑动可收起。确认删除后只移除该角色的本地副本，原始 .cvclk 文件不变。删除最后一个角色会恢复内置 Sproutling。
- 点角色包信息栏查看作者、包内角色数、台词数量及包中提供的使用说明。旧版没有保存的文件名与数量会显示为未记录。
- 角色包启用摸头时，在预览区左右来回滑动可触发表情与粒子。粒子种类、颜色、速度和自定义图片由角色包配置决定。普通连点沿用 Clickling 的按下和松开动作。
- 「悬浮窗设置」可调整角色大小（−50% 到 +50%，中间 0% 为原始大小）和不透明度（10% 到 100%），对所有角色生效。超过 80% 时标签、数值和滑条会变红，提醒你透明边缘的触摸可能被系统拦截。若系统阈值更低，会提前提示。
- 开启悬浮桌宠需要系统悬浮窗权限。点按互动，左右滑动摸头。向上滑动提起后可自由拖动，松手放下。四边都允许约半个角色移出屏幕，范围随角色大小调整。悬浮窗跟随应用进程，系统回收进程时会消失。Android 15 以下的透明边缘可能拦截触摸。
- 「音乐律动」默认关闭。默认的「播放音频」模式需要录音权限和 Android 共享授权。应用只分析允许采集的播放音频，不采集画面，不打开麦克风，也不保存或上传音频。没有悬浮桌宠时，离开主页会停止共享。再次开启时需要重新授权。
- 在「播放音频」中可随时切换 BeatNet 实验模式。它使用内置模型和 CPU 在本机识别节拍与小节重拍，传统检测器会辅助检查快歌的半速误判。关闭 BeatNet 可对比原算法。
- 也可选 Visualizer。部分设备可能没有波形，或在开启期间出现音效异常，遇到时请关闭律动。切换采集方式后需要手动重新开启。
- 紫色波形表示信号，粉点表示触发的节拍。未锁定时角色跟随重音，检测到稳定节奏后按估计的 BPM 律动。匹配度表示近期重音与节拍的吻合程度。可调灵敏度和动作幅度，锁定后还能调节拍偏移（正值提前，负值延后）。
- 角色包经系统文件选择器或文件管理器授权读取，角色与偏好保存在应用私有目录。应用没有联网权限。仓库和安装包不包含用户导入的角色包。
- 兼容程度取决于 Clickling 的导入支持和 Android 适配。支持多角色、动态部件和三个头顶挂件槽。尚未接入独立 .cvpart 导入、角色音效播放、桌面全局输入、完整编辑器及所有桌面端选项。请遵守作者授权。

## 查看报错

导入、切换、删除、互动或渲染失败时，弹窗会显示操作名称及可用的错误码、异常原文和调用栈。点击「复制报错信息」可复制当前报告。部分导入成功时会汇总缺失项，并列出最多十个跳过的角色。分享前请检查是否含有角色名或其他个人信息。

后台出现的错误会等回到主页时显示。未捕获的 Java 异常会尽量在应用私有目录留下最近一份报告，下次启动时读取并移除。报告不会自动上传。系统强制结束进程、内存耗尽或原生进程崩溃可能无法生成报告。

## GitHub Actions 构建与发布

默认使用 [Actions](https://github.com/LouisYang841/clickingstage/actions/workflows/build.yml) 编译。推送到 `main` 或在该分支选择 **Run workflow** 即可下载签名产物 `clickingstage-apk`。普通构建不会发布。

发布前更新 Android 和 Cargo 版本号、递增 versionCode，可在 `.github/releases/vX.Y.Z.md` 中准备发布说明。推送对应的 `vX.Y.Z` 标签，或从 `main` 手动运行并勾选 **publish**，任选其一。工作流核验签名和 SHA-256 后创建 Release，保留已有版本。签名由主仓库的 Actions Secrets 提供。

## 从源码构建

构建脚本默认使用 Linux x86_64 的 NDK 工具链。准备 Git、Node.js 18+、JDK 17+、近期稳定版 Rust（2024 edition）、Android SDK Platform 35、Build Tools 35.0.0 和 NDK r27 或更新版本。将 ANDROID_HOME 和 ANDROID_NDK_HOME 分别指向 SDK 和 NDK 目录。

```sh
git clone --recurse-submodules https://github.com/LouisYang841/clickingstage.git
cd clickingstage
rustup target add aarch64-linux-android
sh scripts/build.sh
adb install -r build/clickingstage-arm64-debug.apk
```

首次构建会在 build/ 下生成本地调试签名。更新同一应用请保留原签名。已克隆主仓库时可用 `git submodule update --init --recursive` 补齐依赖。

在 ARM64 Android 的 Termux 上验证过构建和运行。可通过 CC_ANDROID、CARGO、ANDROID_JAR 指定实际的 Android clang、Cargo 和平台 JAR，并将对应的 Android 构建工具加入 PATH。需要能为 aarch64-linux-android 构建的 Rust 工具链。使用本机 JDK 运行 `sh scripts/build.sh smoke` 可检查 JNI、180 帧动作和临时生成的双角色测试包。此测试不测 GPU 性能。

## 未来计划

以下是计划中的功能，目前尚未实现，也没有排期。实现时沿用现有的离线原则：不新增联网权限，角色包与偏好仍只保存在应用私有目录。

### 跟随音乐律动

用 Android 的 `android.media.audiofx.Visualizer` 读取系统正在播放的音频输出，提取低、中、高频能量和节拍，驱动角色动作。

- 创建 Visualizer 需要 `RECORD_AUDIO` 权限，只在用户明确开启「音乐律动」时申请。拒绝授权、系统不支持或没有音频输出时功能关闭，点击、摸头、拖动与现在一致。
- 律动接入现有的动作与骨骼系统：呼吸和部件摆动幅度、头身挤压拉伸、提起时的晃动，以及跟随节拍触发一次跳动或粒子爆发。映射参数希望由角色包配置，缺省值内置在播放器里，老角色包无需改动。
- 数据回调频率和粒度由系统决定，节拍检测需要在播放器侧做平滑和阈值判断。不同 ROM、蓝牙输出和静音场景下的表现可能不一致，文档会写明已实机验证的范围。
- 按下、松开、待机和台词配音等音效播放是另一件事，先做律动再考虑接入，共用音频权限时会一并说明。

### 简单物理系统

让悬浮角色真的可以被「扔」出去，并撞到屏幕边缘回弹。

- 松手时按最近的手指速度给出初速度，之后由重力、空气阻尼和边缘反弹驱动逐帧模拟，速度足够低时自然停住并回到待机动作。
- 反弹带能量损耗和角度变化，撞击时同步触发一次撞击动作与角色包提供的粒子，避免角色卡在边缘或贴着边缘抖动。
- 物理只在悬浮窗生效，预览区保持现在的固定画布行为。慢速拿起、慢速放下仍是原样，只有明显甩动才进入惯性状态。
- 位置更新沿用现有的窗口坐标方式（`Lab.place` 与 `updateViewLayout`），并遵守各系统版本的透明边缘触摸限制。允许移出屏幕的半个角色仍按现有规则裁切，回弹范围要与它保持一致。
- 抛出时窗口会持续移动，可能影响下层应用触摸和部分 ROM 的省电策略。功能提供独立开关，并在设置里说明。

## 代码结构及授权

- Cargo 直接依赖子模块的 clickling-core。scripts/prepare.cjs 按固定提交取用桌面端动作、部件和渲染代码，生成本地适配文件。更新上游时需同步审查源文件行范围和接口。
- 2026-12-20 的 Android 适配包括 Rust 场景状态、触摸事件、JNI、OpenGL ES 和悬浮窗。Android 端通过 Choreographer 调度渲染，动画时间使用单调时钟。
- 代码遵循 [GPL-3.0-or-later](LICENSE)。内置 Sproutling 美术由 yayameowmeow 创作，遵循 [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)，详见[原始授权](https://github.com/yayameowmeow/clickling/blob/1.1.0/crates/app/assets/sproutling/LICENSE.md)。
