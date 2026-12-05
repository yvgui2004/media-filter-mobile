package com.yvgui.mediafilter.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.yvgui.mediafilter.data.cloud.CloudBatchEntity
import com.yvgui.mediafilter.data.cloud.CloudBatchItemEntity
import com.yvgui.mediafilter.data.cloud.CloudDao
import com.yvgui.mediafilter.data.ocr.AssetTextEntity
import com.yvgui.mediafilter.data.ocr.OcrDao
import com.yvgui.mediafilter.data.ocr.OcrKeywordEntity
import com.yvgui.mediafilter.data.process.ProcessDao
import com.yvgui.mediafilter.data.process.ProcessItemEntity
import com.yvgui.mediafilter.data.process.ProcessTaskEntity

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
        ProcessTaskEntity::class,
        ProcessItemEntity::class,
        CloudBatchEntity::class,
        CloudBatchItemEntity::class,
        AssetTextEntity::class,
        OcrKeywordEntity::class,
    ],
    version = 11,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun mediaAssetDao(): MediaAssetDao

    abstract fun taggingDao(): TaggingDao

    abstract fun searchDao(): SearchDao

    abstract fun smartAlbumDao(): SmartAlbumDao

    abstract fun manualAlbumDao(): ManualAlbumDao

    abstract fun assetHashDao(): AssetHashDao

    abstract fun processDao(): ProcessDao

    abstract fun cloudDao(): CloudDao

    abstract fun ocrDao(): OcrDao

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

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `process_task` (
                      `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      `kind` INTEGER NOT NULL,
                      `preset` INTEGER NOT NULL,
                      `engine` TEXT NOT NULL,
                      `state` INTEGER NOT NULL,
                      `pause_reason` INTEGER NOT NULL,
                      `total_items` INTEGER NOT NULL,
                      `done_items` INTEGER NOT NULL,
                      `failed_items` INTEGER NOT NULL,
                      `input_bytes` INTEGER NOT NULL,
                      `output_bytes` INTEGER NOT NULL,
                      `saved_bytes` INTEGER NOT NULL,
                      `current_name` TEXT,
                      `last_error` TEXT,
                      `created_at_ms` INTEGER NOT NULL,
                      `updated_at_ms` INTEGER NOT NULL,
                      `finished_at_ms` INTEGER
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_process_task_state` " +
                        "ON `process_task` (`state`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_process_task_created_at_ms` " +
                        "ON `process_task` (`created_at_ms`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `process_item` (
                      `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      `task_id` INTEGER NOT NULL,
                      `asset_id` INTEGER NOT NULL,
                      `uri` TEXT NOT NULL,
                      `display_name` TEXT NOT NULL,
                      `media_type` INTEGER NOT NULL,
                      `mime` TEXT NOT NULL,
                      `input_bytes` INTEGER NOT NULL,
                      `duration_ms` INTEGER NOT NULL,
                      `width` INTEGER NOT NULL,
                      `height` INTEGER NOT NULL,
                      `state` INTEGER NOT NULL,
                      `output_uri` TEXT,
                      `output_bytes` INTEGER NOT NULL,
                      `error_code` TEXT,
                      `error_message` TEXT,
                      `started_at_ms` INTEGER,
                      `finished_at_ms` INTEGER,
                      FOREIGN KEY(`task_id`) REFERENCES `process_task`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_process_item_task_id` " +
                        "ON `process_item` (`task_id`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_process_item_task_id_state` " +
                        "ON `process_item` (`task_id`, `state`)",
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cloud_batch` (
                      `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      `mode` INTEGER NOT NULL,
                      `status` INTEGER NOT NULL,
                      `created_at_ms` INTEGER NOT NULL,
                      `confirmed_at_ms` INTEGER,
                      `finished_at_ms` INTEGER,
                      `item_count` INTEGER NOT NULL,
                      `uploaded_items` INTEGER NOT NULL,
                      `failed_items` INTEGER NOT NULL,
                      `bytes_sent` INTEGER NOT NULL,
                      `last_error` TEXT
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cloud_batch_status` " +
                        "ON `cloud_batch` (`status`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cloud_batch_item` (
                      `batch_id` INTEGER NOT NULL,
                      `asset_id` INTEGER NOT NULL,
                      `state` INTEGER NOT NULL,
                      `attempts` INTEGER NOT NULL,
                      `last_error` TEXT,
                      `tag_count` INTEGER NOT NULL,
                      `updated_at_ms` INTEGER NOT NULL,
                      PRIMARY KEY(`batch_id`, `asset_id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cloud_batch_item_batch_id` " +
                        "ON `cloud_batch_item` (`batch_id`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cloud_batch_item_batch_id_state` " +
                        "ON `cloud_batch_item` (`batch_id`, `state`)",
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Ordering index for the cloud candidate query (date_added DESC, date_taken DESC, id DESC).
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "`index_media_asset_date_added_ms_date_taken_ms_id` " +
                        "ON `media_asset` (`date_added_ms`, `date_taken_ms`, `id`)",
                )
                // Correlated lookups by asset_id, filtered by item state.
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cloud_batch_item_asset_id_state` " +
                        "ON `cloud_batch_item` (`asset_id`, `state`)",
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cloud_batch` ADD COLUMN `model` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `cloud_batch` ADD COLUMN `prompt_tokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch` ADD COLUMN `completion_tokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch` ADD COLUMN `total_tokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch` ADD COLUMN `duration_ms` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch` ADD COLUMN `input_price_per_m` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch` ADD COLUMN `output_price_per_m` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch_item` ADD COLUMN `prompt_tokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch_item` ADD COLUMN `completion_tokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch_item` ADD COLUMN `total_tokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cloud_batch_item` ADD COLUMN `duration_ms` INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "INSERT OR REPLACE INTO `tag` (`id`, `group_key`, `kind`, `label_zh`, `label_en`) " +
                        "VALUES ('process_failed', 'status', 2, '处理失败', 'Process failed')",
                )
                // Backfill only exhausted assets: a tag_status = 3 row with attempts < 3
                // is still queued for automatic retry and must not carry the special tag.
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `asset_tag`
                      (`asset_id`, `tag_id`, `source`, `confidence`, `created_at_ms`)
                    SELECT a.`id`, 'process_failed', 4, NULL, COALESCE(a.`tagged_at_ms`, 0)
                    FROM `media_asset` a
                    WHERE a.`tag_status` = 3
                      AND a.`deleted_at_ms` IS NULL
                      AND COALESCE(
                        (SELECT j.`attempts` FROM `tag_job` j WHERE j.`asset_id` = a.`id`),
                        3
                      ) >= 3
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `asset_text` (
                      `asset_id` INTEGER NOT NULL,
                      `text` TEXT NOT NULL,
                      `line_count` INTEGER NOT NULL,
                      `char_count` INTEGER NOT NULL,
                      `state` INTEGER NOT NULL,
                      `attempts` INTEGER NOT NULL,
                      `last_error` TEXT,
                      `updated_at_ms` INTEGER NOT NULL,
                      PRIMARY KEY(`asset_id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_asset_text_state` ON `asset_text` (`state`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ocr_keyword` (
                      `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      `keyword` TEXT NOT NULL,
                      `tag_id` TEXT NOT NULL,
                      `created_at_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_ocr_keyword_keyword` " +
                        "ON `ocr_keyword` (`keyword`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ocr_keyword_tag_id` ON `ocr_keyword` (`tag_id`)",
                )
            }
        }

        /** Fresh installs skip every migration, so seed the status tag row here. */
        private val SEED_SYSTEM_TAGS = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "INSERT OR REPLACE INTO `tag` (`id`, `group_key`, `kind`, `label_zh`, `label_en`) " +
                        "VALUES ('process_failed', 'status', 2, '处理失败', 'Process failed')",
                )
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "media_filter.db",
            )
                .addMigrations(
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                )
                .addCallback(SEED_SYSTEM_TAGS)
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}
