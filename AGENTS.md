# AGENTS.md

115 网盘 Android 客户端（Kotlin、Jetpack Compose、Media3 ExoPlayer/HLS、Coil，`com.zhumeng.fake115`）；遵循上级目录 `../AGENTS.md` 的约定，冲突时以本文件为准。

- **目录结构**：`data/` 负责接口模型与数据层，`ui/` 负责界面与 ViewModel；核心入口含 `MainActivity`、`DetailActivity`、`NetDiskDetailActivity`、`PlayerActivity`。
- **接口契约**：对接 `../nuxthub-115driver`；改动接口模型或解析逻辑时保持与服务端一致，并同步更新 `DriveContractsTest`。
- **工程约束**：依赖集中维护在 `gradle/libs.versions.toml`；不提交 `local.properties`、签名材料、账号凭据或构建产物。
- **验证方式**：按需运行 `./gradlew :app:assembleDebug`、`./gradlew :app:testDebugUnitTest`；真机播放（Media3/HLS）、鉴权与安装行为需在设备上确认。
