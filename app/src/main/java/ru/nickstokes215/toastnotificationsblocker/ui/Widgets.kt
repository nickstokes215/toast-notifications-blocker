package ru.nickstokes215.toastnotificationsblocker.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.nickstokes215.toastnotificationsblocker.model.MatchMode
import ru.nickstokes215.toastnotificationsblocker.model.RuleAction
import ru.nickstokes215.toastnotificationsblocker.model.RuleRole
import ru.nickstokes215.toastnotificationsblocker.model.ToastKind
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import ru.nickstokes215.toastnotificationsblocker.ui.theme.AllowedGreen
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Amber
import ru.nickstokes215.toastnotificationsblocker.ui.theme.BlockedRed
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Panel2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import ru.nickstokes215.toastnotificationsblocker.R
import java.util.Calendar

@Composable
fun PackageGlyph(
    packageName: String,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val context = LocalContext.current
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, packageName) {
        value = withContext(Dispatchers.IO) {
            try {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                val px = 96
                val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                drawable.setBounds(0, 0, px, px)
                drawable.draw(canvas)
                bitmap.asImageBitmap()
            } catch (_: Throwable) {
                null
            }
        }
    }
    val current = image
    val shape = RoundedCornerShape(12.dp)
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = label,
            modifier = modifier.size(size).clip(shape),
        )
    } else {
        Box(
            modifier = modifier.size(size).clip(shape).background(Panel2),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label.firstOrNull()?.uppercase() ?: "?",
                color = Amber,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun EdgeSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val track = when {
        !enabled -> scheme.surfaceVariant.copy(alpha = 0.5f)
        checked -> AllowedGreen
        else -> scheme.surface
    }
    val border = when {
        !enabled -> scheme.outline.copy(alpha = 0.4f)
        checked -> AllowedGreen
        else -> scheme.outline
    }
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, border, RoundedCornerShape(16.dp))
            .background(track)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) Color.White else scheme.onSurface),
        )
    }
}

enum class EdgeTone { Neutral, Danger, Ok }

@Composable
fun EdgeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: EdgeTone = EdgeTone.Neutral,
) {
    val scheme = MaterialTheme.colorScheme
    val line = when (tone) {
        EdgeTone.Neutral -> scheme.outline
        EdgeTone.Danger -> BlockedRed
        EdgeTone.Ok -> AllowedGreen
    }
    val content = when (tone) {
        EdgeTone.Neutral -> scheme.onSurface
        EdgeTone.Danger -> BlockedRed
        EdgeTone.Ok -> AllowedGreen
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 40.dp),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        border = BorderStroke(1.5.dp, if (enabled) line else scheme.outline.copy(alpha = 0.35f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = content, disabledContentColor = scheme.onSurface.copy(alpha = 0.38f)),
    ) {
        Text(
            text,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
fun StatusChip(status: ToastStatus) {
    val (bg, fg) = when (status) {
        ToastStatus.BLOCKED -> BlockedRed to Color.White
        ToastStatus.PASSED -> AllowedGreen to Color.White
        ToastStatus.REPLACED -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
        ToastStatus.OBSERVED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface
    }
    Text(
        text = statusLabel(status),
        color = fg,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun statusLabel(status: ToastStatus): String = when (status) {
    ToastStatus.BLOCKED -> stringResource(R.string.status_blocked)
    ToastStatus.PASSED -> stringResource(R.string.status_passed)
    ToastStatus.REPLACED -> stringResource(R.string.status_replaced)
    ToastStatus.OBSERVED -> stringResource(R.string.status_observed)
}

@Composable
fun kindLabel(kind: ToastKind): String = when (kind) {
    ToastKind.TEXT -> stringResource(R.string.kind_text)
    ToastKind.CUSTOM_VIEW -> stringResource(R.string.kind_view)
    ToastKind.CALLBACK -> stringResource(R.string.kind_callback)
    ToastKind.UNKNOWN -> stringResource(R.string.kind_unknown)
}

@Composable
fun modeLabel(mode: MatchMode): String = when (mode) {
    MatchMode.EQUALS -> stringResource(R.string.mode_equals)
    MatchMode.CONTAINS -> stringResource(R.string.mode_contains)
    MatchMode.STARTS_WITH -> stringResource(R.string.mode_starts)
    MatchMode.ENDS_WITH -> stringResource(R.string.mode_ends)
    MatchMode.REGEX -> stringResource(R.string.mode_regex)
}

@Composable
fun actionLabel(action: RuleAction): String = when (action) {
    RuleAction.BLOCK -> stringResource(R.string.action_block)
    RuleAction.REPLACE -> stringResource(R.string.action_replace)
    RuleAction.LOG_ONLY -> stringResource(R.string.action_log)
}

@Composable
fun roleLabel(role: RuleRole): String = when (role) {
    RuleRole.FILTER -> stringResource(R.string.role_filter)
    RuleRole.EXCEPTION -> stringResource(R.string.role_exception)
}

@Composable
fun displayRuleName(name: String): String = when (name) {
    "whitelist", "Белый список" -> stringResource(R.string.reason_whitelist)
    "app_block", "Блокировка приложения" -> stringResource(R.string.reason_app_block)
    else -> name
}

fun formatClock(time: Long): String {
    val calendar = Calendar.getInstance()
    calendar.timeInMillis = time
    val h = calendar.get(Calendar.HOUR_OF_DAY)
    val m = calendar.get(Calendar.MINUTE)
    val s = calendar.get(Calendar.SECOND)
    val d = calendar.get(Calendar.DAY_OF_MONTH)
    val month = calendar.get(Calendar.MONTH) + 1
    return "%02d.%02d %02d:%02d:%02d".format(d, month, h, m, s)
}
