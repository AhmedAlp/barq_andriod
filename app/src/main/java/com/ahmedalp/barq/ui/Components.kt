package com.ahmedalp.barq.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.barq.engine.Naming

/** The Barq logo: glowing bolt that ends in a download arrow, on a dark navy squircle. */
@Composable
fun BarqLogo(size: Dp = 36.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.width / 256f
        val bg = Brush.verticalGradient(listOf(Color(0xFF1A2140), Color(0xFF0B0F1F)))
        drawRoundRect(bg, topLeft = Offset(8 * s, 8 * s), size = androidx.compose.ui.geometry.Size(240 * s, 240 * s),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(60 * s, 60 * s))
        val pts = listOf(150f to 30f, 78f to 132f, 122f to 132f, 106f to 176f, 86f to 176f, 128f to 226f,
            170f to 176f, 150f to 176f, 180f to 104f, 136f to 104f)
        val path = Path().apply {
            moveTo(pts[0].first * s, pts[0].second * s)
            pts.drop(1).forEach { lineTo(it.first * s, it.second * s) }
            close()
        }
        val grad = Brush.linearGradient(listOf(Color(0xFF5EE7FF), Color(0xFF4F8CFF), Color(0xFF8B5CFF)),
            start = Offset(78 * s, 30 * s), end = Offset(180 * s, 226 * s))
        for (w in listOf(36f, 24f, 12f)) drawPath(path, grad, alpha = 0.08f, style = Stroke(w * s, join = StrokeJoin.Round))
        drawPath(path, grad)
    }
}

fun categoryIcon(name: String): ImageVector = when (Naming.category(name)) {
    "Video" -> Icons.Filled.Movie
    "Music" -> Icons.Filled.MusicNote
    "Documents" -> Icons.Filled.Description
    "Compressed" -> Icons.Filled.Archive
    "Programs" -> Icons.Filled.Android
    "Images" -> Icons.Filled.Image
    else -> Icons.AutoMirrored.Filled.InsertDriveFile
}

fun categoryColor(name: String): Color = when (Naming.category(name)) {
    "Video" -> Color(0xFF8B5CFF)
    "Music" -> Color(0xFFFF7AB6)
    "Documents" -> Color(0xFF4F8CFF)
    "Compressed" -> Color(0xFFF5B544)
    "Programs" -> Color(0xFF3ECF8E)
    "Images" -> Color(0xFF5EE7FF)
    else -> Color(0xFF8B93A5)
}

@Composable
fun FileTile(name: String, size: Dp = 44.dp) {
    val c = categoryColor(name)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(categoryIcon(name), null, tint = c, modifier = Modifier.size(size * 0.5f))
    }
}
