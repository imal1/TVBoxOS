package com.github.tvbox.osc.ui.compose.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class TvIconKind {
    Search,
    Live,
    History,
    Collect,
    Push,
    Settings,
    Play,
    Pause,
    Back,
    Filter,
    Sort,
    Lock,
    Trash,
    Film,
    Alert,
    Check,
    Sparkle,
    Home,
}

/**
 * Unified crisp stroke/fill icons matching docs/design-delivery/prototype/app.js ICONS.
 */
@Composable
fun TvIcon(
    kind: TvIconKind,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (kind) {
            TvIconKind.Search -> {
                drawCircle(color = tint, radius = 7f * s, center = Offset(11f * s, 11f * s), style = stroke)
                drawLine(tint, Offset(16.2f * s, 16.2f * s), Offset(20.5f * s, 20.5f * s), strokeWidth = 2.1f * s, cap = StrokeCap.Round)
            }

            TvIconKind.Live -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(2.5f * s, 6f * s),
                    size = Size(19f * s, 13f * s),
                    cornerRadius = CornerRadius(2.5f * s),
                    style = stroke,
                )
                drawLine(tint, Offset(8f * s, 2.5f * s), Offset(12f * s, 6f * s), strokeWidth = 1.9f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(16f * s, 2.5f * s), Offset(12f * s, 6f * s), strokeWidth = 1.9f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(9f * s, 12.5f * s), Offset(15f * s, 12.5f * s), strokeWidth = 1.9f * s, cap = StrokeCap.Round)
            }

            TvIconKind.History -> {
                drawCircle(color = tint, radius = 9f * s, center = Offset(12f * s, 12f * s), style = stroke)
                drawLine(tint, Offset(12f * s, 7f * s), Offset(12f * s, 12f * s), strokeWidth = 1.9f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(12f * s, 12f * s), Offset(15.5f * s, 14f * s), strokeWidth = 1.9f * s, cap = StrokeCap.Round)
            }

            TvIconKind.Collect -> {
                val path = Path().apply {
                    moveTo(12f * s, 20.2f * s)
                    cubicTo(5.5f * s, 15.2f * s, 3f * s, 11.4f * s, 3.8f * s, 7.6f * s)
                    cubicTo(4.5f * s, 4.4f * s, 8.6f * s, 3.6f * s, 12f * s, 7.2f * s)
                    cubicTo(15.4f * s, 3.6f * s, 19.5f * s, 4.4f * s, 20.2f * s, 7.6f * s)
                    cubicTo(21f * s, 11.4f * s, 18.5f * s, 15.2f * s, 12f * s, 20.2f * s)
                    close()
                }
                drawPath(path, tint, style = stroke)
            }

            TvIconKind.Push -> {
                val qrStroke = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawRoundRect(tint, Offset(3f * s, 3f * s), Size(7f * s, 7f * s), CornerRadius(1.5f * s), style = qrStroke)
                drawRoundRect(tint, Offset(14f * s, 3f * s), Size(7f * s, 7f * s), CornerRadius(1.5f * s), style = qrStroke)
                drawRoundRect(tint, Offset(3f * s, 14f * s), Size(7f * s, 7f * s), CornerRadius(1.5f * s), style = qrStroke)
                drawRect(tint, Offset(14f * s, 14f * s), Size(3f * s, 3f * s))
                drawRect(tint, Offset(18f * s, 18f * s), Size(3f * s, 3f * s))
                drawLine(tint, Offset(18f * s, 14f * s), Offset(21f * s, 14f * s), strokeWidth = 1.8f * s)
                drawLine(tint, Offset(14f * s, 18f * s), Offset(14f * s, 21f * s), strokeWidth = 1.8f * s)
            }

            TvIconKind.Settings -> {
                drawCircle(color = tint, radius = 3.2f * s, center = Offset(12f * s, 12f * s), style = stroke)
                drawCircle(color = tint, radius = 7.4f * s, center = Offset(12f * s, 12f * s), style = stroke)
                drawLine(tint, Offset(12f * s, 2.2f * s), Offset(12f * s, 4.6f * s), strokeWidth = 2.2f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(12f * s, 19.4f * s), Offset(12f * s, 21.8f * s), strokeWidth = 2.2f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(2.2f * s, 12f * s), Offset(4.6f * s, 12f * s), strokeWidth = 2.2f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(19.4f * s, 12f * s), Offset(21.8f * s, 12f * s), strokeWidth = 2.2f * s, cap = StrokeCap.Round)
            }

            TvIconKind.Play -> {
                val path = Path().apply {
                    moveTo(7f * s, 4.8f * s)
                    lineTo(19.5f * s, 12f * s)
                    lineTo(7f * s, 19.2f * s)
                    close()
                }
                drawPath(path, tint)
            }

            TvIconKind.Pause -> {
                drawRoundRect(tint, Offset(6f * s, 4.5f * s), Size(4.2f * s, 15f * s), CornerRadius(1.2f * s))
                drawRoundRect(tint, Offset(13.8f * s, 4.5f * s), Size(4.2f * s, 15f * s), CornerRadius(1.2f * s))
            }

            TvIconKind.Back -> {
                val path = Path().apply {
                    moveTo(15f * s, 18f * s)
                    lineTo(9f * s, 12f * s)
                    lineTo(15f * s, 6f * s)
                }
                drawPath(path, tint, style = stroke)
            }

            TvIconKind.Filter -> {
                drawLine(tint, Offset(4f * s, 6f * s), Offset(20f * s, 6f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(7f * s, 12f * s), Offset(17f * s, 12f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(10f * s, 18f * s), Offset(14f * s, 18f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
            }

            TvIconKind.Sort -> {
                val up = Path().apply {
                    moveTo(7f * s, 9f * s)
                    lineTo(12f * s, 4f * s)
                    lineTo(17f * s, 9f * s)
                }
                val down = Path().apply {
                    moveTo(7f * s, 15f * s)
                    lineTo(12f * s, 20f * s)
                    lineTo(17f * s, 15f * s)
                }
                drawPath(up, tint, style = stroke)
                drawPath(down, tint, style = stroke)
            }

            TvIconKind.Lock -> {
                drawRoundRect(tint, Offset(5f * s, 11f * s), Size(14f * s, 10f * s), CornerRadius(2f * s), style = stroke)
                val arc = Path().apply {
                    moveTo(8f * s, 11f * s)
                    lineTo(8f * s, 7.5f * s)
                    cubicTo(8f * s, 4.2f * s, 16f * s, 4.2f * s, 16f * s, 7.5f * s)
                    lineTo(16f * s, 11f * s)
                }
                drawPath(arc, tint, style = stroke)
            }

            TvIconKind.Trash -> {
                drawLine(tint, Offset(3.5f * s, 6f * s), Offset(20.5f * s, 6f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(9f * s, 4f * s), Offset(15f * s, 4f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                val body = Path().apply {
                    moveTo(5.5f * s, 6f * s)
                    lineTo(6.5f * s, 20f * s)
                    lineTo(17.5f * s, 20f * s)
                    lineTo(18.5f * s, 6f * s)
                }
                drawPath(body, tint, style = stroke)
            }

            TvIconKind.Film -> {
                drawRoundRect(tint, Offset(3f * s, 4f * s), Size(18f * s, 16f * s), CornerRadius(2f * s), style = stroke)
                drawLine(tint, Offset(7f * s, 4f * s), Offset(7f * s, 20f * s), strokeWidth = 1.6f * s)
                drawLine(tint, Offset(17f * s, 4f * s), Offset(17f * s, 20f * s), strokeWidth = 1.6f * s)
                drawLine(tint, Offset(3f * s, 9f * s), Offset(7f * s, 9f * s), strokeWidth = 1.6f * s)
                drawLine(tint, Offset(3f * s, 15f * s), Offset(7f * s, 15f * s), strokeWidth = 1.6f * s)
                drawLine(tint, Offset(17f * s, 9f * s), Offset(21f * s, 9f * s), strokeWidth = 1.6f * s)
                drawLine(tint, Offset(17f * s, 15f * s), Offset(21f * s, 15f * s), strokeWidth = 1.6f * s)
            }

            TvIconKind.Alert -> {
                drawCircle(tint, radius = 9f * s, center = Offset(12f * s, 12f * s), style = stroke)
                drawLine(tint, Offset(12f * s, 7.5f * s), Offset(12f * s, 12.5f * s), strokeWidth = 2.1f * s, cap = StrokeCap.Round)
                drawCircle(tint, radius = 1.1f * s, center = Offset(12f * s, 16.2f * s))
            }

            TvIconKind.Check -> {
                val path = Path().apply {
                    moveTo(5f * s, 12.5f * s)
                    lineTo(10f * s, 17.5f * s)
                    lineTo(19f * s, 7f * s)
                }
                drawPath(path, tint, style = Stroke(width = 2.4f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            TvIconKind.Sparkle -> {
                val path = Path().apply {
                    moveTo(12f * s, 3f * s)
                    lineTo(14.3f * s, 9.7f * s)
                    lineTo(21f * s, 12f * s)
                    lineTo(14.3f * s, 14.3f * s)
                    lineTo(12f * s, 21f * s)
                    lineTo(9.7f * s, 14.3f * s)
                    lineTo(3f * s, 12f * s)
                    lineTo(9.7f * s, 9.7f * s)
                    close()
                }
                drawPath(path, tint, style = stroke)
            }

            TvIconKind.Home -> {
                val path = Path().apply {
                    moveTo(3.5f * s, 11.2f * s)
                    lineTo(12f * s, 4f * s)
                    lineTo(20.5f * s, 11.2f * s)
                    moveTo(6f * s, 9.5f * s)
                    lineTo(6f * s, 19.5f * s)
                    lineTo(18f * s, 19.5f * s)
                    lineTo(18f * s, 9.5f * s)
                }
                drawPath(path, tint, style = stroke)
            }
        }
    }
}
