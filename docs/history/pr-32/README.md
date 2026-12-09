# 旧版 Compose 首轮验收与恢复

本页记录 `imal1/TVBoxOS` 的 PR #32 和该版的模拟器验收。`TVBoxOS_O` 的迁入基线是 GitCode `main` 的 `e8c12d2bf408feb129857e577803d918e613482f` 加 26 项本地改动。迁入时 `_O` 工作树的包名为 `com.github.tvbox.osc`，minSdk 16、targetSdk 26、Gradle wrapper 9.9.1。以下测试只覆盖旧版产物，`_O` 的功能与性能需要单独验收。

## 交接与证据

| 版本 | 用途与识别方式 |
| --- | --- |
| [PR #32 原始交接](handoff.md) | 来自提交 `86ff6b547a5f47cdac141ff7aa191d21fd09fb7f` 的 `docs/handoff.md`，保留当时的 PR 堆栈、源码路径、构建说明和 #16 决策。文中的容器路径和 PR 状态对应原环境、原时间。 |
| [首测基线](../../../../TVBoxOS-验收交付-097c_kch/验收基线.md) | #1–#11、#26 逐票结论与按键路径。原始 `java64 debug` APK SHA-256 为 `041fcac9311f2c8576886fd323257f89ae65dea9a832a15f754e90e79093b333`。 |
| [T3 中间包](../../../../TVBoxOS-验收交付-097c_kch/T3复测.md) | 记录首次修复后仍有的网页状态、搜索错误计数和慢配置问题。APK SHA-256 为 `3cfa1baaa9769f162abf7dcd20f72c4e6e3947c5fd52faa433e1424558183f5c`。 |
| [T5 最终复测](../../../../TVBoxOS-验收交付-097c_kch/T5最终复测.md) | 最终 APK 与当时设备上的 `base.apk` SHA-256 均为 `8afd9e034bcabedc7a04d376099f402e33dcc5a6252a0b3282f4aedb0e564a1a`。报告中的截图、视频、HTTP/DOM 记录及服务日志均按文件名在同一交付目录查找。 |

持久交付目录与 `_O` 并列。旧报告中的 `/tmp/tvbox-acceptance-evidence/` 是当时的取证路径，查历史证据时使用持久目录内的同名文件。换机器时保留此相对布局或更新这三个入口。[完整交付](../../../../TVBoxOS-验收交付-097c_kch/) · [最终 APK](../../../../TVBoxOS-验收交付-097c_kch/app-java64-debug.apk) · [遥控焦点短录](../../../../TVBoxOS-验收交付-097c_kch/t5-focus.mp4) · [搜索请求记录](../../../../TVBoxOS-验收交付-097c_kch/t5-fixture.log)

## 在独立目录还原 13 个文件

从 `_O` 根目录运行以下命令。`source.git` 是本机独立保全的 Git 对象库；另一来源为 `https://github.com/imal1/TVBoxOS.git`。补丁只适用于下列 PR 提交。

```sh
(
  set -eu
  docs="$PWD/docs/history/pr-32"
  base=86ff6b547a5f47cdac141ff7aa191d21fd09fb7f
  source_git="$PWD/../TVBoxOS-迁移保全-RB341896F/source.git"
  restore_dir=$(mktemp -d)
  git clone --no-local --no-checkout "$source_git" "$restore_dir/repro"
  cd "$restore_dir/repro"
  git fetch origin "$base"
  git checkout --detach "$base"
  test "$(git rev-parse HEAD)" = "$base"
  test "$(shasum -a 256 "$docs/t5-final.patch" | cut -d ' ' -f 1)" = ab567f31757a874d9e3e0858dd1bc3ad91d3ae47ae3d27d83c8da01f8be107e9
  git apply --check "$docs/t5-final.patch"
  git apply "$docs/t5-final.patch"
  shasum -a 256 -c "$docs/t5-files.sha256"
  git diff --binary | cmp - "$docs/t5-final.patch"
  pwd
)
```

最后输出的目录是还原后的工作树。若要在该目录构建旧版，按交接准备 JDK 17、SDK 37、UTF-8 环境，运行 `sh gradlew :app:assembleJava64Debug`（wrapper 9.8.2）。调试签名与构建环境可能改变重新构建的 APK 哈希。可按上面的 SHA-256 核对留存的[补丁](t5-final.patch)和交付 APK，按[逐文件 SHA-256](t5-files.sha256)核对还原的源码。

## 复用受控测试源

[夹具](fixture/t5_fixture.py)基于 T5 两个 type-1 合成源，视频取自同目录的[测试短片](fixture/fixture.mp4)。它使用 Python 3 标准库，仅监听宿主回环地址。从 `_O` 根目录启动，保留打印的状态目录路径以便切换测试情形。

```sh
state_dir=$(mktemp -d)
printf '%s\n' "$state_dir"
python3 docs/history/pr-32/fixture/t5_fixture.py --state-dir "$state_dir" --port 28765
```

Android 模拟器使用 `http://10.0.2.2:28765/config.json`，主机使用 `http://127.0.0.1:28765/config.json`。如端口已占用，换一个端口并同步更新配置 URL。默认两源各提供 16 部影片。可在状态目录创建以下文件，服务在每次请求时读取。

| 状态文件 | 作用 |
| --- | --- |
| `t5-mode` 内容 `fail` 或 `empty` | 搜索乙源分别返回 503 或 200 空列表，甲源仍可打开详情；失败计数应分别为 1、0。 |
| `t5-slow` | 配置响应延迟 6 秒。冷启后用遥控选择历史词，观察结果是否保留当前页且每源只请求一次。 |
| `t5-empty-config` | 配置站点列表为空，检查首页按下是否能进入「打开设置」。 |

## 下次验收可复用的操作

- 使用独立模拟器或 Android 用户，记录提交、补丁、APK 哈希、设备用户与权限。相同包名或启动图标不足以识别版本。保留已有用户配置。
- 用方向键从五个顶栏进入内容并回顶栏。有源时从首页或影视选非首张卡，打开详情、播放、返回两次，再按确认核对是否仍是同一影片。空首页另测「打开设置」。
- 上传要同时核对浏览器提示、HTTP 状态和设备文件。拒绝权限应显示错误、返回 403 且无文件；授权重试应显示完成，并逐字节或按哈希核对文件。
- 旧版最终包在 API 33 模拟器覆盖合成点播与 ADB 转发。真实外部源、WebView 嗅探、真实局域网及目标电视的玻璃效果和 FPS 待测；本机 `python64` 因 Python 3.10 下载失败而阻塞。#12、#14、#27、#13、#15 在历史交接中延期，#8 播放桥和旧设置、旧直播页按当时决策保留。

[迁移资产与独立保全说明](migration.md)
