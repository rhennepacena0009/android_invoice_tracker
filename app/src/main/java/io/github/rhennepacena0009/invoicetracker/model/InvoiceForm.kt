package io.github.rhennepacena0009.invoicetracker.model

import java.time.LocalDate

/** Exactly what is in the form's fields, before validation. */
data class InvoiceFormFields(
    val invoiceNumber: String = "",
    val clientName: String = "",
    val amount: String = "",
    val dueDate: LocalDate? = null,
)

/** The longest client name the form accepts, counted after trimming, as it would be stored. */
const val MaxClientNameLength = 100

enum class InvoiceNumberError { Required, TooLong, Duplicate }
enum class ClientNameError { Required, TooLong }
enum class AmountError { Required, InvalidFormat, TooManyDecimals, NotPositive, TooLarge }
enum class DueDateError { Required }

data class InvoiceFormErrors(
    val invoiceNumber: InvoiceNumberError? = null,
    val clientName: ClientNameError? = null,
    val amount: AmountError? = null,
    val dueDate: DueDateError? = null,
) {
    val isEmpty: Boolean
        get() = invoiceNumber == null && clientName == null && amount == null && dueDate == null
}

sealed interface FormValidation {
    data class Valid(val input: InvoiceInput) : FormValidation
    data class Invalid(val errors: InvoiceFormErrors) : FormValidation
}

/** Pure validation: runs before any write, so invalid input can never reach the database. */
object InvoiceFormValidator {

    fun validate(fields: InvoiceFormFields): FormValidation {
        val number = InvoiceNumber.normalize(fields.invoiceNumber)
        val client = fields.clientName.trim()
        val amount = AmountParser.parse(fields.amount)

        val errors = InvoiceFormErrors(
            // Too long is reported, never cut short: a shortened number could silently become a different one.
            invoiceNumber = when {
                number.isEmpty() -> InvoiceNumberError.Required
                number.length > InvoiceNumber.MaxLength -> InvoiceNumberError.TooLong
                else -> null
            },
            clientName = when {
                client.isEmpty() -> ClientNameError.Required
                client.length > MaxClientNameLength -> ClientNameError.TooLong
                else -> null
            },
            amount = when (amount) {
                is AmountParseResult.Valid -> null
                AmountParseResult.Blank -> AmountError.Required
                AmountParseResult.InvalidFormat -> AmountError.InvalidFormat
                AmountParseResult.TooManyDecimals -> AmountError.TooManyDecimals
                AmountParseResult.NotPositive -> AmountError.NotPositive
                AmountParseResult.TooLarge -> AmountError.TooLarge
            },
            dueDate = if (fields.dueDate == null) DueDateError.Required else null,
        )
        if (!errors.isEmpty) return FormValidation.Invalid(errors)

        return FormValidation.Valid(
            InvoiceInput(
                invoiceNumber = number,
                clientName = client,
                amountCentavos = (amount as AmountParseResult.Valid).centavos,
                dueDate = fields.dueDate!!,
            ),
        )
    }
}
