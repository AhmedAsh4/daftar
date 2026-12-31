package dev.ahmedashraaff.daftar.ui

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.content.res.Resources
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.ask.Answer
import dev.ahmedashraaff.daftar.ask.Asked
import dev.ahmedashraaff.daftar.ask.Dates
import dev.ahmedashraaff.daftar.ask.Kind
import dev.ahmedashraaff.daftar.ask.answer
import dev.ahmedashraaff.daftar.ask.ask
import dev.ahmedashraaff.daftar.ask.datesOf
import dev.ahmedashraaff.daftar.ask.grammar
import dev.ahmedashraaff.daftar.ask.readForm
import dev.ahmedashraaff.daftar.ask.shown
import dev.ahmedashraaff.daftar.ask.weekOf
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.owedMinor
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.worthOf
import dev.ahmedashraaff.daftar.model.LanguageModel
import dev.ahmedashraaff.daftar.model.ModelKind
import dev.ahmedashraaff.daftar.model.Models
import dev.ahmedashraaff.daftar.model.Said
import dev.ahmedashraaff.daftar.model.canRunModels
import dev.ahmedashraaff.daftar.online.RECOMMENDED
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Below this the model's form is only shown as a question. On 248 questions it had not seen, that left 10 wrong answers
 * instead of 36, for 14 right ones that now take a tap.
 */
private const val SURE = 0.95f

/** Opens [AskScreen] from Home, next to the button that adds. */
@Composable
fun AskBar(onClick: () -> Unit, modifier: Modifier = Modifier) = Surface(
    onClick, modifier.heightIn(min = 60.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp,
) {
    Box(Modifier.padding(horizontal = 22.dp), contentAlignment = Alignment.CenterStart) {
        Text(stringResource(R.string.ask_daftar), style = MaterialTheme.typography.bodyLarge, color = soft)
    }
}

/**
 * A question in the user's own words, answered from what is on the phone. The model only turns the words into [Asked],
 * which shows as chips that can be changed. Daftar works out the rest, so the ready questions need no model.
 */
@Composable
fun AskScreen(open: (String) -> Unit, openTab: (String) -> Unit, onBack: () -> Unit) {
    val app = LocalApp.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val rows = observeHistory()
    val links = observe { repayments() }
    val categories = observe { categories() }
    val today = LocalDate.now()
    var typed by rememberSaveable { mutableStateOf("") }
    // The question the page is about. Without [asked] it is one Daftar cannot answer.
    var question by rememberSaveable { mutableStateOf("") }
    var asked by rememberSaveable(stateSaver = ASKED) { mutableStateOf<Asked?>(null) }
    var isGuess by rememberSaveable { mutableStateOf(false) }
    var isAll by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf<Job?>(null) }
    val reader = remember { Reader(app.models) }
    // It takes hundreds of megabytes, which others need more while nobody looks at this page.
    DisposableEffect(reader) {
        val release = { app.scope.launch { reader.release() } }
        val pressure = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) { release() }
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() { release() }
            override fun onConfigurationChanged(configuration: Configuration) = Unit
        }
        app.registerComponentCallbacks(pressure)
        onDispose {
            app.unregisterComponentCallbacks(pressure)
            app.scope.launch { reader.close() }
        }
    }
    LifecycleStartEffect(reader) {
        reader.isAway = false
        onStopOrDispose {
            reader.isAway = true
            app.scope.launch { reader.release() }
        }
    }
    // Reading the model in takes about as long as typing a question does.
    val isTyping = typed.isNotBlank()
    LaunchedEffect(isTyping) { if (isTyping) withContext(Dispatchers.Default) { reader.prepare() } }

    fun show(new: String, about: Asked?, isUnsure: Boolean = false) {
        question = new
        asked = about
        isGuess = isUnsure
        isAll = false
    }

    fun send() {
        val words = shown(typed)
        if (words.isEmpty() || reading != null || categories == null) return
        focus.clearFocus()
        reading = scope.launch {
            val said = withContext(Dispatchers.Default) { reader.read(words) }
            val form = said?.let { readForm(it.text) }
            show(words, form?.let { ask(it, categories, today) }, isUnsure = said != null && said.sureness < SURE)
            typed = ""
            reading = null
        }
    }

    fun stop() {
        reading?.cancel()
        reading = null
    }

    val back = {
        when {
            reading != null -> stop()
            question.isEmpty() -> onBack()
            else -> show("", null)
        }
    }
    BackHandler(reading != null || question.isNotEmpty(), back)

    Page(
        stringResource(R.string.ask), back,
        bottomBar = {
            Box(Modifier.navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
                Asking(typed, { typed = it }, isReading = reading != null, ::send, ::stop)
            }
        },
    ) { padding ->
        if (links == null || categories == null) return@Page
        val about = asked
        val change: (Asked) -> Unit = { show(question, it) }
        val found = remember(about, isGuess, rows, links, categories, today) {
            if (rows == null || about == null || isGuess || about.kind == Kind.BALANCES) null else answer(about, rows, sharesOf(links), categories, today)
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)) {
            when {
                reading != null -> item {
                    QuestionAsked(typed)
                    val label = stringResource(R.string.ask_reading)
                    CircularProgressIndicator(
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).size(24.dp).semantics { contentDescription = label },
                        color = MarigoldAmber, strokeWidth = 2.dp,
                    )
                }
                question.isEmpty() -> item { ReadyQuestions(today) { text, ready -> show(text, ready) } }
                about == null -> item {
                    QuestionAsked(question)
                    Text(stringResource(R.string.ask_cannot), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), color = soft)
                    ReadyQuestions(today) { text, ready -> show(text, ready) }
                }
                rows == null -> item { QuestionAsked(question) }
                else -> {
                    item {
                        QuestionAsked(question)
                        Chips(about, categories, rows.lastOrNull()?.let { localDate(it.transaction.time) } ?: today, today, change)
                    }
                    if (isGuess) {
                        item { Guess(about, categories, today) { isGuess = false } }
                    } else if (about.kind == Kind.BALANCES) {
                        item { Balances(open) }
                    } else if (found != null) {
                        answered(about, found, categories, isAll, { isAll = true }, today, change, open, openTab)
                    }
                }
            }
        }
    }
}

/** Keeps the model in memory from one question to the next, because reading it in takes long. */
private class Reader(private val models: Models) {
    private var model: LanguageModel? = null
    private var isClosed = false

    /** While nobody looks at the page the model goes as soon as it has answered. */
    @Volatile var isAway = false

    @Synchronized
    fun prepare() {
        open()
        if (isAway) release()
    }

    @Synchronized
    fun read(question: String): Said? = open()?.answer(question, grammar(question)).also { if (isAway) release() }

    private fun open(): LanguageModel? {
        if (isClosed) return null
        return model ?: models.file(ModelKind.ASK)?.let(LanguageModel::open).also { model = it }
    }

    /** Waits for an answer that is on its way. The next question reads the model in again. */
    @Synchronized
    fun release() {
        model?.close()
        model = null
    }

    @Synchronized
    fun close() {
        isClosed = true
        release()
    }
}

private val ASKED = listSaver<Asked?, Any?>(
    save = { asked ->
        if (asked == null) emptyList()
        else listOf(asked.kind.name, asked.categoryId, asked.name) + listOfNotNull(asked.dates, asked.than).flatMap { listOf(it.from.toEpochDay(), it.to.toEpochDay()) }
    },
    restore = { saved ->
        val dates = saved.drop(3).map { LocalDate.ofEpochDay(it as Long) }.chunked(2) { (from, to) -> Dates(from, to) }
        if (saved.isEmpty()) null else Asked(Kind.valueOf(saved[0] as String), dates[0], saved[1] as Long?, saved[2] as String?, dates.getOrNull(1))
    },
)

/** Where a question is typed, or what that needs first. */
@Composable
private fun Asking(typed: String, onType: (String) -> Unit, isReading: Boolean, onSend: () -> Unit, onStop: () -> Unit) {
    val states by LocalApp.current.models.state.collectAsState()
    val isAble by produceState<Boolean?>(null) { value = withContext(Dispatchers.IO) { canRunModels } }
    when {
        isAble == null -> {}
        isAble == false -> Text(stringResource(R.string.ask_not_possible), Modifier.padding(horizontal = 4.dp), color = soft)
        states.getValue(ModelKind.ASK).name == null -> GetAskModel()
        else -> OutlinedTextField(
            if (isReading) "" else typed, onType, Modifier.fillMaxWidth(), readOnly = isReading,
            placeholder = { Text(stringResource(R.string.ask_daftar)) },
            trailingIcon = {
                Box(Modifier.padding(end = 6.dp)) {
                    if (isReading) RoundButton(Icons.Filled.Stop, R.string.stop, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface, onStop)
                    else RoundButton(Icons.Filled.ArrowUpward, R.string.ask, MarigoldAmber, DeepInk, onSend)
                }
            },
            singleLine = true, shape = CircleShape, colors = cardField(),
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { onSend() }),
        )
    }
}

@Composable
private fun RoundButton(icon: ImageVector, name: Int, back: Color, ink: Color, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(44.dp), colors = IconButtonDefaults.iconButtonColors(containerColor = back, contentColor = ink)) {
        Icon(icon, stringResource(name), Modifier.size(22.dp))
    }

/** Offers the model that reads questions, and shows it arrive. */
@Composable
private fun GetAskModel() = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val states by LocalApp.current.models.state.collectAsState()
    val model = RECOMMENDED.first { it.kind == ModelKind.ASK }
    val downloads = rememberDownloads()
    val download = downloads.all[model.kind]
    val isComing = states.getValue(model.kind).isCopying || download != null && !download.hasFailed
    val problem = problemOf(model.kind)
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(problem ?: if (isComing && download?.isWaiting == true) R.string.waiting_for_wifi else R.string.ask_offer),
            color = if (problem != null) MaterialTheme.colorScheme.error else Color.Unspecified,
        )
        Detail(stringResource(R.string.ask_model_terms))
    }
    if (isComing) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(
                { download?.share ?: 1f }, Modifier.weight(1f).padding(start = 4.dp),
                color = MarigoldAmber, trackColor = MaterialTheme.colorScheme.surfaceVariant, gapSize = 0.dp, drawStopIndicator = {},
            )
            IconButton({ downloads.cancel(model.kind) }) { Icon(Icons.Filled.Close, stringResource(R.string.cancel), tint = soft) }
        }
    } else {
        MainButton(
            stringResource(R.string.download) + " " + isolate(Formatter.formatShortFileSize(LocalContext.current, model.size)),
            { downloads.start(model) },
        )
    }
}

@Composable
private fun QuestionAsked(question: String) = Text(
    question, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 14.dp).semantics { heading() },
    style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Content),
)

/** What most people want to know. These need no model. */
@Composable
private fun ReadyQuestions(today: LocalDate, onPick: (String, Asked) -> Unit) {
    val month = datesOf(YearMonth.from(today))
    Block(Modifier.padding(horizontal = 16.dp)) {
        listOf(
            R.string.ask_ready_spent to Asked(Kind.SPENT, month),
            R.string.ask_ready_most to Asked(Kind.BY_CATEGORY, month),
            R.string.ask_ready_compare to Asked(Kind.COMPARE, month, than = month.before()),
            R.string.ask_ready_biggest to Asked(Kind.BIGGEST, month),
            R.string.ask_ready_balances to Asked(Kind.BALANCES, month),
        ).forEach { (name, asked) ->
            val text = stringResource(name)
            Line(text, onClick = { onPick(text, asked) })
        }
    }
}

private val Kind.title get() = when (this) {
    Kind.SPENT -> R.string.card_spending
    Kind.RECEIVED -> R.string.received
    Kind.COMPARE -> R.string.ask_compare
    Kind.BY_CATEGORY -> R.string.ask_by_category
    Kind.BIGGEST -> R.string.ask_biggest
    Kind.BALANCES -> R.string.ask_balances
}

/** What Daftar took the question to mean, each part of it a tap away from something else. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(asked: Asked, categories: List<Category>, first: LocalDate, today: LocalDate, onChange: (Asked) -> Unit) {
    val resources = LocalContext.current.resources
    var picking by remember { mutableStateOf<Int?>(null) }
    val category = categories.firstOrNull { it.id == asked.categoryId }
    val than = asked.than.takeIf { asked.kind == Kind.COMPARE }
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PartChip(stringResource(asked.kind.title)) { picking = R.string.ask }
        asked.name?.let { name -> PartChip(isolate(name), icon = Icons.Filled.Close, action = stringResource(R.string.remove)) { onChange(asked.copy(name = null)) } }
        if (asked.kind == Kind.SPENT || asked.kind == Kind.BIGGEST || asked.kind == Kind.COMPARE || category != null) {
            // With a name there already, a category is one thing too many to offer.
            if (category != null || asked.name == null) {
                PartChip(category?.name(resources) ?: stringResource(R.string.category), isSet = category != null) { picking = R.string.category }
            }
        }
        if (asked.kind != Kind.BALANCES) PartChip(formatDates(asked.dates, today)) { picking = R.string.date }
        if (than != null) PartChip(stringResource(R.string.ask_against, formatDates(than, today))) { picking = R.string.ask_against }
    }
    val close = { picking = null }
    val choices = datesToPick(first, today).filter { asked.kind != Kind.COMPARE || it != Dates.ALL_TIME }
    when (picking) {
        R.string.ask -> PickSheet(null, Kind.entries, asked.kind, { stringResource(it.title) }, close) { onChange(asked.about(it, today)) }
        R.string.category -> CategorySheet(categories, asked.categoryId, close) { onChange(asked.copy(categoryId = it)) }
        R.string.date -> PickSheet(null, (listOf(asked.dates) + choices).distinct(), asked.dates, { formatDates(it, today) }, close) { onChange(asked.during(it)) }
        R.string.ask_against ->
            PickSheet(null, (listOfNotNull(than) + choices).distinct(), than, { formatDates(it, today) }, close) { onChange(asked.copy(than = it)) }
    }
}

/** The weeks, months and years someone would pick, back to the [first] day there is anything on. */
private fun datesToPick(first: LocalDate, today: LocalDate): List<Dates> {
    val week = weekOf(today)
    val months = generateSequence(YearMonth.from(today)) { it.minusMonths(1) }.take(MONTHS_TO_PICK).filter { it >= YearMonth.from(first) }
    val years = (today.year downTo first.year).map { datesOf(it) }
    return listOf(week, week.before()) + months.map { datesOf(it) } + years + Dates.ALL_TIME
}

private const val MONTHS_TO_PICK = 12

@Composable
private fun PartChip(text: String, isSet: Boolean = true, icon: ImageVector = Icons.Filled.ExpandMore, action: String? = null, onClick: () -> Unit) = Row(
    Modifier.clip(CircleShape).background(if (isSet) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
        .clickable(role = Role.Button, onClickLabel = action, onClick = onClick).heightIn(min = 44.dp).padding(start = 16.dp, end = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
        color = if (isSet) MaterialTheme.colorScheme.onSurface else soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    Icon(icon, null, Modifier.size(18.dp), tint = soft)
}

/** What the model is not sure of, for the user to say yes to, or to put right in the chips over it. */
@Composable
private fun Guess(asked: Asked, categories: List<Category>, today: LocalDate, onYes: () -> Unit) = Block(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(R.string.ask_guess, inWords(asked, categories, today, LocalContext.current.resources)),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp),
        )
        MainButton(stringResource(R.string.yes), onYes)
    }
}

/** "Spent on Groceries, November". */
@Composable
private fun inWords(asked: Asked, categories: List<Category>, today: LocalDate, resources: Resources): String {
    val comma = stringResource(R.string.list_comma)
    val category = categories.firstOrNull { it.id == asked.categoryId }?.name(resources)
    val what = listOfNotNull(asked.name?.let(::isolate), category).joinToString(comma)
    val kind = when {
        what.isEmpty() && asked.kind == Kind.COMPARE -> stringResource(R.string.card_spending)
        what.isEmpty() -> stringResource(asked.kind.title)
        asked.kind == Kind.RECEIVED -> stringResource(R.string.ask_received_from, what)
        asked.kind == Kind.BIGGEST -> stringResource(R.string.ask_biggest_on, what)
        else -> stringResource(R.string.ask_spent_on, what)
    }
    val than = asked.than.takeIf { asked.kind == Kind.COMPARE }?.let { stringResource(R.string.ask_against, formatDates(it, today)) }
    val dates = formatDates(asked.dates, today).takeIf { asked.kind != Kind.BALANCES }
    return listOfNotNull(kind, listOfNotNull(dates, than).joinToString(" ").ifEmpty { null }).joinToString(comma)
}

/** "This week", "December", "2025", or the days themselves, so it is always plain which ones are counted. */
@Composable
private fun formatDates(dates: Dates, today: LocalDate): String {
    val month = dates.month
    @Composable fun day(date: LocalDate) = isolate(formatShortDay(date, locale) + if (date.year == today.year) "" else " ${date.year}")
    return when {
        dates == Dates.ALL_TIME -> stringResource(R.string.ask_all_dates)
        dates == weekOf(today) -> stringResource(R.string.ask_this_week)
        dates == weekOf(today).before() -> stringResource(R.string.ask_last_week)
        month != null -> formatMonth(month, locale)
        dates.year != null -> dates.year.toString()
        dates.from == dates.to -> formatDay(dates.from, locale, LocalContext.current.resources)
        else -> stringResource(R.string.ask_from_until, day(dates.from), day(dates.to))
    }
}

/** What a page says first: one number, and a word after it where it needs one. */
@Composable
private fun Big(text: String, word: String = "", color: Color = Color.Unspecified) = Row(
    Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(
        text, Modifier.alignByBaseline(), color = color, maxLines = 1,
        style = MaterialTheme.typography.displaySmall.copy(fontSize = if (text.length > 12) 34.sp else 44.sp, lineHeight = 52.sp),
    )
    if (word.isNotEmpty()) Text(word, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge, color = color)
}

private fun LazyListScope.answered(
    asked: Asked,
    answer: Answer,
    categories: List<Category>,
    isAll: Boolean,
    onAll: () -> Unit,
    today: LocalDate,
    onChange: (Asked) -> Unit,
    open: (String) -> Unit,
    openTab: (String) -> Unit,
) {
    when (answer) {
        is Answer.Nothing -> item {
            Text(stringResource(R.string.nothing_found), Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 16.dp), color = soft)
            if (answer.isElsewhere && asked.kind != Kind.COMPARE) {
                Answer(stringResource(R.string.ask_look_in_all), { onChange(asked.during(Dates.ALL_TIME)) }, Modifier.padding(horizontal = 16.dp))
            }
        }
        is Answer.Payments -> {
            val isBiggest = asked.kind == Kind.BIGGEST
            if (!isBiggest) {
                item {
                    val isIncome = asked.kind == Kind.RECEIVED
                    Big(formatMoney(answer.minor, sign = if (isIncome) "+" else ""), color = if (isIncome) DaftarTheme.semantic.income else Color.Unspecified)
                }
            }
            item {
                if (isBiggest) Spacer(Modifier.height(16.dp))
                NotIn(answer, open, openTab)
            }
            val shown = if (isAll) answer.rows else answer.rows.take(if (isBiggest) BIGGEST_SHOWN else PAYMENTS_SHOWN)
            cardItems(shown, key = { it.transaction.id }) { TransactionLine(it, isSameDay = false) { open(Screen.edit(it.transaction.id)) } }
            if (shown.size < answer.rows.size) {
                item {
                    TextButton(onAll, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Text(stringResource(R.string.ask_show_all, answer.rows.size.toString()), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        is Answer.Compared -> item {
            val more = answer.nowMinor - answer.beforeMinor
            if (answer.since != null) {
                // "7,000 more" would only say that Daftar was not there yet.
                Big(formatMoney(answer.nowMinor))
                Text(stringResource(R.string.since_day, formatDate(answer.since, locale)), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), color = soft)
            } else {
                Big(
                    formatMoney(abs(more)), if (more == 0L) "" else stringResource(if (more > 0) R.string.ask_more else R.string.ask_less),
                    if (more > 0) MaterialTheme.colorScheme.error else if (more < 0) DaftarTheme.semantic.income else Color.Unspecified,
                )
            }
            NotIn(answer, open, openTab)
            Block(Modifier.padding(horizontal = 16.dp)) {
                val most = maxOf(answer.nowMinor, answer.beforeMinor, 1L).toFloat()
                Side(formatDates(answer.now, today), answer.nowMinor, most, MarigoldAmber)
                Side(formatDates(answer.before, today), answer.beforeMinor, most, past)
            }
        }
        is Answer.Categories -> item {
            Big(formatMoney(answer.minor))
            NotIn(answer, open, openTab)
            val spent = byParent(answer.byCategory, categories)
            val lines = topSpending(spent, spent.size)
            if (lines.isEmpty()) return@item
            val most = lines.first().second.toFloat()
            Block(Modifier.padding(horizontal = 16.dp)) {
                lines.forEach { (id, minor) ->
                    val category = categories.firstOrNull { it.id == id }
                    // Nothing can be asked about what has no category. The Spending page has a month of it.
                    val month = asked.dates.month
                    val onClick = when {
                        category != null -> ({ onChange(Asked(Kind.SPENT, asked.dates, category.id)) })
                        month != null -> ({ open(Screen.spending(0, month)) })
                        else -> null
                    }
                    Row(
                        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (category != null) CategoryIcon(category) else RoundIcon(Icons.Filled.QuestionMark, soft)
                        Bar(
                            category?.name(LocalContext.current.resources) ?: stringResource(R.string.uncategorised), minor, most,
                            category?.let { readable(it.color) } ?: soft,
                        )
                    }
                }
            }
        }
    }
}

private const val PAYMENTS_SHOWN = 4
private const val BIGGEST_SHOWN = 6

@Composable
private fun Side(name: String, minor: Long, most: Float, color: Color) =
    Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) { Bar(name, minor, most, color) }

/** A name and an amount over a bar of its share of [most]. */
@Composable
private fun Bar(name: String, minor: Long, most: Float, color: Color) = Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Money(minor)
    }
    MarkedBar((minor / most).coerceAtLeast(0f), null, color)
}

/** Payments the answer leaves out, each with where to do something about it. */
@Composable
private fun NotIn(answer: Answer, open: (String) -> Unit, openTab: (String) -> Unit) {
    if (answer.unchecked == 0L && answer.unpriced.isEmpty()) return
    val resources = LocalContext.current.resources
    val pending = DaftarTheme.semantic.pending
    Block(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        if (answer.unchecked != 0L) Line(stringResource(R.string.ask_not_counted), onClick = { openTab(Screen.REVIEW) }) { Money(answer.unchecked, color = pending) }
        answer.unpriced.forEach { Line(stringResource(R.string.no_rate_for, currencyName(it, resources)), color = pending, onClick = { open(Screen.RATES) }) }
    }
}

/** What there is now: no older balances are kept. The same numbers as the Accounts page. */
@Composable
private fun Balances(open: (String) -> Unit) {
    val resources = LocalContext.current.resources
    val accounts = observe { accounts() } ?: return
    val prices = (observe { rates() } ?: return).associate { it.currency to it.egpRateMicros }
    val owed = (observe { plans() } ?: return).owedMinor(prices)
    val worth = worthOf(accounts, prices, owed)
    Big(formatMoney(worth.totalMinor))
    Block(Modifier.padding(horizontal = 16.dp)) {
        accounts.forEach { row ->
            Line(row.account.label(resources), icon = { AccountIcon(row.account.type) }, onClick = { open(Screen.account(row.account.id)) }) {
                row.balanceMinor?.let { Money(it, row.account.currency) }
            }
        }
        if (owed > 0) Line(stringResource(R.string.installments), onClick = { open(Screen.BILLS) }) { Money(-owed) }
        worth.missingRates.forEach {
            Line(stringResource(R.string.no_rate_for, currencyName(it, resources)), color = DaftarTheme.semantic.pending, onClick = { open(Screen.RATES) })
        }
    }
}
