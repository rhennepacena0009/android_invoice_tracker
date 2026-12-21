package io.github.rhennepacena0009.invoicetracker

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The New invoice button grows into the form and the form shrinks back into it. Steps the clock by
 * hand, so the middle of the animation can be checked as well as both ends.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h740dp-port")
class NewInvoiceTransitionTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `the button grows into the form over the list, and Back shrinks it into the button again`() {
        compose.waitUntilAtLeastOneExists(hasText(LIST_TITLE), TIMEOUT)
        compose.mainClock.autoAdvance = false

        compose.onNodeWithText(BUTTON, useUnmergedTree = true).performClick()
        compose.mainClock.advanceTimeBy(HALFWAY_MILLIS)
        // Halfway: the form is on its way and the list is still underneath it.
        compose.onNodeWithText(FORM_FIELD).assertExists()
        compose.onNodeWithText(LIST_TITLE).assertExists()

        compose.mainClock.advanceTimeBy(SETTLED_MILLIS)
        compose.onNodeWithText(FORM_FIELD).assertExists()
        compose.onNodeWithText(LIST_TITLE).assertDoesNotExist()

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(HALFWAY_MILLIS)
        compose.onNodeWithText(FORM_FIELD).assertExists()
        compose.onNodeWithText(LIST_TITLE).assertExists()

        compose.mainClock.advanceTimeBy(SETTLED_MILLIS)
        compose.onNodeWithText(FORM_FIELD).assertDoesNotExist()
        // Only the button says New invoice now; the form's title has gone with the form.
        compose.onNodeWithText(BUTTON, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `Cancel on the form also returns to the button`() {
        compose.waitUntilAtLeastOneExists(hasText(LIST_TITLE), TIMEOUT)
        compose.onNodeWithText(BUTTON, useUnmergedTree = true).performClick()
        compose.waitUntilAtLeastOneExists(hasText(FORM_FIELD), TIMEOUT)

        compose.onNodeWithText("Cancel").performClick()

        compose.waitUntilDoesNotExist(hasText(FORM_FIELD), TIMEOUT)
        compose.onNodeWithText(BUTTON, useUnmergedTree = true).assertExists()
    }

    private companion object {
        const val LIST_TITLE = "Invoices"
        // The form's title is also "New invoice", so a field label stands for the form.
        const val FORM_FIELD = "Invoice number"
        const val BUTTON = "New invoice"
        const val TIMEOUT = 5_000L

        // The transform takes 400 ms; frames are 16 ms apart.
        const val HALFWAY_MILLIS = 208L
        const val SETTLED_MILLIS = 400L
    }
}
