package com.ekenahmetfaruk.assistant

import com.google.genai.Client
import com.google.genai.errors.ApiException
import com.google.genai.errors.GenAiIOException
import com.google.genai.types.AutomaticFunctionCallingConfig
import com.google.genai.types.Content
import com.google.genai.types.FunctionDeclaration
import com.google.genai.types.FunctionResponse
import com.google.genai.types.GenerateContentConfig
import com.google.genai.types.GenerateContentResponse
import com.google.genai.types.HttpOptions
import com.google.genai.types.HttpRetryOptions
import com.google.genai.types.Part
import com.google.genai.types.ThinkingConfig
import com.google.genai.types.Tool
import org.slf4j.LoggerFactory

/**
 * Gemini API ile çalışan asistan (Google Gen AI Java SDK).
 *
 * Döngü:
 * 1. Geçmiş + yeni mesaj + araç tanımları modele gönderilir.
 * 2. Model araç çağırmak isterse araçlar çalıştırılır, sonuçlar modele geri gönderilir.
 * 3. Model metin cevabı verene kadar tekrarlanır (en fazla [MAX_STEPS] tur).
 *
 * Modelin her cevabı history'ye olduğu gibi eklenir; içindeki "thought signature"lar
 * böylece korunur (Gemini, araç çağrılı turlarda bunları geri ister).
 */
class GeminiAssistantModel(apiKey: String, private val model: String) : AssistantModel {

    private val log = LoggerFactory.getLogger(GeminiAssistantModel::class.java)

    private val client = Client.builder()
        .apiKey(apiKey)
        .httpOptions(
            HttpOptions.builder()
                .timeout(TIMEOUT_MS)
                // Ücretsiz katmanda dakikalık kota (429) ve anlık yoğunluk (503) sık olur:
                // birkaç saniye arayla tekrar dene
                .retryOptions(
                    HttpRetryOptions.builder()
                        .attempts(3)
                        .initialDelay(2.0)
                        .maxDelay(10.0)
                        .httpStatusCodes(listOf(429, 503))
                )
                .build()
        )
        .build()

    private val tool = Tool.builder()
        .functionDeclarations(
            AssistantToolbox.specs.map { spec ->
                FunctionDeclaration.builder()
                    .name(spec.name)
                    .description(spec.description)
                    .parametersJsonSchema(spec.parameters)
                    .build()
            }
        )
        .build()

    override fun reply(
        systemPrompt: String,
        history: List<ChatTurn>,
        userMessage: String,
        toolbox: AssistantToolbox,
    ): String {
        val config = GenerateContentConfig.builder()
            .systemInstruction(Content.fromParts(Part.fromText(systemPrompt)))
            .tools(tool)
            // Araçları kendimiz çalıştırıyoruz (yukarıdaki döngü)
            .automaticFunctionCalling(AutomaticFunctionCallingConfig.builder().disable(true))
            // Görev işleri için derin düşünmeye gerek yok, cevap hızlı gelsin
            .thinkingConfig(ThinkingConfig.builder().thinkingLevel("LOW"))
            .build()

        val contents = history.map { it.toContent() }.toMutableList()
        contents += ChatTurn(MessageRole.USER, userMessage).toContent()

        repeat(MAX_STEPS) {
            val response = generate(contents, config)
            val calls = response.functionCalls()

            if (calls.isNullOrEmpty()) {
                return response.text()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw AssistantUnavailableException("Asistan bir cevap üretemedi, tekrar dener misin?")
            }

            val modelContent = response.candidates().orElse(null)?.firstOrNull()?.content()?.orElse(null)
                ?: throw AssistantUnavailableException("Asistan bir cevap üretemedi, tekrar dener misin?")
            contents += modelContent

            val results = calls.map { call ->
                val name = call.name().orElse("")
                val result = toolbox.execute(name, call.args().orElse(emptyMap()))
                val functionResponse = FunctionResponse.builder().name(name).response(result)
                call.id().ifPresent { functionResponse.id(it) }
                Part.builder().functionResponse(functionResponse.build()).build()
            }
            contents += Content.builder().role("user").parts(results).build()
        }

        log.warn("Asistan {} turda bitiremedi", MAX_STEPS)
        throw AssistantUnavailableException("İstek çok karmaşık oldu, daha kısa adımlarla dener misin?")
    }

    private fun generate(contents: List<Content>, config: GenerateContentConfig): GenerateContentResponse = try {
        val start = System.currentTimeMillis()
        client.models.generateContent(model, contents, config).also { response ->
            val usage = response.usageMetadata().orElse(null)
            log.info(
                "Gemini çağrısı: {} ms, girdi={} düşünme={} çıktı={} token, araç çağrısı={}",
                System.currentTimeMillis() - start,
                usage?.promptTokenCount()?.orElse(null),
                usage?.thoughtsTokenCount()?.orElse(null),
                usage?.candidatesTokenCount()?.orElse(null),
                response.functionCalls()?.map { it.name().orElse("?") } ?: emptyList<String>(),
            )
        }
    } catch (e: ApiException) {
        log.error("Gemini hatası: {} {} {}", e.code(), e.status(), e.message())
        val message = when (e.code()) {
            429 -> "Asistan şu an çok yoğun, biraz sonra tekrar dener misin?"
            400, 401, 403, 404 -> "Asistan yapılandırmasında bir sorun var"
            else -> "Asistana şu an ulaşılamıyor"
        }
        throw AssistantUnavailableException(message, e)
    } catch (e: GenAiIOException) {
        log.error("Gemini'ye bağlanılamadı ({} adım geçmişle)", contents.size, e)
        throw AssistantUnavailableException("Asistana şu an ulaşılamıyor", e)
    }

    private fun ChatTurn.toContent(): Content = Content.builder()
        .role(if (role == MessageRole.USER) "user" else "model")
        .parts(Part.fromText(text))
        .build()

    private companion object {
        const val MAX_STEPS = 8
        const val TIMEOUT_MS = 60_000
    }
}
