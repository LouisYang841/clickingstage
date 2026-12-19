# clickingStage

在 Android 上预览和悬浮播放 BUG Clicker 的 `.cvclk` 角色包。项目通过 Git 子模块引用 [Clickling 1.1.0](https://github.com/yayameowmeow/clickling/tree/b5808dbd7b0a6a47f95baea1dc8aaa6a146d7e95)，由社区独立维护。

[查看功能接入与兼容性清单](COMPATIBILITY.md)

## 使用

支持 ARM64、Android 10 及以上、OpenGL ES 3.0。首次启动会加载 Sproutling。点「导入.cvclk」选择本机文件（上限 32 MiB）。点「选择角色」切换已导入的角色，点「显示部件」调整当前角色的可见部件或恢复默认值。

- 点「选择角色」可切换角色。向左滑动角色条目可显示「删除」，向右滑动可收起。确认删除后只移除该角色的本地副本，原始 .cvclk 文件不变。删除最后一个角色会恢复内置 Sproutling。
- 点角色包信息栏查看作者、包内角色数、台词数量及包中提供的使用说明。旧版没有保存的文件名与数量会显示为未记录。
- 角色包启用摸头时，在预览区左右来回滑动可触发表情与粒子。粒子种类、颜色、速度和自定义图片由角色包配置决定。普通连点沿用 Clickling 的按下和松开动作。
- 「悬浮窗设置」可调整角色大小（−50% 到 +50%，中间 0% 为原始大小）和不透明度（10% 到 100%），对所有角色生效。超过 80% 时标签、数值和滑条会变红，提醒你透明边缘的触摸可能被系统拦截。若系统阈值更低，会提前提示。
- 开启悬浮桌宠需要系统悬浮窗权限。点按互动，左右滑动摸头。向上滑动提起后可自由拖动，松手放下。四边都允许约半个角色移出屏幕，范围随角色大小调整。悬浮窗跟随应用进程，系统回收进程时会消失。Android 15 以下的透明边缘可能拦截触摸。
- 角色包经系统文件选择器读取，角色与偏好保存在应用私有目录。应用没有联网权限。仓库和安装包不包含用户导入的角色包。
- 兼容程度取决于 Clickling 的导入支持和 Android 适配。支持多角色、动态部件和三个头顶挂件槽。尚未接入独立 .cvpart 导入、声音、桌面全局输入、完整编辑器及所有桌面端选项。请遵守作者授权。

## 查看报错

导入、切换、删除、互动或渲染失败时，弹窗会显示操作名称及可用的错误码、异常原文和调用栈。点击「复制报错信息」可复制当前报告。部分导入成功时会汇总缺失项，并列出最多十个跳过的角色。分享前请检查是否含有角色名或其他个人信息。

后台出现的错误会等回到主页时显示。未捕获的 Java 异常会尽量在应用私有目录留下最近一份报告，下次启动时读取并移除。报告不会自动上传。系统强制结束进程、内存耗尽或原生进程崩溃可能无法生成报告。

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

## 代码结构及授权

- Cargo 直接依赖子模块的 clickling-core。scripts/prepare.cjs 按固定提交取用桌面端动作、部件和渲染代码，生成本地适配文件。更新上游时需同步审查源文件行范围和接口。
- 2026-12-20 的 Android 适配包括 Rust 场景状态、触摸事件、JNI、OpenGL ES 和悬浮窗。Android 端通过 Choreographer 调度渲染，动画时间使用单调时钟。
- 代码遵循 [GPL-3.0-or-later](LICENSE)。内置 Sproutling 美术由 yayameowmeow 创作，遵循 [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)，详见[原始授权](https://github.com/yayameowmeow/clickling/blob/1.1.0/crates/app/assets/sproutling/LICENSE.md)。
