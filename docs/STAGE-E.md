# 阶段 E · 云端打标

- 状态：**已完成；MuMu Nx 模拟器验收、真实供应商（DeepSeek）联调通过；vivo V2405A 真机安装检查。0.4.0 补齐用量/费用、供应商预设、视频抽帧兜底与处理失败清单**
- 日期：2026-12-05
- 设备：MuMu Nx（Android 15 / API 35，1260×2800，x86_64 + ARM 转译）；vivo V2405A（Android 17 / API 37，arm64，1260×2800）
- 关联：[`STAGE-E-DESIGN.md`](STAGE-E-DESIGN.md)、[`STAGE-D.md`](STAGE-D.md)

---

## 1. 本阶段交付

| 项 | 实现 |
|---|---|
| 协议 | OpenAI 兼容 `POST {endpoint}/chat/completions`，`Authorization: Bearer`，`temperature=0`、`max_tokens=256`；端点自动补齐 `/chat/completions` |
| 识别模式 | 纯本地（默认，不出网）/ 混合（本地没把握时才上传）/ 全云端（照片 + 视频） |
| 候选集 | 排除已删除、已有云端标签、永久失败和正被批次占用的素材；混合模式只取本地已完成、且没有任何标签或最高本地置信度 < 0.35 的照片 |
| 上传单位 | 照片 1 帧；视频取 30% 与 70% 两帧，同一请求内两个 `image_url` |
| 缩略帧 | 长边 768 px、JPEG q80，超 150 KB 逐级降质，最低 q50；只在内存生成，不写磁盘 |
| 确认 | 每一批都必须确认，不可关闭；每批最多 20 项（硬上限 50）；点「查看并确认」立即弹出确认页，候选读取期间显示骨架与「正在读取候选…」，按钮禁用；读取完成后显示缩略图、项数、帧数与体积区间（0.3.1） |
| 配置 | 模式、端点、模型、API Key、仅 Wi-Fi；端点校验（非本机必须 HTTPS）；测试连接显示耗时与错误；DeepSeek / 通义千问 / 智谱 GLM / OpenAI 预设一键填端点与模型（0.4.0） |
| 用量与费用 | 解析响应 `usage`（兼容 `input_tokens` / `output_tokens`），按批次汇总 tokens 与每项请求耗时；可选填输入/输出单价（元/百万 tokens），批次卡片显示参考费用（0.4.0） |
| 供应商兼容 | `content` 支持字符串、文本分片数组与 `{"text": ...}` 对象；未知端点仍可手动填写（0.4.0） |
| 视频兜底 | 平台 `MediaMetadataRetriever` 失败后改用 FFmpegKit 抽帧（临时 JPEG 读取后即删），覆盖 FFV1 等平台不支持的编码；FFmpeg 原生库仅 arm64（0.4.0） |
| API Key | Android Keystore AES-256-GCM 加密，密文与 IV 长度写入 SharedPreferences，界面只显示末四位，不写日志 |
| 自定义标签 | 最多 10 个、每个 20 字；进入提示词白名单；删除只影响后续识别，历史标签保留 |
| 提示词 | 内置 8 类中文标签（人物、屏幕、电脑、手机、食物、猫、狗、车）+ 自定义标签；返回 JSON 只接受白名单内标签 |
| 响应解析 | 兼容纯 JSON、代码围栏、夹在散文里的 JSON；置信度 0–1 或百分数归一；< 0.5 丢弃；每名取最高；最多 5 个；HTTP 非 2xx 时带上游 `error.message`（≤160 字）便于排查 |
| 持久化 | Room v9：`cloud_batch` / `cloud_batch_item`（v7 建表），v8 为候选排序与条目查询补索引，v9 增加 model、tokens、duration、单价快照列 |
| 执行 | 单 worker 串行上传；暂停/继续/取消/重试；可重试错误按 2s / 8s 退避，最多 3 次尝试；配置类错误立即终止整批 |
| 恢复 | 应用重启时把 RUNNING 批次改为 PAUSED（「应用重启，已暂停」），运行中的条目回队列；无网络暂停，恢复网络或关闭仅 Wi-Fi 后自动继续 |
| 标签合并 | 云端标签写入 `asset_tag`（`source=2`），搜索计数、智能相册、信息面板与本地标签同源；信息面板标「云端」并显示置信度 |
| 通知 | 批次结束通知（通道 `batch_processing`，点击回任务中心） |
| 网络安全 | `network_security_config` 默认禁明文；仅 `localhost` / `127.0.0.1` / `10.0.2.2` 允许 HTTP；不跟随重定向；响应上限 1 MB |

---

## 2. 架构

```
CloudSettingsScreen ──▶ CloudConfigStore（SharedPreferences + Keystore AES-GCM）
TaskCenterScreen ──previewCandidates──▶ CloudDao.candidates（Room SQL）
        │ 确认
        ▼
CloudUploadManager（单 worker，StateFlow 只放瞬时进度）
        │
        ├─ CloudThumbnailer：ImageDecoder / MediaMetadataRetriever / FFmpegKit → JPEG
        ├─ CloudClient：HttpURLConnection（超时/状态码/中断）
        ├─ CloudPrompt：提示词构建 + 白名单解析
        └─ CloudDao：批次/条目状态机 + asset_tag 写入
```

- 批次与条目状态全部落 Room，暂停/取消置标志位；取消时 `client.abort()` 断开在途连接，未发送的帧直接丢弃。
- 暂停是「完成当前项再停」：在途请求返回后先写完该条，再在下一项开始前暂停；取消则立即断开。
- 标签写入与条目完成在同一事务里，避免「标签已写、条目未完成」的重复上传。
- 缩略帧默认纯内存生成（设计稿写的是 `cache/cloud/<batchId>`）；只有平台解码失败、走 FFmpeg 兜底时，临时 JPEG 会写入 `cache/cloud` 并在读取后立即删除。

## 3. 请求与提示词

请求体（摘要）：

```json
{
  "model": "qwen-vl-plus",
  "temperature": 0,
  "max_tokens": 256,
  "messages": [
    {"role": "system", "content": "…只从给定标签中选择…返回 JSON…"},
    {"role": "user", "content": [
      {"type": "image_url", "image_url": {"url": "data:image/jpeg;base64,…"}},
      {"type": "text", "text": "请从这些标签中选择：人物、屏幕、电脑、手机、食物、猫、狗、车、figure"}
    ]}
  ]
}
```

视频在同一请求里放两个 `image_url`（30% / 70%），并提示「以下两帧来自同一段视频，请综合两帧内容标注」。

解析规则：优先读取 `choices[0].message.content`（字符串或 `[{type:"text",text:"…"}]` 数组）；去掉代码围栏；只保留白名单内的标签；置信度 >1 按百分数除以 100，夹紧到 0–1，< 0.5 丢弃；同名取最高；最多 5 个。

## 4. 实测记录（MuMu Nx，本地 mock OpenAI 服务）

| 场景 | 结果 |
|---|---|
| 测试连接 | 「连接正常 · 5 ms」，mock 收到 Bearer 与 64×64 测试帧 |
| 混合模式批次 | 8/8 成功，8 个请求各 1 帧，共 151,692 B；只写入「猫」（「手办」不在白名单被丢弃） |
| 全云端批次 | 20 项 / 33 帧，13 个视频请求为 `images=2`；19/20 成功（FFV1 MKV 无法抽帧，条目失败「无法读取缩略帧」），共 631,498 B |
| 自定义标签 | 添加 `figure` 后新批次写入 `cat=19` 与 `custom:f85bdc67=19`；白名单外的「手办」仍被丢弃 |
| 搜索合并 | 标签 «猫» 计数 19；文本 `figure` 命中 19 项；信息面板显示「猫 · 92% · 云端」「figure · 77% · 云端」与本地「食物 · 54%」 |
| 401 | 首个请求即整批失败：卡片「1 项失败 · API Key 无效或已过期」，不继续消耗额度 |
| 失败重试 | 恢复模型后点「重试」：12 项全部成功、225.1 KB，批次转「已完成」 |
| 429（首次） | 同一请求 2 秒后自动重试成功，3 项全部完成（mock 日志两笔同 body） |
| 响应缺 choices | 2 项失败「云端返回无法解析」，批次标记失败、可重试 |
| 慢请求 + 暂停 | 30 秒读超时后按退避等待，暂停在退避中被识别 → 卡片「已暂停」；继续后再取消 → 「已取消，未发送的缩略帧已丢弃」，两项回到待确认 |
| 进程被杀 | 上传中 `am force-stop`，重启后批次「已暂停 · 应用重启，已暂停」，运行中条目回到队列 |
| 通知 | 批次结束正常投递（通道 `batch_processing`） |
| 数据库迁移 | 既有 v6 数据迁移到 v7、v8 成功，无崩溃；待上传数、批次列表正常 |
| 确认页弹出（0.3.1） | 「查看并确认」点击后约 1 帧内弹出确认页，候选读取期间显示骨架与「正在读取候选…」；11 项候选随后填充缩略图；关闭或切换请求用请求号丢弃过期结果 |
| 真机安装（vivo V2405A） | 升级安装后启动正常，15,515 项素材索引完成、本地识别恢复；纯本地模式下云端配置禁用，未创建任何批次、未上传内容 |

### 4.1 真实供应商（DeepSeek）

| 场景 | 结果 |
|---|---|
| 测试连接 | `https://api.deepseek.com` + `deepseek-flash`，「连接正常 · 1016 ms」，服务端接受 `image_url` 数据帧 |
| 全云端批次 | 20 项（测试素材）→ 19 项成功、1 项失败「无法读取缩略帧」（FFV1 视频无解码器）；发送 561.8 KB，库内记录 575,249 B；全部条目首次尝试即完成 |
| 标签写入 | 云端标签 `屏幕 9`、`食物 3`、`手机 1`；`asset_tag.source=2`，信息面板显示「· 云端」 |
| 混合模式 | 切到混合后待确认 11 项（无云端标签且本地置信度 < 0.35 的照片），确认页正常显示 11 项预览 |

### 4.2 0.4.0（MuMu Nx，本地 mock 返回 usage）

| 场景 | 结果 |
|---|---|
| 用量汇总 | 20 项批次：15 成功 / 5 失败（4 个已删除的旧 MediaStore 条目、1 个 FFV1），13,895 tokens（↑13,220 ↓675），累计请求 604 ms，库内 `cloud_batch` 与条目 sum 一致 |
| 费用估算 | 填入 2 / 8 元每百万 tokens 后，完成卡片显示「参考费用 ¥0.032 · 平均 30 ms/项」；单价快照写入批次，改设置不影响历史批次 |
| 供应商预设 | 点 DeepSeek 后自动填 `https://api.deepseek.com` + `deepseek-flash`，并显示模型候选；通义千问 / 智谱 / OpenAI 同样生效 |
| `content` 对象 | mock 返回 `{"text": "<json>"}`，17 项批次 16 成功（1 个 FFV1），确认兼容分支生效 |
| 视频兜底（模拟器） | 模拟器 x86_64 无 FFmpeg 原生库，FFV1 仍失败并落「无法读取缩略帧」，未崩溃 |
| 视频兜底（真机） | vivo V2405A（arm64）：平台 `MediaMetadataRetriever` 读不到 FFV1 时长，转 FFmpegKit 成功抽出 30% / 70% 两帧（320×240 → JPEG）；20 项批次中该视频请求带 2 个 `image_url`，条目完成。期间发现并修复 SAF 读参数复用导致第二帧立即失败（rc=1）的问题，改为每帧重新取句柄 |

### 4.3 处理失败标签（0.4.0，Room v10）

| 场景 | 结果 |
|---|---|
| 迁移 | v9 → v10 写入 `process_failed` 系统标签（`kind=2`、`source=4`），只回填 `tag_status=3` 且 `tag_job.attempts >= 3` 的素材；vivo V2405A 回填 4 项（`.jpf` / `.gif` / `.png` / `.mp4`），尝试次数均为 3 |
| 第三次失败 | 本机识别第 3 次失败写入「处理失败」，`nextAsset` 不再领取；云端缩略帧不可读或请求重试 3 次耗尽时写入；配置类错误不写，避免整批素材被误标 |
| 失败清单 | 图库识别横幅「查看失败 N」与任务中心「查看失败 N」打开同一个底部清单（横幅在重试等待期间也保留入口）；显示缩略图/类型图标、文件名、原因、尝试次数与状态（未满 3 次标「等待重试」，满 3 次标「处理失败」）；本机与云端共用同一套行布局 |
| 单项与整批重试 | 行内「重试」清除标签并重新排队，整批「重试失败项」只处理失败项；重试后清单行消失，第三次失败后标签与行重新出现 |
| 查看原图 | 点清单行打开查看器，标题与计数（如 `2 / 3`）显示该失败项及其在失败清单中的位置，可左右滑动浏览全部失败项；无法解码的素材显示「无法打开这张图片」错误占位；图库横幅与任务中心两个入口行为一致；云端失败清单共用同一套行布局与打开逻辑 |
| 删除 | 行内「删除」走 `MediaStore.createDeleteRequest` 系统确认，删除后素材从清单与图库消失 |
| 队列排除 | 本机与云端候选 SQL 排除带 `process_failed` 的素材；云端批次/单项重试与成功重跑都会清除标签 |
| 信息面板 | 标签列表置顶显示「处理失败」，不显示百分比；其他标签保持置信度与来源显示 |

## 5. 测试

- `CloudPromptTest`（9 项）：白名单去重、纯 JSON / 代码围栏 / 散文提取、白名单过滤与低置信度丢弃、百分数归一、每名取最高且最多 5 个、非法 JSON 返回空、视频提示词。
- `CloudEndpointTest`（5 项）：HTTPS 与本机 HTTP、拒绝远程 HTTP 与缺 scheme、忽略 query/fragment、只追加一次 `/chat/completions`、退避序列 2s/8s/30s。
- `CloudUsageTest`（6 项）：`usage` 解析、`input/output_tokens` 别名、total 回退、空 usage、累加、费用估算与未配置返回 null。
- `CloudPresetsTest`（3 项）：四个预设端点匹配（容忍尾斜杠与 `/chat/completions`）、自定义端点不匹配、默认模型在候选列表内。
- `./gradlew :app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleDebug` 通过。

## 6. 已知边界

- 真实供应商目前只联调过 DeepSeek（`deepseek-flash`，图片走 `image_url` 数据帧）；其他服务商的字段差异（如要求公网图片 URL、单独的鉴权头）未逐一覆盖；`content` 对象与 `input/output_tokens` 已按兼容分支处理。
- 费用是按用户填写的单价估算的参考值，不代表供应商账单；未填单价时只显示 tokens。响应没有 `usage` 时批次不显示用量。
- 云端返回空标签时条目记为成功但不写标签，素材仍留在候选集，可换模型后重试。
- 视频只取两帧，快速剪辑或画面剧烈变化的视频可能漏标；FFmpeg 兜底只在 arm64 真机可用（vivo V2405A 已用 FFV1 验证两帧），x86 模拟器仍会报「无法读取缩略帧」。
- 「仅 Wi-Fi」与断网暂停依赖 `ConnectivityManager` 回调；模拟器上用慢请求与进程重启覆盖了主要路径，未单独模拟 Wi-Fi/移动网络切换。
