package com.ekenahmetfaruk.tasks

import com.ekenahmetfaruk.auth.Users
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update

/** Tablo yapısı Flyway migration'larında (db/migration) tanımlı, burası sadece Kotlin karşılığı. */
object Tasks : Table("tasks") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id)
    val title = varchar("title", MAX_TITLE_LENGTH)
    val done = bool("done").default(false)

    override val primaryKey = PrimaryKey(id)
}

/**
 * Görevlerle ilgili tüm veritabanı işleri burada.
 * Her fonksiyon userId alır: kullanıcı sadece kendi görevlerini görebilir ve değiştirebilir.
 * HTTP route'ları ve (ileride) yapay zeka asistanının araçları bu sınıfı kullanır.
 */
class TaskRepository {

    fun findAll(userId: Int): List<Task> = transaction {
        Tasks.selectAll()
            .where { Tasks.userId eq userId }
            .orderBy(Tasks.id)
            .map { it.toTask() }
    }

    fun create(userId: Int, title: String): Task = transaction {
        val newId = Tasks.insert {
            it[Tasks.userId] = userId
            it[Tasks.title] = title
        } get Tasks.id
        Task(newId, title, false)
    }

    /** Görev yoksa veya başka kullanıcıya aitse null döner. */
    fun update(userId: Int, taskId: Int, title: String?, done: Boolean?): Task? = transaction {
        val count = Tasks.update({ (Tasks.id eq taskId) and (Tasks.userId eq userId) }) {
            title?.let { newTitle -> it[Tasks.title] = newTitle }
            done?.let { newDone -> it[Tasks.done] = newDone }
        }

        if (count == 0) {
            null
        } else {
            Tasks.selectAll()
                .where { Tasks.id eq taskId }
                .map { it.toTask() }
                .single()
        }
    }

    /** Silindiyse true, görev yoksa veya başka kullanıcıya aitse false döner. */
    fun delete(userId: Int, taskId: Int): Boolean = transaction {
        Tasks.deleteWhere { (Tasks.id eq taskId) and (Tasks.userId eq userId) } > 0
    }
}

private fun ResultRow.toTask() = Task(this[Tasks.id], this[Tasks.title], this[Tasks.done])
