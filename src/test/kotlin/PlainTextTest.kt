package com.ekenahmetfaruk

import com.ekenahmetfaruk.assistant.toPlainText
import kotlin.test.Test
import kotlin.test.assertEquals

class PlainTextTest {

    @Test
    fun `markdown isaretleri temizlenir`() {
        assertEquals(
            "Yarın için \"Sunum\" görevini yüksek öncelikli ve #toplantı etiketiyle ekledim.",
            toPlainText("Yarın için \"Sunum\" görevini **yüksek öncelikli** ve `#toplantı` etiketiyle ekledim."),
        )
        assertEquals("Bu çok önemli", toPlainText("Bu *çok* önemli"))
        assertEquals("Bugün\n• Fatura öde\n• Spor", toPlainText("### Bugün\n- Fatura öde\n* Spor"))
        assertEquals("Belge (https://ornek.com)", toPlainText("[Belge](https://ornek.com)"))
        assertEquals("kod", toPlainText("```kotlin\nkod\n```"))
    }

    @Test
    fun `etiketlere ve normal metne dokunulmaz`() {
        val text = "#acil ve #iş etiketli 2 * 3 = 6 görev\n• Hazır madde"
        assertEquals(text, toPlainText(text))
        assertEquals("Şunları yaptım:\n• \"X\" görevi eklendi", toPlainText("Şunları yaptım:\n• \"X\" görevi eklendi"))
    }
}
