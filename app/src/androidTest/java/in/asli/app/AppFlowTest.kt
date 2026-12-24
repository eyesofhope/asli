package `in`.asli.app

import android.Manifest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the real app on a device/emulator against the bundled catalogue (no server needed).
 * Parle-G 8901719134845 is in the offline catalogue and scores 34 ("Limit this").
 */
@RunWith(AndroidJUnit4::class)
class AppFlowTest {
    @get:Rule(order = 0)
    val camera: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForText(text: String, substring: Boolean = false, timeout: Long = 15_000) {
        compose.waitUntil(timeout) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForDescription(description: String, timeout: Long = 15_000) {
        compose.waitUntil(timeout) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openScanner() {
        waitForText("Scan a pack")
        compose.onNodeWithText("Scan a pack").performClick()
        waitForText("Type number")
    }

    private fun lookupByNumber(code: String) {
        openScanner()
        compose.onNodeWithText("Type number").performClick()
        waitForText("Type the barcode number")
        compose.onNode(hasSetTextAction()).performTextInput(code)
        compose.onNodeWithText("Look up").performClick()
    }

    @Test
    fun homeShowsRealPacksWithGradesAndWarnings() {
        waitForText("Harmful to watch")
        waitForText("Good picks")
        // Real, recognisable Indian packs on the harmful rail, with a grade and a high-nutrient flag.
        waitForText("Britannia bourbon 100g")
        compose.onNodeWithText("Britannia bourbon 100g").assertIsDisplayed()
        compose.onNodeWithContentDescription("Score 1, Best avoided").assertExists()
        waitForText("High sat fat", substring = true)
    }

    @Test
    fun homeSearchFindsProductAndOpensHealthAndProductOverview() {
        waitForText("Harmful to watch")
        compose.onNodeWithTag("home-search").performTextInput("parle-g")
        waitForText("results", substring = true)
        waitForText("Parle-G Biscuit")
        compose.onNodeWithText("Parle-G Biscuit").performClick()
        waitForText("Health overview")
        compose.onNodeWithText("Limit this").assertExists()
        compose.onNodeWithContentDescription("Score 34 out of 100").assertExists()
        compose.onNodeWithText("Product overview").performScrollTo().assertExists()
        compose.onNodeWithText("Processing").performScrollTo().assertExists()
    }

    @Test
    fun homeSearchWithNoMatchOffersScan() {
        waitForText("Harmful to watch")
        compose.onNodeWithTag("home-search").performTextInput("zzzznotapack")
        waitForText("No match for", substring = true)
        compose.onNodeWithText("Scan a pack").assertExists()
    }

    @Test
    fun categoryChipFiltersTheCatalogue() {
        waitForText("Harmful to watch")
        compose.onNodeWithText("Biscuits").performClick()
        // The "All products" header switches to the chosen shelf.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("All products").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Biscuits").fetchSemanticsNodes().size == 2
        }
    }

    @Test
    fun typedNumberFindsBundledProductWithScoreAndWarning() {
        lookupByNumber("8901719134845")
        waitForText("Parle-G Biscuit")
        compose.onNodeWithText("Limit this").assertIsDisplayed()
        compose.onNodeWithContentDescription("Score 34 out of 100").assertExists()
        compose.onNodeWithContentDescription("Warning: high sugar").assertExists()
    }

    @Test
    fun invalidNumberExplainsProblemAndDisablesLookup() {
        openScanner()
        compose.onNodeWithText("Type number").performClick()
        waitForText("Type the barcode number")
        compose.onNode(hasSetTextAction()).performTextInput("8901719134846")
        compose.onNodeWithText("Check the digits, one looks off.").assertIsDisplayed()
        compose.onNodeWithText("Look up").assertIsNotEnabled()
    }

    @Test
    fun healthProfileConcernAddsAlertWithoutChangingScore() {
        waitForDescription("Your health profile")
        compose.onNodeWithContentDescription("Your health profile").performClick()
        waitForText("What should we watch for?")

        val chip = compose.onNodeWithText("Diabetes")
        chip.assertExists()
        val wasSelected = chip.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
        if (!wasSelected) chip.performClick()
        try {
            compose.onNodeWithContentDescription("Back").performClick()
            lookupByNumber("8901719134845")
            waitForText("Parle-G Biscuit")
            compose.onNodeWithContentDescription("Score 34 out of 100").assertExists()
            waitForText("High in sugar", substring = true)
        } finally {
            if (!wasSelected) runCatching {
                compose.onNodeWithContentDescription("Back").performClick()
                waitForText("Type number")
                compose.onNodeWithContentDescription("Back").performClick()
                waitForText("Scan a pack")
                compose.onNodeWithContentDescription("Your health profile").performClick()
                waitForText("Diabetes")
                compose.onNodeWithText("Diabetes").performClick()
            }
        }
    }

    @Test
    fun typedLabelScoresAndCanBeRemoved() {
        openScanner()
        waitForText("Read label")
        compose.onNodeWithText("Read label").performClick()
        waitForText("Check the details")

        compose.onNodeWithTag("label-name").performTextInput("Asli Test Atta")
        compose.onNodeWithTag("label-brand").performTextInput("Test Mill")
        compose.onNodeWithTag("label-ingredients").performTextInput("Whole wheat flour")
        compose.onNodeWithTag("label-sugar").performScrollTo().performTextInput("2")
        compose.onNodeWithTag("label-sat_fat").performScrollTo().performTextInput("0.5")
        compose.onNodeWithTag("label-sodium").performScrollTo().performTextInput("10")
        compose.onNodeWithTag("label-fibre").performScrollTo().performTextInput("9")
        compose.onNodeWithTag("label-protein").performScrollTo().performTextInput("12")

        compose.onNodeWithText("Show my result").performScrollTo().performClick()
        waitForText("Asli Test Atta")
        waitForText("From the label you scanned.")
        compose.onNodeWithText("Remove my version").performScrollTo().performClick()
        waitForText("Not in the database yet")
        compose.onNodeWithText("Read the label").assertExists()
    }

    @Test
    fun aboutShowsVersionAndBundledFontLicences() {
        waitForDescription("Your health profile")
        compose.onNodeWithContentDescription("Your health profile").performClick()
        waitForText("What should we watch for?")
        waitForText("Asli ${BuildConfig.VERSION_NAME}", substring = true)
        compose.onNodeWithText("Font licences").performScrollTo().performClick()
        waitForText("SIL Open Font License", substring = true)
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Font licences").assertExists()
    }

    @Test
    fun historyClearAsksFirstAndRemovesScans() {
        lookupByNumber("8901719134845")
        waitForText("Parle-G Biscuit")
        compose.onNodeWithContentDescription("Back").performClick()
        waitForText("Type number")
        compose.onNodeWithContentDescription("History").performClick()
        waitForText("Your scans")
        waitForText("Parle-G Biscuit")

        compose.onNodeWithText("Clear scan history").performClick()
        waitForText("Clear your scans?")
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithText("Parle-G Biscuit").assertExists()

        compose.onNodeWithText("Clear scan history").performClick()
        waitForText("Clear list")
        compose.onNodeWithText("Clear list").performClick()
        waitForText("Products you check will be listed here", substring = true)
        compose.onNodeWithText("Parle-G Biscuit").assertDoesNotExist()
    }
}
