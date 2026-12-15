package dev.ahmedashraaff.daftar.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.data.TransactionRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

sealed interface LedgerState {
    data object Loading : LedgerState
    data class Ready(val transactions: List<TransactionRow>, val notRead: List<Message>) : LedgerState

    /** The data is still on the phone but cannot be opened. It is never wiped. */
    data object CannotOpen : LedgerState
}

class LedgerViewModel(application: Application) : AndroidViewModel(application) {

    val state: StateFlow<LedgerState> = flow<LedgerState> {
        val dao = (application as DaftarApp).database.ledger()
        emitAll(combine(dao.transactionRows(), dao.notRead(), LedgerState::Ready))
    }.catch { e ->
        Log.e("Daftar", "Could not open the database: ${e.javaClass.simpleName}")
        emit(LedgerState.CannotOpen)
    }.flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LedgerState.Loading)
}
