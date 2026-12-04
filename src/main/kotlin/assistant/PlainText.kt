package com.ekenahmetfaruk.assistant

/**
 * Uygulama asistan cevaplarını düz metin olarak gösterir.
 * Modele Markdown kullanmaması söyleniyor ama yine de kullanırsa, basit işaretleri burada temizliyoruz:
 *
 * - **kalın**, __kalın__, *eğik*  -> işaretsiz metin
 * - `kod`                          -> kod
 * - ### Başlık                     -> Başlık
 * - "- madde" / "* madde"          -> "• madde"
 * - [metin](https://...)           -> metin (https://...)
 *
 * #etiket gibi kelimelere dokunulmaz (# sonrası boşluk yoksa başlık sayılmaz).
 */
fun toPlainText(text: String): String {
    var result = text.replace("\r\n", "\n")

    // Kod blokları: ``` çizgilerini kaldır, içeriği bırak
    result = result.replace(Regex("^```[^\\n]*\\n?", RegexOption.MULTILINE), "")
    // Satır içi kod
    result = result.replace(Regex("`([^`\\n]+)`"), "$1")
    // Kalın
    result = result.replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
    result = result.replace(Regex("__(.+?)__"), "$1")
    // Eğik: *metin* (yıldızın iki yanında boşluk yoksa; "2 * 3" gibi ifadelere dokunmaz)
    result = result.replace(Regex("(?<![*\\w])\\*(?![\\s*])([^*\\n]+?)(?<!\\s)\\*(?![*\\w])"), "$1")
    // Başlıklar: satır başında "# " ... "###### "
    result = result.replace(Regex("^#{1,6}\\s+", RegexOption.MULTILINE), "")
    // Madde işaretleri
    result = result.replace(Regex("^(\\s*)[-*+]\\s+", RegexOption.MULTILINE), "$1• ")
    // Linkler
    result = result.replace(Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)"), "$1 ($2)")
    // Üç ve daha fazla boş satırı ikiye indir
    result = result.replace(Regex("\\n{3,}"), "\n\n")

    return result.trim()
}
