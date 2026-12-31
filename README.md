# 爸爸的频道（DadTV）

给 Android TV 盒子（M8S PRO W，Android 7.1.2）用的专属桌面 App：
开机直接进入，只显示佛法开示、善法故事和经典好剧；不需要 Google 服务，也不需要 SmartTube。

## 功能

- **首页像 YouTube**：一排一个分类，大图卡片；上下换分类，左右选影片。
- **打开很快**：GitHub 每天凌晨把全部集数整理成一个档案（`catalog` 分支的 `catalog.json`），电视直接读，不用现场搜。
- **用盒子上的 SmartTube 播放**：播完自动回来接下一集；没装 SmartTube 就用内置播放器（设置里可以换）。
- **继续看**：第一排是最近看的 6 个节目。
- 其他应用和设置在最底下一排。

### 内置播放器的遥控器

| 按键 | 作用 |
|---|---|
| OK | 暂停／继续 |
| 左／右 | 退 10 秒／进 30 秒（按住更快） |
| 上／下 | 显示片名和进度 |
| 频道 + ／ 频道 − | 下一集／上一集 |
| 返回 | 回到列表（自动记住看到哪里） |

## 自动编译与自动更新

- 改了代码推到 `main` → GitHub Actions 自动编译，发布新的 Release（`v1.0.N`，附 `DadTV.apk` 和 `version.json`）。
- 盒子上的 App 每 6 小时、以及播放失败时，会检查最新 Release；有新版本就在背景下载，
  然后在首页跳出「有新版本，按 OK 更新」，再在系统画面按「安装」即可（进度不会丢）。
- **YouTube 改版怎么办**：`Watch YouTube library` 工作流每天检查 NewPipeExtractor 有没有新版本，
  有的话自动改 `app/build.gradle`、自动编译、自动发布 → 盒子自己提示更新。完全不用动手。
- 签名钥匙放在 repo 的 Secrets（`KEYSTORE_B64`、`KEYSTORE_PASSWORD`），不在代码里。

## 安装到盒子（第一次）

1. 到 Releases 下载 `DadTV.apk`，复制到 U 盘，在盒子的文件管理器里打开安装。
2. 打开「爸爸的频道」→ 全部应用 → 本 App 设置 → **设定为默认桌面**，选「始终 / Always」。

## 远程更新节目单（直接改 GitHub 上的档案）

节目单就是这个 repo 里的 **`web/dadtv/channels.json`**。在 GitHub 网页上点开它 → 铅笔图示 → 修改 → Commit，
盒子上的 App 最多 30 分钟内会拿到新的节目单（想马上看到：本 App 设置 →「保存并立即更新节目单」）。
只改这个档案不会触发重新编译。App 内置的备用节目单也是同一份档案。

### 节目的写法

```json
{ "type": "search",   "title": "显示的名字", "query": "YouTube 搜索字", "must": ["标题必须有的字"], "min_minutes": 8 }
{ "type": "series",   "title": "包青天", "query": "包青天 1993 第集", "must": ["包青天"] }
{ "type": "playlist", "title": "某个播放清单", "url": "https://www.youtube.com/playlist?list=..." }
{ "type": "channel",  "title": "某个频道", "url": "https://www.youtube.com/@频道名" }
{ "type": "video",    "title": "单一影片", "url": "https://www.youtube.com/watch?v=..." }
```

- 分类的 `mode`：`videos` = 影片直接排在首页（各来源轮流、每天换一批）；`songs` = 每首歌一格、连续播；不写 = 一个节目一格。
- `playlists` 可以加 `queries`（多个搜索字）和 `uploader`（上传者名字要含这些字）；`playlist` 可以加 `"reverse": true`（清单是倒着排的）。
- 找播放清单：把搜索字写进 `catalog/probe.txt`，跑「Probe playlists」工作流，会列出候选清单。
- `search`：按 YouTube 搜索结果排列，往下滚会自动载入更多。
- `series`：连续剧。先找 YouTube 上最完整的全集播放清单，再用搜索补缺集，认出集数后按顺序排好。
- `playlists`：一个节目底下有很多部剧（例如大爱剧场）：先列出一部部剧，点进去看全集。
- `playlist` 是最准的：如果找到某部剧完整、顺序正确的播放清单，把 `series` 换成 `playlist` 最好。
- `exclude`：标题有这些字就不要（例如 `["单田芳", "评书"]`）。连续剧默认已排除评书、相声、有声书、解说、“一口气看完”。
- `must` 用简体或繁体都行；`min_minutes` 用来过滤掉太短的片段。

## 如果哪天播不了

通常等一两天：NewPipe 团队修好 → 每日检查自动编译 → 盒子提示更新。
想马上试：Actions →「Watch YouTube library」→ Run workflow。

## 授权

`YoutubeHttpDataSource.java` 来自 NewPipe（GPL-3.0），本项目同样以 GPL-3.0 供个人使用。
