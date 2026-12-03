# CosplayTele for Android

一个针对 [cosplaytele.com](https://cosplaytele.com/) 的原生 Android 客户端。应用直接读取站点公开的 WordPress REST API（`/wp-json/wp/v2`），把图集、搜索、分类标签、收藏、浏览历史与图片浏览整合进一个原生界面。

本项目为个人学习与技术研究用途的非官方客户端，不托管、不转载任何站点内容。

---

## 功能特性

| 模块 | 说明 |
| --- | --- |
| 首页 | 最新图集，240dp 视差封面横幅（每次刷新随机推荐），无限滚动加载，圆角卡片布局 |
| 发现 | 分类与热门标签，点击即筛选图集列表 |
| 搜索 | 按图集标题全文检索 |
| 详情 | 图集元信息（Coser / 角色 / 图片数 / 文件大小 / 密码），图片网格，全屏滑动看图，站外网盘链接 |
| 收藏 | 本地保存喜欢的图集 |
| 历史记录 | 打开过的图集自动记录，可随时清空 |
| 下载管理 | 前台服务真实下载：断点续传、通知栏进度、取消/打开/重试/删除、仅 Wi-Fi 下载、整相册批量下载 |
| 设置 | 自定义 DNS IP（应对 DNS 污染）、连接自测、下载目录（系统文件夹选择器 / 自定义路径）、检查更新、中文/英文/日文语言切换、恢复默认 |

详情页的 **「下载全部图片」** 会把整个相册下载到以标题命名的文件夹中。

---

## 界面设计

界面采用抽屉导航与沉浸式头图的信息架构，而不是常见的底部导航栏：

- **抽屉导航**：侧滑 `NavigationView`，分组为「主页 / 发现 / 搜索」「收藏」「历史 / 下载」「设置」，带应用头部头像。
- **折叠横幅**：首页顶部 240dp `CollapsingToolbarLayout` 视差封面，深色渐变蒙层与红色竖条标题，滚动时工具栏固定；每次下拉刷新会随机推荐一个图集作为封面。
- **卡片**：`MaterialCardView` 12dp 圆角、1dp  elevation、顶部圆角封面、底部渐变信息条、单行标题。
- **主题**：Material 3 深色主题，红色强调色 `#FFFF4359` 用于抽屉选中态、横幅竖条与进度条。

---

## 网络与 DNS

应用**默认使用系统 DNS**，与浏览器行为一致，因此在 VPN / 特殊网络环境下也能正常连接。只有当你所在网络存在 DNS 污染时，才需要在「设置 → 固定 IP」中填入一个可用的 Cloudflare IP，并用「测试连接」验证。

- 请求自动重试 3 次，请求头为桌面 Chrome UA。
- REST API 公开、无需登录，不依赖 HTML 抓取。
- 连接失败时界面会显示可读的错误原因，方便排查是 DNS、TLS 还是超时问题。

---

## 下载安装

Release APK（包名 `com.cosplaytele.app`，minSdk 24 / targetSdk 35，使用本地 debug 签名）：

| 版本 | 文件 | 说明 |
| --- | --- | --- |
| 1.4.2 | [`apk/CosplayTele-1.4.2.apk`](apk/CosplayTele-1.4.2.apk) | 当前版本：更换启动器图标（采用新提供的美术图） |
| 1.4.1 | [`apk/CosplayTele-1.4.1.apk`](apk/CosplayTele-1.4.1.apk) | 修复随机封面横幅（改用 GET 读取分页头，真正随机翻页）+ 修复自定义下载文件夹在 Android 11+ 下写入失败（改走 SAF ContentResolver） |
| 1.4.0 | [`apk/CosplayTele-1.4.apk`](apk/CosplayTele-1.4.apk) | 随机封面横幅 + 检查更新 + 中日英语言 + 切换下载文件夹（下载文件夹写入有兼容问题） |
| 1.3.0 | [`apk/CosplayTele-1.3.apk`](apk/CosplayTele-1.3.apk) | 历史记录 + 真实下载管理器 + 整相册批量下载 |
| 1.2.0 | [`apk/CosplayTele-1.2.apk`](apk/CosplayTele-1.2.apk) | 抽屉导航 + 视差横幅界面 |
| 1.1.0 | [`apk/CosplayTele-1.1.apk`](apk/CosplayTele-1.1.apk) | 系统 DNS / VPN 网络修复 |
| 1.0.0 | [`apk/CosplayTele-1.0.apk`](apk/CosplayTele-1.0.apk) | 初版，四个底部标签页 |

---

## 编译

环境要求：JDK 21、Android SDK 36、AGP 8.11.2、Kotlin 2.0.21。

```bash
gradle assembleRelease        # 打包 Release
gradle testDebugUnitTest      # Robolectric UI 冒烟测试（3 项）
```

`local.properties` 中的 `sdk.dir` 需指向本机 Android SDK 路径，该文件不会提交到仓库。

---

## 项目结构

```
app/src/main/java/com/cosplaytele/app/
  App.kt                  应用入口，初始化各类 Store 与网络客户端
  data/
    net/Api.kt            REST API 客户端（系统 DNS / 可选固定 IP、重试、连接池）
    Repository.kt         数据仓储，聚合 posts / categories / tags / media
    Settings.kt           偏好设置
    model/                数据模型
    store/                收藏与浏览历史（SharedPreferences + JSON）
    download/             前台下载服务、断点续传、任务存储
  ui/
    MainActivity.kt       抽屉导航 + Fragment 容器
    home/                 首页（视差横幅 + 分页列表）
    explore/              分类与标签
    search/               搜索
    detail/               图集详情 + 全屏看图
    saved/ history/       收藏与历史
    download/             下载管理界面
    settings/             设置与网络自测
    common/ adapter/      分页控制器与 RecyclerView 适配器
app/src/main/res/         布局、图标、颜色、主题、FileProvider 路径
app/src/test/             Robolectric 冒烟测试
```

---

## 技术要点

- **桥接方式**：WordPress REST API 完全公开，无需 Cookie / 登录态，避免了 WebView 与 Cloudflare 交互的不稳定性。
- **图片加载**：Coil + OkHttp，共用应用网络配置（DNS 策略一致）。
- **下载实现**：`ForegroundService` + `DownloadManager` 语义的自主实现，HTTP Range 断点续传，通知栏实时进度，任务状态 JSON 持久化。
- **文件访问**：`FileProvider` 授予临时 URI 权限，安全打开已下载文件。
- **测试**：Robolectric 覆盖抽屉导航、入口存在性与 Fragment 切换。

---

## 免责声明

本项目为非官方客户端，仅用于技术研究与个人使用。站点内容版权归原作者及 cosplaytele.com 所有。站外网盘链接（Telegram / SoraFolder / Gofile 等）仅在浏览器中打开，应用不托管、不转载、不重新分发任何内容。使用者应遵守当地法律法规。
