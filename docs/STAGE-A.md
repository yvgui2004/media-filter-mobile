# 阶段 A · Room + 增量 MediaStore 同步 + 图库首屏

- 状态：**已完成，真机验收通过**
- 日期：2026-12-04
- 设备：vivo V2405A（Android 17 / API 37，1260×2800）
- 关联：[`V0.1-DESIGN.md`](V0.1-DESIGN.md) §11 阶段 A

---

## 1. 本阶段交付

| 项 | 实现 |
|---|---|
| 权限门 | 首次进入显示说明页；支持完整授权、部分授权、拒绝后跳系统设置 |
| 本地索引 | MediaStore 读取照片/视频元数据，跳过 pending / trashed |
| 持久化 | Room `media_asset`，snake_case 列名，软删除 `deleted_at_ms` |
| 增量同步 | 只写新增/变更行；未变化时 0 次 upsert；标签列不被元数据刷新覆盖 |
| 变更监听 | ContentObserver + 1.5 s 防抖；新增/删除照片后自动重扫 |
| 首屏 | 3 列方形网格、按日分组、日期头显示“今天/昨天/月日 + 星期”、视频时长角标 |
| 状态 | 首次骨架屏、空状态、错误重试、同步进度条、部分授权横幅、下拉刷新 |
| 缩略图 | Coil + VideoFrameDecoder；按目标尺寸解码；缓存键带 `dateModified` |
| 视觉 | 中性画廊 + 深玉强调色；浅色/深色主题；自适应图标 |
| 质量 | `:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:lintDebug` 均通过（0 error）；单测覆盖日期分组与增量写入判定 |

---

## 2. 数据流

```
MediaStore (images + videos)
        │  ContentResolver.query，IO 线程
        ▼
MediaStoreScanner ── ScanOutcome(imageItems, videoItems, errors)
        │
        ▼
MediaRepository.sync()
        │  1. 读取 Room 现有行
        │  2. Default 线程构建 plan：合并元数据、保留 tag_status/tagged_at_ms、
        │     计算待写行与待软删行
        │  3. IO 线程分块 upsert（500/批）
        ▼
Room media_asset
        │  observeActive(): Flow，按 date_taken_ms DESC
        ▼
GalleryViewModel
        │  仅当资产变化时 groupByDay()，同步进度变化不重新分组
        ▼
GalleryScreen（LazyVerticalGrid，3 列）
```

---

## 3. 同步规则

1. **按类型核对删除**：图片、视频各自判断。某一类读取失败（例如只授权照片）时，绝不把它已有的缓存行标记为删除。
2. **空集合保护**：某一类扫描结果为空时不删除该类的缓存行，避免权限或 Provider 瞬时异常清空图库。
3. **只写变化**：比较 URI、大小、修改时间、拍摄时间、尺寸、路径等元数据；无变化时 `updated=0`。
4. **标签保留**：upsert 前把旧的 `tag_status` / `tagged_at_ms` 合并进新行，阶段 B 的打标进度不会被同步重置。
5. **软删除**：消失的资产写 `deleted_at_ms`，保留标签；重新出现时 upsert 会清空删除标记并恢复标签。
6. **并发保护**：`Mutex` 保证同一时刻只有一次同步；ViewModel 对进行中的同步去重。

---

## 4. 真机实测

| 场景 | 结果 |
|---|---|
| 首次全量扫描 | 15,064 图 + 446 视频 = **15,510 条**；扫描 749–827 ms，完整同步 **1.0–1.2 s** |
| 无变化重启 | `scanned=15510 updated=0 deleted=0`，1.0–1.2 s（主要是元数据读取） |
| 新增 1 张图 | ContentObserver 触发；`updated=1`，448 ms，总数 15,511 |
| 删除该图 | `deleted=1`，436 ms，总数回到 15,510 |
| 3 列网格 | 单元 411×411 px（约 137 dp），间距 2 dp |
| 视频缩略图 | 抽帧成功，右下角时长角标（实测 `0:34`） |
| 部分授权 | 横幅出现；未失败的媒体类型缓存完整保留（15,510 条不变） |
| 下拉刷新 | 顶部下拉触发第二次同步，432 ms 完成；指示器随 `isRefreshing` 自动收起 |
| 深色模式 | 图库、顶栏、底栏、同步横幅对比度正常 |
| 字体缩放 200% | 顶栏计数移至标题下方，未裁切；日期头和底部导航标签完整可读 |
| 单元测试 | 日期分组（今天/昨天/跨年、排序、空输入）+ 增量写入判定（元数据变化、仅标签变化、软删除恢复）全部通过 |
| Lint | `lintDebug` 通过；仅剩 targetSdk/依赖版本提示 |

---

## 5. 已知限制

- 每次启动仍完整读取 MediaStore 元数据（约 0.6–0.8 s）以发现删除；尚未使用 MediaStore 变更代次做免扫描启动。
- 某一媒体类型整体被删除时，因空集合保护，该类型的旧行会暂时保留；下次有同类资产或完整扫描时再核对。
- 部分授权下，已缓存但当前不可访问的缩略图显示锁图标占位；尚未提供“仅显示已授权项”的独立视图。
- 首次安装需要约 1 s 建立索引，期间显示骨架屏；已建立索引后首屏从 Room 立即可用。
- Room 当前使用 `fallbackToDestructiveMigration()`，schema 稳定前允许重建。
- 已覆盖日期分组与增量写入判定的 JVM 单测；MediaStore/Room 行为仍以真机手工验收为主，尚无仪器测试。
- 搜索、筛选、多选、智能相册、任务中心仍是后续阶段。

---

## 6. 下一阶段（B）入口

- ✅ 已在阶段 B 完成：`tag` / `asset_tag` / `tag_job` 表、2 worker、640 解码、断点续跑与退避重试；详见 [`STAGE-B.md`](STAGE-B.md)。
- 后台执行策略仍待补：前台服务或 WorkManager、充电/息屏约束。
- 图库打标进度入口已接入；逐条失败原因展示留到任务中心。
