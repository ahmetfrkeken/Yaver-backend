package com.ekenahmetfaruk.tasks

import com.ekenahmetfaruk.auth.Users
import com.ekenahmetfaruk.categories.Categories
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.OffsetDateTime

/** Tablo yapısı Flyway migration'larında (db/migration) tanımlı, burası sadece Kotlin karşılığı. */
object Tasks : Table("tasks") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id)
    val title = varchar("title", MAX_TITLE_LENGTH)
    val done = bool("done").default(false)
    val note = varchar("note", MAX_NOTE_LENGTH).nullable()
    val dueDate = date("due_date").nullable()
    val priority = enumerationByName("priority", 10, Priority::class).default(Priority.NORMAL)
    val categoryId = integer("category_id").references(Categories.id).nullable()
    val createdAt = timestampWithTimeZone("created_at")
    val updatedAt = timestampWithTimeZone("updated_at")

    override val primaryKey = PrimaryKey(id)
}

/**
 * Görevlerle ilgili tüm veritabanı işleri burada.
 * Her fonksiyon userId alır: kullanıcı sadece kendi görevlerini görebilir ve değiştirebilir.
 * HTTP route'ları ve (ileride) yapay zeka asistanının araçları bu sınıfı kullanır.
 */
class TaskRepository(private val tagRepository: TagRepository) {

    fun findAll(userId: Int): List<Task> = transaction {
        val rows = Tasks.selectAll()
            .where { Tasks.userId eq userId }
            .orderBy(Tasks.id)
            .toList()
        val tags = tagRepository.tagsOf(rows.map { it[Tasks.id] })
        rows.map { it.toTask(tags[it[Tasks.id]].orEmpty()) }
    }

    fun findById(userId: Int, taskId: Int): Task? = transaction {
        val row = Tasks.selectAll()
            .where { (Tasks.id eq taskId) and (Tasks.userId eq userId) }
            .singleOrNull() ?: return@transaction null
        row.toTask(tagRepository.tagsOf(listOf(taskId))[taskId].orEmpty())
    }

    fun create(userId: Int, input: ValidTaskInput): Task = transaction {
        val now = OffsetDateTime.now()
        val newId = Tasks.insert {
            it[Tasks.userId] = userId
            it.fill(input)
            it[createdAt] = now
            it[updatedAt] = now
        } get Tasks.id

        tagRepository.replaceTaskTags(userId, newId, input.tags)
        findById(userId, newId)!!
    }

    /** Formdan gelen tüm alanları yazar (PUT). Görev yoksa veya başka kullanıcıya aitse null döner. */
    fun replace(userId: Int, taskId: Int, input: ValidTaskInput): Task? = transaction {
        val count = Tasks.update({ (Tasks.id eq taskId) and (Tasks.userId eq userId) }) {
            it.fill(input)
            it[updatedAt] = OffsetDateTime.now()
        }
        if (count == 0) return@transaction null

        tagRepository.replaceTaskTags(userId, taskId, input.tags)
        tagRepository.deleteUnused(userId)
        findById(userId, taskId)
    }

    /** Sadece gönderilen alanları değiştirir (PATCH). Görev yoksa veya başka kullanıcıya aitse null döner. */
    fun update(userId: Int, taskId: Int, title: String?, done: Boolean?): Task? = transaction {
        val count = Tasks.update({ (Tasks.id eq taskId) and (Tasks.userId eq userId) }) {
            title?.let { newTitle -> it[Tasks.title] = newTitle }
            done?.let { newDone -> it[Tasks.done] = newDone }
            it[updatedAt] = OffsetDateTime.now()
        }
        if (count == 0) null else findById(userId, taskId)
    }

    /** Silindiyse true, görev yoksa veya başka kullanıcıya aitse false döner. */
    fun delete(userId: Int, taskId: Int): Boolean = transaction {
        val deleted = Tasks.deleteWhere { (Tasks.id eq taskId) and (Tasks.userId eq userId) } > 0
        if (deleted) tagRepository.deleteUnused(userId)
        deleted
    }
}

/** insert ve update için ortak alanlar */
private fun UpdateBuilder<*>.fill(input: ValidTaskInput) {
    this[Tasks.title] = input.title
    this[Tasks.note] = input.note
    this[Tasks.dueDate] = input.dueDate
    this[Tasks.priority] = input.priority
    this[Tasks.categoryId] = input.categoryId
}

private fun ResultRow.toTask(tags: List<String>) = Task(
    id = this[Tasks.id],
    title = this[Tasks.title],
    done = this[Tasks.done],
    note = this[Tasks.note],
    dueDate = this[Tasks.dueDate]?.toString(),
    priority = this[Tasks.priority],
    categoryId = this[Tasks.categoryId],
    tags = tags,
    createdAt = this[Tasks.createdAt].toInstant().toString(),
    updatedAt = this[Tasks.updatedAt].toInstant().toString(),
)
