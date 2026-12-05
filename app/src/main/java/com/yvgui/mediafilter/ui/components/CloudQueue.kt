package com.yvgui.mediafilter.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * One-time consent for the continuous cloud queue. The per-batch confirmation stays the
 * default; this dialog is the only place that hands the whole remaining queue over.
 */
@Composable
fun QueueAllDialog(
    pending: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("全部排队") },
        text = {
            Column {
                Text(
                    text = "剩余的 $pending 项会按每批 20 项自动连续处理，直到队列清空。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "缩略帧流量约 ${cloudEstimateText(pending)}；原图、位置和文件名仍留在本机。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "排队期间可在任务中心暂停或取消；取消只丢弃尚未发送的缩略帧。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("开始排队") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** Rough thumbnail traffic: 50–80 KB per item (videos take two frames). */
fun cloudEstimateText(items: Int): String {
    val low = items * 50_000L
    val high = items * 80_000L
    fun format(bytes: Long): String = if (bytes >= 1_000_000) {
        String.format(Locale.ROOT, "%.1f MB", bytes / 1_000_000.0)
    } else {
        "${(bytes + 999) / 1_000} KB"
    }
    return "${format(low)}–${format(high)}"
}
