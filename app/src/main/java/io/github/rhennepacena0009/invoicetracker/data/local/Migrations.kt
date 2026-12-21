package io.github.rhennepacena0009.invoicetracker.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v1 → v2: payment history replaces the single paid timestamp. Nothing is deleted or invented.
 *
 * | v1                                     | v2                                                   |
 * |----------------------------------------|------------------------------------------------------|
 * | invoices row                           | invoices row with the same id, number, client, amount and due date |
 * | paidAtEpochMillis IS NULL              | no payment rows (Unpaid)                             |
 * | paidAtEpochMillis = T                  | exactly one payment: the full amount, recorded at T, requestId "v1-paid-<id>" (Paid) |
 *
 * The invoices table is rebuilt because the paid column goes away, and SQLite before 3.35 (Android
 * minSdk 26) has no DROP COLUMN. Runs inside Room's migration transaction: any failure rolls the
 * whole upgrade back and leaves the v1 data as it was.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Move v1 aside; its index name is needed again for the new table.
        db.execSQL("DROP INDEX IF EXISTS `index_invoices_invoiceNumber`")
        db.execSQL("ALTER TABLE `invoices` RENAME TO `invoices_v1`")

        // Create statements copied from schemas/.../2.json, so Room's schema check passes.
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `invoices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`invoiceNumber` TEXT NOT NULL, `clientName` TEXT NOT NULL, `amountCentavos` INTEGER NOT NULL, " +
                "`dueDateEpochDay` INTEGER NOT NULL)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_invoices_invoiceNumber` ON `invoices` (`invoiceNumber`)")
        db.execSQL(
            "INSERT INTO `invoices` (`id`, `invoiceNumber`, `clientName`, `amountCentavos`, `dueDateEpochDay`) " +
                "SELECT `id`, `invoiceNumber`, `clientName`, `amountCentavos`, `dueDateEpochDay` FROM `invoices_v1`",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `payments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`invoiceId` INTEGER NOT NULL, `amountCentavos` INTEGER NOT NULL, `recordedAtEpochMillis` INTEGER NOT NULL, " +
                "`requestId` TEXT NOT NULL, FOREIGN KEY(`invoiceId`) REFERENCES `invoices`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE RESTRICT )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_invoiceId` ON `payments` (`invoiceId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_payments_requestId` ON `payments` (`requestId`)")
        db.execSQL(
            "INSERT INTO `payments` (`invoiceId`, `amountCentavos`, `recordedAtEpochMillis`, `requestId`) " +
                "SELECT `id`, `amountCentavos`, `paidAtEpochMillis`, 'v1-paid-' || `id` FROM `invoices_v1` " +
                "WHERE `paidAtEpochMillis` IS NOT NULL ORDER BY `paidAtEpochMillis`, `id`",
        )

        db.execSQL("DROP TABLE `invoices_v1`")
    }
}

/**
 * v2 → v3: payment details, reversals and voiding. Only adds; nothing is deleted or rewritten.
 *
 * | v2                         | v3                                                                 |
 * |----------------------------|--------------------------------------------------------------------|
 * | invoices row               | same row; a new random `uid`; `updatedAtEpochMillis` 0 (unknown); not void |
 * | payments row               | same row; a new random `uid`; method, reference and note empty (NULL) |
 * | (none)                     | empty `payment_reversals` table                                    |
 *
 * Every v2 payment stays active, so every balance and status is the same after the upgrade.
 * Columns are added in place (ALTER TABLE ADD COLUMN), so no table is rebuilt and the payments
 * foreign key is never disturbed. A uid is 32 random hex digits; new records use UUID text. Both
 * are opaque. Runs inside Room's migration transaction: any failure rolls the whole upgrade back.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `invoices` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `invoices` ADD COLUMN `updatedAtEpochMillis` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `invoices` ADD COLUMN `voidedAtEpochMillis` INTEGER")
        db.execSQL("ALTER TABLE `invoices` ADD COLUMN `voidReason` TEXT")
        // randomblob() runs once per row, so every row gets its own value.
        db.execSQL("UPDATE `invoices` SET `uid` = lower(hex(randomblob(16)))")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_invoices_uid` ON `invoices` (`uid`)")

        db.execSQL("ALTER TABLE `payments` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `payments` ADD COLUMN `method` TEXT")
        db.execSQL("ALTER TABLE `payments` ADD COLUMN `reference` TEXT")
        db.execSQL("ALTER TABLE `payments` ADD COLUMN `note` TEXT")
        db.execSQL("UPDATE `payments` SET `uid` = lower(hex(randomblob(16)))")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_payments_uid` ON `payments` (`uid`)")

        // Create statements copied from schemas/.../3.json, so Room's schema check passes.
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `payment_reversals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`uid` TEXT NOT NULL, `paymentId` INTEGER NOT NULL, `reversedAtEpochMillis` INTEGER NOT NULL, " +
                "`reason` TEXT NOT NULL, `requestId` TEXT NOT NULL, FOREIGN KEY(`paymentId`) REFERENCES `payments`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE RESTRICT )",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_payment_reversals_paymentId` ON `payment_reversals` (`paymentId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_payment_reversals_requestId` ON `payment_reversals` (`requestId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_payment_reversals_uid` ON `payment_reversals` (`uid`)")
    }
}
