package io.github.rhennepacena0009.invoicetracker.model

import java.time.LocalDate

/** Exactly what is in the form's fields, before validation. */
data class InvoiceFormFields(
    val invoiceNumber: String = "",
    val clientName: String = "",
    val amount: String = "",
    val dueDate: LocalDate? = null,
)

enum class InvoiceNumberError { Required, Duplicate }
enum class ClientNameError { Required }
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
            invoiceNumber = if (number.isEmpty()) InvoiceNumberError.Required else null,
            clientName = if (client.isEmpty()) ClientNameError.Required else null,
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
