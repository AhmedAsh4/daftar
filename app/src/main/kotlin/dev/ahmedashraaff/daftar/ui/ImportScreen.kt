package dev.ahmedashraaff.daftar.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.CatchUpWorker
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.FileCategory
import dev.ahmedashraaff.daftar.data.FileSource
import dev.ahmedashraaff.daftar.data.Import
import dev.ahmedashraaff.daftar.data.ImportChoices
import dev.ahmedashraaff.daftar.data.OwnRecord
import dev.ahmedashraaff.daftar.data.PaymentFile
import dev.ahmedashraaff.daftar.data.Target
import dev.ahmedashraaff.daftar.data.inItsZone
import dev.ahmedashraaff.daftar.data.matchIn
import dev.ahmedashraaff.daftar.data.other
import dev.ahmedashraaff.daftar.data.overlap
import dev.ahmedashraaff.daftar.data.readPaymentFile
import dev.ahmedashraaff.daftar.data.stopOf
import dev.ahmedashraaff.daftar.data.suggestedAccounts
import dev.ahmedashraaff.daftar.data.targetOf
import dev.ahmedashraaff.daftar.data.toAdd
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Brings in payments from a file, and takes an earlier import back. */
@Composable
fun ImportScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val resources = context.resources
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val undo = stringResource(R.string.undo)
    var source by rememberSaveable { mutableStateOf<Uri?>(null) }
    var imports by remember { mutableStateOf(app.imports.all) }
    var removing by remember { mutableStateOf<Import?>(null) }
    var hasOlder by remember { mutableStateOf(context.canReadSms() && CatchUpWorker.hasOlder(context)) }
    var isAskingForOlder by remember { mutableStateOf(false) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source = it ?: source }
    val onChoose = { app.opening { choose.launch(arrayOf("*/*")) } }

    fun remove(import: Import) = scope.launch {
        withContext(NonCancellable) { app.imports.remove(import); app.checkBudgets() }
        imports = app.imports.all
        snackbar.showSnackbar(resources.getString(R.string.csv_removed), duration = SnackbarDuration.Short)
    }

    source?.let { file ->
        BackHandler { source = null }
        CheckFile(file, onChoose, { source = null }) { import ->
            imports = app.imports.all
            source = null
            scope.launch {
                if (import == null) {
                    snackbar.showSnackbar(resources.getString(R.string.csv_not_added))
                } else {
                    val text = resources.getString(R.string.csv_added, countText(import.count))
                    if (snackbar.showSnackbar(text, undo, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) remove(import)
                }
            }
        }
        return
    }

    Page(stringResource(R.string.csv_import), onBack, snackbar = snackbar) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Block {
                Line(stringResource(R.string.csv_choose), onClick = onChoose)
                // A file added before may hold the same payments, and would count them twice.
                if (hasOlder && imports.isEmpty()) Line(stringResource(R.string.older_messages), onClick = { isAskingForOlder = true })
            }
            if (imports.isNotEmpty()) {
                Column {
                    Heading(stringResource(R.string.csv_before), side = 4.dp)
                    Block {
                        imports.forEach { import ->
                            Line(import.source.title, detail = payments(import.count), onClick = { removing = import }) {
                                Value(formatDay(localDate(import.at), locale, resources), isSoft = true)
                            }
                        }
                    }
                }
            }
            Note(stringResource(R.string.csv_how))
        }
    }
    if (isAskingForOlder) {
        Ask(stringResource(R.string.older_question), stringResource(R.string.add), {
            CatchUpWorker.readOlder(context)
            hasOlder = false
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.older_reading), duration = SnackbarDuration.Short) }
        }, isBad = false) { isAskingForOlder = false }
    }
    removing?.let { import ->
        Ask(stringResource(R.string.csv_remove_question, payments(import.count)), stringResource(R.string.remove), { remove(import) }) { removing = null }
    }
}

private class Opened(val file: PaymentFile?, val own: OwnRecord)

/** What a file would add, before anything is added. */
@Composable
private fun CheckFile(source: Uri, onChoose: () -> Unit, onBack: () -> Unit, onDone: (Import?) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.csv_import)
    val cashNames = remember { setOf("Cash", "نقدي", "كاش") }
    val opened by produceState<Opened?>(null, source) { value = null; value = withContext(Dispatchers.IO) { app.open(source) } }
    val accounts = observe { accounts() }?.map { it.account }
    val categories = observe { categories() }
    val (file, own) = opened?.takeIf { accounts != null && categories != null }?.let { it.file to it.own } ?: return Page(title, onBack) {}
    if (file == null) {
        return FormPage(title, onBack, button = stringResource(R.string.csv_choose_another), onButton = onChoose) {
            Question(stringResource(R.string.csv_wrong_file), stringResource(R.string.csv_wrong_file_detail))
        }
    }
    var choices by remember(file) {
        val matches = file.categories.associate { (category, _) -> category to (category.matchIn(categories!!) ?: categories.other()) }
        mutableStateOf(ImportChoices(file.suggestedAccounts(accounts!!, cashNames), matches))
    }
    val chosen = remember(file, choices) { file.toAdd(choices, own) }
    val isNew = remember(file) { file.toAdd(choices.copy(isAll = true), own).isNotEmpty() }
    var isBusy by remember { mutableStateOf(false) }
    var isShowingCategories by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Any?>(null) }
    val close = { picking = null }

    if (!isNew) {
        return FormPage(title, onBack, button = stringResource(R.string.csv_choose_another), onButton = onChoose) {
            Question(stringResource(R.string.csv_nothing_new), stringResource(R.string.csv_nothing_new_detail))
            Unreadable(file)
        }
    }

    // With how many of the payments to add each has, most first.
    val (matched, unmatched) = remember(chosen, categories) {
        chosen.mapNotNull { it.category }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
            .partition { (category, _) -> category.matchIn(categories!!) != null }
    }
    if (isShowingCategories) {
        BackHandler { isShowingCategories = false }
        FormPage(stringResource(R.string.categories), { isShowingCategories = false }) {
            Block { matched.forEach { (category, count) -> CategoryLine(category, count, choices, categories!!) { picking = category } } }
        }
    } else {
        FormPage(
            title, onBack,
            button = stringResource(R.string.csv_add, payments(chosen.size)), isButtonOn = chosen.isNotEmpty() && !isBusy,
            onButton = {
                isBusy = true
                scope.launch {
                    val import = withContext(NonCancellable) { app.addFrom(file, choices)?.also { app.checkBudgets() } }
                    onDone(import)
                }
            },
        ) {
            Count(stringResource(R.string.csv_to_add), chosen.size)
            val categoryLines: @Composable ColumnScope.() -> Unit = {
                unmatched.forEach { (category, count) -> CategoryLine(category, count, choices, categories!!, hasIcon = false) { picking = category } }
                if (matched.isNotEmpty()) {
                    val name = if (unmatched.isEmpty() || file.source == FileSource.DAFTAR) R.string.categories else R.string.csv_wallet_categories
                    Line(stringResource(name), onClick = { isShowingCategories = true }) { Value(stringResource(R.string.csv_matched, countText(matched.size)), isSoft = true) }
                }
            }
            val only = file.accounts.singleOrNull()
            if (file.source == FileSource.WALLET && file.accounts.size <= 1) {
                Block {
                    val stop = file.stopOf(only, choices.copy(isAll = false), own)
                    if (stop != null) {
                        Line(stringResource(R.string.csv_stops_at), onClick = { picking = Stop(localDate(stop)) }) {
                            Value(if (choices.isAll) stringResource(R.string.today) else formatDate(localDate(stop), locale))
                        }
                    }
                    if (only != null) Line(stringResource(R.string.account), onClick = { picking = only }) { Value(choices.targetOf(only).name(accounts!!)) }
                    if (unmatched.isEmpty()) categoryLines()
                }
                if (unmatched.isNotEmpty()) Headed(R.string.categories, categoryLines)
            } else {
                Headed(R.string.accounts) {
                    file.accounts.forEach { name ->
                        val stop = file.stopOf(name, choices, own)
                        val isLeftOut = choices.targetOf(name) == Target.LeaveOut
                        val count = (if (isLeftOut) file.payments else chosen).count { it.account == name || it.otherAccount == name }
                        Line(
                            isolate(name), onClick = { picking = name },
                            detail = payments(count).let { if (stop == null) it else stringResource(R.string.csv_until, it, formatDate(localDate(stop), locale)) },
                        ) { Value(choices.targetOf(name).name(accounts!!), isSoft = isLeftOut) }
                    }
                }
                if (matched.isNotEmpty() || unmatched.isNotEmpty()) Headed(R.string.categories, categoryLines)
            }
            val overlap = if (choices.isAll) own.overlap(chosen) else 0
            when {
                overlap > 0 -> Note(stringResource(R.string.csv_may_be_there, countText(overlap)))
                choices.isAll || file.accounts.all { file.stopOf(it, choices, own) == null } -> Unit
                file.accounts.size > 1 -> Note(stringResource(R.string.csv_since_each))
                else -> Note(stringResource(R.string.csv_since))
            }
            Unreadable(file)
        }
    }

    when (val asked = picking) {
        is Stop -> PickSheet(
            stringResource(R.string.csv_stops_at), listOf(false, true), choices.isAll,
            { isAll -> if (isAll) stringResource(R.string.today) else formatDate(asked.day, locale) }, close,
        ) { choices = choices.copy(isAll = it) }
        is String -> PickSheet(
            isolate(asked), targetsFor(file, accounts!!), choices.targetOf(asked), { it.name(accounts) }, close,
        ) { choices = choices.copy(accounts = choices.accounts + (asked to it)) }
        is FileCategory -> CategorySheet(categories!!, choices.categories[asked], close) {
            choices = choices.copy(categories = choices.categories + (asked to (it ?: categories.other())))
        }
    }
}

private class Stop(val day: LocalDate)

private fun targetsFor(file: PaymentFile, accounts: List<Account>): List<Target> =
    listOf(Target.None) + accounts.filter { it.type != AccountType.GOLD }.map { Target.Existing(it.id) } + Target.New +
        if (file.accounts.size > 1) listOf(Target.LeaveOut) else emptyList()

@Composable
private fun Target.name(accounts: List<Account>): String = when (this) {
    Target.None -> stringResource(R.string.csv_no_account)
    Target.New -> stringResource(R.string.new_account)
    Target.LeaveOut -> stringResource(R.string.csv_leave_out)
    is Target.Existing -> accounts.firstOrNull { it.id == id }?.label(LocalContext.current.resources).orEmpty()
}

@Composable
private fun CategoryLine(
    category: FileCategory, count: Int, choices: ImportChoices, categories: List<Category>, hasIcon: Boolean = true, onClick: () -> Unit,
) {
    val ours = categories.firstOrNull { it.id == choices.categories[category] }
    Line(
        isolate(category.name), detail = payments(count), onClick = onClick,
        icon = if (hasIcon && ours != null) ({ CategoryIcon(ours) }) else null,
    ) { Value(ours?.name(LocalContext.current.resources).orEmpty()) }
}

@Composable
private fun Headed(title: Int, content: @Composable ColumnScope.() -> Unit) = Column {
    Heading(stringResource(title), side = 4.dp)
    Block(content = content)
}

@Composable
private fun Unreadable(file: PaymentFile) {
    if (file.unreadable > 0) Note(stringResource(R.string.csv_unreadable, countText(file.unreadable)))
}

/** How many, large, over everything that changes it. */
@Composable
fun Count(label: String, count: Int) = Column(Modifier.padding(horizontal = 4.dp)) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = soft)
    Text(countText(count), style = MaterialTheme.typography.displaySmall)
}

/** A sentence under the cards of a page. */
@Composable
fun Note(text: String) = Text(text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = soft)

@Composable
private fun payments(count: Int): String = pluralStringResource(R.plurals.payments, count, countText(count))

/** "1,240", with Latin digits in both languages like every other number. */
fun countText(count: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(count)

private suspend fun DaftarApp.open(source: Uri): Opened {
    val own = imports.ownRecord()
    return Opened(readFile(source)?.inItsZone(own), own)
}

private fun Context.readFile(source: Uri): PaymentFile? = try {
    val bytes = contentResolver.openInputStream(source)?.use { it.readNBytesUpTo(BIGGEST_FILE + 1) }
    bytes?.takeIf { it.size <= BIGGEST_FILE }?.let { readPaymentFile(it.toString(Charsets.UTF_8)) }
} catch (e: Exception) {
    Log.e("Daftar", "Could not read the file: ${e.javaClass.simpleName}")
    null
}

/** Android has readNBytes only from version 13. */
private fun java.io.InputStream.readNBytesUpTo(most: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < most) {
        val count = read(buffer, 0, minOf(buffer.size, most - out.size()))
        if (count < 0) break
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}

/** Null when nothing was added. */
private suspend fun DaftarApp.addFrom(file: PaymentFile, choices: ImportChoices): Import? = try {
    imports.add(file, choices)
} catch (e: Exception) {
    Log.e("Daftar", "Import failed: ${e.javaClass.simpleName}")
    null
}

/** Years of payments are a few hundred kilobytes. Anything this big is another kind of file. */
private const val BIGGEST_FILE = 20 * 1024 * 1024
