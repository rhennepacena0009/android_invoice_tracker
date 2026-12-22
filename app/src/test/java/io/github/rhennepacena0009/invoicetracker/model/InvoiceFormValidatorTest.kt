package io.github.rhennepacena0009.invoicetracker.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class InvoiceFormValidatorTest {

    private val due = LocalDate.of(2027, 1, 15)

    @Test
    fun `valid fields produce normalized input`() {
        val result = InvoiceFormValidator.validate(InvoiceFormFields(" inv-001 ", "  Sample Studio ", "2500.50", due))

        assertEquals(
            FormValidation.Valid(InvoiceInput("INV-001", "Sample Studio", 250_050, due)),
            result,
        )
    }

    @Test
    fun `every blank field gets its own error`() {
        val result = InvoiceFormValidator.validate(InvoiceFormFields("  ", "\t", "", null))

        assertEquals(
            FormValidation.Invalid(
                InvoiceFormErrors(
                    invoiceNumber = InvoiceNumberError.Required,
                    clientName = ClientNameError.Required,
                    amount = AmountError.Required,
                    dueDate = DueDateError.Required,
                ),
            ),
            result,
        )
    }

    @Test
    fun `only the invalid field is reported`() {
        val result = InvoiceFormValidator.validate(InvoiceFormFields("INV-001", "Sample Studio", "1.001", due))

        assertEquals(FormValidation.Invalid(InvoiceFormErrors(amount = AmountError.TooManyDecimals)), result)
    }

    @Test
    fun `a number or client name past its limit is reported, not cut short`() {
        val result = InvoiceFormValidator.validate(
            InvoiceFormFields("A".repeat(InvoiceNumber.MaxLength + 1), "B".repeat(MaxClientNameLength + 1), "2500", due),
        )

        assertEquals(
            FormValidation.Invalid(
                InvoiceFormErrors(invoiceNumber = InvoiceNumberError.TooLong, clientName = ClientNameError.TooLong),
            ),
            result,
        )
    }

    @Test
    fun `limits count the text as stored, without surrounding spaces`() {
        val client = "B".repeat(MaxClientNameLength)

        val result = InvoiceFormValidator.validate(
            InvoiceFormFields("  " + "a".repeat(InvoiceNumber.MaxLength) + " ", " $client  ", "2500", due),
        )

        assertEquals(
            FormValidation.Valid(InvoiceInput("A".repeat(InvoiceNumber.MaxLength), client, 250_000, due)),
            result,
        )
    }
}
