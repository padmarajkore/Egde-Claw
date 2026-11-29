package ai.androidclaw.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.androidclaw.ui.theme.BrandViolet
import ai.androidclaw.ui.theme.BrandTeal
import ai.androidclaw.ui.theme.EmeraldGreen
import ai.androidclaw.ui.theme.InkBase
import ai.androidclaw.ui.theme.InkDeep
import ai.androidclaw.ui.theme.SlateSubtle
import ai.androidclaw.ui.theme.SlateMuted
import ai.androidclaw.ui.theme.SurfaceCardDark
import ai.androidclaw.ui.theme.SurfaceElevated
import ai.androidclaw.ui.theme.SurfaceCardLight

// ── Static sentinel values (do NOT use as real colors — only for token identity) ─
// These are used as keys in `ClawCard` to map to the right adaptive color.
val ClawPageBackground  = Color(0xFFF8FAFF)    // light page bg sentinel
val ClawCardBackground  = Color(0xFFFFFFFF)    // white card sentinel
val ClawGreen           = EmeraldGreen
val ClawGreenMuted      = Color(0xFFD1FAE5)    // light mint sentinel
val ClawInk             = InkBase
// SlateMuted (0xFF94A3B8) is mid-range — visible on dark AND light surfaces
val ClawInkMuted        = SlateMuted
val ClawBorder          = Color(0xFFE2E8F0)
val ClawBlueSoft        = Color(0xFFEFF6FF)    // light blue sentinel
val ClawMintSoft        = Color(0xFFECFDF5)    // light mint2 sentinel

// ── Composable adaptive color helpers ────────────────────────────────────────
@Composable
fun clawCardBg(): Color = if (isSystemInDarkTheme()) SurfaceCardDark else SurfaceCardLight

@Composable
fun clawMintSoftBg(): Color = if (isSystemInDarkTheme()) Color(0xFF042B1F) else Color(0xFFECFDF5)

@Composable
fun clawBlueSoftBg(): Color = if (isSystemInDarkTheme()) Color(0xFF0D1E40) else Color(0xFFEFF6FF)

@Composable
fun clawPageBg(): Color = if (isSystemInDarkTheme()) InkDeep else Color(0xFFF1F5FF)

@Composable
fun clawPrimaryText(): Color = if (isSystemInDarkTheme()) Color(0xFFF1F5F9) else InkDeep

@Composable
fun clawBodyText(): Color = if (isSystemInDarkTheme()) Color(0xFFCBD5E1) else InkBase

@Composable
fun clawSubtleText(): Color = if (isSystemInDarkTheme()) SlateMuted else SlateSubtle

@Composable
fun clawBorderColor(): Color = if (isSystemInDarkTheme()) Color(0xFF2A3655) else Color(0xFFE2E8F0)

@Composable
fun clawGreenText(): Color = if (isSystemInDarkTheme()) Color(0xFF34D399) else EmeraldGreen

@Composable
fun clawGreenMutedBg(): Color = if (isSystemInDarkTheme()) Color(0xFF064E3B) else Color(0xFFD1FAE5)

// ── Gradient helpers ─────────────────────────────────────────────────────────
private val GradientPrimary = Brush.horizontalGradient(
    colors = listOf(Color(0xFF7C3AED), Color(0xFF06B6D4))
)
private val GradientPrimaryDark = Brush.horizontalGradient(
    colors = listOf(Color(0xFF9F75FF), Color(0xFF22D3EE))
)

@Composable
fun ClawPage(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.background(clawPageBg()),
    ) {
        content()
    }
}

@Composable
fun ClawScreenHeader(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    titleTestTag: String,
    modifier: Modifier = Modifier,
    iconBackground: Color = Color.Transparent,
    iconTint: Color? = ClawGreen,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val isDark = isSystemInDarkTheme()

    val resolvedIconBg = when (iconBackground) {
        Color.Transparent -> if (isDark) Color(0xFF2D1B4E) else Color(0xFFF3E8FF)
        ClawGreenMuted    -> if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
        else              -> iconBackground
    }
    val resolvedTint: Color = when {
        iconTint == null        -> Color.Unspecified
        iconTint == ClawGreen   -> if (isDark) Color(0xFF34D399) else EmeraldGreen
        else                    -> iconTint
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(resolvedIconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = resolvedTint,
                modifier = Modifier.size(28.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier
                    .semantics { heading() }
                    .testTag(titleTestTag),
                color = clawPrimaryText(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                letterSpacing = (-0.5).sp,
            )
            Text(
                text = subtitle,
                color = clawSubtleText(),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

@Composable
fun ClawCard(
    modifier: Modifier = Modifier,
    containerColor: Color = ClawCardBackground,
    content: @Composable () -> Unit,
) {
    val isDark = isSystemInDarkTheme()

    // Resolve sentinel values to proper adaptive colors
    val actualContainerColor = when (containerColor) {
        ClawCardBackground  -> if (isDark) SurfaceCardDark else SurfaceCardLight
        ClawPageBackground  -> if (isDark) InkDeep else Color(0xFFF1F5FF)
        ClawMintSoft        -> if (isDark) Color(0xFF042B1F) else Color(0xFFECFDF5)
        ClawBlueSoft        -> if (isDark) Color(0xFF0D1E40) else Color(0xFFEFF6FF)
        ClawGreenMuted      -> if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
        else                -> containerColor
    }
    val borderColor = if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isDark) 0.dp else 2.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = BrandViolet.copy(alpha = 0.08f),
            )
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = actualContainerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        content()
    }
}

@Composable
fun ClawActionPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    @DrawableRes iconRes: Int? = null,
) {
    val isDark = isSystemInDarkTheme()

    val containerColor = when {
        selected && isDark  -> Color(0xFF3D1F8A)
        selected && !isDark -> BrandViolet
        isDark              -> SurfaceElevated
        else                -> SurfaceCardLight
    }
    val contentColor = when {
        selected && isDark  -> Color(0xFFDDD6FE)
        selected && !isDark -> Color.White
        isDark              -> Color(0xFFCBD5E1)
        else                -> InkBase
    }
    val borderColor = when {
        selected -> Color.Transparent
        isDark   -> Color(0xFF2A3655)
        else     -> Color(0xFFE2E8F0)
    }

    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFF0F1F3),
            disabledContentColor = if (isDark) Color(0xFF4B5563) else Color(0xFF9CA3AE),
        ),
        border = BorderStroke(1.dp, borderColor),
        contentPadding = ButtonDefaults.ContentPadding,
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = contentColor,
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun ClawChoicePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes iconRes: Int? = null,
) {
    val isDark = isSystemInDarkTheme()
    val containerColor = when {
        selected && isDark  -> Color(0xFF064E3B)
        selected && !isDark -> Color(0xFFECFDF5)
        isDark              -> SurfaceElevated
        else                -> SurfaceCardLight
    }
    val contentColor = when {
        selected -> if (isDark) Color(0xFF34D399) else Color(0xFF065F46)
        isDark   -> Color(0xFFCBD5E1)
        else     -> InkBase
    }
    val borderColor = if (selected) {
        if (isDark) Color(0xFF34D399) else EmeraldGreen
    } else {
        if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)
    }

    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFF0F1F3),
            disabledContentColor = if (isDark) Color(0xFF4B5563) else Color(0xFF9CA3AE),
        ),
        border = BorderStroke(1.dp, borderColor),
        contentPadding = ButtonDefaults.ContentPadding,
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = contentColor,
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun ClawPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes iconRes: Int? = null,
) {
    val isDark = isSystemInDarkTheme()
    val gradient = if (enabled) {
        if (isDark) GradientPrimaryDark else GradientPrimary
    } else {
        Brush.horizontalGradient(
            listOf(
                if (isDark) Color(0xFF2A3655) else Color(0xFFCBD5E1),
                if (isDark) Color(0xFF2A3655) else Color(0xFFCBD5E1),
            )
        )
    }

    Button(
        onClick = onClick,
        modifier = modifier.background(gradient, RoundedCornerShape(14.dp)),
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = if (isDark) Color(0xFF4B5563) else Color(0xFF94A3B8),
        ),
        contentPadding = ButtonDefaults.ContentPadding,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun ClawIconBadge(
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    background: Color = ClawGreenMuted,
    iconColor: Color = ClawGreen,
) {
    val isDark = isSystemInDarkTheme()
    val actualBackground = when (background) {
        ClawGreenMuted -> if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
        else           -> background
    }
    val actualIconColor = when (iconColor) {
        ClawGreen -> if (isDark) Color(0xFF34D399) else EmeraldGreen
        else      -> iconColor
    }

    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(actualBackground),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = actualIconColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
fun ClawInfoCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    badge: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val isDark = isSystemInDarkTheme()
    ClawCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (iconRes != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF2D1B4E) else Color(0xFFF3E8FF)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = if (isDark) Color(0xFF9F75FF) else BrandViolet,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        color = clawPrimaryText(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    badge?.let {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = it,
                                color = if (isDark) Color(0xFF34D399) else EmeraldGreen,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Text(
                    text = body,
                    color = clawSubtleText(),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction) {
                        Text(
                            text = actionLabel,
                            color = if (isDark) Color(0xFF22D3EE) else BrandViolet,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ClawFactRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = clawSubtleText(),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(0.85f),
        )
        Text(
            text = value,
            color = clawPrimaryText(),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun ClawStatusDot(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    Box(
        modifier = modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(
                if (active) EmeraldGreen
                else if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1)
            ),
    )
}
