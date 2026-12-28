<div align="center">

<img src="docs/banner-en.png" alt="Wy Store" width="760">

**俄罗斯应用 —— 以及更多**

一站式 Android 应用商店：RuStore、国际热门应用、122+ 款 GitHub Releases 精选项目与 F-Droid —— 无需登录、无广告、开源（MIT）

[![下载 APK](https://img.shields.io/badge/%E4%B8%8B%E8%BD%BD%20APK-A85A38?style=for-the-badge&logo=android&logoColor=white)](https://github.com/wyrtensi/wystore/releases/latest/download/wystore.apk)
[![下载量](https://img.shields.io/endpoint?url=https%3A%2F%2Fstats.wyrtensi.ru%2Fdata%2Fwystore-downloads.json&style=for-the-badge&logo=github&logoColor=white&label=%E4%B8%8B%E8%BD%BD%E9%87%8F&labelColor=A85A38&color=BC7048)](https://github.com/wyrtensi/wystore/releases)

[![VirusTotal](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fwyrtensi%2Fwystore%2Frelease-reports%2Fvirustotal-latest.json&style=flat&logo=virustotal&logoColor=white&labelColor=202938&cacheSeconds=300)](https://wystore.ru/virustotal/)

[![最新版本](https://img.shields.io/github/v/release/wyrtensi/wystore?style=flat-square&label=%E7%89%88%E6%9C%AC&color=A85A38)](https://github.com/wyrtensi/wystore/releases/latest)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B-5E8F6E?style=flat-square&logo=android&logoColor=white)](#系统要求)
[![Telegram 交流群](https://img.shields.io/badge/Telegram-%E4%BA%A4%E6%B5%81%E7%BE%A4-4F83A6?style=flat-square&logo=telegram&logoColor=white)](https://t.me/+_YytpJdDHgQ4OTYy)
[![MIT 许可证](https://img.shields.io/github/license/wyrtensi/wystore?style=flat-square&color=6B7280&label=%E8%AE%B8%E5%8F%AF%E8%AF%81)](LICENSE)

[项目网站](https://wystore.ru/zh/) · [目录](https://wystore.ru/en/catalog/) · [常见问题](https://wystore.ru/en/faq/) · [支持项目](https://wystore.ru/donate/)

[Русский](README.md) · [English](README.en.md) · [Українська](README.uk.md) · [Беларуская](README.be.md) · [Қазақша](README.kk.md) · [Oʻzbekcha](README.uz.md) · [Latviešu](README.lv.md) · **简体中文** · [Српски](README.sr.md)

[版本发布](https://github.com/wyrtensi/wystore/releases) · [更新日志](CHANGELOG.md) · [隐私](PRIVACY.md) · [安全](SECURITY.md) · [项目声明](DISCLAIMER.md) · [许可证](LICENSE)

</div>

Wy Store 是一款开源（MIT）的一站式 Android 应用商店。它将来自 RuStore 的俄罗斯应用、通过开放索引 [Wy Store Library](https://github.com/wyrtensi/wystore-library) 提供的俄罗斯地区不可用的热门国际应用、GitHub Releases 以及 F-Droid 仓库整合在一起 —— 无需登录账号、无统计分析、无广告。

[Wy Store Library](https://github.com/wyrtensi/wystore-library) 索引以静态 JSON 形式托管在 GitHub 上：客户端不包含上游服务凭据，用户也无需登录 Google 账号。[wystore.ru/en/catalog/](https://wystore.ru/en/catalog/) 展示的是精简版公开目录：受地区法规限制，部分应用与分类未在网站上列出；完整实时索引可在 Wy Store 应用内及开放仓库中查看。

主目录面向俄罗斯用户，因此目录中大部分内容为俄语；界面本身提供上述全部九种语言。

Wy Store 使用 RuStore 的目录和服务器，但其开发独立于 RuStore 团队，并非 RuStore 官方客户端。详见 [DISCLAIMER.md](DISCLAIMER.md)。

<table>
  <tr>
    <th width="33%" align="center">首页</th>
    <th width="33%" align="center">应用页面</th>
    <th width="33%" align="center">应用</th>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/en/home.png" alt="首页" width="260"></td>
    <td width="33%" align="center"><img src="docs/screenshots/en/app-page.png" alt="应用页面" width="260"></td>
    <td width="33%" align="center"><img src="docs/screenshots/en/library.png" alt="应用" width="260"></td>
  </tr>
</table>

[逐屏介绍](https://telegra.ph/Wy-Store-magazin-prilozhenij-kotoryj-ne-prosit-vojti-v-akkaunt-09-09) —— 一个屏幕一个屏幕地看这个应用，以及其中哪些地方并不总是能正常工作（俄语）。

## 功能

- **四个来源整合于同一目录。** RuStore、[Wy Store Library](https://github.com/wyrtensi/wystore-library)、GitHub Releases 和 F-Droid 的条目按软件包名合并为一张卡片，清晰标明来源并支持按应用切换来源。
- **Wy Store Library。** 面向俄罗斯地区不可用的热门国际应用的开放静态 JSON 索引，无需登录 Google。按 Android SDK（`minSdk`/`maxSdk`）、ABI 架构（支持 64/32 位回退）、屏幕密度与语言分包进行智能设备匹配。提供常规「国际应用」分类（编辑可针对单个应用排除），并在 **设置 → 应用来源 → Wy Store** 下显示应用数量、上次更新时间与「刷新目录」按钮（每 30 分钟及手动检查更新时通过轻量 ETag 刷新）。下载完整 split-APK 组合并在安装前校验完整性、包名与签名。
- **GitHub Releases。** 内置 122+ 款精选开源应用分类目录，并提供便捷的 `+` 自定义仓库弹窗，支持直接输入完整仓库 URL 或 `owner/repo` 短格式。自动筛选稳定版本与匹配的 ABI/变体 APK（自动跳过 nightly 标签及无可用 APK 的发布）。
- **F-Droid。** 流式 `index-v2` 解析，支持官方 F-Droid 仓库、可独立开关的 **IzzyOnDroid** 预设以及自定义 HTTPS 仓库（`https://` 或 `fdroidrepos://`）。配备 6 小时 TTL 磁盘缓存（ETag / `Last-Modified`）、ABI/SDK 版本匹配以及下载 APK 的 SHA-256 校验。
- **三种安装方式。** 标准 Android 系统安装器、免 Root 的 **Shizuku / Shizuku Next / Sui** 静默安装与更新（支持单个及 split-APK，服务不可用时自动回退到系统安装器），以及可选的 **Root** 模式（Magisk、KernelSU 等管理器，增强的 `su` 探测与会话安装）。
- **首次安装向导。** 首次启动时的 4 步引导设置：选择应用来源、安装方式与权限、RuStore 优先的就地智能接管（无需卸载、零数据丢失，其他来源默认折叠且未勾选）并在迁移后建议卸载 RuStore，以及第 4 步按分类挑选常用基础应用（并提示其余应用与游戏可在设置完成后于搜索和目录中查找）。从旧版本升级时自动跳过，随时可在 **设置 → 设备与数据 → 首次安装向导** 重新运行。
- **智能「应用」标签页。** 自动识别设备上已有的安装来源和商店（Wy Store、RuStore、Google Play、AppGallery、Galaxy Store、GetApps、F-Droid 等），为每款应用标注来源徽章。采用紧凑的下拉菜单进行「按名称」/「按更新时间」（支持倒序）排序以及「来源」和「状态」/ 自动更新筛选，配有快捷「重置」按钮与更清晰的搜索框提示（「应用名称或包名」）。支持带汇总的批量接管（对 Android 14 以下系统友好，避免反复弹出重装对话框），并在同一列表完成更新和卸载。
- **ZSTD 增量更新。** 为 RuStore、Wy Store Library 以及 Wy Store 自身自更新（覆盖最近 3 个稳定版本窗口）提供 ZSTD 增量补丁，仅下载 APK 变更部分以节省流量；支持 HTTP Range 断点续传、复用已修补的 split、SHA-256 与签名校验。可在 **设置 → 安装与更新** 中随时开关，失败或不兼容时自动回退到完整 APK 下载。
- **可折叠的「过去 24 小时已更新」列表。** 在「更新」标签页中，默认折叠的带计数分组显示过去 24 小时内通过 Wy Store 更新的已接管和已安装应用（含 Wy Store 自身更新），按最新优先排序并展示版本号、来源和更新时间。
- **焕新的 Wy Hub 界面。** 4+1 悬浮底部导航栏（首页、更新、应用、设置 + 独立悬浮搜索按钮）搭配流畅胶囊动画；自适应浅色与石墨深色环境渐变背景；支持跟随系统主题、Manrope 字体（哈萨克语、乌兹别克语和中文保留系统字体以保证完整字形）以及 9 种强调色或 Material You 壁纸取色（Android 12+）。
- **统一缩放与密度工作台。** 在 **设置 → 外观 → 缩放与密度** 中通过预设和实时预览平滑调节界面缩放比例、文字大小与布局密度。
- **工作资料 / Shelter 后台检查可靠性。** 在工作资料解锁和应用更新后自动重新调度后台更新检查，补充执行逾期检查，提供独立的工作资料电池优化指引，并在诊断报告中记录工作资料状态。
- **统一搜索与应用详情页。** 跨全部已启用来源统一搜索，支持「来源」和「分类」下拉筛选。应用页面优化：截图上方为可折叠的「更新内容」区域（默认折叠，发布日期始终可见），在「安装」按钮下方显示下载量说明，新增可折叠「更多信息」区域（显示包名和 SHA-256 证书信息），并保留 RuStore 应用的评分与评价。
- **动态下载与可靠队列。** 持久化在数据库中，可经受重启和断网，并通过 HTTP Range 断点续传。明确显示暂停原因（`USER`、等待 Wi-Fi、无网络、计费流量网络），条件恢复后自动继续。新应用的下载与安装优先于队列中的更新执行；在手动更新模式下，取消第一个系统安装确认弹窗会干净地停止本批其余更新；更新检查不会重复下载已安装或与目录元数据不匹配的版本。在队列和「更新」标签页可直接打开应用页面或在列表内查看「更新内容」。
- **安装前 APK 校验。** 在文件移交安装器之前核对包名、`versionCode`、split-APK 完整性和签名证书。签名兼容时直接更新；遇到真实签名冲突或版本降级时，仅在用户明确确认并知晓数据可能丢失后才提供卸载重装。
- **默认静音的更新通知。** 准备就绪的更新通知默认静音送达，如需提示音可在 **设置 → 通知 → 更新通知提示音** 中单独开启。
- **目录分区与清晰提示。** 首页及全部分区页提供 RuStore 分区，也可切换为 Wy Store 自有分区。离线时明确提示「无法连接服务器」并提供重试，而非「没有找到内容」；对需要更高 Android 版本的应用，点击「安装」即直接告知所需版本。
- **备份与流量控制。** 将设置、已接管的应用和已添加的仓库导出或导入为单个 JSON 文件。后台下载支持「仅 Wi-Fi」模式，手动使用移动数据下载前会先确认。
- **Android TV 与 adb 安装。** 同一个 APK 支持 Android TV 与 Google TV 的遥控器界面（详见 [Android TV](#android-tv)），也可通过电脑 adb 为脚本和智能体执行免弹窗、免 Root 安装（详见 [通过 adb 安装](#通过-adb-安装无需-root)）。
- **九种语言。** Русский、English、Українська、Беларуская、Қазақша、Oʻzbekcha、Latviešu、简体中文、Српски。

## Android TV

<table>
  <tr>
    <th width="33%" align="center">首页</th>
    <th width="33%" align="center">应用页面</th>
    <th width="33%" align="center">应用</th>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/home.png" alt="电视上的首页" width="280"></td>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/app-page.png" alt="电视上的应用页面" width="280"></td>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/my-apps.png" alt="电视上的应用" width="280"></td>
  </tr>
</table>

没有单独的构建：同一个 APK 可以装在 Android 9 及更高版本的 Android TV 和 Google TV 上，并出现在电视的启动器里。设备类型会自动识别；如果电视盒子被识别成了手机，可以在 **设置 → 外观 → 设备类型**（自动、手机、电视）里手动选择。

- **用遥控器操作。** 菜单是顶部的标签页 —— 首页、搜索、应用、设置；顶栏采用简洁的 `Wy Store` 字标加「电视」标记，去掉了重复的方形图标。冷启动时焦点稳定落在首页，方向键导航边界清晰。「返回」键一层层往外走：从内容回到菜单，从菜单回到首页，在首页则退出。返回之后，焦点停在刚才打开的那张卡片上。「应用」标签页支持用方向键按名称或更新时间排序。
- **首页。** 更新卡片、分区磁贴、按分区排列的行，以及「来自 GitHub」一行。电视上没有通知，所以可以安装或更新的应用集中在首页顶部的一行里。
- **应用页面。** 电视版截图、评价和「更新内容」；等待下载或安装的应用在「应用」标签页里也有「更新内容」。
- **外观。** 与手机相同的 Wy Hub，强调色的选择也一样：分区磁贴带有图标，卡片行一直延伸到屏幕边缘，卡片上的名称最多占三行。
- **搜索。** 可以打字，也可以用语音。结果来自电视目录；如果开启了手机目录，还来自整个 RuStore，外加 GitHub、Wy Store Library 和 F-Droid。
- **目录。** RuStore 为电视提供单独的目录。**「电视上的目录」** 设置：「电视应用」（默认）、「手机应用」或「两者」。在「两者」模式下，手机应用单独成行，并标有「手机应用」：它们很多并不是为遥控器设计的。无论选哪一项，从任一目录安装的应用都会继续得到更新。
- **应用来源。** GitHub、Wy Store Library 和 F-Droid 在手机和电视上均可用，可在 **设置 → 应用来源** 里管理。

## 安装

1. 从[最新发布](https://github.com/wyrtensi/wystore/releases/latest)下载 `wystore-<version>.apk`。
2. 打开这个文件。Android 会就从此来源安装询问一次权限。
3. 首次启动时按 4 步引导完成配置 —— 也可以先跳过，稍后再调整。
4. 之后 Wy Store 会自己更新自己：它会关注这个仓库里的 release，如果当前为最近 3 个稳定版本之一，则仅下载 ZSTD 增量补丁而非完整 APK。

每个 release 都带两个主要 APK 文件，`wystore-<version>.apk` 和 `wystore.apk`。它们是同一个构建、同一个签名；第二个是为了让固定链接 `releases/latest/download/wystore.apk` 一直可用。附带的 `wystore-deltas.json`、`sigblock-*.bin` 和 `delta-*.zst` 供 Wy Store 增量自更新使用，无需手动下载。

APK 用一个固定的密钥签名，CI 在每次发布时都会打印它的指纹。检查你下载的文件：

```bash
apksigner verify --print-certs wystore-<version>.apk
```

### 安装到电视

用文件管理器把 APK 下载到电视上，或者从电脑安装：

```bash
adb install wystore.apk
```

在电视上直接安装时，Android 会就安装未知应用询问一次权限。

### 从更早的版本升级到 0.2.0

0.2.0 版把应用 id 从 `dev.wystore` 改成了 `app.wystore`。对 Android 来说这是另一个应用，所以这一次更新必须手动安装：

1. 在旧的 Wy Store 里：**设置 → 备份与迁移 → 导出**，保存文件。
2. 安装新的 APK。
3. 在新的 Wy Store 里：**设置 → 备份与迁移 → 导入**，选择那个文件。设置、已接管的应用和已添加的 GitHub 仓库都会带过来。
4. 卸载旧版本，否则两个商店会追同一批更新。
5. 重新给新应用电池优化豁免，并在第一次更新时确认更新权的移交：两者都和应用 id 绑定，不会迁移过来。

从此以后自更新和以前一样工作。

## 更新如何工作

找到更新并把它下载下来，应用总能自己完成。而一次点击都不用就把它装上，则不是在哪里都行得通，这值得给出一个准确的答案，因为路上有两道确认，而且它们彼此独立。

### 第一道：Android 自己的安装器

从 Android 12 开始，系统允许安装某个应用的一方在更新它时不显示系统对话框。条件有四条，要么全部成立，要么全部不成立：

- 这是更新，不是首次安装；
- Wy Store 被记录为该应用的安装来源；
- 被更新的应用面向 API 33（Android 13）或更高版本；
- 该应用的更新权不属于别人 —— 比如 Google Play。

条件成立时，系统对话框根本不会出现。在 Android 9、10 和 11 上，没有任何第三方商店能做到这一点，RuStore 也一样。Google Play 在任何版本上都能做到 —— 不是靠什么技巧，而是因为它是持有 `INSTALL_PACKAGES` 的特权系统应用，而这个权限普通应用永远拿不到。

### 第二道：Google Play Protect

在装有 Google 服务的手机上，Play Protect 会检查每一个它没见过的 APK，并在任何静默安装之上弹出**它自己的**对话框 ——「把这个应用发送给 Google 做安全扫描」。它会一直等着点击；在得到回应之前，什么都装不上。

Play Protect 记住的是文件，不是应用：同一个 APK 第二次就会静默通过。这在实践中意味着：一个不知名应用的新构建，几乎必然会向早期拿到它的人发问，而 Google 已经见过的热门应用则不会。在没有 Google 服务的手机上，这一步根本不存在。

这不是推理，而是设备实际的表现。在 Android 16 上验证过：更新时系统对话框一次都没有出现过，而 Play Protect 的对话框对每一个新文件都会出现，对任何已经检查过的文件都不出现。

### 不加修饰的结论

- **使用 Shizuku / Shizuku Next / Sui（免 Root）** —— 单个 APK 和 split-APK 都通过 Shizuku、Shizuku Next 或 Sui 服务静默安装和更新，跳过系统对话框。如果服务停止或权限被撤销，Wy Store 会自动回退到标准系统安装器。
- **有 Root** —— 一切安装都不出现 Android 窗口，首次安装也包括在内：安装以 Root 身份通过 `pm` 进行，绕过系统安装器对话框。Root 默认关闭。
- **使用标准安装器** —— 看情况。在 Android 12+ 上通常有效，但没有保证：装有 Google 服务的设备上最终决定权仍在 Play Protect，取决于 Google 是否见过该具体文件。

无论哪种情况下载都会发生，而且不问任何问题。需要点击的地方，点击确认的是安装 —— 它不会重新开始下载。

### 这条链路背后的设置

三项默认都是开启的：

| 设置 | 作用 |
|---|---|
| 立即下载更新 | 找到的更新会自己开始下载。后台检查会遵守「仅 Wi-Fi」模式。 |
| 下载完成后立即安装 | 下载好的更新不需要再点一次就进入安装器。 |
| 更新时不询问 | 在系统允许的地方，请求系统跳过它的对话框。 |

### Shizuku

Shizuku、Shizuku Next 和 Sui 让 Wy Store 无需 Root 权限即可静默安装和更新单个 APK 与 split-APK，不弹系统安装对话框。你可以在首次安装向导或 **设置 → 安装与更新** 中选择此方式。

- 选择 **Shizuku** 后，在 Shizuku 服务运行状态下（通过无线调试或 adb 启动）点击「授予权限」。
- APK 通过流式写入 `pm` 会话安装，自动清理未完成会话，并将 Wy Store 记录为安装来源。
- 签名、包名和完整性校验全部保持生效。
- 若 Shizuku 未运行、未安装或未授权，Wy Store 会优雅回退到标准系统安装器，不会阻塞安装。

### Root

Root 不是必需的，默认关闭。开启方法：**设置 → 权限中心 →「检查 Root」**（或在 **安装与更新** 中）。Root 管理器（Magisk、KernelSU 等）会弹出自己的请求 —— 把权限授予 Wy Store（`app.wystore`）。卡片会显示「可用」，被拒绝时显示「未授予」。`su` 会使用增强探测策略在设备常见路径中查找（`PATH`、`/system/bin`、`/system/xbin`、`/sbin`、`/su/bin`、`/debug_ramdisk` 及动态 Magisk 路径）；只有 `id` 报告 uid 0 时才算已授予 Root。KernelSU 有单独的说明 —— [KERNELSU_ROOT_RU.md](KERNELSU_ROOT_RU.md)（俄语）。

开关在设置的「后台更新」分组里，只在 Root 已授予时起作用：

| 设置 | 作用 |
|---|---|
| Root 静默安装 | 来自所有来源（RuStore、Wy Store Library、GitHub、F-Droid）的首次安装和更新都以 Root 身份通过 `pm` 进行，不出现 Android 窗口（针对 SELinux 限制支持 stdin 流式回退并自动清理 split 会话）。Wy Store 会被记录为应用安装来源，在 Android 14 及更高版本上还会被记录为更新所有者，和通过对话框安装时一样。 |
| Root 静默卸载 | 默认关闭。「卸载」按钮会立即通过 Root 卸载应用，没有任何确认 —— 连同它的数据一起，不做询问。如果此时 Root 未授予，会打开 Android 普通的卸载窗口。 |
| 在后台下载更新（root） | 即使「发现更新就下载」已关闭，按计划进行的后台检查也会下载更新。 |

有 Root 时，后台检查会在 Wy Store 关闭的情况下自己找到更新、下载并通过 Root 安装，一次点击都不需要。

如果 Root 被撤销，「检查 Root」会显示「未授予」，静默安装会关闭，安装回到 Android 的窗口。

什么时候会调用 `su` —— 如果权限不是永久授予的，Root 管理器可能每次都会询问：

- 点击「检查 Root」时；
- 启动时，如果开启了静默安装或静默卸载；
- 在后台检查中 —— 仅当「发现更新就下载」关闭而「在后台下载更新（root）」开启时；
- 安装和卸载时，如果开启了对应的开关。

目录、搜索和应用页面从不请求 Root。

### 通过 adb 安装（无需 root）

装有 adb 的电脑可以把一份应用列表交给 Wy Store：商店从 RuStore 下载这些应用，并像校验自己的应用一样校验它们，安装则由电脑完成 —— 手机上不出现任何窗口，也不需要 Root。Wy Store 会被记录为这些应用的安装来源，它们会出现在「应用」标签页里，之后由商店负责更新。这是为替手机做初始设置的智能体和脚本准备的。

```bash
python tools/wystore_adb_install.py ru.ozon.app.android ru.nspk.mirpay
```

[ADB diagnostics](docs/adb-diagnostics.md)

脚本会把 Wy Store 切到前台，把这些包加入队列，等待下载完成，通过 `pm` 会话（`pm install-create -i app.wystore`）逐个安装，并请求 Wy Store 确认安装。只有手机上的版本和签名与下载时校验过的一致，才会给出确认。退出码 0 表示全部安装成功。

不用脚本时，同样的事情可以用针对 `content://app.wystore.agent` 的 `content call` 完成：

| 方法 | 参数 | 返回 |
|---|---|---|
| `install` | `pkg1,pkg2,...`（最多 50 个） | 队列行 id、被拒绝的包名 |
| `status` | 用逗号分隔的 id，或留空 | 状态、错误、版本，以及已校验 APK 的链接 |
| `installed` | id | 确认安装：Wy Store 把该应用接管为自己的 |
| `cancel` | id | 取消下载 |

已校验的 APK 以 `content://app.wystore.agent/artifact/<id>/<n>` 的形式读取，例如 `content read --uri ... | pm install-write -S <size> <session> <n>.apk -`。这个接口只响应 adb 的 shell（以及 Root）：手机上的其他应用无法调用它。

在 Xiaomi 上，通过 adb 安装需要在「开发者选项」里打开「USB 调试（安全设置）」，否则 Android 会返回 `INSTALL_FAILED_USER_RESTRICTED`。

### 其他限制

- 首次安装总是要确认的 —— Shizuku 模式、Root 模式和通过 adb 安装除外。
- 由其他商店安装的应用，更新时要确认。可以在应用自己的页面上把它的更新权交给 Wy Store：会覆盖安装一次，需要确认一次，之后 Wy Store 就成为记录在案的安装来源。在 Android 14 以下系统上，批量接管会就地启用更新跟踪，不会反复弹出重装窗口。
- 如果目录里的版本低于已安装的版本，或者应用用另一个密钥签名，那就根本没有任何东西能覆盖安装上去 —— Android 会拒绝。这时应用会提议先卸载再重新安装；在这个过程中应用的数据通常会丢失。
- 从 Google Play 安装的应用默认不会被碰，除非针对某个具体应用明确启用；若 Google Play 接管了更新，检查会暂停，直到用户明确同意继续。

## 安全

- 安装之前：包名、`versionCode`、组合里恰好有一个 base APK，以及签名证书（F-Droid 还会核对 SHA-256）。对于已经安装的应用，签名会和已安装的副本比对，而且 `versionCode` 必须递增。
- 下载被限制在一份主机白名单内，重定向会被显式解析。
- 下载下来的 APK 放在应用的私有存储里，并按你设定的保留时长和大小上限清除。
- 静默安装（系统、Shizuku 或 Root）不会削弱任何检查：带有外来签名的 APK 在任何模式下都会被拒绝。

Wy Store 校验的是分发过程，而不是应用本身。已安装的程序做了什么，是它的开发者的事，而每个页面都写明了来源。

发现漏洞了？[SECURITY.md](SECURITY.md) 说明了什么算漏洞、往哪里发送，以及为什么不要发到公开的 issue。

## 隐私

- 没有账号、没有注册、没有登录。
- 没有统计分析、广告 SDK 或崩溃上报。
- 请求仅发往已启用的来源：RuStore、GitHub、Wy Store Library、F-Droid 仓库和文件存储。Library 上游凭据不在客户端中；无需登录 Google。
- 客户端把自己标识为 `WyStore/<version>`，并且从不创建 RuStore 的 `User-Token`。
- 应用保存的一切都留在设备上。备份按你的命令创建，并保存到你指定的地方。

完整文本在 [PRIVACY.md](PRIVACY.md)。

## 权限

| 权限 | 用途 |
|---|---|
| `INTERNET`、`ACCESS_NETWORK_STATE` | 获取目录和 APK，为「仅 Wi-Fi」模式检查网络类型 |
| `REQUEST_INSTALL_PACKAGES` | 安装下载下来的 APK |
| `UPDATE_PACKAGES_WITHOUT_USER_ACTION`、`ENFORCE_UPDATE_OWNERSHIP` | 不弹对话框更新 Wy Store 自己安装的应用 |
| `REQUEST_DELETE_PACKAGES` | 从「应用」列表里卸载 |
| `QUERY_ALL_PACKAGES` | 把目录和已安装的内容对应起来：版本、状态、安装来源、可用更新 |
| `POST_NOTIFICATIONS` | 关于找到的更新（默认静音）和下载进度的通知 |
| `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`RUN_USER_INITIATED_JOBS` | 系统不会中途终止的下载 |
| `RECEIVE_BOOT_COMPLETED` | 重启后恢复检查计划 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 可选请求：没有这个豁免，后台检查会在系统高兴的时候才来 |

## 数据源及其限制

应用读取的是 RuStore 的公开 web 端点 —— 和网站给浏览器的东西一样。那不是受支持的客户端 API，它可能在不做通知的情况下改变。这部分集成被隔离在 `RuStoreSource` 里，所以源那边的改动表现为格式错误，而不是目录里损坏的数据。

支持免费应用。付费应用、应用内购买以及任何需要登录 RuStore 的东西都不支持。

端点、HTTP 419 的原因以及回退行为的说明在 [docs/RUSTORE_API_COMPATIBILITY_RU.md](docs/RUSTORE_API_COMPATIBILITY_RU.md)（俄语）。

## 系统要求

- **Android 9.0（API 28）**或更高版本。这是 Wy Store 自己的最低要求；目录里的应用往往需要更新的版本，而每个应用的页面都会在下载之前而不是之后写明它需要的版本。对需要更新 Android 的应用点「安装」，会立刻说明需要哪个版本。
- 安装未知应用的权限：Android 会在首次安装时请求它。
- Shizuku 和 Root 都是可选的。没有它们时，不经确认的安装只对更新有效，只在 Android 12 及更高版本上有效，而且只在 Play Protect 不介入时生效。使用 Shizuku 可免 Root 静默安装单个及 split-APK。使用 Root 时一切安装都不出现 Android 窗口，首次安装也包括在内，卸载也可以选择不经确认。细节见「更新如何工作」。
- **Android TV 和 Google TV**，Android 9 及更高版本 —— 用同一个 APK。电视上没有通知，可以安装的内容显示在首页上。
- ABI、SDK（`minSdk`/`maxSdk`）、屏幕密度和语言会被自动识别，并选出匹配的 APK 组合。

## 常见问题

**需要 RuStore 或 Google 账号吗？** 不需要。应用既不会创建账号，也不需要登录 RuStore 或 Google。

**Wy Store 能取代 RuStore 客户端吗？** 就安装和更新免费应用而言，可以。付费内容和购买仍然归官方客户端。

**如果卸载 Wy Store，已安装的应用会怎样？** 不会怎样：它们是系统装上去的，会留在原处。只是自动更新会停止。

**为什么需要已安装软件包的列表？** 为了在目录里显示真实的状态 —— 已安装、有可用更新、版本一致以及每个应用的安装商店。这个列表从不发送到任何地方。

**可以添加我自己的 GitHub 或 F-Droid 仓库吗？** 可以。在 GitHub 分区点击 `+` 并输入仓库链接或 `owner/repo`（滚动的 nightly 标签和没有可用 APK 的 release 会被跳过）。在 F-Droid 来源设置里可以启用 IzzyOnDroid，并添加任意自定义 HTTPS `index-v2` 仓库。

**如何申请将 Google Play 应用加入 Wy Store Library？** 通过网页表单 [wystore.ru/feedback/](https://wystore.ru/feedback/) 提交即可 —— 无需登录，只需填写应用名称（Google Play 链接可选）。也可以在 [Telegram 交流群](https://t.me/+_YytpJdDHgQ4OTYy)中讨论。

## 构建

需要 JDK 17 或更高版本以及 Android SDK Platform 36。

```bash
./gradlew :app:assembleDebug
```

APK 会出现在 `app/build/outputs/apk/debug/app-debug.apk`。

测试：

```bash
./gradlew :app:testDebugUnitTest
```

插桩测试，需要连接设备或模拟器：

```bash
./gradlew :app:connectedDebugAndroidTest
```

### 发布签名

签名检查同样适用于 Wy Store 自己，所以你在本地构建的版本不会被已发布的 release 更新，反之亦然：对 Android 来说它们是不同的应用。

创建密钥（`keytool` 会自己询问密码 —— 不要写在命令里）：

```bash
keytool -genkeypair -v -keystore outputs/wystore-release.jks -alias wystore -keyalg RSA -keysize 4096 -validity 10000
```

签名数据来自仓库根目录的 `keystore.properties`（被 gitignore；模板见 [keystore.properties.example](keystore.properties.example)），或者来自环境变量 `WYSTORE_KEYSTORE`、`WYSTORE_KEYSTORE_PASSWORD`、`WYSTORE_KEY_ALIAS`、`WYSTORE_KEY_PASSWORD`。四个都是必需的：缺少其中任何一个，release 构建都会保持未签名，而不是悄悄用 debug 密钥签名。

### 发布

先在 [CHANGELOG.md](CHANGELOG.md) 里写上新版本号下的条目，然后才打标签。GitHub release 的正文取自那一节，而没有对应条目的标签会让构建失败。

```bash
git tag v<version> && git push origin v<version>
```

CI 会按标签构建 release —— [.github/workflows/release.yml](.github/workflows/release.yml)。仓库 secrets 里必须有 `WYSTORE_KEYSTORE_BASE64`（base64 形式的密钥文件）、`WYSTORE_KEYSTORE_PASSWORD`、`WYSTORE_KEY_ALIAS` 和 `WYSTORE_KEY_PASSWORD`。workflow 会验证 APK 已签名，没签名就失败。

CI secrets 里的签名密钥，任何能修改这个仓库里 workflow 的人都能拿到。如果这不可接受，就在本地构建 release 并手动上传 APK。

## 项目结构

| 路径 | 里面是什么 |
|---|---|
| `app/src/main/java/dev/wystore/data` | 来源（RuStore、Library、GitHub、F-Droid）、目录、模型、APK 校验 |
| `app/src/main/java/dev/wystore/updates` | 下载队列、系统与 Shizuku 安装、调度器 |
| `app/src/main/java/dev/wystore/root` | 可选 Root 安装器与 `su` 探测 |
| `app/src/main/java/dev/wystore/background` | Worker、通知与电池策略 |
| `app/src/main/java/dev/wystore/selfupdate` | Wy Store 自身的更新 |
| `app/src/main/java/dev/wystore/localization` | 把带类型的错误码转成文本 |
| `app/src/main/java/dev/wystore/ui` | Compose 界面、首次向导、Wy Hub 主题、共用组件 |
| `app/src/test` | 单元测试，包括从源那里抓取的 HTML fixture |
| `app/src/androidTest` | 插桩测试 |

源码树仍然是 `dev/wystore`：那是 Java 包的命名空间。Android 应用 id 是单独设置的，为 `app.wystore`。

## 反馈、缺陷报告、建议与 Google Play 应用申请

- **网页表单（无需登录）：** [wystore.ru/feedback/](https://wystore.ru/feedback/) —— 提交缺陷报告、功能建议，以及申请将应用收录到 Wy Store Library（只需应用名称，Google Play 链接可选）。
- **社区交流：** [Telegram 交流群](https://t.me/+_YytpJdDHgQ4OTYy)。
- **问题追踪：** [GitHub Issues](https://github.com/wyrtensi/wystore/issues)。
- **支持项目：** [wystore.ru/donate/](https://wystore.ru/donate/)。

附上诊断报告会让缺陷报告更容易处理：**设置 → 关于 → 诊断报告**。它包含 Android 版本、设备型号、Shizuku、Root 和权限状态、队列以及最近的失败 —— 没有账号、没有链接、没有文件路径。

## 许可证

MIT，见 [LICENSE](LICENSE)。
