package io.github.ramasanjaya22.axiomtruss.core

private const val PANELS = 4
private const val PANEL_LENGTH = 2.0
private const val HEIGHT = 1.5
private const val WIDTH = 2.0

private fun bottom(side: Int, i: Int) = side * (PANELS + 1) + i

private fun top(side: Int, i: Int) = 2 * (PANELS + 1) + side * (PANELS - 1) + i - 1

/**
 * An 8 m footbridge: two side trusses tied together by cross struts and X bracing, so it is stable
 * sideways and has spare load paths. Pinned at one end, on rollers at the other.
 */
fun demoBridge(area: Double = 1.2e-3): Truss {
    val nodes = mutableListOf<Node>()
    for (side in 0..1) {
        val z = if (side == 0) -WIDTH / 2 else WIDTH / 2
        for (i in 0..PANELS) {
            val support = i == 0 || i == PANELS
            val pos = Vec3((i - PANELS / 2) * PANEL_LENGTH, 0.0, z)
            nodes += Node(bottom(side, i), pos, fixX = i == 0, fixY = support, fixZ = support)
        }
    }
    for (side in 0..1) {
        val z = if (side == 0) -WIDTH / 2 else WIDTH / 2
        for (i in 1 until PANELS) {
            nodes += Node(top(side, i), Vec3((i - PANELS / 2) * PANEL_LENGTH, HEIGHT, z))
        }
    }

    val ends = mutableListOf<Pair<Int, Int>>()
    for (s in 0..1) {
        for (i in 0 until PANELS) ends += bottom(s, i) to bottom(s, i + 1)
        for (i in 1 until PANELS - 1) ends += top(s, i) to top(s, i + 1)
        for (i in 1 until PANELS) ends += bottom(s, i) to top(s, i)
        ends += bottom(s, 0) to top(s, 1)
        ends += top(s, PANELS - 1) to bottom(s, PANELS)
        for (i in 1 until PANELS - 1) {
            ends += bottom(s, i) to top(s, i + 1)
            ends += top(s, i) to bottom(s, i + 1)
        }
    }
    // Deck: cross beams and X bracing.
    for (i in 0..PANELS) ends += bottom(0, i) to bottom(1, i)
    for (i in 0 until PANELS) {
        ends += bottom(0, i) to bottom(1, i + 1)
        ends += bottom(1, i) to bottom(0, i + 1)
    }
    // Roof: cross struts and X bracing.
    for (i in 1 until PANELS) ends += top(0, i) to top(1, i)
    for (i in 1 until PANELS - 1) {
        ends += top(0, i) to top(1, i + 1)
        ends += top(1, i) to top(0, i + 1)
    }
    // Portals on the inclined end posts.
    for ((low, high) in listOf(0 to 1, PANELS to PANELS - 1)) {
        ends += bottom(0, low) to top(1, high)
        ends += bottom(1, low) to top(0, high)
    }

    return Truss(nodes, ends.mapIndexed { id, (a, b) -> Member(id, a, b, area) })
}

/** [totalNewton] pushing down, shared equally by the deck nodes between the supports. */
fun deckLoads(truss: Truss, totalNewton: Double): Loads {
    val deck = truss.nodes.filter { it.pos.y == 0.0 && !it.fixY }
    val each = Vec3(0.0, -totalNewton / deck.size, 0.0)
    return deck.associate { it.id to each }
}

/** Load the app starts with. */
const val DEMO_LOAD_NEWTON = 400_000.0
