package com.compsavvy.expensedown.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.compsavvy.expensedown.ui.screens.*
import com.compsavvy.expensedown.ui.theme.ExpenseTheme
import com.compsavvy.expensedown.ui.theme.HeaderBrush
import com.compsavvy.expensedown.ui.theme.Mint

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Rounded.Home),
    Tab("transactions", "History", Icons.Rounded.ReceiptLong),
    Tab("reports", "Reports", Icons.Rounded.PieChart),
    Tab("profile", "Profile", Icons.Rounded.Person)
)
/** Order used for the slide direction. The centre slot is the Voice button. */
private val tabRoutes = listOf("home", "transactions", "voice", "reports", "profile")
private val barRoutes = setOf("home", "transactions", "voice", "reports", "profile", "import")
private val introRoutes = setOf("splash", "register", "welcome")

private fun tabIndex(route: String?): Int = tabRoutes.indexOf(route?.substringBefore('/')?.substringBefore('?'))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.glideIn(): EnterTransition {
    val a = tabIndex(initialState.destination.route)
    val b = tabIndex(targetState.destination.route)
    val dir = if (a >= 0 && b >= 0 && b < a) AnimatedContentTransitionScope.SlideDirection.Right else AnimatedContentTransitionScope.SlideDirection.Left
    return slideIntoContainer(dir, tween(420, easing = FastOutSlowInEasing)) + fadeIn(tween(420))
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.glideOut(): ExitTransition {
    val a = tabIndex(initialState.destination.route)
    val b = tabIndex(targetState.destination.route)
    val dir = if (a >= 0 && b >= 0 && b < a) AnimatedContentTransitionScope.SlideDirection.Right else AnimatedContentTransitionScope.SlideDirection.Left
    return slideOutOfContainer(dir, tween(420, easing = FastOutSlowInEasing), targetOffset = { it / 3 }) + fadeOut(tween(300))
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    ExpenseTheme(s.theme) {
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route
        val showBar = route != null && route in barRoutes
        val center by vm.center.collectAsStateWithLifecycle()
        val ready = route != null && route !in introRoutes
        val snackbar = remember { SnackbarHostState() }
        val view = LocalView.current

        fun go(r: String) {
            if (r in tabRoutes) nav.navigate(r) {
                popUpTo("home") { saveState = true }
                launchSingleTop = true
                restoreState = true
            } else nav.navigate(r) { launchSingleTop = true }
        }

        SideEffect {
            val window = (view.context as android.app.Activity).window
            val c = WindowCompat.getInsetsController(window, view)
            c.isAppearanceLightStatusBars = false
        }
        LaunchedEffect(Unit) { vm.toasts.collect { snackbar.showSnackbar(it) } }
        LaunchedEffect(ready) {
            if (ready) vm.events.collect { r ->
                go(r)
            }
        }

        Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                AnimatedVisibility(showBar, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        NavigationBar(Modifier.padding(top = 26.dp), containerColor = MaterialTheme.colorScheme.surface) {
                            TabItem(tabs[0], route == "home", pending.size) { go("home") }
                            TabItem(tabs[1], route == "transactions", 0) { go("transactions") }
                            Spacer(Modifier.weight(1f))
                            TabItem(tabs[2], route == "reports", 0) { go("reports") }
                            TabItem(tabs[3], route == "profile", 0) { go("profile") }
                        }
                        VoiceButton(route == "voice") { go("voice") }
                    }
                }
            }
        ) { padding ->
            val bottom = if (showBar) padding.calculateBottomPadding() else 0.dp
            NavHost(
                nav, startDestination = "splash",
                modifier = Modifier.fillMaxSize().padding(bottom = bottom).then(if (showBar) Modifier else Modifier.navigationBarsPadding()),
                enterTransition = { glideIn() },
                exitTransition = { glideOut() },
                popEnterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(420, easing = FastOutSlowInEasing)) + fadeIn(tween(420)) },
                popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(420, easing = FastOutSlowInEasing)) + fadeOut(tween(300)) }
            ) {
                composable("splash") {
                    SplashScreen {
                        nav.navigate(if (vm.prefs.value.registered) "welcome" else "register") { popUpTo("splash") { inclusive = true } }
                    }
                }
                composable("register") { RegisterScreen(vm) { nav.navigate("welcome") { popUpTo("register") { inclusive = true } } } }
                composable("welcome") { WelcomeScreen(vm) { nav.navigate("home") { popUpTo("welcome") { inclusive = true } } } }
                composable("home") { HomeScreen(vm, ::go) }
                composable("transactions") { TransactionsScreen(vm, ::go, snackbar) }
                composable("import") { ImportScreen(vm, ::go) }
                composable("reports") { ReportsScreen(vm) }
                composable("voice") { VoiceScreen(vm, ::go) }
                composable("reports_setup") { ReportsSetupScreen(vm) { nav.popBackStack() } }
                composable("voicehelp") { VoiceHelpScreen { nav.popBackStack() } }
                composable("profile") { ProfileScreen(vm, ::go) }
                composable("review") { ReviewScreen(vm, ::go) { nav.popBackStack() } }
                composable("limits") { LimitsScreen(vm) { nav.popBackStack() } }
                composable("recurring") { RecurringScreen(vm) { nav.popBackStack() } }
                composable("settings") { SettingsScreen(vm) { nav.popBackStack() } }
                composable("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    EditTxnScreen(vm, e.arguments?.getLong("id") ?: -1L) { nav.popBackStack() }
                }
            }
        }
        CenterMessageHost(center) { vm.clearCenter() }
        }
    }
}

@Composable
private fun RowScope.TabItem(t: Tab, selected: Boolean, badge: Int, onClick: () -> Unit) {
    NavigationBarItem(
        selected = selected, onClick = onClick,
        icon = {
            BadgedBox(badge = { if (badge > 0) Badge { Text("$badge") } }) { Icon(t.icon, t.label) }
        },
        label = { Text(t.label) }
    )
}

/** Raised centre microphone button of the bottom menu. */
@Composable
private fun VoiceButton(selected: Boolean, onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "mic").animateFloat(
        1f, if (selected) 1f else 1.07f, infiniteRepeatable(tween(1300), RepeatMode.Reverse), label = "micScale"
    )
    Box(
        Modifier.size(66.dp).scale(pulse).shadow(10.dp, CircleShape).clip(CircleShape)
            .background(if (selected) Brush.linearGradient(listOf(Mint, Color(0xFF14C98E))) else HeaderBrush)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Rounded.Mic, "Voice entry", Modifier.size(32.dp), tint = Color.White) }
}
