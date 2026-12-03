package com.ekenahmetfaruk.categories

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

/** Tablo yapısı V3 migration'ında tanımlı. */
object Categories : Table("categories") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id)
    val name = varchar("name", MAX_CATEGORY_NAME_LENGTH)
    val color = varchar("color", 7)

    override val primaryKey = PrimaryKey(id)
}

/** Her fonksiyon userId alır: kullanıcı sadece kendi kategorilerine erişebilir. */
class CategoryRepository {

    fun findAll(userId: Int): List<Category> = transaction {
        Categories.selectAll()
            .where { Categories.userId eq userId }
            .orderBy(Categories.id)
            .map { it.toCategory() }
    }

    fun exists(userId: Int, categoryId: Int): Boolean = transaction {
        Categories.selectAll()
            .where { (Categories.id eq categoryId) and (Categories.userId eq userId) }
            .any()
    }

    /** Aynı isimde (büyük/küçük harf farkı gözetmeden) başka bir kategori var mı? */
    fun nameTaken(userId: Int, name: String, exceptId: Int? = null): Boolean =
        findAll(userId).any { it.id != exceptId && it.name.equals(name, ignoreCase = true) }

    fun create(userId: Int, input: CategoryInput): Category = transaction {
        val newId = Categories.insert {
            it[Categories.userId] = userId
            it[name] = input.name
            it[color] = input.color
        } get Categories.id
        Category(newId, input.name, input.color)
    }

    /** Kategori yoksa veya başka kullanıcıya aitse null döner. */
    fun update(userId: Int, categoryId: Int, input: CategoryInput): Category? = transaction {
        val count = Categories.update({ (Categories.id eq categoryId) and (Categories.userId eq userId) }) {
            it[name] = input.name
            it[color] = input.color
        }
        if (count == 0) null else Category(categoryId, input.name, input.color)
    }

    /** Kategorideki görevler silinmez, kategorisiz kalır (ON DELETE SET NULL). */
    fun delete(userId: Int, categoryId: Int): Boolean = transaction {
        Categories.deleteWhere { (Categories.id eq categoryId) and (Categories.userId eq userId) } > 0
    }
}

private fun ResultRow.toCategory() = Category(
    id = this[Categories.id],
    name = this[Categories.name],
    color = this[Categories.color],
)
