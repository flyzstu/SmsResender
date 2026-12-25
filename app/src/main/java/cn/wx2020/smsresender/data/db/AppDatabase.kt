package cn.wx2020.smsresender.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MessageEntity::class, RuleEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun ruleDao(): RuleDao

    companion object {
        /** v2 → v3：新增系统短信 _id（补扫去重首选键），保留全部历史记录 */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN systemSmsId INTEGER")
            }
        }

        /** v3 → v4：新增正文指纹，覆盖广播 PDU 时间 vs 收件箱 date 的偏差 */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN fingerprint TEXT")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "sms_resender.db")
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                // 刻意不 fallbackToDestructiveMigration：历史转发记录是补扫去重的依据，不能丢
                .build()
    }
}
