# Media Filter Mobile

[![CI](https://github.com/yvgui2004/media-filter-mobile/actions/workflows/ci.yml/badge.svg)](https://github.com/yvgui2004/media-filter-mobile/actions/workflows/ci.yml)
[![License](https://img.shields.io/github/license/yvgui2004/media-filter-mobile)](LICENSE)

官网与下载页：<https://yvgui2004.github.io/media-filter-mobile/>

Android 端的「相册内容搜索 + 智能相册 + 找到就处理」。Sprint 0 技术验证已完成，v0.1 阶段 A（Room + 增量 MediaStore 同步 + 3 列图库首屏）、阶段 B（本地打标 worker）、阶段 C（搜索、筛选、智能相册）与阶段 D（批量压缩/转封装 + 持久化任务中心）已在真机或模拟器验收通过；0.1.1 补齐悬浮岛导航、全屏查看器、长按多选整理与重复图片相册；0.1.2 让悬浮岛真正浮在内容上，并加入长按拖动多选与 Q 弹切换；0.2.0 落地真实批量处理：预检、压缩、转封装、输出校验、暂停/继续/取消/重试、热暂停与任务持久化。0.3.0 落地阶段 E：可选的云端打标，走 OpenAI 兼容的 Chat Completions 协议，逐批确认、只上传缩略帧，标签与本地结果合并进搜索和智能相册。0.3.1 修复「查看并确认」需要等候选查询跑完才弹层的问题：点按立即弹出确认页并显示加载骨架，同时为候选排序补索引（Room v8）。0.4.0 补齐云端用量与参考费用、四家供应商预设、`content` 对象兼容，以及平台解不了的视频用 FFmpeg 兜底抽帧（Room v9）；连续失败 3 次的素材会打上「处理失败」状态标签并退出所有队列，任务中心可逐项重试或删除（Room v10）。0.5.0 加入全库离线文字识别：设备端 ML Kit 中文模型识别图内文字（Room v11），搜索框可按图内文字匹配，关键词规则能把文字命中变成标签；云端打标改为 4 路并发、遇 429 自动降级并复用连接，已成功处理（包括零标签结果）的素材不再重复入队；关闭查看器不再把图库滚回照片日期。仓库主入口已切到图库，Sprint 0 的 spike harness 保留在 `app/src/main/java/com/yvgui/mediafilter/spike/` 供回归。

## 界面

<p align="center">
  <img src="docs/screenshots/task-center.png" width="220" alt="任务中心">
  <img src="docs/screenshots/batch-sheet.png" width="220" alt="批量压缩参数">
  <img src="docs/screenshots/upload-confirm.png" width="220" alt="上传前确认">
</p>
<p align="center">
  <img src="docs/screenshots/cloud-settings.png" width="220" alt="云端设置">
  <img src="docs/screenshots/cloud-task.png" width="220" alt="云端识别进度">
  <img src="docs/screenshots/task-center-dark.png" width="220" alt="任务中心（深色）">
  <br>
  <sub>阶段 D 为真实批处理（任务中心与批量弹层截图来自 vivo V2405A 真机，1260 × 2800）；上传前确认、云端设置与云端识别进度来自阶段 E 的实际运行。</sub>
</p>

## 文档

- 设计文档：[`docs/DESIGN.md`](docs/DESIGN.md)
- v0.1 设计稿：[`docs/V0.1-DESIGN.md`](docs/V0.1-DESIGN.md)（低保真：[`docs/v0.1-design.html`](docs/v0.1-design.html)）
- 阶段 A 实现与实测：[`docs/STAGE-A.md`](docs/STAGE-A.md)
- 阶段 B 实现与实测：[`docs/STAGE-B.md`](docs/STAGE-B.md)
- 阶段 C 实现与实测：[`docs/STAGE-C.md`](docs/STAGE-C.md)
- 阶段 D 实现与实测：[`docs/STAGE-D.md`](docs/STAGE-D.md)
- 阶段 E 设计稿：[`docs/STAGE-E-DESIGN.md`](docs/STAGE-E-DESIGN.md)
- 阶段 E 实现与实测：[`docs/STAGE-E.md`](docs/STAGE-E.md)
- 0.1.1 交互与整理：[`docs/FEATURES-0.1.1.md`](docs/FEATURES-0.1.1.md)
- 0.1.2 悬浮岛浮层与拖动多选：[`docs/FEATURES-0.1.2.md`](docs/FEATURES-0.1.2.md)
- Sprint 0 实测：[`docs/SPRINT0.md`](docs/SPRINT0.md)
- 隐私说明：[`PRIVACY.md`](PRIVACY.md)

## 环境要求

- JDK 17（`JAVA_HOME` 指向 JDK 17；本机为 `C:\src\jdk17`）
- Android SDK Platform 35、Build-Tools 34+
- Android 设备或模拟器（minSdk 26）

## 构建

```bash
JAVA_HOME=C:/src/jdk17 ./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/` 下的 `app-arm64-v8a-debug.apk`、`app-armeabi-v7a-debug.apk`、`app-x86_64-debug.apk` 与 `app-universal-debug.apk`。

## 安装

最新 APK 见 [Releases](https://github.com/yvgui2004/media-filter-mobile/releases/latest)。Release 按 ABI 提供 `arm64-v8a` / `armeabi-v7a` / `x86_64` 分包和 universal 包，真机一般装 `arm64-v8a`。Release 包用本机证书签名；模拟器（x86）安装 universal 包时加 `--abi x86`。

真机（arm64）：

```bash
adb install -r app-release.apk
```

MuMu 等 x86 模拟器需要强制 32 位 ABI，因为 MediaPipe 0.10.14 没有 x86_64 原生库：

```bash
adb install -r --abi x86 app-release.apk
```

启动后授权相册，即可看到按日分组的图库首屏。需要回归 Sprint 0 验证项时，临时把 `MainActivity` 的内容切到 `SpikeApp()`；当前主入口是 `MediaFilterApp()`。

## 当前状态

| 验证项 | 状态 |
|---|---|
| **阶段 A：索引 + 图库首屏** | ✅ 15,510 条首扫 1.0–1.2 s；无变化重启 0 写入；新增/删除 0.44 s；3 列按日分组；下拉刷新；深色模式；lint 通过 |
| **阶段 B：本地打标 worker** | ✅ 2 worker、640 解码、视频 2–3 帧投票；断点续跑、暂停/继续、3 次退避重试；约 16–17 条/s（1 万条约 10 min）；15,506 完成 / 4 失败；lint 通过 |
| **阶段 C：搜索 + 筛选 + 智能相册** | ✅ 文本/标签/类型组合筛选；任一/全部；最近搜索；保存为智能相册；9 个系统推荐相册实时计数 + 封面；置顶/重命名/删除；搜索 19 样本 39–85 ms（P95 ≤ 85 ms）；迁移保留 15,510 素材；lint 通过 |
| **0.1.1：悬浮岛 / 查看器 / 多选整理 / 重复图片** | ✅ 整页 Pager + 连续平移指示；SaveableStateHolder 保留一级页面状态；图片缩放与视频播放查看器；长按多选、手动相册（schema v4）、信息面板、系统删除确认；pHash 重复分组（≤8 汉明、≥3 张、±3% 长宽比）真机 120 组 / 562 张；迁移保留 15,511 素材；32 项单测与 lint 通过 |
| **0.1.2：悬浮岛浮层 / Q 弹切换 / 拖动多选** | ✅ 岛与选择条改为内容之上的浮层，照片从岛两侧与下方滚过；148dp 底部滚动余量；两浮层统一 312×70dp 胶囊（35dp 圆角）；弹簧缩放+滑入的进出场；长按后拖动多选/反选、72dp 边缘自动滚动，覆盖图库/搜索/筛选相册/手动相册/重复图片；普通滑动仍滚动；真机验证拖动、反选、跨屏自动滚动；lint 与 32 项单测通过；后续补充无文字下划线悬浮岛、图片/视频默认相册、重复图片快捷删除（保留每组最高清一张）；再加主页日期滚动条、所有媒体页日期分组与拍摄/添加/修改/大小排序（Room v5 存 date_added_ms），并把左右滑的 Pager 重组与邻页组合开销消掉；多选条改为纯图标五等分、左右对称，拖动日期滚动条时导航岛按同款进出场动画收起，避免遮住底部日期；智能相册页补上系统导航条 inset；多选条改为「打开方式·相册·信息·删除·分享」纯图标五等分，前四个按钮以自身为原点吸出二级岛、选择后吸回；二级岛打开方式面板改为固定高度骨架 + 淡入、信息标签展开动画，淡入与缩放分离，消除点开闪烁 |
| **阶段 D：批量处理 + 任务中心（0.2.0）** | ✅ 批量压缩 1080p/720p/480p（Media3 H.264/AAC）、图片压缩（长边 1920/1280/854）、FFmpeg `-c copy` 转封装；预检拒绝无解码器/不可转封装文件、缺音轨提示、1.2× 空间门槛；输出校验（缺轨/不可读删除，时长偏差保留）；任务持久化（Room v6）、暂停/继续/取消/重试/移除、热暂停与自动恢复、结束通知；模拟器实测 2:00 1080p → 720p 省 166.9 MB；vivo V2405A 真机回归 5 分钟 1080p → 720p（省 77.1 MB）、HEVC/PCM/FFV1 转封装预检、HEIC → JPEG、热暂停、取消清理与进程被杀恢复；15 项路由与校验单测 |
| **阶段 E：云端打标（0.3.0）** | ✅ OpenAI 兼容 Chat Completions；纯本地/混合/全云端三种模式；Keystore（AES-256-GCM）加密 Key 与末四位掩码、测试连接；自定义标签（最多 10 个）；Room v7 批次与明细持久化；单 worker 逐项上传，暂停/继续/取消/重试、2s/8s 退避、重启恢复；只发缩略帧（长边 768px JPEG，视频 30%/70% 两帧），每批 ≤ 20 项且逐批确认；云端标签与本地标签合并进搜索和智能相册；完成通知；模拟器实测 401、429 重试、响应缺失、慢请求暂停/取消、进程被杀恢复，14 项单测通过 |
| **0.3.1：确认页即时弹出 + 索引** | ✅ 「查看并确认」立即弹出确认页，候选读取期间显示骨架与「正在读取候选…」、按钮禁用，读取完成后填充缩略图；请求号防止过期结果回填；Room v8 为候选排序 `media_asset(date_added_ms, date_taken_ms, id)` 与 `cloud_batch_item(asset_id, state)` 补索引；HTTP 非 2xx 错误带上游 `error.message`；模拟器用真实 DeepSeek（`deepseek-flash`）跑通测试连接（1016 ms）与 20 项批次（19 成功 / 1 个无解码器视频失败，561.8 KB） |
| **0.4.0：用量费用 / 供应商预设 / 抽帧兜底** | ✅ 解析 `usage` 汇总批次 tokens（↑输入 ↓输出）与每项请求耗时；可选填输入/输出单价（元/百万 tokens），批次显示参考费用，单价随批次快照；DeepSeek / 通义千问 / 智谱 GLM / OpenAI 预设与模型候选；兼容 `content` 为对象及 `input/output_tokens`；平台解不了的视频（FFV1）改用 FFmpegKit 兜底抽帧，临时帧读取后即删；连续失败 3 次的素材写入「处理失败」系统标签（kind=2 / source=4）并退出本机与云端候选，任务中心与图库识别横幅的失败清单支持点条目打开原图（查看器内左右滑动整个失败清单，返回后清单保持原样）、逐项重试、整批重试与系统删除确认；多选条重排为「批量处理 · 添加到相册 · 信息 · 删除 · 用其他应用打开 · 分享」，批量处理并入吸出岛（压缩/转封装 + 图片长边预设，原文件不动），「用其他应用打开」弹出系统自己的应用选择器（不直接交给默认应用），旧的批量弹层与打开方式面板随之下线；主页同步只在本次启动首次打开图库时自动执行，之后仅由主动下拉刷新触发（移除 MediaStore 自动同步观察者，新照片在下一次刷新时出现）；删除流程支持自绘确认：Android 12+ 可开启「管理照片和视频」特殊权限，首次点删除显示授权引导，授予后在吸出岛内用缩略图确认卡直接删除（仍走 `createDeleteRequest`，系统不再弹白色授权框），未授予时引导授权或回退系统删除；失败清单逐项删除补上应用内确认，避免授权后无确认直删；删除完成等轻提示改为应用内深色胶囊（玉色对勾 + 文案 + 可选「查看」），不再使用默认 Snackbar 样式；Room v10（迁移回填既有失败项）；23 项单测；模拟器 mock 实测 20 项批次 13,895 tokens、参考费用 ¥0.032、平均 30 ms/项；vivo V2405A 真机验证 FFV1 走 FFmpegKit 抽出 30%/70% 两帧（修复 SAF 句柄复用导致第二帧失败），迁移后回填 4 个失败素材 |
| **0.5.0：离线 OCR / 图内文字搜索 / 云端并发** | ✅ 设备端 ML Kit 中文文字识别，模型随 APK 打包（无 Google Play 服务的设备可用），全库自动排队、2 路并行、暂停/继续/失败重试；识别文本存入 Room v11（`asset_text`），搜索框按子串匹配图内文字，信息面板显示全文并可复制，关键词→标签规则可回溯已识别素材、删除规则时回收对应标签；云端打标单批改为 4 路并发（20 项批次 38.4 s → 7.4 s），429 自动降级到 1 路，HTTP 连接复用不主动断开；已成功处理的素材（包括零标签结果）不再进入候选队列；关闭查看器不再把原图库滚回照片所在日期；离线 OCR 使 debug APK 增至 86 MB，发布改为按 ABI 拆分 + universal 包 |
| MediaStore 索引 | ✅ 真机（15,065 图 / 447 视频，26 ms） |
| 平台抽帧 | ✅ 真机（50/50 帧） |
| EfficientDet-Lite0 检测 | ✅ 真机（28.7 ms/张，8 类映射已验证） |
| 8 类召回对比 | ✅ 100 张 COCO：宏召回 0.822 vs YOLOv8n 0.847（-2.5 pp），通过 |
| dog/cat 扩样复核 | ✅ 260 张：dog 0.76 vs 0.77，cat 0.79 vs 0.86，宏召回 -3.7 pp |
| 全量打标压测 | ✅ 10,446 条 10.07 min；1 万张照片折算 7.7 min；温度 34.4°C，无热节流 |
| Media3 720p 压缩 | ✅ 真机（22 MB → 14 MB，2.3 s） |
| Media3 MOV / HEVC → H.264 | ✅ 真机 |
| FFmpeg 转封装 | ✅ 真机（`-c copy`） |
| FFmpeg H.264 编码 | ❌ Free tier 无编码器，编码统一走 Media3 |
| MKV 输入路由 | ✅ 5 样本：Media3 直读可用（0.29–0.72 s）；FFmpeg 转封装 10–28 ms；需输出轨道校验 |

## 技术栈

Kotlin 2.0 · Jetpack Compose · Room 2.6 · Coil 2.7 · Media3 Transformer · MediaPipe Tasks · ML Kit 文字识别（离线中文）· FFmpegKitNext（arm64）

## 隐私

App 默认以纯本地模式运行，索引、识别、搜索与筛选全部在本机完成，不联网。云端识别是可选项：开启「混合 / 全云端」并逐批确认后，才会向你配置的端点发送缩略帧（不发送原图、位置与文件名）。详见 [`PRIVACY.md`](PRIVACY.md)。

## 许可

应用代码采用 [MIT License](LICENSE)。第三方组件各自适用其许可：FFmpegKitNext 为 LGPL-3.0，MediaPipe 模型为 Apache-2.0。上架前补齐 `THIRD_PARTY_NOTICES`。
