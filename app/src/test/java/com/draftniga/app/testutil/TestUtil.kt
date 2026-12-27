package com.draftniga.app.testutil

import com.draftniga.app.draft.DraftState
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Random


fun draftState(
    rng: Random,
    ids: List<Int>,
    allyCount: Int,
    enemyCount: Int,
    banCount: Int,
    laneTags: Boolean = true,
    focusLane: Int? = null,
    allowDuplicateLanes: Boolean = false,
): DraftState {
    val pool = ids.toMutableList()
    java.util.Collections.shuffle(pool, rng)
    var p = 0
    val allies = MutableList<Int?>(5) { null }
    val allyLanes = MutableList<Int?>(5) { null }
    val enemies = MutableList<Int?>(5) { null }
    val enemyLanes = MutableList<Int?>(5) { null }
    val bans = MutableList<Int?>(10) { null }

    fun lanes(count: Int): List<Int> =
        if (allowDuplicateLanes) List(count) { 1 + rng.nextInt(5) }
        else listOf(1, 2, 3, 4, 5).shuffled(rng).take(count)

    val aLanes = if (laneTags) lanes(allyCount) else emptyList()
    for (i in 0 until allyCount) {
        allies[i] = pool[p++]
        if (laneTags) allyLanes[i] = aLanes[i]
    }
    val eLanes = if (laneTags) lanes(enemyCount) else emptyList()
    for (i in 0 until enemyCount) {
        enemies[i] = pool[p++]
        if (laneTags) enemyLanes[i] = eLanes[i]
    }
    for (i in 0 until banCount) {
        bans[i] = pool[p++]
    }
    return DraftState(
        allies = allies,
        allyLanes = allyLanes,
        enemies = enemies,
        enemyLanes = enemyLanes,
        bans = bans,
        focusLane = focusLane,
    )
}


fun permuteTeam(team: List<Int?>, lanes: List<Int?>, rng: Random): Pair<List<Int?>, List<Int?>> {
    val paired = team.mapIndexedNotNull { i, id -> id?.let { it to lanes.getOrNull(i) } }.toMutableList()
    Collections.shuffle(paired, rng)
    val outTeam = MutableList<Int?>(5) { null }
    val outLanes = MutableList<Int?>(5) { null }
    paired.forEachIndexed { i, (id, lane) ->
        outTeam[i] = id
        outLanes[i] = lane
    }
    return outTeam to outLanes
}


fun assertFiniteGraph(label: String, root: Any?) {
    val seen = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
    fun walk(value: Any?, path: String) {
        when (value) {
            null, is String, is Boolean, is Int, is Long, is Short, is Byte, is Char -> return
            is Double -> if (!value.isFinite()) throw AssertionError("$label$path = $value")
            is Float -> if (!value.isFinite()) throw AssertionError("$label$path = $value")
            is Iterable<*> -> {
                if (!seen.add(value)) return
                value.forEachIndexed { i, item -> walk(item, "$path[$i]") }
            }
            is Map<*, *> -> {
                if (!seen.add(value)) return
                for ((k, v) in value) {
                    walk(k, "$path.key")
                    walk(v, "$path[${k}]")
                }
            }
            is Array<*> -> {
                if (!seen.add(value)) return
                value.forEachIndexed { i, item -> walk(item, "$path[$i]") }
            }
            else -> {
                val cls = value.javaClass
                if (!cls.name.startsWith("com.draftniga.app.") || cls.isEnum) return
                if (!seen.add(value)) return
                var c: Class<*>? = cls
                while (c != null && c != Any::class.java) {
                    for (f in c.declaredFields) {
                        if (java.lang.reflect.Modifier.isStatic(f.modifiers) || f.isSynthetic) continue
                        f.isAccessible = true
                        walk(f.get(value), "$path.${f.name}")
                    }
                    c = c.superclass
                }
            }
        }
    }
    walk(root, "")
}
