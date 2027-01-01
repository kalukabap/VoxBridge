package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [InstalledPackEntity::class, HistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class VoxBridgeDatabase : RoomDatabase() {
    abstract fun installedPackDao(): InstalledPackDao
    abstract fun historyDao(): HistoryDao

    companion object {
        fun build(context: Context): VoxBridgeDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                VoxBridgeDatabase::class.java,
                "voxbridge.db"
            ).build()
    }
}
