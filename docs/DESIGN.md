# Media Filter Mobile · Android MVP 设计文档

- 版本：0.1（已确认方向）
- 日期：2026-12-04
- 状态：**Sprint 0 已完成；v0.1 阶段 A、B、C 已完成（真机验收）**（见 [`V0.1-DESIGN.md`](V0.1-DESIGN.md)、[`STAGE-A.md`](STAGE-A.md)、[`STAGE-B.md`](STAGE-B.md)、[`STAGE-C.md`](STAGE-C.md)）
- 关联项目：`yvgui2004/media-filter`（桌面端，MIT）

---

## 0. 结论先行

1. **形态**：Android 原生（Kotlin + Jetpack Compose），minSdk 26，首发 arm64-v8a。
2. **定位**：本地优先的「相册内容搜索 + 智能相册 + 找到就处理」，不是万能格式转换器。
3. **不 fork PoLang**：MIT 可商用，但它是一个 1.2 GB、KMP 五目标、带 iOS / Ktor 服务端 / Agent / 相机 / 美颜引擎的实验性产品，fork 等于换一个项目做。
4. **不抄 ZenConverter 代码**：AGPL-3.0，代码级复用会传染整个 App；只借鉴它的架构决策（尤其是「Media3 已被真机验证放弃」）。
5. **v0.1 范围**：索引 → 本地打标 → 搜索 → 智能相册 → 视频/图片压缩导出。云端自定义标签放 v0.2。
6. **明确不做**：移动用户文件、Word/PPT 转换、MP4→MOV、自定义 FFmpeg 模板、iOS。
7. **许可路线已定**：App 保持 MIT；本地检测器换成 Apache-2.0 的 MediaPipe EfficientDet-Lite0，不引入 AGPL-3.0 的 YOLOv8n 权重。FFmpeg 用 LGPL Free tier，但**只做转封装**；所有 H.264/HEVC 编码走 Media3 的硬件编码器——实测 Free tier 里没有任何 H.264 编码器（见 §7）。
8. **分发与范围已定**：先出 GitHub APK；v0.1 就包含云端自定义标签（上传前确认）。
9. **节奏**：1 周技术 spike + 5 周 v0.1 + 2 周 v0.2。单人 + AI 协作的估计，不含商店审核等待。

---

## 1. 目标与非目标

### 1.1 目标

让用户在手机上完成这件事：

> 从几千条照片/视频里，按「画面里有什么」找到素材，然后直接压缩、转成通用格式或分享出去。

三个可量化的成功标准：

- 1 万条素材首次索引 + 打标在中端机上 ≤ 10 分钟（充电、前台或后台）。
- 搜索结果 ≤ 200 ms，智能相册打开 ≤ 300 ms。
- 一条 1 分钟 1080p 视频压到 720p，体积下降 ≥ 50%，耗时 ≤ 30 秒，机身不明显发烫。

### 1.2 非目标（v0.1 明确不做）

| 不做 | 原因 |
|---|---|
| 自动把文件移动进真实相册目录 | iOS 相册是虚拟集合，Android 相册是目录；移动会打断其他 App 的引用，且难撤销。改用「智能相册 = 保存的筛选」 |
| Word / PPT / Excel → PDF | 保真度是硬伤；ZenConverter 的 Office 转换至今是 Beta、限 64 MiB、明说版式不保证；对手是 WPS / Office / Adobe |
| MP4 → MOV | 真实需求是反方向（iPhone MOV/HEVC → 安卓/Windows 兼容） |
| 自定义 FFmpeg 命令模板 | 移动端用户不需要，且是安全与支持成本 |
| 云同步 / 桌面配对 | v0.3 再评估，先不做 |
| iOS | 需要 Mac + 开发者账号，等 Android 验证完再说 |

---

## 2. 参考项目技术评估

### 2.1 PoLang（破浪相册）— MIT

- 规模：仓库约 1.2 GB；Android + iOS + KMP shared + C++ 引擎 + Ktor server。
- 栈：Compose、Room、ONNX Runtime Android（MobileCLIP / OPUS-MT）、MNN（VLM）、MediaPipe（人脸/分割）、Coil。
- 能力：MediaStore 增量索引、MobileCLIP 语义搜索、以图搜图、Florence-2 + Qwen3-VL-2B 打标、人脸聚类、自然语言 Agent。
- 结论：**当参考实现读，不 fork**。它的复杂度来自 Agent、相机、美颜、双端，不是相册搜索本身。
- 值得读的文件（MIT，可借用并署名）：

| 路径 | 可借鉴内容 |
|---|---|
| `androidApp/.../data/indexing/MediaIndexingWorker.kt` | WorkManager 增量索引 |
| `androidApp/.../data/indexing/MediaStoreObserver.kt` | 相册变更监听 |
| `androidApp/.../data/indexing/MetadataExtractor.kt` | MediaStore 字段抽取 |
| `androidApp/.../data/indexing/TagIndexUpdater.kt` | 标签写回与失效 |
| `androidApp/.../domain/tag/MobileClip*.kt` | CLIP 推理封装（v0.3 语义搜索用） |
| `androidApp/.../domain/search/SemanticSearchEngine.kt` | 三层召回：显式约束 → 标签 SQL → 向量余弦 |
| `androidApp/.../domain/tag/florence2/Florence2Tagger.kt` | 端侧 VLM 打标（体量大，仅参考） |

### 2.2 ZenConverter — AGPL-3.0

- 规模：约 2k star；Kotlin + Compose，minSdk 26，仅 arm64-v8a。
- 栈：自编译 FFmpegKitNext AAR（LGPL Free tier）、NCNN（Real-ESRGAN / RIFE）、PDFBox-Android、自研 `libzen_office2pdf.so`。
- 架构：`UI → ViewModel → 任务队列 → 前台服务 → ConversionRegistry → 引擎（FFmpeg / Native / Office / NCNN）→ SAF 输出`。
- **最关键的事实**：它最初用 Media3 Transformer 做 MP4 导出，真机上 MKV 输入出现 `ERROR_CODE_MUXING_TIMEOUT`（60 秒无输出），随后引入 FFmpeg 兼容引擎，最终在 ADR-0015 **彻底删除 Media3 路径**，统一到 FFmpeg 单引擎。
- 其他可验证的结论：
  - Office→PDF 是 Beta，文件上限 64 MiB，明确写「版式不保证和 Office 一致」。
  - FFmpeg Free tier（LGPL）不含 libx264，视频重编码需要硬件编码器或替换方案。
  - 大文件用 SAF 文件描述符流式处理，缓存拷贝只是兜底。
- 结论：**代码不能抄（AGPL），决策可以抄**。我们的处理层默认走 FFmpeg 单引擎，避免隐藏的引擎回退。

### 2.3 对本文档的三个直接影响

1. 视频处理不要以 Media3 为主引擎。若为了省电保留 Media3，只用于「MP4 → MP4 压缩」这一条明确路径，并且引擎选择对用户可见。
2. Word→PDF 不上。ZenConverter 已经用 64 MiB + Beta + 不保真替我们验证过成本。
3. 任务必须有前台服务 + 队列 + 取消 + 结果汇总，这是这类 App 的骨架，不是附加功能。

---

## 3. 产品定义

### 3.1 一句话

**按画面内容找到照片和视频，存成智能相册，选中后直接压缩或转成通用格式。**

### 3.2 目标用户

- 手机里有 2k~50k 张照片/视频，靠翻时间线找东西的人。
- 自媒体 / 剪辑 / 宠物 / 游戏录屏用户：素材在手机里，需要按内容筛。
- 在意隐私、不接受把相册传云端的用户。

### 3.3 三条主流程

**流程 A：首次进入**

```
授权相册 → 显示时间线（立即可用）→ 后台建索引 → 标签逐个出现
        → 首次打标完成通知 → 首页出现「截屏 / 食物 / 宠物…」智能相册
```

**流程 B：找素材**

```
搜索框输入关键词 / 点标签 chip / 打开智能相册
→ 结果网格（视频显示时长角标）
→ 组合筛选：类型、日期、文件夹、标签（任一 / 全部）
```

**流程 C：处理**

```
多选 → 底部操作条（压缩 / 转 MP4 / 分享）
→ 参数页（预设 + 预计体积）
→ 前台任务（进度、取消）
→ 结果页（成功/失败、压缩前后体积、打开/分享）
```

### 3.4 信息架构

底部三个 Tab（v0.1；0.1.1 起为悬浮岛 + 整页左右滑动）：

1. **图库**：全部照片/视频时间线 + 顶部搜索入口 + 筛选。
2. **智能相册**：系统推荐（截屏、食物、宠物、文档…）+ 用户自建 + 置顶。
3. **任务**：索引进度、打标进度、处理队列、历史结果。

设置从图库顶栏进入；首次启动用 2 页引导解释「本地处理」和「云端只在你确认后上传」。

---

## 4. 功能规格

### 4.1 媒体索引

数据源：`MediaStore.Images` + `MediaStore.Video`，不用 SAF 全盘扫描（权限与性能都更差）。

抽取字段：

- `_ID`、`CONTENT_URI`、`DISPLAY_NAME`、`MIME_TYPE`、`SIZE`
- `DATE_TAKEN` / `DATE_ADDED` / `DATE_MODIFIED`
- `DURATION`（视频）、`WIDTH`、`HEIGHT`、`ORIENTATION`
- `BUCKET_ID`、`BUCKET_DISPLAY_NAME`、`RELATIVE_PATH`
- `IS_TRASHED`（Android 11+）、`IS_PENDING`

派生字段：

- `mediaType`：image / video
- `isScreenshot`：`RELATIVE_PATH` 含 `Screenshots`/`截屏`，或文件名匹配 `Screenshot_*`/`截屏_*`；不靠 AI。
- `isScreenRecording`：路径含 `Screen recordings`/`录屏`，或文件名匹配。
- `orientation`：竖屏 / 横屏 / 方形（宽高比）。

增量策略：

- 首次全量查询，按 `_ID` 分页（每页 500）。
- 注册 `ContentObserver` 监听 Images/Video 变化，合并 2 秒防抖后增量同步。
- 删除：对比本地存在的 ID 集合与 MediaStore 结果，标记 `deletedAt`，不立即物理删除。
- 应用被杀后，WorkManager 从 `lastMediaId` 续跑。
- 忽略 `.nomedia` 目录（MediaStore 本身已排除）。

### 4.2 打标

三种模式，与桌面端一致：

| 模式 | 本地模型 | 云端 | 自定义标签 | 网络 |
|---|---|---|---|---|
| 纯本地 | ✅ 8 类 | ❌ | ❌ | 不需要 |
| 混合（默认） | ✅ | 只上传本地有命中的素材 | ✅ | 需要 |
| 全云端 | ❌ | 全部素材 | ✅ | 需要 |

**本地 8 类**：person / screen / computer / phone / food / cat / dog / car。

**本地模型**：MediaPipe Tasks Object Detector + **EfficientDet-Lite0**（Apache-2.0，COCO 80 类，内置 NMS）。映射沿用桌面端 `core/tagger.py` 的 COCO → tag 映射（tv→screen、laptop→computer、cell phone→phone、pizza/banana/…→food、bus/truck/bicycle/motorcycle→car）。模型版本标识 `efficientdet-lite0-v1`，参与缓存键。

选择它而不是 YOLOv8n，是因为后者权重是 AGPL-3.0。若 spike 发现 8 类召回明显不足，按顺序评估：YOLOX-Nano（Apache-2.0）→ 购买 Ultralytics 商业授权。不要在未决策前把 AGPL 权重打进 APK。

**抽帧**：

- 图片：1 帧（缩放到 640 letterbox）。
- 视频：沿用桌面端 `core/sampling.py` 的策略：fast=4、auto=6（≥120s 为 8）、fine=12（≥600s 为 16）。
- 抽帧实现：`MediaMetadataRetriever.getFrameAtTime()` 在 15%/35%/55%/75%/90% 时间点取帧；失败时回退 FFmpeg。
- 云端上传的帧：长边 768、JPEG，复用桌面端 `cloud_tagger.py` 的 `JPEG_MAX_SIDE=768`。

**多帧聚合**：沿用桌面端 `aggregate_tags` 的投票语义（同一标签在多帧出现即命中；颜色标签 v0.1 不做）。

**云端协议**：OpenAI 兼容 `/chat/completions`。

- system：`You are a precise frame tagger. Output JSON only.`
- user：桌面端 `build_messages()` 的闭集提示词原样复用：只允许给定标签、可带本地上下文、只回 `{"labels":[...]}`。
- `temperature=0`，`max_tokens` 小，超时 60s，失败重试 1 次。
- 自定义标签解析规则复用桌面端：最多 10 个、每个 20 字、中英文逗号/顿号/分号/制表符/换行分隔、大小写不敏感去重（保留首次写法）。

**缓存键**（Room 唯一索引）：

```
mediaId | dateModified | size | modelVersion | labelSetHash
```

与桌面端 `tag_cache.py` 的「文件身份 + 模型版本」思路一致；云端额外纳入标签集合哈希，增删标签会重打而不是命中旧结果。

**状态机**：

```
PENDING → INDEXED → TAGGING → TAGGED
                          ↘ FAILED（可重试，记录原因）
                          ↘ SKIPPED（用户关闭 / 不支持格式）
```

**功耗策略**：

- 批量打标默认「充电时 + 息屏」运行（WorkManager `requiresCharging=true`，可选 `requiresDeviceIdle`）。
- 用户手动点「立即识别」时解除充电约束，但走前台服务并显示通知。
- 监听 `PowerManager.OnThermalStatusChangedListener`，`SEVERE` 以上暂停，恢复后继续。
- 单条视频打标超过 30 秒强制降级到 2 帧，避免个别文件拖死队列。

### 4.3 搜索与智能相册

**v0.1 搜索**：

- 关键词：匹配文件名、文件夹名、内置/自定义标签名（Room `LIKE`，数据量 ≤ 5 万足够）。
- 标签 chip：多选，支持「任一 / 全部」。
- 组合条件：类型、日期范围、文件夹、时长、方向、是否录屏/截屏。

**智能相册 = 保存的查询**，绝不移动文件：

- 一个智能相册存一段 `queryJson`，打开时动态执行，计数实时算。
- 系统推荐：截屏、录屏、食物、宠物（猫/狗）、人物、车辆、文档/屏幕、竖屏视频。
- 用户自建：例如「我的猫 + 2026 年」「王者荣耀 + 竖屏」「客户素材 + 我的标签」。
- 支持重命名、改条件、置顶、删除（只删查询，不删素材）。
- 同一素材可以同时属于任意多个智能相册——这是相对「自动分类到目录」的核心优势。

`queryJson` 示例：

```json
{
  "mediaType": "any",
  "tagsAny": ["cat", "dog"],
  "tagsAll": [],
  "dateFrom": "2026-01-01",
  "dateTo": null,
  "bucketIds": [],
  "isScreenshot": null,
  "minDurationMs": null,
  "orientation": null,
  "text": ""
}
```

### 4.4 处理与导出

**v0.1 只做四件事**：

1. **视频压缩**：MP4 输入 → MP4 输出，硬件编码（H.264 / HEVC），预设 1080p / 720p / 480p，可选目标体积。
2. **视频兼容转换**：MOV / MKV → MP4；HEVC → H.264。优先 `-c copy` 转封装，失败再重编码。
3. **图片压缩**：JPEG/PNG/WebP → JPEG/WebP，质量 80/60，可选最长边限制。
4. **图片格式转换**：HEIC → JPEG（依赖设备解码器，失败给出明确提示）。

**不做**：音频提取、GIF、拼图、超分、补帧、PDF、Office。这些是 ZenConverter 的战场，进去只会增加支持面。

**处理管线**：

```
选择 → 任务队列（Room）→ 前台服务（串行，最大 1 并发）
→ EngineRegistry 按输入/输出选引擎
   ├─ Media3 Transformer：所有需要编码的任务（MP4/MOV/MKV → MP4，H.264/HEVC，720p/1080p 压缩）
   └─ FFmpegKitNext：只做 -c copy 转封装、容器修复、Media3 不支持的输入；不承担编码
→ 输出到 MediaStore（Movies/MediaFilter、Pictures/MediaFilter）或用户选的 SAF 目录
→ 结果汇总（成功/失败、体积前后、节省百分比）
```

**引擎可见原则**（直接来自 ZenConverter ADR-0015 的教训）：

- 用户能在参数页看到「硬件压缩（快）」还是「兼容转码（慢但通用）」。
- 不做静默的引擎回退；失败就明确告诉用户原因和替代选项。
- v0.1 允许两个引擎共存，但职责硬切：**需要编码只走 Media3；不需要编码的转封装只走 FFmpeg**。实测 FFmpeg Free tier 没有任何 H.264 编码器，这条边界不能模糊。

**输出与安全**：

- 原文件永不修改、永不删除。
- 输出文件名冲突自动加 `(1)`。
- 任务可取消；取消后清理半成品（`IS_PENDING` 记录）。
- 批量任务结束发通知，点击进入结果页。

### 4.5 设置

- 识别模式：纯本地 / 混合 / 全云端。
- 自定义标签：最多 10 个，编辑体验与桌面端一致（粘贴、分隔符、拖拽排序）。
- 云端配置：Base URL、API Key、模型名；支持「测试连接」；Key 存 Android Keystore（`EncryptedSharedPreferences`）。
- 索引：仅在充电时 / 允许移动网络（云端模式）、立即重建索引、清空标签缓存。
- 隐私：一页说明「什么在本地、什么会上传、上传前一定确认」。
- 关于：版本、开源许可、第三方组件。

---

## 5. 技术架构

### 5.1 分层

v0.1 用**单模块 + 包边界**，避免过早拆 Gradle 模块拖慢迭代；边界清晰，后续可平移：

```
app/
  data/
    media/        MediaStore 查询、ContentObserver、缩略图
    db/           Room entities / DAO / migrations
    index/        索引 Worker、状态机
    tag/          本地推理、云端客户端、聚合、缓存
    process/      任务队列、前台服务、引擎路由
  domain/
    model/        MediaAsset、Tag、SmartAlbum、Task
    query/        QueryJson 解析 → SQL
  ui/
    gallery/     时间线、筛选、多选
    albums/      智能相册列表/编辑
    search/      搜索
    tasks/       任务中心
    settings/
    components/  通用组件、主题
  core/
    ml/          推理运行时封装
    media/       抽帧、转码接口
    i18n/        中英文
```

依赖方向：`ui → domain → data`，`data` 不依赖 `ui`；`core` 被所有人依赖但不反向依赖。

### 5.2 技术选型

| 层 | 选择 | 理由 |
|---|---|---|
| UI | Jetpack Compose + Material 3 | 与 ZenConverter / PoLang 一致，生态成熟 |
| 图片加载 | Coil（含 `coil-video`） | 视频缩略图开箱即用 |
| 数据库 | Room + KSP | 结构化查询、迁移、Flow |
| 后台 | WorkManager（索引）+ Foreground Service（用户任务） | 系统约束与通知 |
| 本地推理 | MediaPipe Tasks `tasks-vision` + EfficientDet-Lite0（Apache-2.0） | 官方 Android 集成、内置 NMS、无需自带推理运行时；避开 AGPL 权重 |
| 视频处理 | Media3 Transformer（所有编码）+ FFmpegKitNext AAR（仅转封装） | Media3 硬件编码省电；FFmpeg Free tier 实测无 H.264 编码器，只留 `-c copy` |
| 网络 | OkHttp + kotlinx.serialization | 轻量，云端只需一个 POST |
| 密钥 | EncryptedSharedPreferences / Keystore | 不上传、不明文落盘 |
| 崩溃 | 先接 Firebase Crashlytics 或自建日志 | 上架前必须有 |

> 备注：v0.3 的 MobileCLIP 语义搜索仍需要 ONNX Runtime；v0.1 不引入，能省 10–15 MB（单 ABI）。届时再按需加回。MediaPipe 的检测模型选择在 Spike 0-1 中用 100 条样本对比后锁定。

### 5.3 数据模型（Room）

```sql
media_asset(
  id INTEGER PRIMARY KEY,          -- MediaStore _ID
  uri TEXT NOT NULL,
  media_type INTEGER NOT NULL,     -- 1 image / 2 video
  display_name TEXT NOT NULL,
  mime TEXT NOT NULL,
  size_bytes INTEGER NOT NULL,
  duration_ms INTEGER,
  width INTEGER, height INTEGER,
  date_taken_ms INTEGER,
  date_modified_ms INTEGER,
  bucket_id INTEGER, bucket_name TEXT, relative_path TEXT,
  is_screenshot INTEGER NOT NULL DEFAULT 0,
  is_screen_recording INTEGER NOT NULL DEFAULT 0,
  orientation INTEGER,             -- 0 unknown / 1 portrait / 2 landscape / 3 square
  tag_status INTEGER NOT NULL DEFAULT 0,  -- 0 pending / 1 tagging / 2 done / 3 failed / 4 skipped
  tagged_at_ms INTEGER,
  deleted_at_ms INTEGER
)
INDEX(media_type), INDEX(date_taken_ms), INDEX(bucket_id), INDEX(is_screenshot)

asset_tag(
  asset_id INTEGER NOT NULL,
  tag_id TEXT NOT NULL,
  source INTEGER NOT NULL,         -- 1 local / 2 cloud / 3 user
  confidence REAL,
  created_at_ms INTEGER,
  PRIMARY KEY(asset_id, tag_id, source)
)
INDEX(tag_id)

tag(
  id TEXT PRIMARY KEY,             -- person / food / 踢足球 ...
  group_key TEXT,                  -- people / object / scene / shot / tech / custom
  kind INTEGER NOT NULL,           -- 1 builtin / 2 custom
  label_zh TEXT NOT NULL,
  label_en TEXT NOT NULL
)

smart_album(
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  icon TEXT,
  query_json TEXT NOT NULL,
  sort_order INTEGER NOT NULL DEFAULT 0,
  created_at_ms INTEGER NOT NULL
)

task(
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  type INTEGER NOT NULL,           -- index / tag / compress / convert
  state INTEGER NOT NULL,          -- queued / running / done / failed / cancelled
  progress REAL NOT NULL DEFAULT 0,
  payload_json TEXT,
  result_json TEXT,
  error TEXT,
  created_at_ms INTEGER NOT NULL,
  updated_at_ms INTEGER NOT NULL
)

tag_cache(
  cache_key TEXT PRIMARY KEY,
  tags_json TEXT NOT NULL,
  model_id TEXT NOT NULL,
  created_at_ms INTEGER NOT NULL
)
```

规模估算：5 万素材 + 平均 3 个标签 ≈ 15 万行 `asset_tag`，SQLite 无压力；单表索引后搜索在 10 ms 级。

### 5.4 索引与打标管线

```
App 启动
  → 读 MediaStore 首屏（分页 200）→ UI 立即可用
  → WorkManager 入队 FullIndexWorker（充电/空闲）
      → 分页写 media_asset
      → 每页触发 TagBatchWorker（本地）
      → 本地完成 → 若为混合模式，按「有命中」筛选入队 CloudTagWorker（需确认）
  → ContentObserver 增量更新（新增/修改/删除）
```

关键规则：

- 索引和打标解耦：索引先完成，UI 先可用；标签渐进出现。
- 本地打标失败（模型 OOM / 解码失败）→ 标 `FAILED` 并继续下一条，不阻塞队列。
- 云端失败按错误类型退避：401 停止并提示配置；429 退避 30s；5xx 重试 1 次。
- 任务中心显示「已索引 / 已打标 / 待确认上传 / 失败」四类计数。

### 5.5 权限矩阵

| Android 版本 | 需要的权限 | 说明 |
|---|---|---|
| 13+ | `READ_MEDIA_IMAGES`、`READ_MEDIA_VIDEO` | 分媒体类型申请 |
| 14+ | `READ_MEDIA_VISUAL_USER_SELECTED` | 用户可能只给部分照片；检测到部分授权时提示「仅可搜索已选素材」并给「管理」入口 |
| 10–12 | `READ_EXTERNAL_STORAGE` | 旧模型 |
| 输出 | 无额外权限 | Android 10+ 用 MediaStore 插入自己的媒体；或 SAF 目录 |

注意：

- 申请文案必须说明「用于在本机建立搜索索引」，否则 Google Play 的相册权限审核容易被打回。
- 不使用 `MANAGE_EXTERNAL_STORAGE`（全盘文件权限），上架风险高且没必要。
- 云端模式额外需要 `INTERNET`；纯本地模式可在清单里也不声明网络权限（首发建议声明，便于更新检查，但在隐私页说明）。

### 5.6 后台与功耗

- 索引 Worker：`requiresCharging=true`（默认）、`requiresBatteryNotLow=true`，约束可被「立即索引」覆盖。
- 打标 Worker：链式，单次最多 200 条，避免一次跑太久被系统杀。
- 处理任务：前台服务 + `FOREGROUND_SERVICE_MEDIA_PROCESSING`（Android 14 类型），通知显示当前文件与进度。
- 热节流：`PowerManager.getCurrentThermalStatus()` ≥ `THERMAL_STATUS_SEVERE` 时暂停队列，降到 `LIGHT` 以下恢复。
- 并发：打标按 CPU 核数并行 2；转码串行 1（硬件编码器争用会互相拖慢）。

---

## 6. 可复用清单

### 6.1 从桌面端直接移植（MIT，自有代码）

| 桌面文件 | 手机端用途 | 移植方式 |
|---|---|---|
| `src/mediafilter/core/vocabulary.py` | 26 个内置标签、分组、中英文名 | 导出为 `assets/vocabulary.json`，Kotlin 读取；Python 侧保留唯一真源 |
| `core/sampling.py` | 视频抽帧数量策略 | 直接重写为 Kotlin 常量与函数，配同一组单测 |
| `core/cloud_tagger.py` 的 `build_messages()` | 云端闭集提示词 | 原样移植字符串，保持两端标签结果一致 |
| `core/cloud_tagger.py` 的 `parse_labels()` | 只接受允许集合 | 移植并补单测 |
| `core/tagger.py` 的 COCO→tag 映射、conf 0.25 / IoU 0.45 | 本地打标后处理 | 移植映射表与阈值；检测器换成 EfficientDet-Lite0，NMS 由 MediaPipe 内置 |
| `core/tag_cache.py` 的缓存身份思路 | 避免重复打标 | 改为 Room 唯一键，纳入标签集合哈希 |
| `core/vocabulary.py` 的自定义标签解析规则 | 设置页输入 | 移植 + 同一组边界用例 |
| `i18n/locales/zh.json`、`en.json` | 文案 | 抽取共用 key，App 内用 XML / Compose resources |

**唯一真源原则**：标签表、抽帧策略、提示词三样东西，桌面端与手机端必须由同一份数据生成或逐字一致；改一端时另一端要同步，否则用户在两端的搜索结果会不一致。

### 6.2 从 PoLang 借鉴（MIT，需署名）

- MediaStore 增量索引与 `ContentObserver` 的组织方式。
- 「显式约束 → 标签 SQL → 向量召回」的三层搜索结构（v0.3 用）。
- 后台任务与任务中心的交互范式。

不复制其 Agent、相机、美颜、KMP 层。

### 6.3 从 ZenConverter 借鉴（AGPL，仅读 ADR，不复制代码）

- 引擎注册表 + 前台服务 + SAF 的骨架。
- Media3 退役的结论与失败模式。
- Office 转换的成本边界（用于支撑「不做」的决策）。
- 输出目录、冲突命名、任务结果汇总的产品细节。

---

## 7. 许可证与合规

### 7.1 已定路线：MIT + Apache-2.0 检测器

| 组件 | 许可 | 结论 |
|---|---|---|
| App 代码 | **MIT** | 可开源、可闭源、可商用 |
| 本地检测器 | **Apache-2.0**（MediaPipe EfficientDet-Lite0） | 随 App 分发无传染；保留 NOTICE |
| 视频引擎 | **LGPL-3.0**（FFmpegKitNext Free tier，动态 `.so`） | 保留许可与可替换说明；不含 x264 |
| UI / 数据库 / 图片 | Apache-2.0 / MIT | 常规第三方声明即可 |
| ZenConverter | AGPL-3.0 | **不复制代码**，只借鉴架构决策 |
| PoLang | MIT | 若复制代码，保留版权与许可声明 |

**为什么不用 YOLOv8n**：权重是 AGPL-3.0，打进 APK 会把整个 App 拖进 AGPL 义务，或需要向 Ultralytics 购买商业授权。桌面端可以继续用它（便携包已在 `THIRD_PARTY_NOTICES.md` 声明），移动端首发走 Apache-2.0 检测器。

**H.264 编码（实测更新）**：FFmpegKitNext Free tier 里没有 libx264、没有 libopenh264，也没有 h264_mediacodec。所有需要编码的任务改走 Media3 Transformer 的设备硬件编码器；FFmpeg 只负责 `-c copy` 转封装。这样既不需要 GPL 的 x264，也不依赖 FFmpeg 的编码能力。实测 Media3 能直接读取 MOV 并输出 H.264，HEVC→H.264 也已验证。

### 7.2 分发节奏

首发只出 GitHub APK 侧载，不涉及应用商店审核。进入 Google Play / 国内商店前再补齐：

- Google Play：相册/视频权限的核心功能说明、隐私政策、数据安全表单。
- 国内商店：软著、隐私政策、权限说明、第三方 SDK 清单。
- 云端打标默认不内置服务端点，由用户自填，避免数据出境与第三方 SDK 的额外合规面。

---

## 8. 版本计划与验收

### Sprint 0：技术 spike（1 周，先做，决定可行性）

| # | 验证项 | 通过标准 |
|---|---|---|
| 1 | EfficientDet-Lite0 在真机跑通，并与 YOLOv8n 做 8 类召回对比 | 单帧 ≤ 60 ms（中端机），8 类映射正确；100 条样本上召回相对 YOLOv8n 下降 ≤ 10 个百分点，否则改评 YOLOX-Nano |
| 2 | `MediaMetadataRetriever` 抽帧覆盖 MP4/MOV/HEVC | 90% 测试视频能取到 ≥ 4 帧 |
| 3 | Media3 MP4→MP4 压缩 | 1 分钟 1080p→720p ≤ 30 s，体积降 ≥ 50% |
| 4 | FFmpegKitNext MOV→MP4 remux + HEVC→H.264 | 各 3 个样本成功，失败有明确错误 |
| 5 | 1 万条 MediaStore 索引 | 首屏 ≤ 1 s，全量 ≤ 3 min |

任一失败 → 回到方案层调整（例如换检测器、换编码路径），不进入 v0.1 编码。

> 实测记录见 [`SPRINT0.md`](SPRINT0.md)：真机 8/8 通过；100 张 8 类对比宏召回下降 2.5 pp，260 张 dog/cat 扩样复核下降 3.7 pp；10,446 条全量打标 10.07 min（1 万张照片折算 7.7 min），保留 EfficientDet-Lite0，不评 YOLOX-Nano。

### v0.1（5 周）

- 索引 + 本地打标 + **云端自定义标签（混合/全云端 + 上传确认）** + 图库/搜索 + 智能相册（系统推荐 + 自建）+ 视频/图片压缩 + 任务中心 + 中英文。
- 验收：1 万条素材可用；搜索 ≤ 200 ms；压缩成功率 ≥ 95%；自定义中文标签 100 条人工抽检命中率 ≥ 70%；上传前确认 100% 触发；主流程无崩溃。

### v0.2（2 周）

- MOV / MKV / HEVC 兼容转换、批量队列、失败重试、结果汇总。
- 验收：三种容器各 10 个样本成功率 ≥ 90%；取消任务无残留半成品。

### v0.3（可选）

- MobileCLIP 语义搜索（「海边的日落」）、以图搜图。
- 桌面端配对/同步（局域网只读浏览）。
- 小组件、快捷方式。

---

## 9. 风险清单

| 风险 | 概率 | 影响 | 缓解 |
|---|---|---|---|
| EfficientDet-Lite0 在屏幕/食物等小目标上召回不足 | 中 | 中 | Spike 0-1 用 100 条样本与 YOLOv8n 对比；不达标改评 YOLOX-Nano；仍不达标再考虑 Ultralytics 授权 |
| FFmpeg Free tier 无 H.264 编码器（已实测） | 已发生 | 中 | 编码全部走 Media3；FFmpeg 只做 `-c copy` 转封装；真机已验证 |
| Media3 对 MOV/MKV 输入的兼容性 | 中 | 中 | MOV、HEVC 已验证；MKV 待测，失败时先用 FFmpeg 转封装再交 Media3 |
| 硬件编码器碎片化 | 中 | 中 | 按设备能力探测；HEVC 失败自动回退 H.264 并提示 |
| Android 14 部分相册授权 | 高 | 中 | 首启检测部分授权，明确提示范围；提供「管理」入口 |
| 全量打标发热/掉电 | 高 | 中 | 充电约束、热节流、分批、用户可暂停 |
| 中文自定义标签命中率低 | 中 | 中 | 云端多帧投票；结果可手动改；提示「混合模式更准」 |
| 应用商店相册权限审核 | 中 | 高 | 权限文案、隐私政策、核心功能说明提前准备 |
| 包体过大（模型 + FFmpeg） | 中 | 低 | 单 ABI、int8 模型、按需下载可选模型；目标 ≤ 80 MB |
| 标签两端不一致 | 中 | 中 | 标签表/提示词单一真源 + 同步脚本 + 契约测试 |

---

## 10. 已确认的决策

| 决策 | 结论 | 日期 |
|---|---|---|
| 许可 / 本地模型 | MIT + Apache-2.0 检测器（MediaPipe EfficientDet-Lite0） | 2026-12-04 |
| 首发渠道 | GitHub APK 先行，商店后置 | 2026-12-04 |
| v0.1 云端 | 包含云端自定义标签，上传前确认 | 2026-12-04 |
| 品牌 | 暂沿用 Media Filter，上架前再定 | 2026-12-04 |
| 云打标端点 | 用户自填 OpenAI 兼容端点，不内置默认服务 | 2026-12-04 |

仍未定（不阻塞 Sprint 0）：iOS 时间点；桌面端配对是否进 v0.3。

---

## 附录 A：桌面端 → 手机端能力对照

| 桌面能力 | 手机端处理 |
|---|---|
| 递归扫描文件夹 | MediaStore 全相册索引 |
| ffprobe 元数据 | MediaStore 字段 + 少量 `MediaMetadataRetriever` |
| YOLOv8n（DirectML/CPU） | YOLOv8n int8（ONNX Runtime / NNAPI） |
| 云端 26 类 + 自定义标签 | 同协议，OpenAI 兼容端点 |
| 按标签筛选表格 | 标签 chip + 智能相册 |
| FFmpeg 批量转码 | Media3（MP4 压缩）+ FFmpegKitNext（兼容转换） |
| 命令预览 | 参数页「预计输出」 |
| TXT 报告 | 任务结果页 + 分享 |
| 浅色/深色 | Material You + 深色 |

## 附录 B：参考资料

- PoLang：<https://github.com/littleseven/polang>（MIT）
- ZenConverter：<https://github.com/Jasonzhu1207/ZenConverter>（AGPL-3.0）
- ZenConverter ADR-0015（Media3 退役）：`docs/decisions/0015-retire-media3-transformer-path.md`
- Android Media3 Transformer：<https://developer.android.com/media/media3/transformer/getting-started>
- MediaPipe Tasks Object Detector：<https://developers.google.com/mediapipe/solutions/vision/object_detector>
- Android 14 部分照片访问：`READ_MEDIA_VISUAL_USER_SELECTED`
- Ultralytics 许可：<https://github.com/ultralytics/ultralytics>
- FFmpegKitNext：<https://github.com/arthenica/ffmpeg-kit-next>
