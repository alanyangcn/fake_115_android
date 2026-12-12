# Android 更新与标签发布实施记录

用户已选择：GitHub Actions 依赖保留；推送版本标签触发；签名配置和发布凭证合并为一个 GitHub Secret，Actions 直接调用现有后端接口，客户端从后端更新。

1. Android：启动/手动检查配置的服务端 `/api/app-releases/latest`，验证版本及同站下载路径；进度下载、SHA-256、包名、版本及签名校验；来源授权和系统安装。
2. 后端：独立发布令牌鉴权的 POST 上传；R2存APK，D1版本登记；公开的最新版本/下载精确路由，保持网站其他鉴权。新迁移由后端项目记录。
3. CI：v*标签版本验证、单测、从 RELEASE_CONFIG 展开签名及后端凭证、Release构建与验签、调用后端，上传artifact备份；缺少配置或发布确认失败即停止。
4. 配置工具：从本地签名配置生成仓库外私密JSON，一次设置GitHub Secret，后端只保存同一个发布token。
5. 验证：Android单测/Debug/Release构建，Python发布协议测试，后端单测/类型检查与隔离集成；最后独立审查。远程Secrets设置、提交推送、迁移部署和首次标签发布待用户授权，未自动执行。
