package dev.ahmedashraaff.daftar.bench

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import android.view.FrameMetrics
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inspector.WindowInspector
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Reads and works the screens through what they tell a screen reader, which does not depend on how they are built. */
internal object Probe : Application.ActivityLifecycleCallbacks {

    var activity: Activity? = null
        private set
    private val main = Handler(Looper.getMainLooper())
    private val frames = mutableListOf<Pair<Double, Double>>()
    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L) synchronized(frames) { frames += metrics.uiMillis() to metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
    }

    private fun FrameMetrics.uiMillis() = listOf(
        FrameMetrics.INPUT_HANDLING_DURATION, FrameMetrics.ANIMATION_DURATION, FrameMetrics.LAYOUT_MEASURE_DURATION, FrameMetrics.DRAW_DURATION,
    ).sumOf { getMetric(it) } / 1e6

    private fun composed(view: View): List<RootForTest> = when {
        !view.isShown -> emptyList()
        view is RootForTest -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { composed(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun nodes(): Sequence<SemanticsNode> {
        fun below(node: SemanticsNode): Sequence<SemanticsNode> = sequenceOf(node) + node.children.asSequence().flatMap(::below)
        return WindowInspector.getGlobalWindowViews().asSequence().flatMap(::composed).flatMap { below(it.semanticsOwner.rootSemanticsNode) }
    }

    private fun SemanticsNode.words(): List<String> =
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    /** Whether all of [marker], split at each |, is at the start of something on the screen. Runs on the main thread. */
    private fun shows(marker: String): Boolean {
        val words = nodes().flatMap { it.words() }.toList()
        return marker.split("|").all { part -> words.any { it.trimStart('\u2066', '\u2067', '\u2068').startsWith(part) } }
    }

    /** Checks after every frame, once it is laid out, and returns milliseconds since [start]. */
    private suspend fun whenShown(marker: String, start: Long): Double {
        val shown = CompletableDeferred<Double>()
        fun look() {
            if (shown.isCompleted) return
            if (shows(marker)) shown.complete((SystemClock.elapsedRealtimeNanos() - start) / 1e6)
            else Choreographer.getInstance().postFrameCallback { main.postAtFrontOfQueue(::look) }
        }
        try {
            withContext(Dispatchers.Main.immediate) { look() }
            return withTimeout(60_000) { shown.await() }
        } finally {
            shown.cancel()
        }
    }

    suspend fun awaitFrom(marker: String, startUptimeMillis: Long): Double {
        val start = SystemClock.elapsedRealtimeNanos() - (SystemClock.uptimeMillis() - startUptimeMillis) * 1_000_000
        return whenShown(marker, start)
    }

    /** [step] is "click:words", "type:words" or "back:". Returns the milliseconds until [marker] is on the screen. */
    suspend fun go(step: String, marker: String): Double {
        val (what, words) = step.split(":", limit = 2)
        val start = withContext(Dispatchers.Main) {
            val act: () -> Unit = when (what) {
                "click" -> {
                    val node = nodes().firstOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null && (it.words() + it.children.flatMap { child -> child.words() }).any { said -> said.startsWith(words) } }
                    val click = checkNotNull(node?.config?.getOrNull(SemanticsActions.OnClick)?.action) { "Nothing to click called $words" }
                    ({ click() })
                }
                "type" -> {
                    val type = checkNotNull(nodes().firstNotNullOfOrNull { it.config.getOrNull(SemanticsActions.SetText)?.action }) { "Nowhere to type" }
                    ({ type(AnnotatedString(words)) })
                }
                "back" -> ({ @Suppress("DEPRECATION") activity?.onBackPressed() })
                else -> error("Unknown step $step")
            }
            SystemClock.elapsedRealtimeNanos().also { act() }
        }
        return whenShown(marker, start)
    }

    /** Everything said on the screen, in order. */
    suspend fun tree(): String = withContext(Dispatchers.Main) {
        nodes().flatMap { node ->
            node.words() + listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text?.let { "[$it]" }, node.config.getOrNull(SemanticsProperties.StateDescription))
        }.joinToString("\n")
    }

    suspend fun scrollTo(index: Int) {
        withContext(Dispatchers.Main) { nodes().firstNotNullOfOrNull { it.config.getOrNull(SemanticsActions.ScrollToIndex)?.action }?.invoke(index) }
    }

    /** Frames since the last call: how many, how long the main thread had to work for them, and how many took it over 16.7 ms. */
    fun takeFrames(): Map<String, Any> = synchronized(frames) {
        val ui = frames.map { it.first }.sorted()
        val total = frames.map { it.second }.sorted()
        frames.clear()
        fun List<Double>.at(share: Double) = getOrElse(((size - 1) * share).toInt()) { 0.0 }
        mapOf("frames" to ui.size, "slow" to ui.count { it > FRAME_MILLIS }, "uiP50" to ui.at(.5), "uiP95" to ui.at(.95), "uiMax" to ui.at(1.0), "totalP50" to total.at(.5))
    }

    /** How long the first page took from the start of the process until it showed the extra "marker" of the activity's intent. */
    val filled = CompletableDeferred<Double>()

    override fun onActivityCreated(activity: Activity, state: Bundle?) {
        activity.window.addOnFrameMetricsAvailableListener(listener, main)
        val marker = activity.intent.getStringExtra("marker") ?: return
        if (!filled.isCompleted) MainScope().launch { filled.complete(awaitFrom(marker, Process.getStartUptimeMillis())) }
    }
    override fun onActivityResumed(activity: Activity) { this.activity = activity }
    override fun onActivityDestroyed(activity: Activity) { if (this.activity === activity) this.activity = null }
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

    private const val FRAME_MILLIS = 1000.0 / 60
}
