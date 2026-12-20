package app.akaread.core.database

import android.content.Context
import androidx.room.Room
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory

object AkaReadDatabaseFactory {
    fun create(context: Context): AkaReadDatabase {
        val appContext = context.applicationContext
        DatabaseFileMigrator.migrateIfNeeded(appContext)
        return Room
            .databaseBuilder(appContext, AkaReadDatabase::class.java, AkaReadMigrations.DATABASE_NAME)
            .openHelperFactory(RequerySQLiteOpenHelperFactory())
            .addMigrations(*AkaReadMigrations.ALL)
            .addCallback(AkaReadDatabaseCallback())
            .build()
    }
}
