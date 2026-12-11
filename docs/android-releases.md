# Android 自动更新与标签发布

流程：推送 `v1.0.1` 标签 → GitHub Actions 测试、签名构建 → 调用网站发布接口 → APK 存入 R2 → 安卓从配置的服务端检查和下载更新。GitHub Actions 页面保留 APK artifact 14 天，更新不依赖 GitHub Releases 下载。

## 一次性配置：GitHub 只需一个 Secret

生成脚本读取当前 `local.properties` 的 Release 签名信息，并生成随机发布令牌。签名配置文件必须保存在仓库外，不要提交或发到聊天中：

```sh
python3 scripts/create-release-config.py --site-url https://lucky.ohh.qzz.io --output /tmp/fake115-release-config.json
gh secret set RELEASE_CONFIG < /tmp/fake115-release-config.json
```

`RELEASE_CONFIG` 是一个 JSON，包含 `keystoreBase64`、`storePassword`、`keyAlias`、`keyPassword`、`publishToken`、`siteUrl` 六个字段，但 GitHub 里只配置这一个 Secret。必须沿用现有正式版签名；Debug 签名与 Release 不同时无法覆盖安装。

后端仍需配置同一个令牌（它不需要签名私钥）。在 `nuxthub-115driver` 项目执行以下命令；令牌直接经管道传递，不打印到终端：

```sh
python3 -c 'import json; print(json.load(open("/tmp/fake115-release-config.json"))["publishToken"])' | CLOUDFLARE_ACCOUNT_ID=cbff4360212a95185dec6caa4d01ea6f pnpm exec wrangler secret put APP_RELEASE_TOKEN
```

后端的新增数据库迁移和代码需要先部署，再推送安卓标签。配置上传完成后删除临时文件，保留原有 keystore 的安全备份。生成器再次运行会创建新令牌，需同步更新 GitHub 与后端两处。

## 发版

将代码提交并推送后：

```sh
git tag v1.0.1
git push origin v1.0.1
```

只接受 `v主.次.补丁`；不带前导零，次/补丁不超过 999，主版本不超过 2099。`versionCode = 主 × 1000000 + 次 × 1000 + 补丁`。新版本必须递增，不移动或复用已发布标签。

Actions 校验签名与 APK 内的版本号，再上传原始 APK。上传上限 32 MiB。同版本同摘要可幂等重试，同版本不同文件禁止覆盖；客户端不会降级。工作流不向公共 artifact 上传签名文件或配置。

## API 契约

- `POST /api/app-releases`：Bearer 发布令牌；原始 APK body；`X-Release-Tag`、`X-Release-Sha256`，可选 `X-Release-Notes`（UTF-8 Base64，原始不超过 6000 字节）。
- `GET /api/app-releases/latest`：公开，返回 `{release:null}` 或 `{release:{tag,versionCode,notes,sha256,size,downloadPath}}`。
- `GET /api/app-releases/<versionCode>/download`：公开，仅提供登记过的 APK。地址限定当前服务端，客户端不会接受任意下载链接。

后台检查失败不影响启动；手动检查会显示错误。确认更新后显示下载进度，并校验 SHA-256、包名、版本、签名，再打开系统安装器。用户仍须确认安装；首次来源授权返回后继续。下载依赖当前应用进程，不作为系统后台任务运行。首次引入此功能前的旧应用需手动安装一次。

## 验证

```sh
python3 -m unittest discover -s scripts -p 'test_*.py'
bash gradlew :app:testDebugUnitTest :app:assembleDebug
bash gradlew :app:assembleRelease -PrequireReleaseSigning=true -PreleaseVersionCode=1000001 -PreleaseVersionName=1.0.1
```

真机验证：同签名旧版 → 检查新版 → 下载 → 来源授权 → 覆盖安装并保留数据；拒绝授权可重试，旋转屏幕不重复自动请求安装。
