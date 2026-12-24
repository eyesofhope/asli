package `in`.asli.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import `in`.asli.app.ui.CompareScreen
import `in`.asli.app.ui.HistoryScreen
import `in`.asli.app.ui.HomeScreen
import `in`.asli.app.ui.LabelScreen
import `in`.asli.app.ui.ProductScreen
import `in`.asli.app.ui.ScanScreen
import `in`.asli.app.ui.YouScreen
import `in`.asli.app.ui.theme.AsliTheme

class MainActivity : ComponentActivity() {
    private val model: AsliViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AsliTheme { AsliNav(model) } }
    }
}

@Composable
private fun AsliNav(model: AsliViewModel) {
    val nav = rememberNavController()
    fun open(code: String) = nav.navigate("product/$code") { launchSingleTop = true }
    NavHost(
        navController = nav,
        startDestination = "home",
        enterTransition = { slideInHorizontally { it / 6 } + fadeIn() },
        exitTransition = { fadeOut() },
        popEnterTransition = { fadeIn() },
        popExitTransition = { slideOutHorizontally { it / 6 } + fadeOut() },
    ) {
        composable("home") {
            HomeScreen(
                model = model,
                onOpen = ::open,
                onScan = { nav.navigate("scan") },
                onHistory = { nav.navigate("history") },
                onYou = { nav.navigate("you") },
            )
        }
        composable("scan") {
            ScanScreen(
                onBack = { nav.popBackStack() },
                onProduct = ::open,
                onLabel = { nav.navigate("label/$it") },
                onHistory = { nav.navigate("history") },
                onYou = { nav.navigate("you") },
            )
        }
        composable("product/{code}") { entry ->
            val code = entry.arguments?.getString("code").orEmpty()
            ProductScreen(
                model = model,
                barcode = code,
                onBack = { nav.popBackStack() },
                onOpen = { nav.navigate("product/$it") },
                onLabel = { nav.navigate("label/$code") },
                onYou = { nav.navigate("you") },
            )
        }
        composable("label/{code}") { entry ->
            val code = entry.arguments?.getString("code").orEmpty()
            LabelScreen(
                model = model,
                barcode = code,
                onBack = { nav.popBackStack() },
                onSaved = { nav.navigate("product/$code") { popUpTo("home") } },
            )
        }
        composable("history") {
            HistoryScreen(
                model = model,
                onBack = { nav.popBackStack() },
                onOpen = ::open,
                onCompare = { a, b -> nav.navigate("compare/$a/$b") },
            )
        }
        composable("compare/{a}/{b}") { entry ->
            CompareScreen(
                model = model,
                first = entry.arguments?.getString("a").orEmpty(),
                second = entry.arguments?.getString("b").orEmpty(),
                onBack = { nav.popBackStack() },
            )
        }
        composable("you") { YouScreen(model = model, onBack = { nav.popBackStack() }) }
    }
}
