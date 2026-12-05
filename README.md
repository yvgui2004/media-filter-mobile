# Media Filter Mobile

[![CI](https://github.com/yvgui2004/media-filter-mobile/actions/workflows/ci.yml/badge.svg)](https://github.com/yvgui2004/media-filter-mobile/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/yvgui2004/media-filter-mobile)](https://github.com/yvgui2004/media-filter-mobile/releases/latest)
[![License](https://img.shields.io/github/license/yvgui2004/media-filter-mobile)](LICENSE)

相册里的内容，搜得到，找得回。按内容、标签、文件名，甚至图里的文字找到照片；智能相册自动按日归类，重复图片一次看清，批量压缩与转封装原图不动。索引和识别都在手机本地完成，照片不上传。云端识别是可选增强，逐批确认后只发送缩略帧。

*Media Filter — an on-device photo and video library for Android: search by content, tags, file name or text inside images; organize, compress and de-duplicate without touching the originals.*

<p align="center">
  <a href="https://yvgui2004.github.io/media-filter-mobile/">
    <img src="https://img.shields.io/badge/%E4%B8%BB%E9%A1%B5-%E6%88%AA%E5%9B%BE%E4%B8%8E%E4%B8%8B%E8%BD%BD-2E6F5E?style=for-the-badge" alt="主页：截图与下载" height="42">
  </a>
  <a href="https://github.com/yvgui2004/media-filter-mobile/releases/latest">
    <img src="https://img.shields.io/badge/%E4%B8%8B%E8%BD%BD-Android%20APK-1F3A5F?style=for-the-badge&logo=android&logoColor=white" alt="下载 Android APK" height="42">
  </a>
  <br>
  <sub>Android 8.0+ · 绝大多数手机选 arm64-v8a，老款 32 位选 armeabi-v7a</sub>
  <br>
  <sub>在线主页：<a href="https://yvgui2004.github.io/media-filter-mobile/">yvgui2004.github.io/media-filter-mobile</a> · 发布页：<a href="https://github.com/yvgui2004/media-filter-mobile/releases">GitHub Releases</a></sub>
</p>

<p align="center">
  <img src="docs/screenshots/overview.png" width="900" alt="任务中心、文字识别、上传确认、云端识别、云端设置与深色模式">
  <br>
  <sub>截图来自 vivo V2405A 真机（1260 × 2800），不是设计稿或渲染图。</sub>
</p>

## 0.5.5 更新

- **退出查看器回到对应位置**：在图库点开媒体后左右滑动到别的日期，返回时图库会自动滚动到刚才看到的这张；原地关闭则图库保持不动
- **已经可见就不跳**：如果滑到的那张本来就在图库里显示着，返回时不滚动，画面保持原样

## 0.5.4 更新

- **相册里也能长按多选**：相册详情、手动相册、搜索结果与重复图片页长按任意媒体即可进入多选，底部出现与图库一致的选择条
- **完整操作**：选择条上的批量处理、添加到相册、信息、删除、用其他应用打开与分享都可用
- **退出顺序一致**：返回键先收起二级面板、再退出选择、最后离开相册；顶栏返回与批量入队后的「查看」也会正确清理选择

## 0.5.3 更新

- **查看器操作指向当前媒体**：打开查看器后滑到下一张，底部悬浮岛的信息、删除、批量处理、添加到相册、分享与用其他应用打开都作用在当前显示的这一张，不再是打开时的第一张
- **返回与横屏一致**：返回键关闭查看器时同样携带当前媒体，横屏顶栏操作同步修正

## 0.5.2 更新

- **文字识别失败清单**：任务中心的「查看失败 N」打开失败清单，显示缩略图、文件名、尝试次数与失败原因；点条目直接在查看器中打开，可左右滑动浏览全部失败项
- **单条重试 / 删除**：每个失败项可以单独重新识别或删除，底部保留「重试失败项」整批重试
- **与已有清单一致**：复用本机识别与云端识别的失败清单交互；查看器打开期间清单保持不动，关闭后原位恢复

## 0.5.1 更新

- **后台继续识别**：OCR 运行时启动前台服务并持有唤醒锁，切换到其他 App 后继续处理；通知栏显示实时进度，可直接暂停
- **自动启停**：识别完成、暂停或失败时服务自动退出并移除通知，唤醒锁同步释放；进程被系统回收后再次启动会接着未完成项继续
- **熄屏策略**：标准 Android 上熄屏后继续识别；OriginOS 等厂商系统会在熄屏几分钟后冻结后台应用，需要在「设置 → 电池 → 后台耗电管理」中允许本 App 后台耗电
- **权限说明**：新增 `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`WAKE_LOCK`，仅用于 OCR 后台运行，详见 [PRIVACY.md](PRIVACY.md)

## 0.5.0 更新

- **离线图内文字识别**：设备端 ML Kit 中文模型随 APK 打包，没有 Google Play 服务的设备也能用；全库自动排队、2 路并行，任务中心可暂停、继续、重试失败项；切到后台或熄屏后由前台服务保持运行，通知栏显示进度
- **图内文字搜索**：搜索框直接匹配识别文本，查看器信息面板显示全文并可一键复制
- **关键词 → 标签规则**：命中即打标签，对已识别素材立即回溯生效；删除规则时回收对应标签
- **云端打标 4 路并发**：20 项批次由 38.4 s 降到 7.4 s，遇 429 自动降级到 1 路，HTTP 连接复用
- **队列不再空转**：已成功处理的素材（包括零标签结果）不会重复进入候选队列
- **导航修正**：关闭查看器不再把图库滚回照片所在日期
- **按 ABI 分包**：离线模型让包体变大，从本版起提供 arm64-v8a / armeabi-v7a / x86_64 与 universal 四种 APK

## 功能

- **按内容搜索**：人物、屏幕、电脑、食物等本地标签，与文件名、类型、日期组合筛选，支持「任一 / 全部」
- **图内文字**：离线中文 OCR 识别聊天截图、票据与文档里的文字；搜索、信息面板与关键词标签共用同一份识别结果
- **智能相册**：9 个系统推荐相册实时计数与封面，筛选条件可保存为智能相册；手动相册按加入时间整理
- **批量处理**：视频 1080p / 720p / 480p 压缩、图片长边压缩、FFmpeg `-c copy` 转封装；预检、输出校验、暂停/继续/取消/重试，任务持久化
- **重复图片**：pHash 感知哈希找出相似照片，按组确认，保留最清晰的一张，不提供一键全删
- **悬浮岛与查看器**：整页 Pager、连续平移指示；图片缩放/双击、视频自绘控制条、横竖屏、播放设置；长按多选、拖动反选与二级岛操作
- **可选云端识别**：任意 OpenAI 兼容端点，DeepSeek / 通义千问 / 智谱 GLM / OpenAI 预设；只上传 768 px 缩略帧，每批 ≤ 20 项且必须确认
- **本地优先**：索引、标签、OCR 与搜索全部在本机完成；无广告、无统计 SDK，原图只读不写

## 图内文字（0.5.0）

<p align="center">
  <img src="docs/screenshots/ocr-task.png" width="260" alt="任务中心的文字识别卡片：4526 / 15069 项，2 路并行">
</p>

识别在设备上离线完成，识别结果写入 Room 的 `asset_text` 表，按素材缓存：

- **全库自动排队**：进程启动后自动开始，最新照片优先；2 个 worker 各自持有识别器，失败 3 次后标记为失败，可在任务中心重试
- **搜索即用**：中文没有合适的分词器，搜索走 `LIKE` 子串匹配，输入任意连续文字即可命中图片
- **关键词规则**：把关键词映射到内置标签或自定义标签（任务中心 → 文字标签）；新增规则会回溯已识别素材，删除规则会回收对应标签
- **完全离线**：模型随 APK 打包，不依赖 Google Play 服务，也不发送任何图片或文本

## 云端识别（可选）

默认关闭，纯本地模式不发起任何网络请求。开启后走 OpenAI 兼容的 Chat Completions 协议：

- 三种模式：纯本地 / 混合（本地没把握时才上传）/ 全云端
- 只发送缩略帧：照片 1 帧、视频 30% 与 70% 两帧，长边 768 px JPEG；不发送原图、位置与文件名
- 每批最多 20 项、逐批确认；批内 4 路并发，429 自动降级；支持暂停、继续、取消、逐项重试与失败清单
- API Key 用 Android Keystore（AES-256-GCM）加密保存，界面只显示末四位；可开启「仅 Wi-Fi 上传」
- 云端标签与本地标签合并进搜索、智能相册与信息面板

## 下载与安装

最新 APK 见 [Releases](https://github.com/yvgui2004/media-filter-mobile/releases/latest)，也可以从[在线主页](https://yvgui2004.github.io/media-filter-mobile/)直接下载。

| 文件 | 适用 | 大小 |
| --- | --- | --- |
| [`app-arm64-v8a-release.apk`](https://github.com/yvgui2004/media-filter-mobile/releases/latest/download/app-arm64-v8a-release.apk) | 绝大多数 Android 手机（推荐） | 49 MB |
| [`app-armeabi-v7a-release.apk`](https://github.com/yvgui2004/media-filter-mobile/releases/latest/download/app-armeabi-v7a-release.apk) | 32 位旧设备 | 37 MB |
| [`app-x86_64-release.apk`](https://github.com/yvgui2004/media-filter-mobile/releases/latest/download/app-x86_64-release.apk) | 模拟器 | 34 MB |
| [`app-universal-release.apk`](https://github.com/yvgui2004/media-filter-mobile/releases/latest/download/app-universal-release.apk) | 不确定架构时使用 | 73 MB |

1. 下载对应架构的 APK 并传到手机
2. 点击安装，首次会提示「不允许安装未知应用」，按提示允许即可
3. 启动后授权相册，等待索引完成；OCR 会在后台自动开始

> **后台识别**：OCR 运行时会显示一条常驻进度通知，切到其他 App 或熄屏后继续识别，可在通知里暂停。部分厂商系统（如 OriginOS）会额外冻结后台应用，如果锁屏几分钟后进度停住，请到系统设置 → 电池 → 后台耗电管理，把 Media Filter 设为「允许后台耗电」；必要时再打开「自启动」，并在最近任务里锁定本 App。

> **签名说明**：发布包使用独立证书签名，同签名的旧版可以直接覆盖安装并保留索引、标签、OCR 结果与相册。如果你之前装的是自己编译的 debug 包，签名不同，需要先卸载——卸载会清空 App 数据，索引与 OCR 会重新生成。

## 从源码构建

环境要求：JDK 17、Android SDK Platform 35、Build-Tools 34+。

```bash
JAVA_HOME=C:/src/jdk17 ./gradlew :app:assembleDebug
```

由于按 ABI 分包，debug 产物在 `app/build/outputs/apk/debug/`：

```text
app-arm64-v8a-debug.apk
app-armeabi-v7a-debug.apk
app-x86_64-debug.apk
app-universal-debug.apk
```

发布包需要本机 `~/.gradle/gradle.properties` 里的 `MEDIAFILTER_RELEASE_*` 签名属性；未配置时 `assembleRelease` 输出未签名包。CI 只构建 debug 包。

```bash
./gradlew :app:testDebugUnitTest   # 74 项单测
./gradlew :app:lintDebug           # Android Lint
```

安装到真机：

```bash
adb install -r app-arm64-v8a-debug.apk
```

MuMu 等 x86 模拟器需要强制 32 位 ABI，因为 MediaPipe 0.10.14 没有 x86_64 原生库：

```bash
adb install -r --abi x86 app-universal-debug.apk
```

需要回归 Sprint 0 验证项时，临时把 `MainActivity` 的内容切到 `SpikeApp()`；当前主入口是 `MediaFilterApp()`。

## 技术一览

Kotlin 2.0 · Jetpack Compose · Room 2.6（schema v11）· Coil 2.7 · Media3 Transformer · MediaPipe Tasks · ML Kit 文字识别（离线中文）· FFmpegKitNext（arm64）

```text
app/src/main/java/com/yvgui/mediafilter/
├── data/
│   ├── media/       MediaStore 扫描与增量同步
│   ├── tag/         本地 EfficientDet-Lite0 打标 worker
│   ├── ocr/         ML Kit 中文 OCR、asset_text、关键词规则
│   ├── cloud/       OpenAI 兼容客户端、批次队列、4 路并发
│   ├── process/     压缩 / 转封装任务与输出校验
│   ├── search/      组合筛选 SQL
│   └── db/          Room 实体、DAO 与迁移
├── domain/          素材与标签模型
└── ui/              图库、搜索、相册、任务中心、查看器、悬浮岛
```

- 图库：MediaStore → Room 索引，按日分组、3 列网格、日期滚动条与三种排序
- 本地识别：2 个 worker、640 px 解码、视频 2–3 帧投票；约 16–17 条/s，1 万张约 10 分钟
- 图内文字：1600 px 长边解码、2 个 worker、25 s 超时；识别文本最多保留 4000 字
- 云端识别：批内波次并发（默认 4 路），supervisor 独占暂停/取消/失败状态，429 降级，连接复用
- 批量处理：Media3 负责编码，FFmpegKit 只做 `-c copy` 转封装（Free tier 没有 H.264 编码器）

<details>
<summary><b>开发与实测记录</b>（点击展开）</summary>

| 验证项 | 状态 |
|---|---|
| **阶段 A：索引 + 图库首屏** | ✅ 15,510 条首扫 1.0–1.2 s；无变化重启 0 写入；新增/删除 0.44 s；3 列按日分组；下拉刷新；深色模式；lint 通过 |
| **阶段 B：本地打标 worker** | ✅ 2 worker、640 解码、视频 2–3 帧投票；断点续跑、暂停/继续、3 次退避重试；约 16–17 条/s（1 万条约 10 min）；15,506 完成 / 4 失败；lint 通过 |
| **阶段 C：搜索 + 筛选 + 智能相册** | ✅ 文本/标签/类型组合筛选；任一/全部；最近搜索；保存为智能相册；9 个系统推荐相册实时计数 + 封面；置顶/重命名/删除；搜索 19 样本 39–85 ms（P95 ≤ 85 ms） |
| **0.1.1–0.1.2：悬浮岛 / 查看器 / 拖动多选** | ✅ 整页 Pager + 连续平移指示；图片缩放与视频播放；长按多选、拖动反选与跨屏自动滚动；pHash 重复分组（汉明 ≤ 8、每组 ≥ 3 张）；真机 release 帧统计 modern jank 0.43%、p90 12 ms |
| **阶段 D：批量处理（0.2.0）** | ✅ Media3 1080p/720p/480p、图片长边压缩、FFmpeg 转封装；预检与输出校验；任务持久化、暂停/继续/取消/重试、热暂停与自动恢复；真机 5 分钟 1080p → 720p 省 77.1 MB |
| **阶段 E：云端打标（0.3.0–0.4.0）** | ✅ OpenAI 兼容；纯本地/混合/全云端；Keystore 加密 Key；批次持久化；只发缩略帧；用量与参考费用；DeepSeek / 通义 / 智谱 / OpenAI 预设；FFmpeg 兜底抽帧；处理失败清单 |
| **0.5.0：离线 OCR / 图内文字搜索 / 云端并发** | ✅ 全库 OCR 2 路并行；搜索按文本子串命中；关键词→标签规则可回溯；20 项云端批次 38.4 s → 7.4 s；429 降级；零标签结果不再重复入队；74 项单测 + lint 通过 |
| **0.5.1：后台 / 熄屏识别** | ✅ 前台服务（specialUse）+ 唤醒锁 + 常驻进度通知，可暂停；切后台实测 13,553 → 14,441 持续识别；OriginOS 熄屏后仍会被系统冻结，已在 README 与通知文案中说明 |
| **0.5.2：文字识别失败清单** | ✅ 「查看失败 N」打开清单，点条目在查看器中打开并可左右滑动；单条重试/删除与整批重试；复用本机/云端失败清单组件 |
| **0.5.3：查看器操作指向当前媒体** | ✅ 滑到第 2、3 张后信息面板显示当前文件，删除/批量/分享等同样按当前页执行；返回键携带当前媒体；模拟器自建测试图回归通过 |
| **0.5.4：相册内长按多选** | ✅ 相册详情/手动相册/搜索/重复图片页长按即进入多选，选择条与二级岛在覆盖页上正常显示；返回顺序为面板→选择→相册，顶栏返回清理选择；模拟器回归通过 |
| **0.5.5：退出查看器回到对应位置** | ✅ 查看器滑到别的日期后返回，图库滚动到当前这张（按网格行对齐）；原地关闭或目标已可见时不滚动；模拟器回归通过 |
| **全量打标压测** | ✅ 10,446 条 10.07 min；1 万张照片折算 7.7 min；温度 34.4°C，无热节流 |
| **8 类召回对比** | ✅ 100 张 COCO：宏召回 0.822 vs YOLOv8n 0.847（-2.5 pp）；dog/cat 扩样 260 张复核通过 |
| **FFmpeg 限制** | ✅ Free tier 无 H.264 编码器，编码统一走 Media3；FFmpeg 只做 `-c copy`，原生库仅 arm64 |

</details>

## 隐私

App 默认以纯本地模式运行，索引、识别、搜索与筛选全部在本机完成，不联网；图内文字识别使用随 APK 打包的模型，识别文本只写入本机数据库。云端识别是可选项：开启「混合 / 全云端」并逐批确认后，才会向你配置的端点发送缩略帧（不发送原图、位置与文件名）。App 关闭了 Android 自动备份，也没有广告、统计或崩溃上报 SDK。完整说明见 [`PRIVACY.md`](PRIVACY.md)。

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

## 许可

应用代码采用 [MIT License](LICENSE)。第三方组件各自适用其许可：FFmpegKitNext 为 LGPL-3.0，MediaPipe 模型为 Apache-2.0，ML Kit 文字识别模型按 Google 的条款随包分发；再分发 APK 时请遵守对应许可。
