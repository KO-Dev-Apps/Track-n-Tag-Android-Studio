package com.geotagcamera.geotagginglocationonphoto.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PhotoEntity::class,
        GeoCacheEntity::class,
        ProjectEntity::class,
        TrackSessionEntity::class,
        TrackPointEntity::class,
        TagEntity::class
    ],
    version = 7,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun photoDao(): PhotoDao
    abstract fun geoCacheDao(): GeoCacheDao
    abstract fun projectDao(): ProjectDao
    abstract fun trackDao(): TrackDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        /** 1.3 -> 1.4: projects, plus project/note/place columns on photos. Existing photos keep everything. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `projects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, `archived` INTEGER NOT NULL)"
                )
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `projectId` INTEGER")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `note` TEXT")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `placeName` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_projectId` ON `photos` (`projectId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `track_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `description` TEXT NOT NULL, `startTimeEpochMs` INTEGER NOT NULL, " +
                        "`endTimeEpochMs` INTEGER, `totalDistanceMeters` REAL NOT NULL, `movingDurationMs` INTEGER NOT NULL, " +
                        "`totalDurationMs` INTEGER NOT NULL, `maxSpeedMps` REAL NOT NULL, `avgSpeedMps` REAL NOT NULL, " +
                        "`avgMovingSpeedMps` REAL NOT NULL, `altitudeUpMeters` REAL NOT NULL, `altitudeDownMeters` REAL NOT NULL, " +
                        "`minLat` REAL, `minLon` REAL, `maxLat` REAL, `maxLon` REAL, `pointCount` INTEGER NOT NULL, " +
                        "`tagCount` INTEGER NOT NULL, `trackType` INTEGER NOT NULL, `isRecording` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `track_points` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                        "`altitudeMeters` REAL, `accuracyMeters` REAL, `speedMps` REAL, `bearingDegrees` REAL, " +
                        "`timestampEpochMs` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_points_sessionId` ON `track_points` (`sessionId`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tags` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER, `photoPath` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                        "`altitudeMeters` REAL, `accuracyMeters` REAL, `timestampEpochMs` INTEGER NOT NULL, `note` TEXT)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tags_sessionId` ON `tags` (`sessionId`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tags` ADD COLUMN `namaTiang` TEXT")
                db.execSQL("ALTER TABLE `tags` ADD COLUMN `jenisTiang` TEXT")
                db.execSQL("ALTER TABLE `tags` ADD COLUMN `segmenTiang` TEXT")
                db.execSQL("ALTER TABLE `tags` ADD COLUMN `keterangan` TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `track_sessions` ADD COLUMN `isImported` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("PRAGMA foreign_keys=ON")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tags` ADD COLUMN `markerColor` TEXT")
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "geotagcamera.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7).build().also { instance = it }
            }
    }
}
