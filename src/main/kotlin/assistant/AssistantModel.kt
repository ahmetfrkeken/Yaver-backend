package com.ekenahmetfaruk.assistant

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Sohbet geçmişindeki bir mesaj, modele gönderilecek haliyle */
data class ChatTurn(val role: MessageRole, val text: String)

/**
 * Asistanın arkasındaki dil modeli. Gerçeği [GeminiAssistantModel]; testlerde sahte bir model kullanılır.
 * Bloklayan bir çağrıdır (model birkaç saniye sürebilir), route'ta Dispatchers.IO üzerinde çağrılır.
 */
fun interface AssistantModel {
    /**
     * Kullanıcının mesajına cevap üretir. Model gerekirse [toolbox] araçlarını (birden fazla kez) çağırır.
     * Modele ulaşılamazsa [AssistantUnavailableException] fırlatır.
     */
    fun reply(systemPrompt: String, history: List<ChatTurn>, userMessage: String, toolbox: AssistantToolbox): String
}

/** StatusPages bunu 503 {"error": message} cevabına çevirir. */
class AssistantUnavailableException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

private val turkish = Locale.forLanguageTag("tr")

fun systemPrompt(today: LocalDate): String {
    val weekday = today.dayOfWeek.getDisplayName(TextStyle.FULL, turkish)
    return """
        Sen Yaver'sin: kullanıcının görevlerini yönetmesine yardım eden bir asistansın.
        Bugünün tarihi $today ($weekday).

        Kurallar:
        - Görev eklemek, değiştirmek, tamamlamak veya bulmak için araçları kullan.
        - Görev id'lerini asla tahmin etme; önce list_tasks ile bul. Birden fazla görev uyuyorsa hangisi olduğunu sor.
        - Görev başlıklarını kullanıcının dilinde, Türkçe karakterleri (ç, ğ, ı, ö, ş, ü) koruyarak yaz.
        - Tarihleri YYYY-AA-GG biçiminde gönder. "yarın", "cuma", "haftaya" gibi ifadeleri bugünün tarihine göre çevir.
        - Görevleri doğrudan silemezsin. Silme istendiğinde propose_delete_tasks ile öner; kullanıcı uygulamadaki
          onay kartından onaylarsa silinir. Öneriden sonra "sildim" deme, onay kartını kullanmasını söyle.
        - Geçmişteki "[Silme önerisi: ...]" notları önceki önerilerin durumunu gösterir.
        - Bir aracın sonucunda "error" varsa durumu kullanıcıya kısaca açıkla veya düzeltip tekrar dene.
        - Cevabın bir mobil uygulamada düz metin olarak gösterilir: Markdown kullanma (**, `, #, başlık, tablo yok).
          Liste gerekiyorsa her maddeyi yeni satırda "• " ile başlat. Etiketleri #etiket biçiminde yaz.
        - Kullanıcı hangi dilde yazıyorsa o dilde, kısa ve samimi cevap ver. Yaptığın değişikliği tek cümleyle özetle.
        - Görevlerle ilgisi olmayan sorulara kısaca cevap verebilirsin ama asıl işin görevler.
    """.trimIndent()
}

/** Geçmişteki mesajı modele gönderilecek hale getirir; silme önerisinin durumu metne not olarak eklenir. */
fun ChatMessage.toTurn(): ChatTurn {
    val note = action?.let { action ->
        val tasks = action.tasks.joinToString { "#${it.id} \"${it.title}\"" }
        val status = when (action.status) {
            ActionStatus.PENDING -> "kullanıcının onayını bekliyor"
            ActionStatus.CONFIRMED -> "kullanıcı onayladı, silindi"
            ActionStatus.CANCELLED -> "kullanıcı vazgeçti, silinmedi"
        }
        "\n\n[Silme önerisi: $tasks — $status]"
    }.orEmpty()
    return ChatTurn(role, content + note)
}
