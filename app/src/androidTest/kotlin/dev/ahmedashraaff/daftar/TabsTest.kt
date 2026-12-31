package dev.ahmedashraaff.daftar

import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.platform.app.InstrumentationRegistry
import dev.ahmedashraaff.daftar.ui.Screen
import dev.ahmedashraaff.daftar.ui.Started
import dev.ahmedashraaff.daftar.ui.openPage
import dev.ahmedashraaff.daftar.ui.openTab
import dev.ahmedashraaff.daftar.ui.started
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a tab leads from each place it can be opened from: the bar, a page over a tab, and a notification. */
class TabsTest {

    @Test
    fun aPageOverATabGivesWayToIt() = screens {
        navigate(Screen.SETTINGS)
        openTab(Screen.HOME)
        shows(Screen.HOME)

        openTab(Screen.REVIEW)
        navigate(Screen.edit(5))
        openTab(Screen.REVIEW)
        shows(Screen.HOME, Screen.REVIEW)
    }

    @Test
    fun aPageLeftForAnotherTabDoesNotComeBack() = screens {
        navigate(Screen.ASK)
        openTab(Screen.REVIEW)
        shows(Screen.HOME, Screen.REVIEW)
        openTab(Screen.HOME)
        shows(Screen.HOME)

        openTab(Screen.REVIEW)
        navigate(Screen.edit(5))
        openTab(Screen.BUDGETS)
        openTab(Screen.REVIEW)
        shows(Screen.HOME, Screen.REVIEW)
    }

    @Test
    fun aTabComesBackAsItWasLeft() = screens {
        openTab(Screen.TRANSACTIONS)
        // The same one, with what it had saved, and not a new one of its kind.
        val left = currentBackStackEntry!!.id
        openTab(Screen.HOME)
        openTab(Screen.TRANSACTIONS)
        shows(Screen.HOME, Screen.TRANSACTIONS)
        assertEquals(left, currentBackStackEntry!!.id)
        openTab(Screen.BUDGETS)
        openTab(Screen.TRANSACTIONS)
        assertEquals(left, currentBackStackEntry!!.id)
    }

    @Test
    fun theWholeFormGoesOnFromWhatWasTyped() = screens {
        navigate(Screen.add("120+35×2 & 50%", 4, null))
        assertEquals(Started("120+35×2 & 50%", 4, null), currentBackStackEntry!!.started())
        assertEquals("0", currentBackStackEntry!!.arguments!!.getString("id"))
        navigate(Screen.edit(5))
        assertEquals(Started(), currentBackStackEntry!!.started())
        assertEquals("5", currentBackStackEntry!!.arguments!!.getString("id"))
    }

    @Test
    fun aFormThatIsOpenIsNotFilledInAgain() = screens {
        openPage(Screen.add("50", 4, null))
        val first = currentBackStackEntry!!.id
        openPage(Screen.add("80", 4, 5))
        assertEquals(Started("80", 4, 5), currentBackStackEntry!!.started())
        assertEquals(first, previousBackStackEntry!!.id)
        assertEquals(Started("50", 4, null), previousBackStackEntry!!.started())
        openPage(Screen.SETTINGS)
        openPage(Screen.SETTINGS)
        assertEquals(Screen.EDIT, previousBackStackEntry!!.destination.route)
    }

    /** The app's addresses with nothing on them. */
    private fun screens(test: NavHostController.() -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            NavHostController(instrumentation.targetContext).apply {
                navigatorProvider.addNavigator(ComposeNavigator())
                graph = createGraph(Screen.HOME) {
                    listOf(Screen.HOME, Screen.TRANSACTIONS, Screen.REVIEW, Screen.BUDGETS, Screen.SETTINGS, Screen.ASK, Screen.EDIT)
                        .forEach { composable(it) {} }
                }
                test()
            }
        }
    }

    /** The page that is open, last, and the one Back would lead to. */
    private fun NavHostController.shows(vararg routes: String) {
        assertEquals(routes.last(), currentDestination?.route)
        assertEquals(routes.dropLast(1).lastOrNull(), previousBackStackEntry?.destination?.route)
    }
}
