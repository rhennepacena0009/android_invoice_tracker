package io.github.rhennepacena0009.invoicetracker.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [InvoiceEntity::class, PaymentEntity::class, PaymentReversalEntity::class], version = 3, exportSchema = true)
abstract class InvoiceDatabase : RoomDatabase() {

    abstract fun invoiceDao(): InvoiceDao

    companion object {
        /** Also referenced by res/xml backup rules, which exclude this file from backup and transfer. */
        const val FILE_NAME = "invoices.db"

        /** Every schema change ships a tested migration; there is no destructive fallback. */
        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

        /**
         * No destructive-migration fallback: if an upgrade ever failed, Room throws rather than
         * deleting the database, so existing invoices are never silently lost.
         */
        fun create(context: Context): InvoiceDatabase =
            Room.databaseBuilder(context.applicationContext, InvoiceDatabase::class.java, FILE_NAME)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}
