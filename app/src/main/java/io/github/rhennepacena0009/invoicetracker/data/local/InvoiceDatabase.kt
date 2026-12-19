package io.github.rhennepacena0009.invoicetracker.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [InvoiceEntity::class], version = 1, exportSchema = true)
abstract class InvoiceDatabase : RoomDatabase() {

    abstract fun invoiceDao(): InvoiceDao

    companion object {
        /** Also referenced by res/xml backup rules, which exclude this file from backup and transfer. */
        const val FILE_NAME = "invoices.db"

        /**
         * No destructive-migration fallback: a future schema change must ship a tested migration
         * so existing invoices survive the upgrade.
         */
        fun create(context: Context): InvoiceDatabase =
            Room.databaseBuilder(context.applicationContext, InvoiceDatabase::class.java, FILE_NAME)
                .build()
    }
}
