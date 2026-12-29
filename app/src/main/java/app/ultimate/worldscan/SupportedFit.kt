package app.ultimate.worldscan

import app.ultimate.room.Alignment

/** Keep the global coordinate if restoring it costs less than 1 cm of mean fit.
 * Test progressively, so several individually small losses cannot accumulate.
 * The caller rechecks the final inlier fraction before allowing map clearing. */
internal fun supportedFit(global: Alignment, local: Alignment, best: Float, cost: (Alignment) -> Float): Alignment {
    var fit = local
    fun tryRestore(candidate: Alignment) {
        if (candidate != fit && cost(candidate) <= best + 0.01f) fit = candidate
    }
    tryRestore(fit.copy(dx = global.dx))
    tryRestore(fit.copy(dz = global.dz))
    tryRestore(fit.copy(yawDeg = global.yawDeg))
    return fit
}
