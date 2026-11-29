package app.ultimate.fusion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure projection and layout for the pulsing Blueprint map view: turns [Blueprints.Place]
 * footprints into normalised 2D coordinates (0..1), local cell clusters, neighbour sightlines,
 * and TalkBack descriptions, so the Canvas layer stays cheap and deterministic.
 */
object BlueprintMapMath {
    private const val M_PER_DEG = 111_320.0
    private const val MAX_CELLS_PER_NODE = 36

    data class Node(
        val place: Blueprints.Place,
        val label: String,
        val nx: Float,
        val ny: Float,
        val radiusFraction: Float,
        /** Local relative cell offsets in -1..1 around (nx, ny), capped for cheap drawing. */
        val cells: List<Pair<Float, Float>>,
        val isCurrent: Boolean,
        val visits: Int,
    )

    data class Layout(
        val nodes: List<Node>,
        val links: List<Pair<Int, Int>>,
    )

    /** Projects [places] into a clean 2D blueprint plane with minimum separation so labels stay readable. */
    fun layout(places: List<Blueprints.Place>, currentPlaceId: String? = null): Layout {
        if (places.isEmpty()) return Layout(emptyList(), emptyList())
        val ref = places.firstOrNull { it.id == currentPlaceId } ?: places.first()
        val mLon = M_PER_DEG * cos(Math.toRadians(ref.footprint.lat0)).coerceAtLeast(0.1)

        // Compute raw east/north coordinates (in metres) for each place's footprint centroid.
        val raw = places.map { p ->
            val f = p.footprint
            val (cxMean, cyMean) = centroidCells(f.cells)
            val e = (f.lon0 - ref.footprint.lon0) * mLon + cxMean * Blueprints.CELL
            val n = (f.lat0 - ref.footprint.lat0) * M_PER_DEG + cyMean * Blueprints.CELL
            e to n
        }

        val coords = if (places.size == 1) {
            mutableListOf(0.5f to 0.5f)
        } else {
            val minE = raw.minOf { it.first }; val maxE = raw.maxOf { it.first }
            val minN = raw.minOf { it.second }; val maxN = raw.maxOf { it.second }
            val span = max(maxE - minE, maxN - minN)
            val padX = 0.17f
            val padTop = 0.17f
            val padBottom = 0.74f
            val usableX = 1f - 2f * padX
            val usableY = padBottom - padTop
            val initial = if (span < 1.0) {
                // Coincident anchors: place current in centre and neighbours in a calm ring around it.
                val currentIdx = places.indexOfFirst { it.id == currentPlaceId }.coerceAtLeast(0)
                var ringSlot = 0
                val ringCount = max(places.size - 1, 1)
                places.indices.map { i ->
                    if (i == currentIdx) 0.5f to 0.45f
                    else {
                        val a = -PI / 2.0 + 2.0 * PI * (ringSlot++) / ringCount
                        (0.5 + 0.30 * cos(a)).toFloat().coerceIn(padX, 1f - padX) to (0.45 + 0.25 * sin(a)).toFloat().coerceIn(padTop, padBottom)
                    }
                }.toMutableList()
            } else {
                val midE = (minE + maxE) / 2.0
                val midN = (minN + maxN) / 2.0
                val midY = (padTop + padBottom) / 2f
                raw.map { (e, n) ->
                    val x = (0.5 + ((e - midE) / span) * usableX).toFloat().coerceIn(padX, 1f - padX)
                    val y = (midY - ((n - midN) / span) * usableY).toFloat().coerceIn(padTop, padBottom)
                    x to y
                }.toMutableList()
            }
            relaxOverlap(initial, minDist = 0.22f, padX = padX, padTop = padTop, padBottom = padBottom)
            initial
        }

        val nodes = places.mapIndexed { i, p ->
            val (nx, ny) = coords[i]
            val radius = (0.055f + sqrt(p.footprint.cells.size.coerceAtLeast(1).toFloat()) * 0.011f).coerceIn(0.065f, 0.135f)
            Node(
                place = p,
                label = p.name.ifBlank { "Unnamed place" },
                nx = nx,
                ny = ny,
                radiusFraction = radius,
                cells = localCells(p.footprint.cells),
                isCurrent = p.id == currentPlaceId,
                visits = p.runs.size,
            )
        }

        val links = buildLinks(nodes)
        return Layout(nodes, links)
    }

    /** TalkBack description for one place node on the blueprint map. */
    fun describePlace(node: Node): String {
        val role = if (node.isCurrent) "current place" else "nearby place"
        val visits = if (node.visits == 1) "1 visit" else "${node.visits} visits"
        return "${node.label}, $role, $visits"
    }

    /** Summary description for the entire blueprint plane. */
    fun describeMap(layout: Layout): String {
        if (layout.nodes.isEmpty()) return "Blueprint map, no named places yet"
        val current = layout.nodes.firstOrNull { it.isCurrent }
        return if (current != null) {
            val others = layout.nodes.size - 1
            val suffix = if (others == 0) "" else ", $others nearby"
            "Blueprint map. Currently at ${current.label}$suffix."
        } else {
            "Blueprint map with ${layout.nodes.size} places."
        }
    }

    private fun centroidCells(cells: Set<Long>): Pair<Double, Double> {
        if (cells.isEmpty()) return 0.0 to 0.0
        var sx = 0.0; var sy = 0.0
        for (k in cells) {
            sx += (k shr 32).toInt()
            sy += k.toInt()
        }
        return (sx / cells.size) to (sy / cells.size)
    }

    private fun localCells(cells: Set<Long>): List<Pair<Float, Float>> {
        if (cells.isEmpty()) return emptyList()
        val (mx, my) = centroidCells(cells)
        val raw = cells.map { k -> ((k shr 32).toInt() - mx) to (k.toInt() - my) }
        val maxR = raw.maxOf { hypot(it.first, it.second) }.coerceAtLeast(1.0)
        val stride = max(1, raw.size / MAX_CELLS_PER_NODE)
        return raw.filterIndexed { idx, _ -> idx % stride == 0 }.take(MAX_CELLS_PER_NODE).map { (dx, dy) ->
            (dx / maxR).toFloat() to (-dy / maxR).toFloat()
        }
    }

    private fun relaxOverlap(pts: MutableList<Pair<Float, Float>>, minDist: Float, padX: Float, padTop: Float, padBottom: Float) {
        repeat(8) {
            for (i in pts.indices) for (j in i + 1 until pts.size) {
                val (x1, y1) = pts[i]; val (x2, y2) = pts[j]
                var dx = x2 - x1; var dy = y2 - y1
                var d = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (d < minDist) {
                    if (d < 1e-4f) { dx = 1f; dy = 0f; d = 1f }
                    val push = (minDist - d) * 0.52f
                    val ux = dx / d; val uy = dy / d
                    pts[i] = (x1 - ux * push).coerceIn(padX, 1f - padX) to (y1 - uy * push).coerceIn(padTop, padBottom)
                    pts[j] = (x2 + ux * push).coerceIn(padX, 1f - padX) to (y2 + uy * push).coerceIn(padTop, padBottom)
                }
            }
        }
    }

    private fun buildLinks(nodes: List<Node>): List<Pair<Int, Int>> {
        if (nodes.size < 2) return emptyList()
        val currentIdx = nodes.indexOfFirst { it.isCurrent }
        if (currentIdx >= 0) {
            return nodes.indices.filter { it != currentIdx }.map { currentIdx to it }
        }
        // Without a current place, connect each node to its closest neighbour (deduplicated).
        val set = LinkedHashSet<Pair<Int, Int>>()
        for (i in nodes.indices) {
            val best = nodes.indices.filter { it != i }.minByOrNull { j ->
                hypot((nodes[i].nx - nodes[j].nx).toDouble(), (nodes[i].ny - nodes[j].ny).toDouble())
            } ?: continue
            set += min(i, best) to max(i, best)
        }
        return set.toList()
    }
}
