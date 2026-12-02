package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ServerStatus
import com.example.ui.TvAmber
import com.example.ui.TvFocusBackground
import com.example.ui.TvFocusRing
import com.example.ui.TvGreen
import com.example.ui.TvRed
import com.example.ui.TvSurface
import com.example.ui.TvSurfaceElevated
import com.example.ui.TvTextPrimary
import com.example.ui.TvTextSecondary

@Composable
fun TvFocusableButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    isPrimaryAction: Boolean = false,
    primaryColor: Color = TvGreen,
    testTag: String = "tv_button"
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) 1.04f else 1.0f,
        label = "button_scale"
    )

    val backgroundColor by animateColorAsState(
        targetValue = when {
            !enabled -> TvSurfaceElevated.copy(alpha = 0.35f)
            isFocused -> if (isPrimaryAction) primaryColor else TvFocusBackground
            isPrimaryAction -> primaryColor.copy(alpha = 0.85f)
            else -> TvSurfaceElevated
        },
        label = "button_bg"
    )

    val textColor by animateColorAsState(
        targetValue = when {
            !enabled -> TvTextSecondary.copy(alpha = 0.4f)
            isPrimaryAction && isFocused -> Color.Black
            isPrimaryAction -> Color.White
            isFocused -> TvTextPrimary
            else -> TvTextSecondary
        },
        label = "button_text"
    )

    val border = if (isFocused && enabled) {
        BorderStroke(2.5.dp, TvFocusRing)
    } else {
        BorderStroke(1.dp, if (enabled) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.03f))
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .border(border, RoundedCornerShape(12.dp))
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .testTag(testTag),
        color = backgroundColor,
        shape = RoundedCornerShape(12.dp),
        interactionSource = interactionSource
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = textColor,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if ((isFocused || isPrimaryAction) && enabled) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
fun TvHeroActionButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    isActive: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier,
    testTag: String = "hero_action_button"
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isFocused && isActive) 1.03f else 1.0f,
        label = "hero_scale"
    )

    val backgroundColor by animateColorAsState(
        targetValue = when {
            !isActive -> TvSurfaceElevated.copy(alpha = 0.35f)
            isFocused -> activeColor
            else -> activeColor.copy(alpha = 0.85f)
        },
        label = "hero_bg"
    )

    val contentColor by animateColorAsState(
        targetValue = when {
            !isActive -> TvTextSecondary.copy(alpha = 0.45f)
            isFocused -> Color.Black
            else -> Color.White
        },
        label = "hero_content"
    )

    val border = if (isFocused && isActive) {
        BorderStroke(3.dp, TvFocusRing)
    } else if (isActive) {
        BorderStroke(1.5.dp, activeColor.copy(alpha = 0.6f))
    } else {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.05f))
    }

    Surface(
        onClick = onClick,
        enabled = isActive,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .border(border, RoundedCornerShape(14.dp))
            .focusable(enabled = isActive, interactionSource = interactionSource)
            .testTag(testTag),
        color = backgroundColor,
        shape = RoundedCornerShape(14.dp),
        interactionSource = interactionSource
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(
                        if (isActive && !isFocused) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.2f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                Text(
                    text = title,
                    color = contentColor,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = subtitle,
                    color = contentColor.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun TvStatusBadge(status: ServerStatus) {
    val (color, text) = when (status) {
        ServerStatus.RUNNING -> Pair(TvGreen, "SERVER RUNNING")
        ServerStatus.STARTING -> Pair(TvAmber, "STARTING...")
        ServerStatus.STOPPED -> Pair(TvRed, "SERVER STOPPED")
        ServerStatus.ERROR -> Pair(TvRed, "ERROR OCCURRED")
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = text,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
    }
}

@Composable
fun TvNetworkBadge(
    ipAddress: String?,
    isEthernet: Boolean,
    modifier: Modifier = Modifier
) {
    val isConnected = !ipAddress.isNullOrEmpty()
    val icon = when {
        !isConnected -> Icons.Default.WifiOff
        isEthernet -> Icons.Default.Lan
        else -> Icons.Default.Wifi
    }
    val label = when {
        !isConnected -> "No LAN Connection"
        isEthernet -> "Ethernet ($ipAddress)"
        else -> "Wi-Fi ($ipAddress)"
    }
    val tint = if (isConnected) TvGreen else TvRed

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(TvSurface, RoundedCornerShape(10.dp))
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            color = TvTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
