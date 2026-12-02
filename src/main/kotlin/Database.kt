package com.ekenahmetfaruk

import io.ktor.server.application.Application
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database

fun Application.configureDatabase() {
    val config = environment.config
    val url = config.property("database.url").getString()
    val user = config.property("database.user").getString()
    val password = config.property("database.password").getString()

    // Şemayı Flyway yönetir: src/main/resources/db/migration/V<sürüm>__<açıklama>.sql
    // Bir kez çalışmış migration dosyası değiştirilmez, değişiklik için yeni sürüm eklenir.
    Flyway.configure()
        .dataSource(url, user, password)
        // Flyway'den önce SchemaUtils ile oluşturulmuş veritabanında V1 zaten var, onu atla
        .baselineOnMigrate(true)
        .baselineVersion("1")
        .load()
        .migrate()

    Database.connect(
        url = url,
        driver = "org.postgresql.Driver",
        user = user,
        password = password
    )
}
