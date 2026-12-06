package com.cosmeticmanager.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The Room database (L07 `@Database`). Holds the products table plus the sync outbox.
 *
 * `version = 2`: version 1 was the local-only milestone. Version 2 adds the server-sync columns
 * (`serverId`, `serverUpdatedAt`) and the `outbox` table. We provide a real [MIGRATION_1_2] so an
 * existing install keeps its data — we deliberately never call `fallbackToDestructiveMigration()`,
 * which would wipe the user's products (L07 warning).
 *
 * There is no local seed anymore: products come from the server on first sync. (An offline first
 * launch simply shows an empty list until the server is reachable.)
 */
@Database(
    entities = [ProductEntity::class, OutboxEntity::class],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class CosmeticDatabase : RoomDatabase() {

    abstract fun productDao(): ProductDao
    abstract fun outboxDao(): OutboxDao

    companion object {
        private const val DATABASE_NAME = "cosmetic.db"

        /**
         * Migration from the local-only schema (v1) to the server-sync schema (v2):
         * adds the new product columns and creates the outbox table. Additive only — no data lost.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN serverId INTEGER")
                db.execSQL("ALTER TABLE products ADD COLUMN serverUpdatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS outbox (
                        seq INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        type TEXT NOT NULL,
                        localProductId INTEGER NOT NULL,
                        serverId INTEGER,
                        idempotencyKey TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        fun build(context: Context): CosmeticDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                CosmeticDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
