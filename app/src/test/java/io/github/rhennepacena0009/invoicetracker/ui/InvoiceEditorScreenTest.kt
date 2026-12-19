package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormErrors
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormFields
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumberError
import io.github.rhennepacena0009.invoicetracker.ui.editor.InvoiceEditorEvent
import io.github.rhennepacena0009.invoicetracker.ui.editor.InvoiceEditorScreen
import io.github.rhennepacena0009.invoicetracker.ui.editor.InvoiceEditorUiState
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class InvoiceEditorScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val filled = InvoiceFormFields("INV-001", "Sample Studio", "2500", LocalDate.of(2027, 1, 15))

    @Test
    fun `a duplicate number error appears under the number field`() {
        render(InvoiceEditorUiState(isEditing = false, fields = filled, errors = InvoiceFormErrors(invoiceNumber = InvoiceNumberError.Duplicate)))

        compose.onNodeWithText("Another invoice already uses this number.").assertIsDisplayed()
    }

    @Test
    fun `save shows progress and is disabled while saving`() {
        render(InvoiceEditorUiState(isEditing = false, fields = filled, isSaving = true))

        compose.onNode(hasText("Saving…", substring = true) and hasClickAction(), useUnmergedTree = false).assertIsNotEnabled()
    }

    @Test
    fun `a failed save explains that entries are kept`() {
        render(InvoiceEditorUiState(isEditing = false, fields = filled, saveFailed = true))

        compose.onNodeWithText("Couldn't save. Your entries are kept, so you can try Save again.").assertIsDisplayed()
    }

    @Test
    fun `the discard dialog offers both choices`() {
        val events = render(InvoiceEditorUiState(isEditing = true, fields = filled, showDiscardDialog = true))

        compose.onNodeWithText("Discard changes?").assertIsDisplayed()
        compose.onNodeWithText("Keep editing").performClick()

        assertEquals(listOf<InvoiceEditorEvent>(InvoiceEditorEvent.DiscardDismissed), events)
    }

    @Test
    fun `the due date button is labeled for accessibility`() {
        render(InvoiceEditorUiState(isEditing = false, fields = filled))

        compose.onNodeWithContentDescription("Choose due date").assertIsDisplayed()
        compose.onNodeWithText("Jan 15, 2027").assertIsDisplayed()
    }

    private fun render(state: InvoiceEditorUiState): MutableList<InvoiceEditorEvent> {
        val events = mutableListOf<InvoiceEditorEvent>()
        compose.setContent {
            InvoiceTrackerTheme(dynamicColor = false) {
                InvoiceEditorScreen(state = state, onEvent = { events += it })
            }
        }
        return events
    }
}
