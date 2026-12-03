package com.ekenahmetfaruk.tasks

import com.ekenahmetfaruk.auth.Users
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.notInSubQuery
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

/** Tablo yapısı V3 migration'ında tanımlı. */
object Tags : Table("tags") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id)
    val name = varchar("name", MAX_TAG_LENGTH)

    override val primaryKey = PrimaryKey(id)
}

object TaskTags : Table("task_tags") {
    val taskId = integer("task_id").references(Tasks.id)
    val tagId = integer("tag_id").references(Tags.id)

    override val primaryKey = PrimaryKey(taskId, tagId)
}

/**
 * Etiketlerin ayrı bir ekranı yok: görev kaydedilirken isimlerden oluşturulur,
 * hiçbir görevde kullanılmayan etiket silinir. TaskRepository'nin transaction'ı içinde çağrılır.
 */
class TagRepository {

    /** Görev id -> etiket isimleri (eklenme sırasına göre) */
    fun tagsOf(taskIds: List<Int>): Map<Int, List<String>> = transaction {
        if (taskIds.isEmpty()) return@transaction emptyMap()

        (TaskTags innerJoin Tags)
            .select(TaskTags.taskId, Tags.name)
            .where { TaskTags.taskId inList taskIds }
            .orderBy(Tags.id)
            .groupBy({ it[TaskTags.taskId] }, { it[Tags.name] })
    }

    /** Görevin etiketlerini verilen isimlerle değiştirir, olmayan etiketleri oluşturur. */
    fun replaceTaskTags(userId: Int, taskId: Int, names: List<String>) = transaction {
        TaskTags.deleteWhere { TaskTags.taskId eq taskId }
        if (names.isEmpty()) return@transaction

        val existing = Tags.selectAll()
            .where { Tags.userId eq userId }
            .associate { it[Tags.name] to it[Tags.id] }

        val tagIds = names.map { name ->
            // "Acil" ve "acil" aynı etiket sayılır, ilk yazıldığı hali korunur
            existing.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
                ?: (Tags.insert {
                    it[Tags.userId] = userId
                    it[Tags.name] = name
                } get Tags.id)
        }

        TaskTags.batchInsert(tagIds.distinct()) { tagId ->
            this[TaskTags.taskId] = taskId
            this[TaskTags.tagId] = tagId
        }
    }

    /** Kullanıcının hiçbir görevde kullanılmayan etiketlerini siler. */
    fun deleteUnused(userId: Int) = transaction {
        Tags.deleteWhere {
            (Tags.userId eq userId) and (Tags.id notInSubQuery TaskTags.select(TaskTags.tagId))
        }
    }
}
