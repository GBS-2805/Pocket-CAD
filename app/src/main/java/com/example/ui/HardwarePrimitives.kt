package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalCoralGlow
import com.example.ui.theme.SignalLime
import com.example.ui.theme.SignalLimeGlow

enum class WorkbenchDeckTab(val shortLabel: String) {
    TOOLS("TOOLS"),
    ADD("ADD"),
    TREE("TREE"),
    MODS("MODS"),
    STYLE("STYLE"),
    STUDIO("STUDIO"),
}

/**
 * Floating translucent frosted-glass spatial island surface with rounded capsule corners
 * and 1dp specular glass border.
 */
@Composable
fun FrostedIslandSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    elevated: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val topColor = if (elevated) {
        palette.glassCard.copy(alpha = if (palette.isDark) 0.90f else 0.92f)
    } else {
        palette.glassShell.copy(alpha = if (palette.isDark) 0.84f else 0.88f)
    }
    val bottomColor = if (elevated) {
        palette.glassShell.copy(alpha = if (palette.isDark) 0.92f else 0.94f)
    } else {
        palette.glassWell.copy(alpha = if (palette.isDark) 0.82f else 0.84f)
    }
    Box(
        modifier = modifier
            .shadow(
                elevation = if (palette.isDark) 12.dp else 5.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (palette.isDark) 0.58f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (palette.isDark) 0.58f else 0.14f),
            )
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)), shape = shape)
            .let { mod ->
                mod.drawBehind {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (palette.isDark) 0.11f else 0.48f),
                            0.28f to Color.Transparent,
                        ),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                            cornerRadius.toPx(),
                            cornerRadius.toPx(),
                        ),
                    )
                }
            },
    ) {
        Surface(
            shape = shape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, palette.specularBorder.copy(alpha = if (palette.isDark) 0.36f else 0.65f)),
            content = content,
        )
    }
}

/**
 * Slim milky-frosted floating pill capsule for top bar, micro-readout, snap toggle, and contextual strip.
 */
@Composable
fun FrostCapsulePill(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 999.dp,
    elevated: Boolean = false,
    content: @Composable () -> Unit,
) {
    FrostedIslandSurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        elevated = elevated,
        content = content,
    )
}

/**
 * Tactile matte circular hardware button embedded inside milky-frosted pill panels.
 * Illuminates with a softly diffused chartreuse-lime halo when active.
 */
@Composable
fun FrostCircleButton(
    icon: ImageVector,
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    showLabel: Boolean = true,
    buttonSize: Dp = 44.dp,
    activeFill: Color = SignalLime,
    ledColor: Color? = null,
    tag: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val fill = when {
        !enabled -> palette.glassWell.copy(alpha = 0.45f)
        selected -> activeFill
        else -> palette.glassCard.copy(alpha = 0.88f)
    }
    val iconColor = when {
        !enabled -> palette.inkMuted
        selected -> if (activeFill.luminance() > 0.45f) palette.onAccentLime else Color.White
        else -> palette.inkPrimary
    }
    val glowColor = when {
        !enabled || !selected -> Color.Transparent
        activeFill == SignalCoral -> SignalCoralGlow
        else -> SignalLimeGlow
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .let { if (tag != null) it.testTag(tag) else it }
            .padding(horizontal = 2.dp, vertical = 2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(buttonSize)
                .drawBehind {
                    if (glowColor != Color.Transparent) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to glowColor,
                                0.65f to glowColor.copy(alpha = 0.35f),
                                1f to Color.Transparent,
                                center = Offset(size.width / 2f, size.height / 2f),
                                radius = size.minDimension * 0.78f,
                            ),
                            radius = size.minDimension * 0.78f,
                        )
                    }
                }
                .shadow(
                    elevation = if (selected) 4.dp else 2.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.16f),
                    spotColor = Color.Black.copy(alpha = 0.18f),
                )
                .clip(CircleShape)
                .background(fill, CircleShape)
                .drawBehind {
                    drawCircle(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(
                                alpha = when {
                                    selected -> 0.42f
                                    palette.isDark -> 0.14f
                                    else -> 0.58f
                                }
                            ),
                            0.55f to Color.Transparent,
                        ),
                    )
                    if (!selected) {
                        drawCircle(
                            color = palette.specularBorder.copy(alpha = if (palette.isDark) 0.28f else 0.50f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.85.dp.toPx()),
                        )
                    }
                },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconColor,
                modifier = Modifier.size(19.dp),
            )
            if (ledColor != null && !selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(6.dp)
                        .drawBehind {
                            drawCircle(color = ledColor.copy(alpha = 0.45f), radius = size.minDimension * 0.9f)
                        }
                        .clip(CircleShape)
                        .background(ledColor),
                )
            }
        }
        if (showLabel) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 11.sp),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (enabled) palette.inkPrimary else palette.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Softly glowing peach-coral / lime status LED bar embedded in frosted hardware pills.
 */
@Composable
fun FrostStatusLedBar(
    color: Color = SignalCoral,
    width: Dp = 44.dp,
    height: Dp = 5.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .drawBehind {
                drawRoundRect(
                    color = color.copy(alpha = 0.45f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(height.toPx(), height.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width + 6.dp.toPx(), size.height + 4.dp.toPx()),
                    topLeft = Offset(-3.dp.toPx(), -2.dp.toPx()),
                )
            }
            .clip(CircleShape)
            .background(color),
    )
}

/**
 * Small glowing circular status LED dot (used for sync/busy state in top capsule).
 */
@Composable
fun FrostStatusLedDot(
    color: Color = SignalCoral,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .drawBehind {
                drawCircle(
                    color = color.copy(alpha = 0.45f),
                    radius = this.size.minDimension * 0.95f,
                )
            }
            .clip(CircleShape)
            .background(color),
    )
}

/**
 * Tactile frosted hardware button for spatial CAD tool grids and bottom dock tabs.
 * Active state illuminates in glowing chartreuse-lime with crisp high-contrast ink.
 */
@Composable
fun HardwarePadButton(
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    activeFill: Color = SignalLime,
    ledColor: Color? = null,
    tag: String? = null,
    minHeight: Dp = 48.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val bg = when {
        !enabled -> palette.glassWell.copy(alpha = 0.52f)
        selected -> activeFill
        else -> palette.glassCard
    }
    val border = when {
        !enabled -> palette.hairline.copy(alpha = 0.6f)
        selected -> if (palette.isDark) activeFill else palette.activeOutline
        else -> palette.hairline
    }
    val fg = when {
        !enabled -> palette.inkMuted
        selected -> if (activeFill.luminance() > 0.45f) palette.onAccentLime else Color.White
        else -> palette.inkPrimary
    }
    val shape = RoundedCornerShape(11.dp)

    Surface(
        shape = shape,
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .let { if (tag != null) it.testTag(tag) else it },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            if (ledColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (selected) fg else ledColor),
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = fg,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Compact vertical geometric icon button for the floating left spatial tool rail.
 */
@Composable
fun GeometricToolRailButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    ledColor: Color? = null,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val shape = RoundedCornerShape(11.dp)
    val bg = if (selected) palette.accentLime else Color.Transparent
    val fg = if (selected) palette.onAccentLime else palette.inkPrimary
    val border = if (selected) {
        BorderStroke(1.dp, if (palette.isDark) palette.accentLime else palette.activeOutline.copy(alpha = 0.4f))
    } else {
        null
    }

    Surface(
        shape = shape,
        color = bg,
        border = border,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(width = 44.dp, height = 44.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (ledColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (selected) fg else ledColor),
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/**
 * Compact segmented hardware chip for equal-weight non-scrolling selector strips.
 */
@Composable
fun HardwareSegmentChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    activeFill: Color = SignalLime,
    tag: String? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val shape = RoundedCornerShape(9.dp)
    val bg = when {
        !enabled -> palette.glassWell.copy(alpha = 0.5f)
        selected -> activeFill
        else -> palette.glassWell
    }
    val fg = when {
        !enabled -> palette.inkMuted
        selected -> if (activeFill.luminance() > 0.45f) palette.onAccentLime else Color.White
        else -> palette.inkSecondary
    }
    val borderColor = when {
        selected && enabled -> if (palette.isDark) activeFill.copy(alpha = 0.9f) else palette.activeOutline
        else -> palette.hairline
    }

    Surface(
        shape = shape,
        color = bg,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .let { if (tag != null) it.testTag(tag) else it },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(contentPadding),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Tabular monospace metric readout pill (W / H / D / VOL / MESH).
 */
@Composable
fun HardwareReadoutPill(
    label: String,
    value: String,
    accent: Color? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val labelColor = accent ?: palette.inkSecondary
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = palette.glassWell,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = labelColor,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Zero-scroll hardware pagination bar ("◀ 1/N ▶") with clean touch targets.
 */
@Composable
fun HardwarePagerBar(
    pageIndex: Int,
    pageCount: Int,
    summary: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val safeCount = pageCount.coerceAtLeast(1)
    val safePage = pageIndex.coerceIn(0, safeCount - 1)
    val btnShape = RoundedCornerShape(9.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = summary,
            style = MaterialTheme.typography.labelSmall,
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Surface(
            shape = btnShape,
            color = if (safePage > 0) palette.glassCard else palette.glassWell,
            border = BorderStroke(1.dp, if (safePage > 0) palette.hairline else palette.hairline.copy(alpha = 0.5f)),
            modifier = Modifier
                .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                .clip(btnShape)
                .clickable(enabled = safePage > 0, onClick = onPrev),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Previous page",
                    tint = if (safePage > 0) palette.inkPrimary else palette.inkMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            text = "${safePage + 1}/$safeCount",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = palette.inkPrimary,
        )
        Surface(
            shape = btnShape,
            color = if (safePage < safeCount - 1) palette.glassCard else palette.glassWell,
            border = BorderStroke(1.dp, if (safePage < safeCount - 1) palette.hairline else palette.hairline.copy(alpha = 0.5f)),
            modifier = Modifier
                .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                .clip(btnShape)
                .clickable(enabled = safePage < safeCount - 1, onClick = onNext),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Next page",
                    tint = if (safePage < safeCount - 1) palette.inkPrimary else palette.inkMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun HardwarePanelContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        color = palette.glassShell,
        modifier = modifier,
    ) {
        content()
    }
}

fun ledStatusColor(isWarning: Boolean, isActive: Boolean): Color = when {
    isWarning -> SignalCoral
    isActive -> SignalLime
    else -> Color(0xFFBFC6C9)
}
