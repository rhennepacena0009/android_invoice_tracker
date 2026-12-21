package io.github.rhennepacena0009.invoicetracker.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupEvent
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupScreen
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupStep
import io.github.rhennepacena0009.invoicetracker.ui.backup.BackupUiState
import io.github.rhennepacena0009.invoicetracker.ui.backup.PasswordError
import io.github.rhennepacena0009.invoicetracker.ui.theme.InvoiceTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class BackupScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `save and restore are offered, and undo only once there is something to undo`() {
        val events = render(BackupUiState())

        compose.onNodeWithText("Save backup").performClick()
        compose.onNodeWithText("Undo restore").assertDoesNotExist()
        assertEquals(listOf(BackupEvent.SaveClicked), events)
    }

    @Test
    fun `undo shows when the safety copy was made`() {
        val events = render(BackupUiState(safetyCopySavedAt = Instant.parse("2027-01-12T12:00:00Z")))

        compose.onNodeWithText("Puts back what was on this phone before the restore on Jan 12, 2027.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Undo restore").performScrollTo().performClick()
        assertEquals(listOf(BackupEvent.UndoClicked), events)
    }

    @Test
    fun `typing a password reaches the view model, character by character, and is marked as a password`() {
        val events = render(BackupUiState(BackupStep.ChoosingPassword()))

        compose.onNodeWithText("Password").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        compose.onNodeWithText("Password").performTextInput("hunter22")
        compose.onNodeWithText("Repeat password").performTextInput("hunter22")
        compose.onNodeWithText("Continue").performClick()

        assertEquals(BackupEvent.PasswordChanged("hunter22"), events.filterIsInstance<BackupEvent.PasswordChanged>().last())
        assertEquals(BackupEvent.RepeatChanged("hunter22"), events.filterIsInstance<BackupEvent.RepeatChanged>().last())
        assertEquals(BackupEvent.PasswordConfirmed, events.last())
    }

    @Test
    fun `password problems are spelled out`() {
        render(BackupUiState(BackupStep.ChoosingPassword("short", "short", PasswordError.TooShort)))
        compose.onNodeWithText("Use at least 8 characters.").assertIsDisplayed()
    }

    @Test
    fun `the restore confirmation names both sides of the swap`() {
        val step = BackupStep.ConfirmingRestore(Instant.parse("2027-01-12T12:00:00Z"), invoiceCount = 14, paymentCount = 1, currentInvoiceCount = 22)
        val events = render(BackupUiState(step))

        compose.onNodeWithText(
            "Backup saved on Jan 12, 2027: 14 invoices and 1 payment.\n\n" +
                "Restoring replaces the 22 invoices on this phone. They are kept on this phone first, so you can undo this.",
        ).assertIsDisplayed()
        compose.onNodeWithText("Restore").performClick()
        assertEquals(listOf(BackupEvent.RestoreConfirmed), events)
    }

    private fun render(state: BackupUiState): MutableList<BackupEvent> {
        val events = mutableListOf<BackupEvent>()
        compose.setContent {
            InvoiceTrackerTheme(dynamicColor = false) {
                BackupScreen(state = state, onEvent = { events += it }, onChooseSource = {}, onBack = {})
            }
        }
        return events
    }
}
