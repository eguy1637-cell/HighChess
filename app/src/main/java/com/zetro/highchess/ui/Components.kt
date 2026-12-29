package com.zetro.highchess.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.core.HighChessColors

enum class PillKind { Primary, Brown, Surface, Ghost }

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: PillKind = PillKind.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    val bg = when (kind) {
        PillKind.Primary -> if (enabled) HighChessColors.Primary else HighChessColors.Primary.copy(alpha = 0.4f)
        PillKind.Brown -> if (enabled) HighChessColors.Brown else HighChessColors.Brown.copy(alpha = 0.4f)
        PillKind.Surface -> if (enabled) HighChessColors.SurfaceHigh else HighChessColors.SurfaceHigh.copy(alpha = 0.4f)
        PillKind.Ghost -> Color.Transparent
    }
    val fg = when (kind) {
        PillKind.Primary -> HighChessColors.OnPrimary
        PillKind.Brown, PillKind.Surface, PillKind.Ghost -> HighChessColors.Text
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(26.dp),
        modifier = modifier.defaultMinSize(minWidth = 120.dp, minHeight = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 8.dp else 22.dp, vertical = if (compact) 10.dp else 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = fg)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = fg,
                fontSize = if (compact) 14.sp else 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = if (compact) 1 else Int.MAX_VALUE,
            )
        }
    }
}

data class NavItem(val key: String, val label: String, val icon: ImageVector)

@Composable
fun BottomBar(items: List<NavItem>, current: String, onSelect: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1B1917)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (item in items) {
                val selected = item.key == current
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(item.key) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .background(
                                if (selected) HighChessColors.Brown else Color.Transparent,
                                RoundedCornerShape(20.dp),
                            )
                            .padding(horizontal = 18.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = item.label,
                            tint = if (selected) HighChessColors.Text else HighChessColors.Muted,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.label,
                        color = if (selected) HighChessColors.Text else HighChessColors.Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(
                    Icons.Filled.ArrowBack,
                    contentDescription = "Назад",
                    tint = HighChessColors.Text,
                )
            }
        } else {
            Spacer(Modifier.width(16.dp))
        }
        Text(
            title,
            color = HighChessColors.Text,
            fontSize = 24.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
