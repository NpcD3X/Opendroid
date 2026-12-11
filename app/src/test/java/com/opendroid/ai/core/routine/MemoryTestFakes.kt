package com.opendroid.ai.core.routine

import com.opendroid.ai.core.security.SensitiveMemoryStore
import com.opendroid.ai.data.db.dao.*
import com.opendroid.ai.data.db.entities.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

// In-memory stand-ins shared by the memory-graph tests.

class FakeMacroDao : MacroDao {
    private val macros = mutableMapOf<String, MacroEntity>()

    override suspend fun insertMacro(macro: MacroEntity) {
        macros[macro.id] = macro
    }

    override suspend fun getAllMacros(): List<MacroEntity> = macros.values.toList()

    override fun getAllMacrosFlow(): Flow<List<MacroEntity>> =
        MutableStateFlow(macros.values.toList())

    override suspend fun getMacroByName(name: String): MacroEntity? =
        macros.values.firstOrNull { it.name == name }

    override suspend fun getMacroById(id: String): MacroEntity? = macros[id]

    override suspend fun deleteMacro(id: String) {
        macros.remove(id)
    }

    override suspend fun clearAllMacros() {
        macros.clear()
    }
}


class FakeMemoryDao : MemoryDao {
    private val memories = mutableMapOf<String, MemoryEntity>()

    override fun getAllMemoriesFlow(): Flow<List<MemoryEntity>> = MutableStateFlow(memories.values.toList())
    override suspend fun getAllMemories(): List<MemoryEntity> = memories.values.toList()
    override suspend fun getValidMemories(now: Long): List<MemoryEntity> = memories.values.toList()
    override suspend fun getValidMemoriesByType(type: String, now: Long): List<MemoryEntity> = memories.values.filter { it.type == type }
    override suspend fun getMemoryByKey(key: String): MemoryEntity? = memories[key]
    override suspend fun getMemoriesByType(type: String): List<MemoryEntity> = memories.values.filter { it.type == type }
    override suspend fun insertOrUpdateMemory(memory: MemoryEntity) { memories[memory.key] = memory }
    override suspend fun deleteMemory(key: String) { memories.remove(key) }
    override suspend fun clearMemoryByType(type: String) { memories.values.removeAll { it.type == type } }
    override suspend fun deleteExpiredMemories(now: Long) {}
    override suspend fun deleteMemoryEntity(memory: MemoryEntity) { memories.remove(memory.key) }
    override suspend fun getMemoriesByKeyPrefix(prefix: String): List<MemoryEntity> = memories.values.filter { it.key.startsWith(prefix) }
}

class FakeTaskHistoryDao : TaskHistoryDao {
    private val history = mutableListOf<TaskHistoryEntity>()
    override fun getTaskHistoryFlow(): Flow<List<TaskHistoryEntity>> = MutableStateFlow(history.toList())
    override suspend fun getTaskHistoryForPlan(planId: String): List<TaskHistoryEntity> = history.filter { it.planId == planId }
    override suspend fun insertHistory(task: TaskHistoryEntity) { history.add(task) }
    override suspend fun clearAll() { history.clear() }
}

class FakeSensitiveMemoryStore : SensitiveMemoryStore {
    private val data = mutableMapOf<String, String>()
    override fun read(key: String): String? = data[key]
    override fun write(key: String, value: String): Boolean { data[key] = value; return true }
    override fun remove(key: String): Boolean = data.remove(key) != null
    override fun listKeys(): Set<String> = data.keys
    override fun getAllDecrypted(): Map<String, String> = data.toMap()
    override fun clearAll(): Boolean { data.clear(); return true }
}
