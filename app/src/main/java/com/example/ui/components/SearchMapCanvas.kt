package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.EngineCatalog
import com.example.model.Source
import com.example.ui.theme.LocalFieldworkPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private data class OrbNode(
    val source: Source,
    val engine: String,
    val group: String,
    val ox: Float,
    val oy: Float,
    val oz: Float,
    val phase: Float,
)

private data class ProjectedOrb(
    val source: Source,
    val center: Offset,
    val radius: Float,
)

@Composable
fun SearchMapCanvas(
    results: List<Source>,
    highlightedUrl: String?,
    isSearching: Boolean,
    onSelectSource: (Source) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    var angleRad by remember { mutableFloatStateOf(0f) }
    var projected by remember { mutableStateOf<List<ProjectedOrb>>(emptyList()) }

    val nodes = remember(results) {
        results.take(45).map { src ->
            val engine = src.sourceEngine.split('+').firstOrNull()?.trim().orEmpty().ifEmpty { "unknown" }
            val group = EngineCatalog.BY_ID[engine]?.group?.title ?: "Web"
            val rng = Random(src.url.hashCode())
            OrbNode(
                source = src,
                engine = engine,
                group = group,
                ox = (rng.nextFloat() - 0.5f) * 0.85f,
                oy = (rng.nextFloat() - 0.5f) * 0.85f,
                oz = (rng.nextFloat() - 0.5f) * 0.85f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
            )
        }
    }

    LaunchedEffect(isSearching, nodes.size) {
        var lastMs = 0L
        while (true) {
            withFrameMillis { ms ->
                if (lastMs != 0L) {
                    val dt = (ms - lastMs).coerceAtMost(50L) / 1000f
                    angleRad += dt * if (isSearching) 0.55f else 0.18f
                }
                lastMs = ms
            }
        }
    }

    fun groupColor(group: String): Color = when (group) {
        "Academic" -> palette.orbAcademic
        "Community" -> palette.orbCommunity
        "Deep web" -> palette.orbDeep
        "Dark web" -> palette.orbDark
        "OSINT" -> palette.orbOsint
        else -> palette.orbWeb
    }

    Surface(
        color = palette.bgSurface,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().height(176.dp).testTag("search_map_canvas"),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(projected) {
                        detectTapGestures { offset ->
                            val hit = projected.minByOrNull { hypot(it.center.x - offset.x, it.center.y - offset.y) }
                            if (hit != null && hypot(hit.center.x - offset.x, hit.center.y - offset.y) <= 28f) {
                                onSelectSource(hit.source)
                            }
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f
                val scale = min(w, h) * 0.36f

                val engines = nodes.map { it.engine }.distinct()
                val hubCoords = engines.mapIndexed { idx, eng ->
                    val count = engines.size.coerceAtLeast(1)
                    val a = (idx.toFloat() / count) * (2f * PI.toFloat()) - (PI.toFloat() / 2f)
                    val hx = cos(a) * 0.72f
                    val hy = sin(a) * 0.78f
                    val hz = if (idx % 2 == 0) 0.28f else -0.28f
                    eng to Triple(hx, hy, hz)
                }.toMap()

                fun project(x: Float, y: Float, z: Float): Triple<Float, Float, Float> {
                    val cosA = cos(angleRad)
                    val sinA = sin(angleRad)
                    val rx = x * cosA - z * sinA
                    val rz = x * sinA + z * cosA
                    val perspective = 2.6f / (2.6f - rz.coerceIn(-1.4f, 1.4f))
                    return Triple(cx + rx * scale * perspective, cy + y * scale * perspective, perspective)
                }

                // Draw faint orbital guide rings
                drawCircle(
                    color = palette.borderSubtle.copy(alpha = 0.45f),
                    radius = scale * 0.92f,
                    center = Offset(cx, cy),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
                )

                val nextProjected = mutableListOf<ProjectedOrb>()
                for (node in nodes) {
                    val hub = hubCoords[node.engine] ?: Triple(0f, 0f, 0f)
                    val orbit = 0.24f
                    val px = hub.first + node.ox * orbit + cos(angleRad * 1.3f + node.phase) * 0.05f
                    val py = hub.second + node.oy * orbit + sin(angleRad * 1.1f + node.phase) * 0.05f
                    val pz = hub.third + node.oz * orbit

                    val (hx2, hy2, _) = project(hub.first, hub.second, hub.third)
                    val (nx2, ny2, depth) = project(px, py, pz)
                    val isSelected = node.source.url == highlightedUrl
                    val baseColor = if (isSelected) palette.accentAmber else groupColor(node.group)

                    drawLine(
                        color = baseColor.copy(alpha = if (isSelected) 0.55f else 0.16f),
                        start = Offset(hx2, hy2),
                        end = Offset(nx2, ny2),
                        strokeWidth = if (isSelected) 1.6f else 0.9f,
                    )
                    val radius = (if (isSelected) 5.8f else 3.4f) * depth.coerceIn(0.75f, 1.35f)
                    drawCircle(
                        color = baseColor.copy(alpha = if (isSelected) 1f else 0.85f),
                        radius = radius,
                        center = Offset(nx2, ny2),
                    )
                    nextProjected.add(ProjectedOrb(node.source, Offset(nx2, ny2), radius))
                }
                projected = nextProjected
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            ) {
                Text(
                    text = if (results.isEmpty()) "ORBITAL SOURCE MAP" else "${results.size} SOURCES · ${results.map { it.sourceEngine.split('+').first() }.distinct().size} LANES",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
