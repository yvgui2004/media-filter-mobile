package com.yvgui.mediafilter.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaAssetEntity::class,
        TagEntity::class,
        AssetTagEntity::class,
        TagJobEntity::class,
        SmartAlbumEntity::class,
        ManualAlbumEntity::class,
        ManualAlbumAssetEntity::class,
        AssetHashEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun mediaAssetDao(): MediaAssetDao

    abstract fun taggingDao(): TaggingDao

    abstract fun searchDao(): SearchDao

    abstract fun smartAlbumDao(): SmartAlbumDao

    abstract fun manualAlbumDao(): ManualAlbumDao

    abstract fun assetHashDao(): AssetHashDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `smart_album` (
                      `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      `name` TEXT NOT NULL,
                      `query_json` TEXT NOT NULL,
                      `created_at_ms` INTEGER NOT NULL,
                      `updated_at_ms` INTEGER NOT NULL,
                      `pinned` INTEGER NOT NULL,
                      `sort_order` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `manual_album` (
                      `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      `name` TEXT NOT NULL,
                      `created_at_ms` INTEGER NOT NULL,
                      `updated_at_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `manual_album_asset` (
                      `album_id` INTEGER NOT NULL,
                      `asset_id` INTEGER NOT NULL,
                      `added_at_ms` INTEGER NOT NULL,
                      PRIMARY KEY(`album_id`, `asset_id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_manual_album_asset_album_id` " +
                        "ON `manual_album_asset` (`album_id`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_manual_album_asset_asset_id` " +
                        "ON `manual_album_asset` (`asset_id`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `asset_hash` (
                      `asset_id` INTEGER NOT NULL,
                      `state` INTEGER NOT NULL,
                      `hash` INTEGER,
                      `aspect_milli` INTEGER,
                      `attempts` INTEGER NOT NULL,
                      `last_error` TEXT,
                      `updated_at_ms` INTEGER NOT NULL,
                      PRIMARY KEY(`asset_id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_asset_hash_state` ON `asset_hash` (`state`)",
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `media_asset` ADD COLUMN `date_added_ms` INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "media_filter.db",
            )
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}
