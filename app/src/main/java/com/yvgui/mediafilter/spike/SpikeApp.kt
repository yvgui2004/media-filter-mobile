package com.yvgui.mediafilter.spike

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpikeApp() {
    MaterialTheme(colorScheme = lightColorScheme()) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var log by remember {
            mutableStateOf(
                "Sprint 0 · Media Filter Mobile\n" +
                    "先授权相册，再逐个跑下面的验证。\n" +
                    "结果只在本机显示、不上传。\n\n"
            )
        }
        var busy by remember { mutableStateOf(false) }

        fun runBlock(title: String, block: suspend () -> String) {
            if (busy) return
            busy = true
            log += "▶ $title\n"
            scope.launch {
                val output = runCatching { block() }.getOrElse {
                    "ERROR: ${it.message ?: it::class.simpleName}"
                }
                log += output.trimEnd() + "\n\n"
                busy = false
            }
        }

        Scaffold(
            topBar = { TopAppBar(title = { Text("Sprint 0 · 技术验证") }) },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "五项验证：索引、抽帧、检测器、压缩、FFmpeg。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            runBlock("MediaStore 索引统计") {
                                withContext(Dispatchers.IO) {
                                    val stats = MediaStoreSpike.stats(context)
                                    "照片 ${stats.images} 张，视频 ${stats.videos} 个，查询耗时 ${stats.queryMs} ms"
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("1. 索引统计（照片/视频数量）") }

                    Button(
                        onClick = {
                            runBlock("平台抽帧") {
                                withContext(Dispatchers.IO) {
                                    val result = VideoSpike.sample(context, limit = 10)
                                    "取最近 ${result.videos} 个视频，成功 ${result.framesOk}/${result.framesTried} 帧，耗时 ${result.elapsedMs} ms"
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("2. 抽帧（最近 10 个视频）") }

                    Button(
                        onClick = {
                            runBlock("EfficientDet-Lite0 检测") {
                                withContext(Dispatchers.IO) {
                                    DetectorSpike(context).use { it.runOnLibrary(limit = 10) }
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("3. 检测器（最近 10 张，8 类映射）") }

                    Button(
                        onClick = {
                            runBlock("Media3 压缩") {
                                val uri = withContext(Dispatchers.IO) {
                                    MediaStoreSpike.firstVideos(context, limit = 1).firstOrNull()
                                }
                                if (uri == null) {
                                    "没有可读视频，先往相册放一个 MP4"
                                } else {
                                    CompressSpike.compress(context, uri)
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("4. Media3 压缩（最近一个视频）") }

                    Button(
                        onClick = {
                            runBlock("FFmpeg MOV→MP4") {
                                withContext(Dispatchers.IO) { FFmpegSpike.run(context) }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("5. FFmpeg 转封装（内置 MOV）") }

                    Button(
                        onClick = {
                            runBlock("Media3 MOV→MP4") {
                                val input = withContext(Dispatchers.IO) {
                                    val file = java.io.File(context.cacheDir, "spike_sample.mov")
                                    if (!file.exists() || file.length() == 0L) {
                                        context.assets.open("spike_sample.mov").use { source ->
                                            file.outputStream().use { target -> source.copyTo(target) }
                                        }
                                    }
                                    file
                                }
                                CompressSpike.compressFile(context, input)
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("6. Media3 转 MOV（内置样本）") }

                    Button(
                        onClick = {
                            runBlock("8 类基准测试（COCO 100 条）") {
                                withContext(Dispatchers.IO) { BenchmarkSpike.run(context) }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("7. 8 类基准（100 条 COCO 样本）") }

                    Button(
                        onClick = {
                            runBlock("全量打标压测（2,000 图 + 100 视频）") {
                                withContext(Dispatchers.IO) { TaggingSpike.run(context) }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("8. 全量打标压测（2,000 图 + 100 视频）") }

                    Button(
                        onClick = {
                            runBlock("1 万条全量压测（10,000 图 + 447 视频）") {
                                withContext(Dispatchers.IO) {
                                    TaggingSpike.run(context, photoLimit = 10_000, videoLimit = 447)
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("9. 1 万条全量压测（10,000 图 + 447 视频）") }

                    Button(
                        onClick = {
                            runBlock("MKV 路由测试") {
                                withContext(Dispatchers.IO) { MkvSpike.run(context) }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("10. MKV 路由测试（5 个内置样本）") }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "FFmpeg AAR 仅含 arm64-v8a，且 Free tier 无 H.264 编码器；编码走 Media3。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (busy) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        Text(
                            text = log,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = { log = "" },
                        enabled = !busy,
                    ) { Text("清空日志") }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "数据只在本机",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
            }
        }
    }
}
