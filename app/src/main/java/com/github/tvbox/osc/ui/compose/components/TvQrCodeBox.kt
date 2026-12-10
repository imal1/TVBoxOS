package com.github.tvbox.osc.ui.compose.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import com.github.tvbox.osc.ui.tv.QRCodeGen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Generates and displays a real QR code off the main thread via QRCodeGen.
 * Renders an honest fallback state when the LAN server address is unavailable.
 */
@Composable
fun TvQrCodeBox(
    content: String,
    size: Dp,
    modifier: Modifier = Modifier,
    emptyLabel: String = "局域网服务未就绪",
) {
    val trimmed = content.trim()
    val qrBitmap = produceState<ImageBitmap?>(initialValue = null, key1 = trimmed) {
        value = if (trimmed.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching { QRCodeGen.generateBitmap(trimmed, 360, 360)?.asImageBitmap() }.getOrNull()
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(TvTokens.Radii.CardShape)
            .background(if (qrBitmap.value != null) Color.White else Color(0x14FFFFFF))
            .border(1.dp, Color(0x2EFFFFFF), TvTokens.Radii.CardShape)
            .padding(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = qrBitmap.value
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = trimmed,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size - 12.dp),
            )
        } else {
            Text(
                text = if (trimmed.isEmpty()) emptyLabel else "正在生成二维码...",
                color = TvTokens.Colors.TextMuted,
                fontSize = TvTokens.Type.Caption,
            )
        }
    }
}
