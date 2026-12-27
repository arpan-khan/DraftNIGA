package com.draftniga.app.draft

import android.content.Context
import com.draftniga.app.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class Phase { ALLY, ENEMY, BAN, REVIEW }

data class DraftState(
    val allies: List<Int?> = List(5) { null },
    val allyLanes: List<Int?> = List(5) { null },
    val enemies: List<Int?> = List(5) { null },
    val enemyLanes: List<Int?> = List(5) { null },
    val bans: List<Int?> = List(10) { null },
    val phase: Phase = Phase.ALLY,
    val focusLane: Int? = null,
) {
    val allyCount: Int get() = allies.count { it != null }
    val enemyCount: Int get() = enemies.count { it != null }
    val banCount: Int get() = bans.count { it != null }
    val pickedIds: Set<Int> get() = (allies + enemies).filterNotNull().toSet()
    val bannedIds: Set<Int> get() = bans.filterNotNull().toSet()

    fun nextAllySlot(): Int = allies.indexOfFirst { it == null }
    fun nextEnemySlot(): Int = enemies.indexOfFirst { it == null }
    fun nextBanSlot(): Int = bans.indexOfFirst { it == null }
}





object DraftStore {
    private lateinit var prefs: Prefs
    private var initialized = false

    private val _state = MutableStateFlow(DraftState())
    val state: StateFlow<DraftState> = _state.asStateFlow()

    private val undoStack = ArrayDeque<DraftState>()
    private val redoStack = ArrayDeque<DraftState>()

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        prefs = Prefs(context)
        prefs.draftJson()?.let { json ->
            runCatching { decode(json) }.getOrNull()?.let { _state.value = it }
        }
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    @Synchronized
    fun mutate(block: (DraftState) -> DraftState) {
        val old = _state.value
        val next = block(old)
        if (next == old) return
        undoStack.addLast(old)
        while (undoStack.size > 80) undoStack.removeFirst()
        redoStack.clear()
        commit(next)
    }

    @Synchronized
    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_state.value)
        commit(prev)
    }

    @Synchronized
    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_state.value)
        commit(next)
    }

    @Synchronized
    fun reset() {
        undoStack.clear()
        redoStack.clear()
        commit(DraftState())
    }

    private fun commit(next: DraftState) {
        _state.value = next
        prefs.saveDraft(encode(next))
    }

    fun placeAlly(heroId: Int, slot: Int? = null) = mutate { placeAllyState(it, heroId, slot) }

    fun placeEnemy(heroId: Int, slot: Int? = null) = mutate { placeEnemyState(it, heroId, slot) }

    fun placeBan(heroId: Int, slot: Int? = null) = mutate { placeBanState(it, heroId, slot) }

    
    fun placeAllyWithLane(heroId: Int, slot: Int? = null, lane: Int?) = mutate { s ->
        val placed = placeAllyState(s, heroId, slot)
        if (placed == s) return@mutate s
        val index = placed.allies.indexOf(heroId)
        pinLaneState(placed, true, index, lane)
    }

    fun toggleBan(heroId: Int) = mutate { toggleBanState(it, heroId) }

    fun clearAlly(index: Int) = mutate { s ->
        if (index !in s.allies.indices) s
        else s.copy(
            allies = s.allies.toMutableList().also { it[index] = null },
            allyLanes = s.allyLanes.toMutableList().also { it[index] = null },
        )
    }

    fun clearEnemy(index: Int) = mutate { s ->
        if (index !in s.enemies.indices) s
        else s.copy(
            enemies = s.enemies.toMutableList().also { it[index] = null },
            enemyLanes = s.enemyLanes.toMutableList().also { it[index] = null },
        )
    }

    fun clearBan(index: Int) = mutate { s ->
        if (index !in s.bans.indices) s
        else s.copy(bans = s.bans.toMutableList().also { it[index] = null })
    }

    fun pinLane(ally: Boolean, index: Int, lane: Int?) = mutate { pinLaneState(it, ally, index, lane) }

    fun setPhase(phase: Phase) = mutate { it.copy(phase = phase) }

    fun setFocusLane(lane: Int?) = mutate { it.copy(focusLane = lane?.takeIf { l -> l in 1..5 }) }

    fun applyComp(picks: List<Pair<Int, Int>>) = mutate { applyCompToState(it, picks) }

    fun shareText(): String {
        val s = _state.value
        fun name(id: Int?) = id?.let { "#$it" } ?: "—"
        val lines = mutableListOf("DraftNIGA")
        lines += "ALLY  " + s.allies.joinToString("  ") { name(it) }
        lines += "ENEMY " + s.enemies.joinToString("  ") { name(it) }
        lines += "BANS  " + s.bans.joinToString(" ") { name(it) }
        return lines.joinToString("\n")
    }

    private fun encode(s: DraftState): String = JSONObject().apply {
        put("allies", s.allies.toJson())
        put("allyLanes", s.allyLanes.toJson())
        put("enemies", s.enemies.toJson())
        put("enemyLanes", s.enemyLanes.toJson())
        put("bans", s.bans.toJson())
        put("phase", s.phase.name)
        put("focusLane", s.focusLane ?: -1)
    }.toString()

    private fun decode(json: String): DraftState {
        val o = JSONObject(json)
        fun arr(name: String, size: Int): List<Int?> {
            val a = o.optJSONArray(name) ?: return List(size) { null }
            return List(size) { i -> a.optInt(i, -1).takeIf { it > 0 } }
        }
        return sanitizeDraftState(
            DraftState(
                allies = arr("allies", 5),
                allyLanes = arr("allyLanes", 5),
                enemies = arr("enemies", 5),
                enemyLanes = arr("enemyLanes", 5),
                bans = arr("bans", 10),
                phase = runCatching { Phase.valueOf(o.optString("phase", "ALLY")) }.getOrDefault(Phase.ALLY),
                focusLane = o.optInt("focusLane", -1).takeIf { it in 1..5 },
            ),
        )
    }

    private fun List<Int?>.toJson(): JSONArray = JSONArray().also { a ->
        forEach { v -> a.put(v ?: -1) }
    }
}




internal fun placeAllyState(s: DraftState, heroId: Int, slot: Int?): DraftState {
    if (heroId <= 0 || heroId in s.pickedIds || heroId in s.bannedIds) return s
    val index = slot?.takeIf { it in 0..4 && s.allies[it] == null } ?: s.nextAllySlot()
    if (index < 0) return s
    val allies = s.allies.toMutableList().also { it[index] = heroId }
    val phase = if (allies.all { it != null } && s.phase == Phase.ALLY) Phase.ENEMY else s.phase
    return s.copy(allies = allies, phase = phase)
}

internal fun placeEnemyState(s: DraftState, heroId: Int, slot: Int?): DraftState {
    if (heroId <= 0 || heroId in s.pickedIds || heroId in s.bannedIds) return s
    val index = slot?.takeIf { it in 0..4 && s.enemies[it] == null } ?: s.nextEnemySlot()
    if (index < 0) return s
    val enemies = s.enemies.toMutableList().also { it[index] = heroId }
    val phase = if (enemies.all { it != null } && s.phase == Phase.ENEMY) Phase.BAN else s.phase
    return s.copy(enemies = enemies, phase = phase)
}

internal fun placeBanState(s: DraftState, heroId: Int, slot: Int?): DraftState {
    if (heroId <= 0 || heroId in s.pickedIds || heroId in s.bannedIds) return s
    val index = slot?.takeIf { it in 0..9 && s.bans[it] == null } ?: s.nextBanSlot()
    if (index < 0) return s
    val bans = s.bans.toMutableList().also { it[index] = heroId }
    val phase = if (bans.all { it != null } && s.phase == Phase.BAN) Phase.REVIEW else s.phase
    return s.copy(bans = bans, phase = phase)
}

internal fun toggleBanState(s: DraftState, heroId: Int): DraftState {
    if (heroId <= 0 || heroId in s.pickedIds) return s
    if (heroId in s.bannedIds) {
        val bans = s.bans.map { if (it == heroId) null else it }
        val phase = if (s.phase == Phase.REVIEW) Phase.BAN else s.phase
        return s.copy(bans = bans, phase = phase)
    }
    val index = s.nextBanSlot()
    if (index < 0) return s
    val bans = s.bans.toMutableList().also { it[index] = heroId }
    val phase = if (bans.all { it != null } && s.phase == Phase.BAN) Phase.REVIEW else s.phase
    return s.copy(bans = bans, phase = phase)
}

internal fun pinLaneState(s: DraftState, ally: Boolean, index: Int, lane: Int?): DraftState {
    val team = if (ally) s.allies else s.enemies
    val lanes = if (ally) s.allyLanes else s.enemyLanes
    if (index !in team.indices) return s
    
    val next = if (team[index] == null) null else lane?.takeIf { it in 1..5 }
    if (next == lanes.getOrNull(index)) return s
    val updated = lanes.toMutableList().also { it[index] = next }
    return if (ally) s.copy(allyLanes = updated) else s.copy(enemyLanes = updated)
}

internal fun applyCompToState(s: DraftState, picks: List<Pair<Int, Int>>): DraftState {
    val used = HashSet<Int>(s.pickedIds + s.bannedIds)
    val allies = s.allies.toMutableList()
    val lanes = s.allyLanes.toMutableList()
    for ((heroId, lane) in picks) {
        if (heroId <= 0 || lane !in 1..5) continue
        if (heroId in used) continue
        
        val slot = (lane - 1).takeIf { it in 0 until allies.size && allies[it] == null }
            ?: allies.indexOfFirst { it == null }
        if (slot < 0) continue
        used.add(heroId)
        allies[slot] = heroId
        lanes[slot] = lane
    }
    val phase = if (allies.all { it != null } && s.phase == Phase.ALLY) Phase.ENEMY else s.phase
    return s.copy(allies = allies, allyLanes = lanes, phase = phase)
}


internal fun sanitizeDraftState(s: DraftState): DraftState {
    val used = HashSet<Int>()
    fun cleanTeam(team: List<Int?>, laneTags: List<Int?>): Pair<List<Int?>, List<Int?>> {
        val outTeam = MutableList<Int?>(5) { null }
        val outLanes = MutableList<Int?>(5) { null }
        for (i in 0 until 5) {
            val id = team.getOrNull(i)?.takeIf { it > 0 && used.add(it) } ?: continue
            outTeam[i] = id
            outLanes[i] = laneTags.getOrNull(i)?.takeIf { it in 1..5 }
        }
        return outTeam to outLanes
    }
    val (allies, allyLanes) = cleanTeam(s.allies, s.allyLanes)
    val (enemies, enemyLanes) = cleanTeam(s.enemies, s.enemyLanes)
    val outBans = MutableList<Int?>(10) { null }
    for (i in 0 until 10) {
        val id = s.bans.getOrNull(i)?.takeIf { it > 0 && used.add(it) } ?: continue
        outBans[i] = id
    }
    return s.copy(
        allies = allies,
        allyLanes = allyLanes,
        enemies = enemies,
        enemyLanes = enemyLanes,
        bans = outBans,
        focusLane = s.focusLane?.takeIf { it in 1..5 },
    )
}
