package com.yvgui.mediafilter.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yvgui.mediafilter.MediaFilterApplication
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import com.yvgui.mediafilter.domain.cloud.CloudEndpoint
import com.yvgui.mediafilter.domain.cloud.CloudMode
import com.yvgui.mediafilter.domain.cloud.CloudPresets
import com.yvgui.mediafilter.data.cloud.CloudConfirmResult
import com.yvgui.mediafilter.ui.components.QueueAllDialog
import com.yvgui.mediafilter.data.cloud.CloudTestResult
import com.yvgui.mediafilter.ui.components.safeNavigationBarBottom
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.launch

private sealed interface TestUi {
    data object Idle : TestUi
    data object Testing : TestUi
    data class Ok(val millis: Long) : TestUi
    data class Error(val message: String) : TestUi
}

private const val MaxTags = 10
private const val MaxTagLength = 20

/**
 * Real Stage E settings: mode, endpoint, model, Keystore-backed key, connection test,
 * custom tags, and the candidate queue. Nothing is uploaded from this screen without
 * opening the confirmation sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CloudSettingsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val manager = (context.applicationContext as MediaFilterApplication).cloudUploadManager
    val config by manager.config.collectAsStateWithLifecycle()
    val pending by manager.pendingCount.collectAsStateWithLifecycle()
    val queue by manager.queue.collectAsStateWithLifecycle()
    val tags by manager.observeCustomTags().collectAsStateWithLifecycle(initialValue = emptyList())

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var endpoint by rememberSaveable { mutableStateOf(config.endpoint) }
    var model by rememberSaveable { mutableStateOf(config.model) }
    var priceIn by rememberSaveable { mutableStateOf(priceInput(config.inputPricePerM)) }
    var priceOut by rememberSaveable { mutableStateOf(priceInput(config.outputPricePerM)) }
    var endpointFocused by remember { mutableStateOf(false) }
    var testUi by remember { mutableStateOf<TestUi>(TestUi.Idle) }
    var showAddTag by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var showUpload by remember { mutableStateOf(false) }
    var showQueueAll by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<List<MediaAssetEntity>>(emptyList()) }
    var preparing by remember { mutableStateOf(false) }
    var uploadRequest by remember { mutableStateOf(0) }

    fun note(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun openUpload() {
        if (pending <= 0) {
            note("暂无可上传项")
            return
        }
        if (preparing || showUpload) return
        uploadRequest += 1
        val request = uploadRequest
        preview = emptyList()
        preparing = true
        showUpload = true
        scope.launch {
            val items = runCatching { manager.previewCandidates(20) }.getOrDefault(emptyList())
            if (request != uploadRequest || !showUpload) return@launch
            preview = items
            preparing = false
            if (items.isEmpty()) {
                showUpload = false
                note("暂无可上传项")
            }
        }
    }

    fun dismissUpload() {
        uploadRequest += 1
        preparing = false
        showUpload = false
    }

    val endpointError = CloudEndpoint.validate(endpoint)
        ?.takeIf { endpoint.isNotEmpty() && !endpointFocused }
    val matchedPreset = CloudPresets.match(endpoint)
    val cloudEnabled = config.mode != CloudMode.LOCAL

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "设置",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        val bottomInset = safeNavigationBarBottom()
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 28.dp + bottomInset,
            ),
        ) {
            item {
                Text(
                    text = "识别与云端",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item { SectionLabel("识别模式") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CloudMode.entries.forEach { entry ->
                        FilterChip(
                            selected = config.mode == entry,
                            onClick = {
                                manager.setMode(entry)
                                testUi = TestUi.Idle
                            },
                            label = { Text(entry.label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when (config.mode) {
                        CloudMode.LOCAL -> "照片不离开设备，只使用内置 8 类标签。"
                        CloudMode.MIXED -> "本地拿不准时才上传缩略帧，每批都需要你确认。"
                        CloudMode.CLOUD -> "所有识别在云端完成；原图仍不会上传，只发缩略帧。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item { SectionLabel("云端服务") }
            item {
                SettingsCard {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        CloudPresets.ALL.forEach { preset ->
                            FilterChip(
                                selected = matchedPreset?.id == preset.id,
                                onClick = {
                                    endpoint = preset.endpoint
                                    manager.setEndpoint(preset.endpoint)
                                    model = preset.defaultModel
                                    manager.setModel(preset.defaultModel)
                                    testUi = TestUi.Idle
                                },
                                label = { Text(preset.label) },
                                enabled = cloudEnabled,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "选择服务商只预填端点与模型；API Key 需要自己填写。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = {
                            endpoint = it
                            manager.setEndpoint(it)
                            testUi = TestUi.Idle
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { endpointFocused = it.isFocused },
                        label = { Text("服务端点") },
                        placeholder = { Text("https://example.com/v1") },
                        leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                        singleLine = true,
                        enabled = cloudEnabled,
                        isError = endpointError != null,
                        supportingText = {
                            Text(endpointError ?: "填写基础地址，App 自动追加 /chat/completions")
                        },
                        shape = RoundedCornerShape(14.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = model,
                        onValueChange = {
                            model = it
                            manager.setModel(it)
                            testUi = TestUi.Idle
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("模型") },
                        placeholder = { Text("qwen-vl-plus") },
                        leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                        singleLine = true,
                        enabled = cloudEnabled,
                        shape = RoundedCornerShape(14.dp),
                    )
                    if (matchedPreset != null) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            matchedPreset.models.forEach { candidate ->
                                AssistChip(
                                    onClick = {
                                        model = candidate
                                        manager.setModel(candidate)
                                        testUi = TestUi.Idle
                                    },
                                    label = { Text(candidate) },
                                    enabled = cloudEnabled && model != candidate,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = if (config.hasKey) {
                            "•••• •••• ${config.keyLast4.orEmpty()}"
                        } else {
                            "未设置"
                        },
                        onValueChange = {},
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API Key") },
                        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
                        trailingIcon = {
                            TextButton(
                                onClick = { showKeyDialog = true },
                                enabled = cloudEnabled,
                            ) {
                                Text(if (config.hasKey) "更换" else "设置")
                            }
                        },
                        readOnly = true,
                        singleLine = true,
                        enabled = cloudEnabled,
                        shape = RoundedCornerShape(14.dp),
                        supportingText = {
                            Text("用 Android Keystore 加密，只显示末四位")
                        },
                    )
                    if (config.hasKey) {
                        TextButton(
                            onClick = {
                                manager.clearApiKey()
                                testUi = TestUi.Idle
                                note("已清除 API Key")
                            },
                            enabled = cloudEnabled,
                            contentPadding = PaddingValues(horizontal = 0.dp),
                        ) {
                            Text("清除密钥")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (testUi != TestUi.Testing) {
                                    testUi = TestUi.Testing
                                    scope.launch {
                                        testUi = when (val result = manager.testConnection()) {
                                            is CloudTestResult.Success ->
                                                TestUi.Ok(result.millis)
                                            is CloudTestResult.Failure ->
                                                TestUi.Error(result.message)
                                        }
                                    }
                                }
                            },
                            enabled = cloudEnabled && config.configured &&
                                testUi != TestUi.Testing,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            if (testUi == TestUi.Testing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.size(8.dp))
                                Text("测试中…")
                            } else {
                                Text("测试连接")
                            }
                        }
                        Spacer(Modifier.size(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when (val state = testUi) {
                                is TestUi.Ok -> {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.size(5.dp))
                                    Text(
                                        "连接正常 · ${state.millis} ms",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }

                                is TestUi.Error -> {
                                    Icon(
                                        Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.size(5.dp))
                                    Text(
                                        state.message,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }

                                TestUi.Testing -> Text(
                                    "正在请求服务端点…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                TestUi.Idle -> Text(
                                    "尚未测试",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (!cloudEnabled) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "纯本地模式下不会请求云端；切换到混合或全云端后可配置。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { SectionLabel("上传网络") }
            item {
                SettingsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "仅 Wi-Fi 上传",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (config.onlyWifi) {
                                    "移动网络下会等待 Wi-Fi，连上后自动继续"
                                } else {
                                    "允许使用移动网络（默认）"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = config.onlyWifi,
                            onCheckedChange = { manager.setOnlyWifi(it) },
                        )
                    }
                }
            }

            item { SectionLabel("费用估算（可选）") }
            item {
                SettingsCard {
                    Text(
                        text = "按服务商官网单价填写，单位为元 / 百万 tokens；留空则只显示 token 用量。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = priceIn,
                            onValueChange = {
                                val next = priceInput(it)
                                priceIn = next
                                manager.setPricing(
                                    parsePrice(next),
                                    parsePrice(priceOut),
                                )
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("输入单价") },
                            suffix = { Text("元/M") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp),
                        )
                        OutlinedTextField(
                            value = priceOut,
                            onValueChange = {
                                val next = priceInput(it)
                                priceOut = next
                                manager.setPricing(
                                    parsePrice(priceIn),
                                    parsePrice(next),
                                )
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("输出单价") },
                            suffix = { Text("元/M") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp),
                        )
                    }
                }
            }

            item { SectionLabel("自定义标签", trailing = "${tags.size} / $MaxTags") }
            item {
                Text(
                    text = "云端识别会使用这些标签；最多 10 个，每个 20 字。删除只影响后续识别，已有标签不受影响。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                SettingsCard {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        tags.forEach { tag ->
                            InputChip(
                                selected = false,
                                onClick = {},
                                label = { Text(tag.labelZh) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = "移除 ${tag.labelZh}",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable {
                                                scope.launch {
                                                    manager.removeCustomTag(tag.id)
                                                    note("已移除「${tag.labelZh}」，已有标签保留")
                                                }
                                            },
                                    )
                                },
                            )
                        }
                        AssistChip(
                            onClick = {
                                if (tags.size >= MaxTags) {
                                    note("最多 10 个自定义标签")
                                } else {
                                    showAddTag = true
                                }
                            },
                            label = { Text("添加") },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                    }
                }
            }

            item { SectionLabel("上传确认") }
            item {
                SettingsCard(contentPadding = PaddingValues(0.dp)) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "上传前确认",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "默认逐批确认；全部排队需单独确认",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Text(
                                "始终开启",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = cloudEnabled) { openUpload() }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.CloudUpload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "待确认队列",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    !cloudEnabled -> "纯本地模式不会上传"
                                    queue?.active == true -> "全部排队中 · 剩余 $pending 项"
                                    preparing -> "正在读取候选…"
                                    pending <= 0 -> "暂无可上传项"
                                    else -> "$pending 项 · 约 ${estimateText(pending)}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                enabled = cloudEnabled && (queue?.active == true || pending > 0),
                            ) {
                                if (queue?.active == true) {
                                    manager.stopQueue()
                                    note("当前批次完成后停止排队")
                                } else {
                                    showQueueAll = true
                                }
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (queue?.active == true) "停止排队" else "全部排队",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    !cloudEnabled -> "纯本地模式不会上传"
                                    queue?.active == true ->
                                        "连续处理中 · 剩余 $pending 项，当前批次完成后停止"
                                    pending <= 0 -> "暂无可上传项"
                                    queue?.message != null -> queue!!.message!!
                                    else -> "一次确认，自动处理剩余 $pending 项"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (queue?.active == true) {
                                Icons.Outlined.Close
                            } else {
                                Icons.Outlined.ChevronRight
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { SectionLabel("隐私") }
            item {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "原图、位置与文件名不会离开设备；缩略帧（长边 768 px、JPEG）只用于生成标签，正常只在内存中。平台无法解码的视频会临时写一帧到应用缓存，读取后立即删除。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "配置保存在本机；未确认的批次不会发出任何请求。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showAddTag) {
        AddTagDialog(
            onDismiss = { showAddTag = false },
            onAdd = { tag ->
                scope.launch {
                    val error = manager.addCustomTag(tag)
                    if (error == null) {
                        showAddTag = false
                        note("已添加标签「${tag.trim()}」")
                    } else {
                        note(error)
                    }
                }
            },
        )
    }
    if (showKeyDialog) {
        ApiKeyDialog(
            hasKey = config.hasKey,
            onDismiss = { showKeyDialog = false },
            onSave = { key ->
                manager.saveApiKey(key).fold(
                    onSuccess = {
                        showKeyDialog = false
                        testUi = TestUi.Idle
                        note("密钥已加密保存")
                    },
                    onFailure = { note(it.message ?: "保存失败") },
                )
            },
        )
    }
    if (showUpload) {
        UploadConfirmSheet(
            assets = preview,
            loading = preparing,
            onDismiss = { dismissUpload() },
            onLocalOnly = {
                dismissUpload()
                note("本批保持仅本地，不会上传")
            },
            onConfirm = { ids ->
                scope.launch {
                    when (val result = manager.confirmUpload(ids)) {
                        is CloudConfirmResult.Started -> {
                            dismissUpload()
                            note("已开始上传 ${ids.size} 项缩略帧")
                        }
                        CloudConfirmResult.NotConfigured -> {
                            dismissUpload()
                            note("请先完成云端配置")
                        }
                        CloudConfirmResult.AlreadyActive ->
                            note("已有上传任务在进行")
                        CloudConfirmResult.Empty -> {
                            dismissUpload()
                            note("候选已变化，请重新打开确认")
                        }
                    }
                }
            },
        )
    }
    if (showQueueAll) {
        QueueAllDialog(
            pending = pending,
            onDismiss = { showQueueAll = false },
            onConfirm = {
                showQueueAll = false
                scope.launch {
                    when (manager.startQueueAll()) {
                        is CloudConfirmResult.Started -> note("已开始全部排队")
                        CloudConfirmResult.NotConfigured -> note("请先完成云端配置")
                        CloudConfirmResult.AlreadyActive -> note("已有上传任务在进行")
                        CloudConfirmResult.Empty -> note("暂无可上传项")
                    }
                }
            },
        )
    }
}

@Composable
private fun SectionLabel(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(contentPadding)) {
            content()
        }
    }
}

@Composable
private fun AddTagDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val enabled = text.trim().isNotEmpty() && text.trim().length <= MaxTagLength

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加自定义标签") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= MaxTagLength) text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("标签名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    supportingText = { Text("${text.trim().length} / $MaxTagLength") },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "标签用于云端识别；本地识别仍使用内置的 8 类。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onAdd(text) }, enabled = enabled) {
                Text("添加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun ApiKeyDialog(
    hasKey: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasKey) "更换 API Key" else "设置 API Key") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "保存后只显示末四位；明文不写入日志、数据库或崩溃上报。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(text) }, enabled = text.isNotBlank()) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun estimateText(items: Int): String {
    val low = items * 50_000L
    val high = items * 80_000L
    fun format(bytes: Long): String = if (bytes >= 1_000_000) {
        String.format(Locale.ROOT, "%.1f MB", bytes / 1_000_000.0)
    } else {
        "${(bytes + 999) / 1_000} KB"
    }
    return "${format(low)}–${format(high)}"
}

private fun priceInput(value: Double): String =
    if (value > 0) BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() else ""

/** Keeps digits and at most one decimal point while typing. */
private fun priceInput(raw: String): String {
    val builder = StringBuilder()
    var hasDot = false
    for (ch in raw) {
        when {
            ch.isDigit() -> builder.append(ch)
            ch == '.' && !hasDot -> {
                hasDot = true
                builder.append(ch)
            }
        }
    }
    return builder.toString().take(10)
}

private fun parsePrice(text: String): Double =
    text.trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
