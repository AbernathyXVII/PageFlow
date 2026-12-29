package com.gabriele.notionlocal.data

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.PlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import java.io.File

/**
 * **Sul PC**: `notion_local.db` nella cartella dei dati di PageFlow (come sul
 * telefono, così un backup del telefono è lo stesso file), con l'SQLite
 * messo dentro l'app: su Windows non ce n'è uno di sistema da usare. Dalla
 * versione 70 in poi con le sue migrazioni (vedi `MIGRATION_70_71_SQL`).
 */
actual fun buildAppDatabase(context: PlatformContext): AppDatabase =
    Room.databaseBuilder<AppDatabase>(name = File((context as DesktopContext).dataDir, "notion_local.db").absolutePath)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addMigrations(PcMigrations.MIGRATION_70_71, PcMigrations.MIGRATION_71_72, PcMigrations.MIGRATION_72_73, PcMigrations.MIGRATION_73_74, PcMigrations.MIGRATION_74_75)
        .build()

/** Le migrazioni del PC, dalla 70 (la prima che ha avuto): con l'SQLite di Room, come vuole il PC. */
internal object PcMigrations {
    val MIGRATION_70_71 = object : Migration(70, 71) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(MIGRATION_70_71_SQL)
        }
    }
    val MIGRATION_71_72 = object : Migration(71, 72) {
        override fun migrate(connection: SQLiteConnection) {
            MIGRATION_71_72_SQL.forEach { connection.execSQL(it) }
        }
    }
    val MIGRATION_72_73 = object : Migration(72, 73) {
        override fun migrate(connection: SQLiteConnection) {
            MIGRATION_72_73_SQL.forEach { connection.execSQL(it) }
        }
    }
    val MIGRATION_73_74 = object : Migration(73, 74) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(MIGRATION_73_74_SQL)
        }
    }
    val MIGRATION_74_75 = object : Migration(74, 75) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(MIGRATION_74_75_SQL)
        }
    }
}
