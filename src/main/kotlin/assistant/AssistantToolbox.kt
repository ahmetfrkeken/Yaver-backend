package com.ekenahmetfaruk.assistant

import com.ekenahmetfaruk.ValidationException
import com.ekenahmetfaruk.categories.CategoryRepository
import com.ekenahmetfaruk.tasks.Priority
import com.ekenahmetfaruk.tasks.Task
import com.ekenahmetfaruk.tasks.TaskInput
import com.ekenahmetfaruk.tasks.TaskRepository
import com.ekenahmetfaruk.tasks.ValidTaskInput
import com.ekenahmetfaruk.tasks.validate
import com.ekenahmetfaruk.validationError
import org.slf4j.LoggerFactory

/** Modele tanıtılan bir araç: adı, ne işe yaradığı ve parametrelerinin JSON Schema'sı */
data class ToolSpec(val name: String, val description: String, val parameters: Map<String, Any>)

/**
 * Asistanın görevler üzerinde yapabildikleri. Her mesaj için yeni bir tane oluşturulur.
 *
 * Model bir aracı çağırdığında [execute] çalışır ve sonucu modele geri gider.
 * Hatalar (ör. boş başlık) exception olarak değil {"error": "..."} olarak döner;
 * böylece model hatayı görüp düzeltebilir veya kullanıcıya açıklayabilir.
 *
 * Silme yapılmaz: model sadece önerir, öneri [deleteProposal] olarak cevaba eklenir
 * ve kullanıcı uygulamadaki onay kartından onaylarsa silinir.
 */
class AssistantToolbox(
    private val userId: Int,
    private val taskRepository: TaskRepository,
    private val categoryRepository: CategoryRepository,
) {
    private val log = LoggerFactory.getLogger(AssistantToolbox::class.java)

    /** Bu mesajda görev eklendi veya değiştirildi mi? (uygulama listeyi yeniler) */
    var tasksChanged = false
        private set

    private val proposedDeletes = linkedMapOf<Int, ActionTask>()

    /** Bu mesajda yapılan değişikliklerin kısa özeti. Model cevabı tamamlayamazsa kullanıcıya bu gösterilir. */
    private val _changes = mutableListOf<String>()
    val changes: List<String> get() = _changes

    /** Veride bir şey değişti veya onay bekleyen bir öneri var mı? */
    val hasEffects: Boolean get() = tasksChanged || proposedDeletes.isNotEmpty()

    val deleteProposal: MessageAction?
        get() = if (proposedDeletes.isEmpty()) null else MessageAction(
            type = ActionType.DELETE_TASKS,
            status = ActionStatus.PENDING,
            tasks = proposedDeletes.values.toList(),
        )

    fun execute(name: String, args: Map<String, Any?>): Map<String, Any?> {
        log.info("Asistan aracı: {} {}", name, args)
        return try {
            when (name) {
                LIST_TASKS -> listTasks(args)
                LIST_CATEGORIES -> listCategories()
                CREATE_TASK -> createTask(args)
                UPDATE_TASK -> updateTask(args)
                PROPOSE_DELETE_TASKS -> proposeDelete(args)
                else -> error("Bilinmeyen araç: $name")
            }
        } catch (e: ValidationException) {
            error(e.message ?: "Geçersiz istek")
        }
    }

    private fun listTasks(args: Map<String, Any?>): Map<String, Any?> {
        val includeDone = args.bool("include_done") ?: false
        val categories = categoryNames()
        val tasks = taskRepository.findAll(userId)
            .filter { includeDone || !it.done }
            .map { it.toToolMap(categories) }
        return mapOf("tasks" to tasks)
    }

    private fun listCategories(): Map<String, Any?> =
        mapOf("categories" to categoryRepository.findAll(userId).map { mapOf("id" to it.id, "name" to it.name) })

    private fun createTask(args: Map<String, Any?>): Map<String, Any?> {
        val input = TaskInput(
            title = args.string("title") ?: validationError("title zorunlu"),
            note = args.string("note"),
            dueDate = args.string("due_date"),
            priority = args.priority() ?: Priority.NORMAL,
            categoryId = args.int("category_id"),
            tags = args.stringList("tags").orEmpty(),
        ).validateForUser()

        val task = taskRepository.create(userId, input)
        tasksChanged = true
        _changes += "\"${task.title}\" görevi eklendi"
        return mapOf("task" to task.toToolMap(categoryNames()))
    }

    private fun updateTask(args: Map<String, Any?>): Map<String, Any?> {
        val taskId = args.int("task_id") ?: validationError("task_id zorunlu")
        val existing = taskRepository.findById(userId, taskId) ?: return error("Görev bulunamadı: $taskId")
        val clear = args.stringList("clear").orEmpty().map { it.lowercase() }

        val detailKeys = listOf("title", "note", "due_date", "priority", "category_id", "tags")
        val detailsChanged = clear.isNotEmpty() || detailKeys.any { args[it] != null }

        var task: Task = existing
        if (detailsChanged) {
            val input = TaskInput(
                title = args.string("title") ?: existing.title,
                note = if ("note" in clear) null else args.string("note") ?: existing.note,
                dueDate = if ("due_date" in clear) null else args.string("due_date") ?: existing.dueDate,
                priority = args.priority() ?: existing.priority,
                categoryId = if ("category" in clear) null else args.int("category_id") ?: existing.categoryId,
                tags = args.stringList("tags") ?: existing.tags,
            ).validateForUser()
            task = taskRepository.replace(userId, taskId, input) ?: return error("Görev bulunamadı: $taskId")
        }

        args.bool("done")?.let { done ->
            task = taskRepository.update(userId, taskId, title = null, done = done) ?: return error("Görev bulunamadı: $taskId")
        }

        if (task != existing) {
            tasksChanged = true
            _changes += "\"${task.title}\" görevi güncellendi"
        }
        return mapOf("task" to task.toToolMap(categoryNames()))
    }

    private fun proposeDelete(args: Map<String, Any?>): Map<String, Any?> {
        val ids = args.intList("task_ids").orEmpty().distinct()
        if (ids.isEmpty()) validationError("task_ids boş olamaz")

        val found = mutableListOf<ActionTask>()
        val notFound = mutableListOf<Int>()
        for (id in ids) {
            val task = taskRepository.findById(userId, id)
            if (task == null) notFound += id else found += ActionTask(task.id, task.title)
        }
        if (found.isEmpty()) return error("Görevler bulunamadı: $notFound")

        found.forEach { proposedDeletes[it.id] = it }
        _changes += "Silme onayı bekleniyor: " + found.joinToString { "\"${it.title}\"" }
        return mapOf(
            "status" to "awaiting_user_confirmation",
            "tasks" to found.map { mapOf("id" to it.id, "title" to it.title) },
            "not_found" to notFound.takeIf { it.isNotEmpty() },
        ).withoutNulls()
    }

    private fun TaskInput.validateForUser(): ValidTaskInput {
        val valid = validate()
        if (valid.categoryId != null && !categoryRepository.exists(userId, valid.categoryId)) {
            validationError("Kategori bulunamadı: ${valid.categoryId}")
        }
        return valid
    }

    private fun categoryNames(): Map<Int, String> = categoryRepository.findAll(userId).associate { it.id to it.name }

    private fun error(message: String) = mapOf<String, Any?>("error" to message)

    companion object {
        const val LIST_TASKS = "list_tasks"
        const val LIST_CATEGORIES = "list_categories"
        const val CREATE_TASK = "create_task"
        const val UPDATE_TASK = "update_task"
        const val PROPOSE_DELETE_TASKS = "propose_delete_tasks"

        private val priorityValues = Priority.entries.map { it.name }

        private fun obj(properties: Map<String, Any>, required: List<String> = emptyList()) =
            mapOf("type" to "object", "properties" to properties, "required" to required)

        private fun prop(type: String, description: String) = mapOf("type" to type, "description" to description)

        private val taskFields = mapOf(
            "title" to prop("string", "Görev başlığı, en fazla 255 karakter"),
            "note" to prop("string", "Görevle ilgili not, en fazla 1000 karakter"),
            "due_date" to prop("string", "Son tarih, YYYY-AA-GG biçiminde"),
            "priority" to mapOf("type" to "string", "enum" to priorityValues, "description" to "Öncelik"),
            "category_id" to prop("integer", "Kategori id'si (list_categories ile bulunur)"),
            "tags" to mapOf(
                "type" to "array",
                "items" to mapOf("type" to "string"),
                "description" to "Etiketler, # olmadan. En fazla 10 tane.",
            ),
        )

        /** Modele tanıtılan araçlar. Açıklamalar modelin aracı doğru kullanması için önemli. */
        val specs: List<ToolSpec> = listOf(
            ToolSpec(
                name = LIST_TASKS,
                description = "Kullanıcının görevlerini listeler (id, başlık, not, son tarih, öncelik, kategori, etiketler). " +
                    "Bir görev hakkında işlem yapmadan önce id'sini bulmak için kullan.",
                parameters = obj(
                    mapOf("include_done" to prop("boolean", "Tamamlanmış görevler de dahil edilsin mi? Varsayılan false")),
                ),
            ),
            ToolSpec(
                name = LIST_CATEGORIES,
                description = "Kullanıcının kategorilerini (id, isim) listeler.",
                parameters = obj(emptyMap()),
            ),
            ToolSpec(
                name = CREATE_TASK,
                description = "Yeni görev oluşturur. Sadece title zorunlu.",
                parameters = obj(taskFields, required = listOf("title")),
            ),
            ToolSpec(
                name = UPDATE_TASK,
                description = "Var olan bir görevi değiştirir. Sadece gönderilen alanlar değişir. " +
                    "tags gönderilirse etiket listesinin tamamı onunla değişir (eklemek için mevcutları da gönder). " +
                    "Not, son tarih veya kategoriyi kaldırmak için clear kullan. " +
                    "Görevi tamamlandı yapmak için done=true.",
                parameters = obj(
                    mapOf("task_id" to prop("integer", "Değiştirilecek görevin id'si")) +
                        taskFields +
                        mapOf(
                            "done" to prop("boolean", "Tamamlandı mı?"),
                            "clear" to mapOf(
                                "type" to "array",
                                "items" to mapOf("type" to "string", "enum" to listOf("note", "due_date", "category")),
                                "description" to "Boşaltılacak alanlar",
                            ),
                        ),
                    required = listOf("task_id"),
                ),
            ),
            ToolSpec(
                name = PROPOSE_DELETE_TASKS,
                description = "Görevleri silmeyi ÖNERİR, silmez. Kullanıcıya uygulamada onay kartı gösterilir; " +
                    "silme ancak kullanıcı karttan onaylarsa yapılır. Kullanıcı silmek istediğinde bunu kullan.",
                parameters = obj(
                    mapOf(
                        "task_ids" to mapOf(
                            "type" to "array",
                            "items" to mapOf("type" to "integer"),
                            "description" to "Silinmesi önerilen görevlerin id'leri",
                        ),
                    ),
                    required = listOf("task_ids"),
                ),
            ),
        )
    }
}

/** Modelin göreceği görev biçimi (null alanlar gönderilmez) */
private fun Task.toToolMap(categoryNames: Map<Int, String>): Map<String, Any?> = mapOf(
    "id" to id,
    "title" to title,
    "done" to done,
    "note" to note,
    "due_date" to dueDate,
    "priority" to priority.name,
    "category" to categoryId?.let { mapOf("id" to it, "name" to categoryNames[it]) },
    "tags" to tags.takeIf { it.isNotEmpty() },
).withoutNulls()

private fun Map<String, Any?>.withoutNulls(): Map<String, Any?> = filterValues { it != null }

// Model argümanları JSON'dan gelir: sayılar Double/Long, listeler List olabilir.

private fun Map<String, Any?>.string(key: String): String? = this[key]?.toString()

private fun Map<String, Any?>.int(key: String): Int? = when (val value = this[key]) {
    null -> null
    is Number -> value.toInt()
    is String -> value.trim().toIntOrNull() ?: validationError("$key bir sayı olmalı")
    else -> validationError("$key bir sayı olmalı")
}

private fun Map<String, Any?>.bool(key: String): Boolean? = when (val value = this[key]) {
    null -> null
    is Boolean -> value
    is String -> value.toBooleanStrictOrNull() ?: validationError("$key true veya false olmalı")
    else -> validationError("$key true veya false olmalı")
}

private fun Map<String, Any?>.stringList(key: String): List<String>? = when (val value = this[key]) {
    null -> null
    is List<*> -> value.filterNotNull().map { it.toString() }
    else -> validationError("$key bir liste olmalı")
}

private fun Map<String, Any?>.intList(key: String): List<Int>? = when (val value = this[key]) {
    null -> null
    is List<*> -> value.filterNotNull().map { item ->
        when (item) {
            is Number -> item.toInt()
            else -> item.toString().trim().toIntOrNull() ?: validationError("$key sayılardan oluşmalı")
        }
    }
    else -> validationError("$key bir liste olmalı")
}

private fun Map<String, Any?>.priority(): Priority? {
    val value = string("priority") ?: return null
    return Priority.entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
        ?: validationError("Öncelik LOW, NORMAL veya HIGH olmalı")
}
