package com.hisab360.app.feature.creditcards

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.security.CardVisualStyle
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class CardVisualTheme(
    val id: String,
    val label: String,
    val baseStart: Color,
    val baseEnd: Color,
    val accentGlow: Color,
    val secondaryGlow: Color
) {
    AXIS_MAGENTA(
        id = "AXIS_MAGENTA",
        label = "Obsidian Dial",
        baseStart = Color(0xFF0A0A0F),
        baseEnd = Color(0xFF17111C),
        accentGlow = Color(0xFFDB2777),
        secondaryGlow = Color(0xFF831843)
    ),
    CRIMSON_CREST(
        id = "CRIMSON_CREST",
        label = "Crimson Bold",
        baseStart = Color(0xFF9F1D24),
        baseEnd = Color(0xFF6B1018),
        accentGlow = Color(0xFF1E3A8A),
        secondaryGlow = Color(0xFFFCA5A5)
    ),
    DINERS_CARBON(
        id = "DINERS_CARBON",
        label = "Carbon Titanium",
        baseStart = Color(0xFF0F1117),
        baseEnd = Color(0xFF1F2430),
        accentGlow = Color(0xFF94A3B8),
        secondaryGlow = Color(0xFF334155)
    ),
    EMERALD_VAULT(
        id = "EMERALD_VAULT",
        label = "Emerald Vault",
        baseStart = Color(0xFF03221A),
        baseEnd = Color(0xFF065F46),
        accentGlow = Color(0xFF34D399),
        secondaryGlow = Color(0xFF047857)
    ),
    SAPPHIRE_WAVE(
        id = "SAPPHIRE_WAVE",
        label = "Midnight Wave",
        baseStart = Color(0xFF0B132B),
        baseEnd = Color(0xFF1D4ED8),
        accentGlow = Color(0xFF60A5FA),
        secondaryGlow = Color(0xFF1E40AF)
    ),
    COPPER_LUXE(
        id = "COPPER_LUXE",
        label = "Copper Luxe",
        baseStart = Color(0xFF2B120C),
        baseEnd = Color(0xFF7C2D12),
        accentGlow = Color(0xFFF59E0B),
        secondaryGlow = Color(0xFFB45309)
    )
}

enum class CardNetwork(val id: String, val label: String) {
    RUPAY("RUPAY", "RuPay"),
    VISA("VISA", "VISA"),
    MASTERCARD("MASTERCARD", "Mastercard"),
    DINERS("DINERS", "Diners Club"),
    AMEX("AMEX", "AMEX")
}

fun resolveCardTheme(card: CreditCardEntity, style: CardVisualStyle?): CardVisualTheme {
    style?.themeId?.takeIf { it != "AUTO" }?.let { explicit ->
        CardVisualTheme.entries.firstOrNull { it.id == explicit }?.let { return it }
    }
    val combined = "${card.bankName} ${card.nickname}".lowercase(Locale.ENGLISH)
    return when {
        "axis" in combined -> CardVisualTheme.AXIS_MAGENTA
        "idfc" in combined -> CardVisualTheme.CRIMSON_CREST
        "diners" in combined || "black" in combined || "magnus" in combined -> CardVisualTheme.DINERS_CARBON
        "hdfc" in combined || "millennia" in combined || "emerald" in combined -> CardVisualTheme.EMERALD_VAULT
        "sbi" in combined || "coral" in combined -> CardVisualTheme.SAPPHIRE_WAVE
        "icici" in combined || "amazon" in combined -> CardVisualTheme.COPPER_LUXE
        else -> {
            val themes = CardVisualTheme.entries
            themes[abs(card.id.hashCode()) % themes.size]
        }
    }
}

fun resolveCardNetwork(card: CreditCardEntity, style: CardVisualStyle?): CardNetwork {
    style?.network?.takeIf { it != "AUTO" }?.let { explicit ->
        CardNetwork.entries.firstOrNull { it.id == explicit }?.let { return it }
    }
    val combined = "${card.bankName} ${card.nickname}".lowercase(Locale.ENGLISH)
    return when {
        "rupay" in combined -> CardNetwork.RUPAY
        "diners" in combined -> CardNetwork.DINERS
        "amex" in combined || "american" in combined -> CardNetwork.AMEX
        "master" in combined -> CardNetwork.MASTERCARD
        else -> CardNetwork.VISA
    }
}

fun extractCardLast4(maskedNumber: String): String {
    val digits = maskedNumber.filter { it.isDigit() }
    return if (digits.length >= 4) digits.takeLast(4) else maskedNumber.takeLast(4).ifBlank { "••••" }
}

data class CardDueBadge(
    val amountPaise: Long,
    val statusLabel: String,
    val isOverdue: Boolean,
    val isDueSoon: Boolean,
    val isSettled: Boolean
)

fun computeCardDueBadge(
    card: CreditCardEntity,
    unpaidStatements: List<CardStatementEntity>
): CardDueBadge {
    val today = DateTimeUtils.todayIst()
    val unpaid = unpaidStatements
        .filter { it.creditCardId == card.id && !it.isReconciled && it.totalDuePaise > it.paidAmountPaise }
        .sortedBy { it.dueDateEpochMillis }
    val activeStmt = unpaid.firstOrNull()
    if (activeStmt != null) {
        val remaining = (activeStmt.totalDuePaise - activeStmt.paidAmountPaise).coerceAtLeast(0L)
        val dueDate = Instant.ofEpochMilli(activeStmt.dueDateEpochMillis)
            .atZone(ZoneId.of("Asia/Kolkata"))
            .toLocalDate()
        val overdue = dueDate.isBefore(today)
        val formattedDate = dueDate.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)).uppercase(Locale.ENGLISH)
        return CardDueBadge(
            amountPaise = remaining,
            statusLabel = if (overdue) "OVERDUE" else "DUE ON $formattedDate",
            isOverdue = overdue,
            isDueSoon = !overdue && !dueDate.isAfter(today.plusDays(7)),
            isSettled = false
        )
    }

    if (card.outstandingPaise > 0L) {
        val nextDue = nextDueDateForDay(card.dueDayOfMonth)
        val formattedDate = nextDue.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)).uppercase(Locale.ENGLISH)
        return CardDueBadge(
            amountPaise = card.outstandingPaise,
            statusLabel = "DUE ON $formattedDate",
            isOverdue = false,
            isDueSoon = !nextDue.isAfter(today.plusDays(7)),
            isSettled = false
        )
    }

    return CardDueBadge(
        amountPaise = 0L,
        statusLabel = "ALL CLEAR",
        isOverdue = false,
        isDueSoon = false,
        isSettled = true
    )
}

private fun nextDueDateForDay(dueDayOfMonth: Int): java.time.LocalDate {
    val today = DateTimeUtils.todayIst()
    val clampedThisMonth = dueDayOfMonth.coerceIn(1, today.lengthOfMonth())
    val candidate = today.withDayOfMonth(clampedThisMonth)
    return if (!candidate.isBefore(today)) {
        candidate
    } else {
        val next = today.plusMonths(1)
        next.withDayOfMonth(dueDayOfMonth.coerceIn(1, next.lengthOfMonth()))
    }
}

@Composable
fun PhysicalCreditCardMockup(
    card: CreditCardEntity,
    theme: CardVisualTheme,
    network: CardNetwork,
    dueBadge: CardDueBadge,
    modifier: Modifier = Modifier,
    showPayButton: Boolean = true,
    payButtonLabel: String = "Pay now",
    showUtilizationPill: Boolean = false,
    utilizationExpanded: Boolean = false,
    showEdgeProgress: Boolean = false,
    onCardClick: (() -> Unit)? = null,
    onPayClick: (() -> Unit)? = null,
    onUtilizationClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(20.dp)
    val utilizationFraction = if (card.creditLimitPaise > 0L) {
        (card.outstandingPaise.toFloat() / card.creditLimitPaise.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val utilColor = when {
        utilizationFraction >= 0.70f -> Color(0xFFEF4444)
        utilizationFraction >= 0.35f -> Color(0xFFF59E0B)
        else -> Color(0xFF22C55E)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .clip(shape)
            .then(if (onCardClick != null) Modifier.clickable(onClick = onCardClick) else Modifier),
        shape = shape,
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
        colors = CardDefaults.cardColors(containerColor = theme.baseStart)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            CardArtworkCanvas(theme = theme, modifier = Modifier.fillMaxSize())

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Row: Bank + Network + Last 4 (left), Status + Amount + Due text (right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            BankEmblemMark(bankName = card.bankName, tint = Color.White)
                            Text(
                                text = card.bankName.uppercase(Locale.ENGLISH),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = network.label,
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "•• ${extractCardLast4(card.maskedNumber)}",
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (dueBadge.isSettled) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF4ADE80),
                                    modifier = Modifier.size(14.dp)
                                )
                            } else {
                                val dotColor = when {
                                    dueBadge.isOverdue -> Color(0xFFEF4444)
                                    dueBadge.isDueSoon -> Color(0xFFF59E0B)
                                    else -> Color.White.copy(alpha = 0.85f)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor.copy(alpha = 0.35f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                }
                            }
                            Text(
                                text = MoneyFormatter.formatInr(dueBadge.amountPaise),
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = dueBadge.statusLabel,
                            color = if (dueBadge.isOverdue) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.72f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.9.sp
                        )
                    }
                }

                // Middle-left: EMV Gold Chip + optional Utilization badge
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EmvChipGraphic()
                    if (showUtilizationPill) {
                        val pctText = String.format(Locale.ENGLISH, "%.1f%%", utilizationFraction * 100f)
                        Surface(
                            onClick = { onUtilizationClick?.invoke() },
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White,
                            shadowElevation = 4.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(utilColor)
                                )
                                Text(
                                    text = pctText,
                                    color = Color(0xFF0F172A),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Icon(
                                    imageVector = if (utilizationExpanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                                    contentDescription = null,
                                    tint = Color(0xFF475569),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom Row: Cardholder / Nickname (left) + Crisp White CTA Button (right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = card.nickname.uppercase(Locale.ENGLISH),
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    )

                    if (showPayButton && onPayClick != null) {
                        Button(
                            onClick = onPayClick,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF0F172A)
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text(
                                text = payButtonLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (showEdgeProgress) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(utilizationFraction.coerceAtLeast(0.03f))
                            .height(3.dp)
                            .background(utilColor)
                    )
                }
            }
        }
    }
}

@Composable
fun StackedCardDeckItem(
    card: CreditCardEntity,
    theme: CardVisualTheme,
    network: CardNetwork,
    dueBadge: CardDueBadge,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 12.dp, bottomEnd = 12.dp)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp),
        shape = shape,
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        colors = CardDefaults.cardColors(containerColor = theme.baseStart),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            CardArtworkCanvas(theme = theme, modifier = Modifier.fillMaxSize())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BankEmblemMark(bankName = card.bankName, tint = Color.White)
                        Text(
                            text = card.bankName.uppercase(Locale.ENGLISH),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${network.label} •• ${extractCardLast4(card.maskedNumber)}  •  ${card.nickname}",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = MoneyFormatter.formatInr(dueBadge.amountPaise),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = dueBadge.statusLabel,
                        color = if (dueBadge.isOverdue) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.7f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }
    }
}

@Composable
fun CreditCardThumbnail(
    card: CreditCardEntity,
    theme: CardVisualTheme,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 36.dp)
                .clip(RoundedCornerShape(7.dp))
                .border(
                    width = if (selected) 1.5.dp else 0.75.dp,
                    color = if (selected) Color(0xFF059669) else Color.White.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(7.dp)
                )
        ) {
            CardArtworkCanvas(theme = theme, modifier = Modifier.fillMaxSize())
            Text(
                text = extractCardLast4(card.maskedNumber),
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 5.dp, bottom = 3.dp)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 5.dp, top = 5.dp)
                    .size(width = 8.dp, height = 6.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(Color(0xFFFBBF24))
            )
        }
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) Color(0xFF0F172A) else Color.Transparent)
        )
    }
}

@Composable
private fun CardArtworkCanvas(
    theme: CardVisualTheme,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(theme.baseStart, theme.baseEnd),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
        )
        when (theme) {
            CardVisualTheme.AXIS_MAGENTA -> drawAxisDialArtwork(theme)
            CardVisualTheme.CRIMSON_CREST -> drawCrimsonCrestArtwork(theme)
            CardVisualTheme.DINERS_CARBON -> drawCarbonRibbonArtwork(theme)
            CardVisualTheme.EMERALD_VAULT -> drawEmeraldPrismArtwork(theme)
            CardVisualTheme.SAPPHIRE_WAVE,
            CardVisualTheme.COPPER_LUXE -> drawWaveArtwork(theme)
        }
    }
}

private fun DrawScope.drawAxisDialArtwork(theme: CardVisualTheme) {
    val cx = size.width * 0.62f
    val cy = size.height * 0.85f
    val outerRadius = size.height * 0.92f
    // Soft radial magenta glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(theme.accentGlow.copy(alpha = 0.58f), theme.secondaryGlow.copy(alpha = 0.25f), Color.Transparent),
            center = Offset(cx, cy * 0.68f),
            radius = outerRadius
        ),
        radius = outerRadius,
        center = Offset(cx, cy * 0.68f)
    )
    // Gauge arc
    val arcTopLeft = Offset(cx - outerRadius * 0.72f, cy - outerRadius * 0.72f)
    val arcSize = Size(outerRadius * 1.44f, outerRadius * 1.44f)
    drawArc(
        color = Color.White.copy(alpha = 0.85f),
        startAngle = 205f,
        sweepAngle = 115f,
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = Stroke(width = size.minDimension * 0.03f, cap = StrokeCap.Round)
    )
    // Tick marks along gauge
    val angles = listOf(212f, 238f, 265f, 292f, 318f)
    angles.forEach { deg ->
        val rad = Math.toRadians(deg.toDouble())
        val rInner = outerRadius * 0.63f
        val rOuter = outerRadius * 0.72f
        drawLine(
            color = Color.White.copy(alpha = 0.65f),
            start = Offset(cx + (rInner * cos(rad)).toFloat(), cy + (rInner * sin(rad)).toFloat()),
            end = Offset(cx + (rOuter * cos(rad)).toFloat(), cy + (rOuter * sin(rad)).toFloat()),
            strokeWidth = 2.5f
        )
    }
    // Pink gauge needle
    val needleRad = Math.toRadians(312.0)
    drawLine(
        color = Color(0xFFF472B6),
        start = Offset(cx, cy),
        end = Offset(cx + (outerRadius * 0.66f * cos(needleRad)).toFloat(), cy + (outerRadius * 0.66f * sin(needleRad)).toFloat()),
        strokeWidth = size.minDimension * 0.025f,
        cap = StrokeCap.Round
    )
    // Center dial knob
    drawCircle(
        brush = Brush.radialGradient(listOf(Color(0xFF3F3F46), Color(0xFF09090B))),
        radius = size.minDimension * 0.14f,
        center = Offset(cx, cy)
    )
}

private fun DrawScope.drawCrimsonCrestArtwork(theme: CardVisualTheme) {
    // Stylized geometric emblem / silhouette in center like Screenshot 5
    val cx = size.width * 0.50f
    val cy = size.height * 0.44f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(theme.secondaryGlow.copy(alpha = 0.25f), Color.Transparent),
            center = Offset(cx, cy),
            radius = size.height * 0.75f
        ),
        radius = size.height * 0.75f,
        center = Offset(cx, cy)
    )
    // Hat brim / crest arc
    drawArc(
        color = theme.accentGlow,
        startAngle = 165f,
        sweepAngle = 210f,
        useCenter = false,
        topLeft = Offset(cx - size.width * 0.24f, cy - size.height * 0.26f),
        size = Size(size.width * 0.48f, size.height * 0.46f),
        style = Stroke(width = size.minDimension * 0.08f, cap = StrokeCap.Round)
    )
    // Bold crest shield
    drawCircle(
        color = theme.accentGlow.copy(alpha = 0.92f),
        radius = size.minDimension * 0.24f,
        center = Offset(cx, cy + size.height * 0.08f)
    )
    drawCircle(
        color = theme.baseStart,
        radius = size.minDimension * 0.09f,
        center = Offset(cx - size.minDimension * 0.10f, cy)
    )
    drawCircle(
        color = theme.baseStart,
        radius = size.minDimension * 0.09f,
        center = Offset(cx + size.minDimension * 0.10f, cy)
    )
}

private fun DrawScope.drawCarbonRibbonArtwork(theme: CardVisualTheme) {
    val path = Path().apply {
        moveTo(size.width * 0.35f, size.height)
        cubicTo(
            size.width * 0.52f, size.height * 0.42f,
            size.width * 0.72f, size.height * 0.68f,
            size.width * 0.95f, size.height * 0.18f
        )
    }
    drawPath(
        path = path,
        brush = Brush.linearGradient(
            listOf(Color.Transparent, theme.accentGlow.copy(alpha = 0.55f), Color.White.copy(alpha = 0.45f))
        ),
        style = Stroke(width = size.minDimension * 0.12f, cap = StrokeCap.Round)
    )
    drawCircle(
        brush = Brush.radialGradient(
            listOf(theme.accentGlow.copy(alpha = 0.22f), Color.Transparent),
            center = Offset(size.width * 0.85f, size.height * 0.85f),
            radius = size.width * 0.55f
        ),
        radius = size.width * 0.55f,
        center = Offset(size.width * 0.85f, size.height * 0.85f)
    )
}

private fun DrawScope.drawEmeraldPrismArtwork(theme: CardVisualTheme) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(theme.accentGlow.copy(alpha = 0.32f), Color.Transparent),
            center = Offset(size.width * 0.82f, size.height * 0.22f),
            radius = size.width * 0.55f
        ),
        radius = size.width * 0.55f,
        center = Offset(size.width * 0.82f, size.height * 0.22f)
    )
    for (i in 0..3) {
        val offset = i * size.height * 0.15f
        drawArc(
            color = theme.accentGlow.copy(alpha = 0.16f + i * 0.04f),
            startAngle = 195f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(size.width * 0.35f - offset, size.height * 0.15f + offset * 0.5f),
            size = Size(size.width * 0.9f, size.height * 1.1f),
            style = Stroke(width = 3f)
        )
    }
}

private fun DrawScope.drawWaveArtwork(theme: CardVisualTheme) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(theme.accentGlow.copy(alpha = 0.38f), Color.Transparent),
            center = Offset(size.width * 0.78f, size.height * 0.65f),
            radius = size.width * 0.55f
        ),
        radius = size.width * 0.55f,
        center = Offset(size.width * 0.78f, size.height * 0.65f)
    )
    val path = Path().apply {
        moveTo(0f, size.height * 0.78f)
        cubicTo(
            size.width * 0.35f, size.height * 0.48f,
            size.width * 0.68f, size.height * 0.95f,
            size.width, size.height * 0.32f
        )
    }
    drawPath(
        path = path,
        color = Color.White.copy(alpha = 0.18f),
        style = Stroke(width = 4f)
    )
}

@Composable
private fun EmvChipGraphic() {
    Canvas(modifier = Modifier.size(width = 36.dp, height = 27.dp)) {
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFFDE047), Color(0xFFEAB308), Color(0xFFCA8A04))
            ),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        )
        val lineColor = Color(0xFF854D0E).copy(alpha = 0.55f)
        val stroke = 1.dp.toPx()
        // Horizontal chip contact bars
        drawLine(lineColor, Offset(0f, size.height * 0.36f), Offset(size.width, size.height * 0.36f), strokeWidth = stroke)
        drawLine(lineColor, Offset(0f, size.height * 0.64f), Offset(size.width, size.height * 0.64f), strokeWidth = stroke)
        // Vertical chip contact bars
        drawLine(lineColor, Offset(size.width * 0.33f, 0f), Offset(size.width * 0.33f, size.height), strokeWidth = stroke)
        drawLine(lineColor, Offset(size.width * 0.67f, 0f), Offset(size.width * 0.67f, size.height), strokeWidth = stroke)
        // Center contact plate
        drawRoundRect(
            color = Color(0xFFFEF08A).copy(alpha = 0.65f),
            topLeft = Offset(size.width * 0.33f, size.height * 0.36f),
            size = Size(size.width * 0.34f, size.height * 0.28f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = Stroke(width = stroke)
        )
    }
}

@Composable
private fun BankEmblemMark(bankName: String, tint: Color) {
    val clean = bankName.trim().uppercase(Locale.ENGLISH)
    Canvas(modifier = Modifier.size(16.dp)) {
        if ("AXIS" in clean) {
            val p = Path().apply {
                moveTo(size.width * 0.5f, 0f)
                lineTo(size.width, size.height)
                lineTo(size.width * 0.64f, size.height)
                lineTo(size.width * 0.5f, size.height * 0.65f)
                lineTo(size.width * 0.25f, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(p, color = tint)
        } else {
            drawRoundRect(
                color = tint.copy(alpha = 0.92f),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                style = Stroke(width = 1.8.dp.toPx())
            )
            drawCircle(
                color = tint,
                radius = size.minDimension * 0.18f
            )
        }
    }
}
