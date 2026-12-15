package com.example.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        SitePermissionEntity::class,
        SavedTabEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class KurdBrowserDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun sitePermissionDao(): SitePermissionDao
    abstract fun savedTabDao(): SavedTabDao

    companion object {
        @Volatile
        private var INSTANCE: KurdBrowserDatabase? = null

        fun getInstance(context: Context): KurdBrowserDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KurdBrowserDatabase::class.java,
                    "kurd_browser.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
