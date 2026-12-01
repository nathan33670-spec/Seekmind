package fr.corsicajack.seekmind.navigation

import androidx.activity.compose.ReportDrawn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import fr.corsicajack.seekmind.R
import fr.corsicajack.seekmind.core.designsystem.component.ContentWidth
import fr.corsicajack.seekmind.core.designsystem.component.EmptyState

/** Test tag of the detail of a capture. */
const val CAPTURE_SCREEN_TAG = "screen_capture"

/** Test tag of the list of the installed applications. */
const val APPS_SCREEN_TAG = "screen_apps"

/** Test tag of the troubleshooting page. */
const val SERVICE_HELP_SCREEN_TAG = "screen_service_help"

/** Test tag of the screen shown for [destination]. */
fun screenTag(destination: TopLevelDestination): String = "screen_${destination.name.lowercase()}"

/**
 * Navigation graph of [fr.corsicajack.seekmind.MainActivity]: [searchContent] is the search (M6-03),
 * [journalContent] the journal (M6-05), [captureContent] the detail of a capture (M6-04), [helpContent] the
 * troubleshooting page (M6-09), [settingsContent] the settings and [appsContent] their list of applications
 * (M6-06). The first two receive the action that opens a detail; the search also receives the one that opens
 * the help, and the settings the one that opens the list of applications.
 */
@Composable
fun SeekMindNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    searchContent: @Composable (openCapture: (Long) -> Unit, openHelp: () -> Unit) -> Unit = { _, _ -> },
    journalContent: @Composable (openCapture: (Long) -> Unit) -> Unit = {},
    captureContent: @Composable (captureId: Long, close: () -> Unit) -> Unit = { _, _ -> },
    helpContent: @Composable () -> Unit = {},
    settingsContent: @Composable (openApps: () -> Unit) -> Unit = {},
    appsContent: @Composable () -> Unit = {},
) {
    val openCapture: (Long) -> Unit = { id -> navController.navigate(CaptureRoute(id)) }
    val openHelp: () -> Unit = { navController.navigate(ServiceHelpRoute) }
    NavHost(navController = navController, startDestination = SearchRoute, modifier = modifier) {
        composable<SearchRoute> {
            // The start is complete once the search screen is drawn: the end of the cold start that
            // ENF-PERF-06 measures (StartupBenchmark, ticket M10-04).
            ReportDrawn()
            ContentWidth(modifier = Modifier.testTag(screenTag(TopLevelDestination.SEARCH))) {
                searchContent(openCapture, openHelp)
            }
        }
        composable<JournalRoute> {
            ContentWidth(modifier = Modifier.testTag(screenTag(TopLevelDestination.JOURNAL))) {
                journalContent(openCapture)
            }
        }
        composable<CaptureRoute> { entry ->
            val route = entry.toRoute<CaptureRoute>()
            ContentWidth(modifier = Modifier.testTag(CAPTURE_SCREEN_TAG)) {
                captureContent(route.captureId) { navController.popBackStack() }
            }
        }
        composable<ServiceHelpRoute> {
            ContentWidth(modifier = Modifier.testTag(SERVICE_HELP_SCREEN_TAG)) { helpContent() }
        }
        composable<SettingsRoute> {
            ContentWidth(modifier = Modifier.testTag(screenTag(TopLevelDestination.SETTINGS))) {
                settingsContent { navController.navigate(AppsSettingsRoute) }
            }
        }
        composable<AppsSettingsRoute> {
            ContentWidth(modifier = Modifier.testTag(APPS_SCREEN_TAG)) { appsContent() }
        }
    }
}

/**
 * Opens a destination of the bottom bar: the back stack keeps only the start destination below it,
 * and each destination keeps its state when the user switches away and back.
 */
fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Whether [destination] is, or contains, the destination shown. */
fun NavDestination?.isOn(destination: TopLevelDestination): Boolean =
    this?.hierarchy?.any { it.hasRoute(destination.route::class) } == true

@Composable
private fun Placeholder(destination: TopLevelDestination) {
    ContentWidth(modifier = Modifier.testTag(screenTag(destination))) {
        EmptyState(
            title = stringResource(destination.label),
            message = stringResource(R.string.app_placeholder_message),
            icon = destination.icon,
        )
    }
}
