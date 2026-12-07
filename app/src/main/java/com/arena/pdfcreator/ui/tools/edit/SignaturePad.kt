package com.arena.pdfcreator.ui.tools.edit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.arena.pdfcreator.ui.theme.PdfType

/**
 * Freehand signature capture. Coordinates are normalised to 0..1 so the strokes
 * can be replayed at any size into the PDF.
 */
@Composable
fun SignaturePad(
    strokes: List<List<Pair<Float, Float>>>,
    onStart: (Float, Float) -> Unit,
    onExtend: (Float, Float) -> Unit,
    onEnd: () -> Unit
) {
    var width = 1f
    var height = 1f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                width = size.width.toFloat().coerceAtLeast(1f)
                height = size.height.toFloat().coerceAtLeast(1f)
                detectDragGestures(
                    onDragStart = { offset ->
                        onStart(
                            (offset.x / width).coerceIn(0f, 1f),
                            (offset.y / height).coerceIn(0f, 1f)
                        )
                    },
                    onDrag = { change, _ ->
                        onExtend(
                            (change.position.x / width).coerceIn(0f, 1f),
                            (change.position.y / height).coerceIn(0f, 1f)
                        )
                    },
                    onDragEnd = { onEnd() },
                    onDragCancel = { onEnd() }
                )
            }
    ) {
        if (strokes.isEmpty()) {
            Text(
                "Draw your signature here",
                style = PdfType.caption,
                color = Color(0xFF9AA7B8),
                modifier = Modifier.align(Alignment.Center).padding(8.dp)
            )
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(200.dp)) {
            strokes.forEach { stroke ->
                for (i in 1 until stroke.size) {
                    drawLine(
                        color = Color(0xFF182235),
                        start = Offset(stroke[i - 1].first * size.width, stroke[i - 1].second * size.height),
                        end = Offset(stroke[i].first * size.width, stroke[i].second * size.height),
                        strokeWidth = 3f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
