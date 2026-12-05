# 阶段 D · 批量处理与任务中心

- 状态：**已完成，MuMu 模拟器验收通过**
- 日期：2026-12-05
- 设备：MuMu Nx（Android 15 / API 35，1260×2800，x86_64 + ARM 转译）
- 关联：[`V0.1-DESIGN.md`](V0.1-DESIGN.md)、[`STAGE-C.md`](STAGE-C.md)

---

## 1. 本阶段交付

| 项 | 实现 |
|---|---|
| 批量压缩 | 1080p / 720p / 480p 三档，Media3 Transformer 输出 H.264 + AAC MP4；只在源分辨率更大时降分辨率，不放大 |
| 图片压缩 | 长边 1920 / 1280 / 854，JPEG q85；PNG 保持 PNG；EXIF 方向按 `ImageDecoder` 校正（API 28+） |
| 转封装 | FFmpeg `-c copy` 把 MOV / MKV 等封装转为 MP4；仅接受 H.264/HEVC + AAC/Opus，不重编码 |
| 预检 | 开始前逐项 `MediaExtractor` 探测：无视频轨 / 解码器缺失 / 不可转封装的文件直接拒绝并列出原因；缺音轨允许但提示；空间 < 1.2× 估算时禁止开始 |
| 输出校验 | 缺视频轨 / 缺音轨 / 不可读 / 0 字节 → 判失败并删除产物；时长偏差 > max(2 s, 5%) → 判失败但保留产物；只有校验通过的产物才计入完成 |
| 输出位置 | `Movies/MediaFilter`、`Pictures/MediaFilter`；通过 MediaStore `IS_PENDING` 写入，原文件不动 |
| 任务中心 | 索引/识别卡 + 处理卡（实时进度、当前文件、已省体积）+ 最近完成/失败/已取消；暂停、继续、取消、重试、移除；结果列表可直接打开产物 |
| 热控 | API 29+ 监听 `PowerManager` 热状态，严重时自动暂停并提示「设备温度较高，已暂停」，恢复后自动继续 |
| 通知 | 任务结束通知（`batch_processing` 通道，点击回到任务中心） |
| 持久化 | Room v6：`process_task` / `process_item`；应用被杀后任务不丢，重启从队列恢复 |
| 入口 | 多选条新增「批量处理」（六等分）；图库选择 → 批量弹层显示真实数量/体积/估算；任务中心「新建」回图库 |

---

## 2. 架构

```
BatchActionSheet ──preflight──▶ ProcessingManager ──▶ ProcessDao (Room v6)
        │                         │
        │                    MediaProbe (MediaExtractor + MediaCodecList)
        │                         │
        └──enqueue──▶ 单 worker ──▶ ProcessRouting ──▶ Media3VideoEngine  (压缩)
                                      │               FFmpegRemuxEngine   (转封装)
                                      │               ImageEngine         (图片)
                                      ▼
                              OutputValidator（轨道/时长/可读）
                                      │
                              MediaPublisher（MediaStore IS_PENDING）
                                      │
                              markItemDone / markItemFailed（同一 NonCancellable 事务）
```

- 单 worker 串行处理条目，避免同时占用硬件编码器；任务和条目状态全部落 Room，瞬时进度只放 `StateFlow`。
- 取消 = 取消协程 + `NonCancellable` 清理；暂停时当前条目回队列，已完成条目保留。
- 「发布 + 写库」放在同一个 `NonCancellable` 块内：暂停恰好落在发布期间时，产物和完成记录要么都落盘、要么都放弃，不会出现「文件已进相册但条目被回队」的重复产物。

## 3. 路由与校验规则

| 输入 | 压缩 | 转封装 |
|---|---|---|
| 图片 | 按长边缩放，JPEG/PNG | 拒绝：`NOT_VIDEO` |
| H.264/HEVC + AAC/Opus | 允许 | 允许（`-c copy`） |
| 无视频轨 / FFV1 等无解码器格式 | 拒绝：`UNSUPPORTED_VIDEO_CODEC` | 拒绝 |
| 无音轨 | 允许（预检提示「无音轨将输出无声视频」） | 允许（不映射音轨） |
| 音频解码器缺失 | 拒绝：`UNSUPPORTED_AUDIO_CODEC` | — |
| 无 H.264 编码器 | 拒绝：`UNSUPPORTED_ENCODER` | — |
| VP9 / PCM 等不可复制音频 | — | 拒绝：`NOT_REMUXABLE` |

估算按档位给出区间（720p 45–70%、1080p 65–90%、480p 25–45%、不可降分辨率 85–105%、图片 35–65%、转封装 98–102%），界面只显示区间；空间要求取上界 × 1.2。

## 4. 实测记录（MuMu Nx）

| 场景 | 结果 |
|---|---|
| 1080p 2:00 视频 720p 压缩 | 234,679,962 B → 59,667,692 B，H.264/AAC，时长 2:00 不变，界面显示「省 166.9 MB」 |
| 1080p 0:30 视频 720p 压缩 | 23,085,064 B → 14,630,029 B，1280×720，30.037 s，输出校验通过 |
| 图片压缩 | 134,559 B → 48,730 B（JPEG），输出校验通过 |
| FFV1 MKV 压缩 | 预检拒绝「找不到视频轨」，未生成任何输出 |
| HEVC 转封装 | 编码保持 HEVC，体积/时长基本不变（2,636,346 B） |
| H.264 转封装 | 14,630,029 B → 14,643,230 B（`-c copy`，`+faststart`） |
| 暂停 / 继续 | 长视频中途暂停 → 卡片「已暂停，已完成 n 项保留」→ 继续后完成，只产生一个产物 |
| 热暂停 | `cmd thermalservice override-status 3` → 「温度暂停 / 设备温度较高，已暂停」；恢复 0 后自动继续并完成 |
| 取消 | 「已取消，半成品已清理」；`cache/process/<id>` 为空，输出目录无新增文件 |
| 失败 / 重试 | 入队后删除源文件 → 「无法读取文件：Failed to instantiate extractor.」；恢复源文件后重试只重跑失败项，任务转为已完成 |
| 进程被杀 | 运行中 `am force-stop` → 重启应用后任务为「已暂停」，临时文件已清理，继续可完成 |
| 数据库迁移 | 既有 v5 数据迁移到 v6 成功，无崩溃 |
| 通知 | 任务结束通知正常投递（通道 `batch_processing`） |
| 质量 | `assembleDebug`、`testDebugUnitTest` 通过；新增 15 项路由/校验单测 |

## 5. 验收中发现并修复的问题

1. **暂停恰好落在发布期间会产生重复产物**：`withContext` 在调用方已取消时会丢弃结果，即便发布本身已完成，导致条目回队、恢复后再次发布。修复：把「发布 + 记完成」合并进同一个 `NonCancellable` 步骤；暂停先于发布的运行会被 `ensureActive` 丢弃并回队，暂停晚于发布的运行会带着完成记录进入暂停。
2. **暂停/恢复可能同时跑起两个 worker**：旧 worker 的 `finally` 会把刚替换上的 `workJob` 置空，随后再启动一个 worker，两个 worker 处理同一队列。修复：`finally` 只在 `workJob === 自己` 时清空；单测与真机热暂停回归均通过。
3. **图片预检误判**：`BitmapFactory` 在 `inJustDecodeBounds` 下成功也返回 `null`，改为只读 `outWidth/outHeight` 判断可解码。

## 6. 已知限制

- 没有前台服务：系统回收进程时任务会中断；下次启动会把「运行中」任务重置为「已暂停」，可手动继续（半成品会清理）。
- FFmpegKit Free 只有 arm64 原生库：x86 设备上转封装返回 `FFMPEG_UNAVAILABLE`；压缩/图片不受影响。
- HEIC → JPEG 走 `ImageDecoder` 路径，模拟器无 HEIC 样本，未做真机回归。
- 空间不足拦截目前只有单元级验证（界面上按 1.2× 估算上界判断）。
- 热暂停依赖 API 29+ 的 `PowerManager` 热状态；更低版本不做热暂停。
- 输出文件名按「原名 + 档位」生成，重复压缩会得到 `xxx-720p-720p.mp4` 这类带后缀链的名字，由 MediaStore 去重。
