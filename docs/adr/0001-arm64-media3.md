# arm64 电视端以 Media3 为默认播放器

#34 将 app 和 player 统一到 arm64-v8a。随仓库分发的 IJK、迅雷 SDK 和统计库仅有 32 位版本，因此一并移除其原生库、Java 调用、磁力解析与解码设置。点播和直播沿用现有 DK VideoView、渲染视图及遥控器控制，内置播放由 AndroidX Media3 1.11.1 提供，播放器与直播入口支持 HLS、DASH、RTSP、RTMP 和普通媒体文件。XML/JSON 点播沿用现有 HTTP 链接嗅探规则，实际进入播放器的协议取决于源和解析结果。

播放器编号已经写入 Hawk 全局偏好、点播历史和直播频道配置。沿用编号 2 表示 Media3，安装默认值、旧 IJK 编号 1 和未知编号均回退到 2。编号 0 保留给系统播放器，点播的 10 和 11 分别保留给 MXPlayer 与 Reex。新节目沿用全局偏好。已有点播历史即使缺少播放器配置或编号非法，也回退到 Media3。直播只使用内置播放器。设置和控制器使用持久化编号保存选择。

媒体 HTTP 请求复用配置了应用 DNS 和重定向策略的 OkHttp 客户端。每个媒体源单独创建数据源工厂并复制请求头，使切换线路后上一条线路的 Referer、Cookie 和 User-Agent 不会带入下一条线路。OkGo 与 Media3 使用 OkHttp 4.12.0，启用日志时使用同版本的 logging-interceptor，避免依赖 OkGo 旧拦截器使用的 OkHttp 内部方法。

Media3 的 RTMP 模块传递依赖 `io.antmedia:rtmp-client:3.2.0`。其 `librtmp-jni.so` 的 ELF `PT_LOAD` 为 `0x1000`（4 KB 对齐），16 KB 页设备依赖系统兼容模式。现阶段模拟器仅覆盖 4 KB 页设备。支持原生 16 KB 页需要升级依赖或重新编译该库，并在 16 KB 页设备上验证 RTMP 起播。
