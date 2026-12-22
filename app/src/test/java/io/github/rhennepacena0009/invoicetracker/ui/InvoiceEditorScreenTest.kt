package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.rhennepacena0009.invoicetracker.model.ClientNameError
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormErrors
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormFields
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumberError
import io.github.rhennepacena0009.invoicetracker.ui.editor.EditorLoadState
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
    fun `too-long errors name the limit under each field`() {
        render(
            InvoiceEditorUiState(
                isEditing = false,
                fields = filled,
                errors = InvoiceFormErrors(invoiceNumber = InvoiceNumberError.TooLong, clientName = ClientNameError.TooLong),
            ),
        )

        compose.onNodeWithText("Use at most 30 characters.").assertIsDisplayed()
        compose.onNodeWithText("Use at most 100 characters.").assertIsDisplayed()
    }

    @Test
    fun `save shows progress and is disabled while saving`() {
        render(InvoiceEditorUiState(isEditing = false, fields = filled, isSaving = true))

        compose.onNode(hasText("Saving…", substring = true) and hasClickAction(), useUnmergedTree = false).assertIsNotEnabled()
    }

    @Test
    fun `once saved, the button says so and reports back only after its check was shown`() {
        compose.mainClock.autoAdvance = false
        val events = render(InvoiceEditorUiState(isEditing = false, fields = filled, isSaved = true))

        compose.mainClock.advanceTimeBy(400)
        compose.onNode(hasText("Saved") and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        assertEquals(emptyList<InvoiceEditorEvent>(), events)

        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf<InvoiceEditorEvent>(InvoiceEditorEvent.SavedShown), events)
    }

    @Test
    fun `a save that fails brings the Save button back`() {
        var state by mutableStateOf(InvoiceEditorUiState(isEditing = false, fields = filled, isSaving = true))
        val events = mutableListOf<InvoiceEditorEvent>()
        compose.setContent {
            InvoiceTrackerTheme { InvoiceEditorScreen(state = state, onEvent = { events += it }) }
        }
        compose.mainClock.advanceTimeBy(500)

        state = state.copy(isSaving = false, saveFailed = true)

        compose.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(listOf<InvoiceEditorEvent>(InvoiceEditorEvent.SaveClicked), events)
    }

    @Test
    fun `a failed save explains that entries are kept`() {
        render(InvoiceEditorUiState(isEditing = false, fields = filled, saveFailed = true))

        compose.onNodeWithText("Couldn't save. Your entries are kept, so you can try Save again.")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `a locked invoice shows the reason and a way back instead of a form`() {
        val events = render(InvoiceEditorUiState(isEditing = true, loadState = EditorLoadState.Locked))

        compose.onNodeWithText("This invoice has a recorded payment, so it can’t be edited").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Save").assertDoesNotExist()
        compose.onNodeWithText("Back").performClick()

        assertEquals(listOf<InvoiceEditorEvent>(InvoiceEditorEvent.BackClicked), events)
    }

    @Test
    fun `a draft rejected as paid stays visible, explains why, and offers only a way back`() {
        val events = render(InvoiceEditorUiState(isEditing = true, fields = filled.copy(amount = "2750"), rejectedAsLocked = true))

        compose.onNodeWithText("2750").assertIsNotEnabled()
        compose.onNodeWithText("Your changes weren't saved.", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Save").assertDoesNotExist()
        compose.onNodeWithText("Back").performScrollTo().performClick()

        assertEquals(listOf<InvoiceEditorEvent>(InvoiceEditorEvent.BackClicked), events)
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
