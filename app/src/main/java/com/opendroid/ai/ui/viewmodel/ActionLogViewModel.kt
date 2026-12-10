package com.opendroid.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.opendroid.ai.core.guard.ActionLogStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Read-only view of the action log. There is deliberately no way to edit or clear it here. */
@HiltViewModel
class ActionLogViewModel @Inject constructor(
    provider: ActionLogStore.Provider
) : ViewModel() {
    private val store = provider.store

    fun load(): List<ActionLogStore.Entry> {
        store.cleanup()
        return store.readAll()
    }
}
