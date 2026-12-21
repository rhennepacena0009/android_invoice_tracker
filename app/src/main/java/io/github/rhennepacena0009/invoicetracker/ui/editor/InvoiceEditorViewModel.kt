package io.github.rhennepacena0009.invoicetracker.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rhennepacena0009.invoicetracker.data.repository.InvoiceRepository
import io.github.rhennepacena0009.invoicetracker.data.repository.SaveResult
import io.github.rhennepacena0009.invoicetracker.model.AmountParser
import io.github.rhennepacena0009.invoicetracker.model.FormValidation
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormErrors
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormFields
import io.github.rhennepacena0009.invoicetracker.model.InvoiceFormValidator
import io.github.rhennepacena0009.invoicetracker.model.InvoiceNumberError
import io.github.rhennepacena0009.invoicetracker.ui.common.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * [Locked]: the invoice has an active payment, so its details can no longer be edited.
 * [Void]: the invoice is void, which is final.
 */
enum class EditorLoadState { Loading, Ready, NotFound, Locked, Void, Failed }

data class InvoiceEditorUiState(
    val isEditing: Boolean,
    val loadState: EditorLoadState = EditorLoadState.Ready,
    val fields: InvoiceFormFields = InvoiceFormFields(),
    val errors: InvoiceFormErrors = InvoiceFormErrors(),
    val isSaving: Boolean = false,
    /** Stored. The screen stays open just long enough to show it. */
    val isSaved: Boolean = false,
    val saveFailed: Boolean = false,
    /** A payment was recorded while this draft was open. The draft stays visible but can't be changed or saved. */
    val rejectedAsLocked: Boolean = false,
    val showDiscardDialog: Boolean = false,
    /** True once the screen should close: after a save has been shown, or after leaving without changes. */
    val isFinished: Boolean = false,
    /** What the form held when it opened; used to detect unsaved changes. */
    val initialFields: InvoiceFormFields = InvoiceFormFields(),
) {
    /** False once rejected as paid: those changes can no longer be saved, so there is no choice to offer. */
    val hasUnsavedChanges: Boolean
        get() = loadState == EditorLoadState.Ready && !rejectedAsLocked && !isSaved && fields != initialFields
}

sealed interface InvoiceEditorEvent {
    data class InvoiceNumberChanged(val value: String) : InvoiceEditorEvent
    data class ClientNameChanged(val value: String) : InvoiceEditorEvent
    data class AmountChanged(val value: String) : InvoiceEditorEvent
    data class DueDateSelected(val date: LocalDate) : InvoiceEditorEvent
    data object SaveClicked : InvoiceEditorEvent
    data object SavedShown : InvoiceEditorEvent
    data object BackClicked : InvoiceEditorEvent
    data object DiscardConfirmed : InvoiceEditorEvent
    data object DiscardDismissed : InvoiceEditorEvent
    data object RetryLoadClicked : InvoiceEditorEvent
}

/**
 * Shared Add/Edit form. The draft lives here, so it survives rotation. It is deliberately not
 * written to saved instance state: invoice text stays out of the system's saved-state storage.
 */
class InvoiceEditorViewModel(
    private val invoiceId: Long?,
    private val repository: InvoiceRepository,
) : ViewModel() {

    private val state = MutableStateFlow(
        InvoiceEditorUiState(
            isEditing = invoiceId != null,
            loadState = if (invoiceId != null) EditorLoadState.Loading else EditorLoadState.Ready,
        ),
    )
    val uiState: StateFlow<InvoiceEditorUiState> = state.asStateFlow()

    init {
        if (invoiceId != null) load(invoiceId)
    }

    fun onEvent(event: InvoiceEditorEvent) {
        when (event) {
            is InvoiceEditorEvent.InvoiceNumberChanged -> editFields(
                { it.copy(invoiceNumber = event.value) },
                { it.copy(invoiceNumber = null) },
            )
            is InvoiceEditorEvent.ClientNameChanged -> editFields(
                { it.copy(clientName = event.value) },
                { it.copy(clientName = null) },
            )
            is InvoiceEditorEvent.AmountChanged -> editFields(
                { it.copy(amount = event.value) },
                { it.copy(amount = null) },
            )
            is InvoiceEditorEvent.DueDateSelected -> editFields(
                { it.copy(dueDate = event.date) },
                { it.copy(dueDate = null) },
            )
            InvoiceEditorEvent.SaveClicked -> save()
            InvoiceEditorEvent.SavedShown -> state.update { if (it.isSaved) it.copy(isFinished = true) else it }
            InvoiceEditorEvent.BackClicked -> state.update { current ->
                when {
                    current.isSaving -> current // let the in-flight write finish
                    current.hasUnsavedChanges -> current.copy(showDiscardDialog = true)
                    else -> current.copy(isFinished = true)
                }
            }
            InvoiceEditorEvent.DiscardConfirmed -> state.update { it.copy(showDiscardDialog = false, isFinished = true) }
            InvoiceEditorEvent.DiscardDismissed -> state.update { it.copy(showDiscardDialog = false) }
            InvoiceEditorEvent.RetryLoadClicked -> invoiceId?.let(::load)
        }
    }

    /** Reads the record once. Later database changes never overwrite what the user is typing. */
    private fun load(id: Long) {
        state.update { it.copy(loadState = EditorLoadState.Loading) }
        viewModelScope.launch {
            val invoice = try {
                repository.getInvoice(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.update { it.copy(loadState = EditorLoadState.Failed) }
                return@launch
            }
            if (invoice == null) {
                state.update { it.copy(loadState = EditorLoadState.NotFound) }
                return@launch
            }
            if (invoice.isLocked) {
                state.update { it.copy(loadState = if (invoice.isVoid) EditorLoadState.Void else EditorLoadState.Locked) }
                return@launch
            }
            val fields = InvoiceFormFields(
                invoiceNumber = invoice.invoiceNumber,
                clientName = invoice.clientName,
                amount = AmountParser.toInputText(invoice.amountCentavos),
                dueDate = invoice.dueDate,
            )
            state.update { it.copy(loadState = EditorLoadState.Ready, fields = fields, initialFields = fields) }
        }
    }

    private fun editFields(
        change: (InvoiceFormFields) -> InvoiceFormFields,
        clearError: (InvoiceFormErrors) -> InvoiceFormErrors,
    ) {
        state.update {
            if (it.isSaving || it.isSaved || it.rejectedAsLocked) it
            else it.copy(fields = change(it.fields), errors = clearError(it.errors), saveFailed = false)
        }
    }

    private fun save() {
        val current = state.value
        if (current.isSaving || current.isSaved || current.rejectedAsLocked || current.loadState != EditorLoadState.Ready) return

        val input = when (val validation = InvoiceFormValidator.validate(current.fields)) {
            is FormValidation.Invalid -> {
                state.update { it.copy(errors = validation.errors) }
                return
            }
            is FormValidation.Valid -> validation.input
        }

        state.update { it.copy(isSaving = true, saveFailed = false, errors = InvoiceFormErrors()) }
        viewModelScope.launch {
            val result = try {
                if (invoiceId == null) repository.create(input) else repository.update(invoiceId, input)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep every entered value; Save stays available as the retry.
                state.update { it.copy(isSaving = false, saveFailed = true) }
                return@launch
            }
            state.update {
                when (result) {
                    is SaveResult.Saved -> it.copy(isSaving = false, isSaved = true)
                    SaveResult.DuplicateNumber -> it.copy(
                        isSaving = false,
                        errors = it.errors.copy(invoiceNumber = InvoiceNumberError.Duplicate),
                    )
                    SaveResult.Locked -> it.copy(isSaving = false, rejectedAsLocked = true)
                    SaveResult.NotFound -> it.copy(isSaving = false, loadState = EditorLoadState.NotFound)
                }
            }
        }
    }

    companion object {
        fun factory(invoiceId: Long?): ViewModelProvider.Factory = viewModelFactory {
            initializer { InvoiceEditorViewModel(invoiceId, appContainer.invoiceRepository) }
        }
    }
}
