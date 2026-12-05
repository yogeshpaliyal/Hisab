package com.yogeshpaliyal.hisab.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

/** A coloured initial, used for people and expenses. The colour is stable for a given key. */
@Composable
fun Avatar(label: String, key: String, size: Dp = 44.dp, shape: Shape = CircleShape) {
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
    )
    val (bg, fg) = palette[(key.hashCode() and 0x7fffffff) % palette.size]
    Box(Modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        Text(
            label.trim().take(1).uppercase().ifEmpty { "?" },
            color = fg,
            style = if (size >= 56.dp) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * Expressive pill switcher used instead of tabs: the selected pill fills with colour and
 * grows its corner radius with a spring.
 */
@Composable
fun <T> PillSwitcher(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { option ->
                val isSelected = option == selected
                val bg by animateColorAsState(
                    if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent, Motion.snappy(), label = "pillBg",
                )
                val fg by animateColorAsState(
                    if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    Motion.snappy(), label = "pillFg",
                )
                val corner by animateDpAsState(if (isSelected) 24.dp else 12.dp, Motion.bouncy(), label = "pillCorner")
                Box(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(corner))
                        .background(bg)
                        .clickable { onSelect(option) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label(option), color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/** Shape for an item in a grouped list: big corners on the outer ends, small in between. */
fun groupedShape(index: Int, count: Int): Shape {
    val big = 24.dp
    val small = 6.dp
    return RoundedCornerShape(
        topStart = if (index == 0) big else small,
        topEnd = if (index == 0) big else small,
        bottomStart = if (index == count - 1) big else small,
        bottomEnd = if (index == count - 1) big else small,
    )
}

/** One row in a grouped list. */
@Composable
fun GroupedRow(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        shape = groupedShape(index, count),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp),
    ) {
        Row(
            Modifier
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

/**
 * A choice chip whose state is obvious: selected = filled primary with a ✓ and bold label;
 * not selected = outlined. Used everywhere a person picks people or options.
 */
@Composable
fun SelectChip(selected: Boolean, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                label,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.labelLarge,
            )
        },
        leadingIcon = if (selected) {
            { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.Check, null, Modifier.size(18.dp)) }
        } else {
            null
        },
        shape = RoundedCornerShape(50),
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outline,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp,
        ),
        modifier = modifier.height(40.dp),
    )
}

/** A grouped-list row without the side margins, for use inside a padded sheet or card. */
@Composable
fun GroupedRowFlat(index: Int, count: Int, content: @Composable RowScope.() -> Unit) {
    Surface(
        shape = groupedShape(index, count),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 8.dp),
    )
}

enum class StatusTone { Good, Working, Problem, Off }

/** A dot and a line of text: how one way of syncing is doing. */
@Composable
fun StatusLine(title: String, text: String, tone: StatusTone) {
    val dot = when (tone) {
        StatusTone.Good -> MoneyColors.positive()
        StatusTone.Working -> MaterialTheme.colorScheme.tertiary
        StatusTone.Problem -> MaterialTheme.colorScheme.error
        StatusTone.Off -> MaterialTheme.colorScheme.outline
    }
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(dot))
        Column {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EmptyState(emoji: String, title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(88.dp).clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) { Text(emoji, style = MaterialTheme.typography.displaySmall) }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Two-line text block that takes the remaining width in a row. */
@Composable
fun RowScope.TwoLines(title: String, subtitle: String?) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun HSpace(width: Dp) = Spacer(Modifier.width(width))

/** The Hisab mark: a coin cut into three by an equals sign (same geometry as the app icon). */
@Composable
fun HisabMark(size: Dp, coin: Color = Color(0xFF89F8C7), tile: Color? = Color(0xFF0F2F24), modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 100f
        if (tile != null) {
            drawRoundRect(tile, cornerRadius = CornerRadius(23 * u, 23 * u))
        }
        val coinPath = Path().apply {
            addOval(Rect(19 * u, 19 * u, 81 * u, 81 * u))
        }
        clipPath(coinPath) {
            drawRect(coin, topLeft = Offset(0f, 0f), size = Size(100 * u, 40.5f * u))
            drawRect(coin, topLeft = Offset(0f, 47f * u), size = Size(100 * u, 6f * u))
            drawRect(coin, topLeft = Offset(0f, 59.5f * u), size = Size(100 * u, 40.5f * u))
        }
    }
}

/**
 * The sync icon: spins while a sync is running (and briefly after a tap, so the tap is felt
 * even when it finishes instantly). Tapping syncs now.
 */
@Composable
fun SyncButton(syncing: Boolean, onClick: () -> Unit) {
    var tappedAt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var spinning by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(syncing, tappedAt) {
        if (syncing || tappedAt > 0) spinning = true
        if (!syncing) {
            kotlinx.coroutines.delay(1_200)
            spinning = false
        }
    }
    val rotation = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(spinning) {
        if (spinning) {
            while (true) {
                rotation.animateTo(
                    rotation.value + 360f,
                    androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing),
                )
            }
        } else {
            // Finish the turn instead of stopping mid-way.
            val rest = kotlin.math.ceil(rotation.value / 360f) * 360f
            rotation.animateTo(rest, androidx.compose.animation.core.tween(300))
        }
    }
    androidx.compose.material3.IconButton(onClick = { tappedAt++; onClick() }) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Default.Refresh,
            contentDescription = if (spinning) "Syncing" else "Sync now",
            tint = if (spinning) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
            modifier = Modifier.graphicsLayer { rotationZ = rotation.value },
        )
    }
}

/**
 * Pull down to sync. The spinner shows only after a pull (not for automatic syncs), stays while
 * the sync runs, and lingers briefly so a pull with nobody nearby still feels acknowledged.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncPullBox(
    syncing: Boolean,
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(pulled, syncing) {
        if (pulled && !syncing) {
            delay(900)
            pulled = false
        }
    }
    PullToRefreshBox(
        isRefreshing = pulled,
        onRefresh = {
            pulled = true
            onSync()
        },
        modifier = modifier,
    ) { content() }
}
