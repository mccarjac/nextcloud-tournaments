package io.github.mccarjac.tournaments

import android.content.Context
import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyDescendant
import io.github.mccarjac.tournaments.api.AppJson
import io.github.mccarjac.tournaments.api.TournamentDetail
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mccarjac.tournaments.auth.AccountStore
import io.github.mccarjac.tournaments.auth.Credentials
import io.github.mccarjac.tournaments.ui.AppRoot
import io.github.mccarjac.tournaments.ui.AppTheme
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w400dp-h860dp-xhdpi"
private const val TABLET = "w1200dp-h800dp-xhdpi"

/** The whole app against a scripted server. Screenshots go to build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class AppUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val calls = CopyOnWriteArrayList<String>()

    /** Answers by "METHOD path" (relative to the API root); anything else uses the fixtures. */
    private val answers = mutableMapOf<String, MockResponse>()
    private lateinit var graph: AppGraph

    /** "Spring cornhole cup" was recorded before and after it was started. */
    private var cup = "single"

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath.substringAfter("/apps/tournaments/api/v1/").trimStart('/')
                val call = "${request.method} $path"
                val body = request.body?.utf8().orEmpty()
                calls += "$call $body".trim()
                return answers[call] ?: when {
                    path == "tournaments" -> ok(fixture("list"))
                    path == "search" -> ok("""[{"kind":"user","ref":"bob","displayName":"Bob"},{"kind":"group","ref":"crew","displayName":"Crew"}]""")
                    path.startsWith("tournaments/$CUP") -> ok(fixture(cup))
                    path.startsWith("tournaments/$DOUBLE") -> ok(fixture("double"))
                    path.startsWith("tournaments/$ROBIN") -> ok(fixture("round_robin"))
                    else -> error("unexpected $call")
                }
            }
        }
        server.start()
        val context = ApplicationProvider.getApplicationContext<Context>()
        graph = AppGraph(
            AccountStore(context.getSharedPreferences("test", Context.MODE_PRIVATE), PlainSecretBox), folder.root,
        )
    }

    @After fun tearDown() = server.close()

    private fun ok(data: String) = MockResponse.Builder().body(ocs(data)).build()

    private val base get() = server.url("/").toString().trimEnd('/')

    private fun launch(dark: Boolean = false, signedIn: Boolean = true) {
        if (signedIn) graph.accounts.add(Credentials(base, "admin", "secret"))
        compose.setContent { AppTheme(dark, dynamic = false) { AppRoot(graph) } }
    }

    private fun waitForText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForCall(call: String) = compose.waitUntil(10_000) { call in calls }

    private fun open(name: String, dark: Boolean = false) {
        launch(dark)
        waitForText(name)
        compose.onNodeWithText(name).performClick()
        waitForText("participants")
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test
    fun `list shows own tournaments and opens one`() {
        launch()
        waitForText("Office league")
        compose.onNodeWithText("My tournaments").assertIsDisplayed()
        shot("list")
        compose.onNodeWithText("Summer doubles").performClick()
        waitForText("Winners bracket")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("My tournaments").assertIsDisplayed()
    }

    @Test
    fun `list explains when the server lacks the app`() {
        answers["GET tournaments"] = MockResponse.Builder().code(404).body(ocs("[]", 998)).build()
        launch()
        waitForText("isn't installed on this server")
        compose.onNodeWithText("Try again").assertIsDisplayed()
    }

    @Test
    fun `saved list stays readable offline, without editing`() {
        launch()
        waitForText("Office league")
        compose.onNodeWithText("Office league").performClick()
        waitForText("Champion")
        server.close()
        // Pulling to refresh notices the lost connection.
        compose.onNode(hasScrollToNodeAction()).performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, 60f)) }; up() }
        waitForText("Offline.")
        compose.onNodeWithText("Champion", substring = true).assertIsDisplayed()
        compose.onAllNodesWithContentDescription("More options").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Share").assertCountEquals(0)
        shot("offline")
    }

    @Test
    @OptIn(ExperimentalRoborazziApi::class)
    fun `entering a result sends the scores`() {
        open("Summer doubles")
        shot("double")
        openReadyMatch()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("3")
        fields[1].performTextInput("3")
        compose.onNodeWithText("Elimination matches need a winner.").assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onAllNodes(hasContentDescription("Raise the score", substring = true)).onFirst().performClick()
        captureScreenRoboImage("build/outputs/roborazzi/score.png")
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { calls.any { it.startsWith("PUT tournaments/$DOUBLE/matches/") } }
        assertTrue(calls.last { it.startsWith("PUT") }.endsWith("""{"scoreA":4,"scoreB":3,"force":false}"""))
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Match result").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `changing a result that later ones depend on asks first`() {
        open("Summer doubles")
        val done = compose.onAllNodes(
            hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription),
        ).onFirst()
        val matches = Regex("tournaments/$DOUBLE/matches/\\d+")
        done.performClick()
        waitForText("Match result")
        val id = fixtureMatchId()
        answers["PUT tournaments/$DOUBLE/matches/$id"] =
            MockResponse.Builder().code(409).body(ocs("""{"message":"Later","matchIds":[1,2]}""", 409)).build()
        compose.onNodeWithText("Clear result").performClick()
        waitForText("Results of 2 later matches")
        answers.clear()
        compose.onNodeWithText("Clear this and later results").performClick()
        compose.waitUntil(10_000) { calls.count { matches.containsMatchIn(it) } == 2 }
        assertTrue(calls.last { it.startsWith("PUT") }.endsWith("""{"scoreA":null,"scoreB":null,"force":true}"""))
    }

    private fun fixtureMatchId(): Long {
        val detail = AppJson.decodeFromString(
            TournamentDetail.serializer(), fixture("double"),
        )
        return detail.matches.first { it.isDone }.id
    }

    private fun openReadyMatch() {
        val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
        val ready = hasClickAction() and hasText("Night Shift") and
            !SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)
        list.performScrollToNode(hasAnyDescendant(ready))
        compose.onAllNodes(ready).onFirst().performClick()
        waitForText("Match result")
    }

    @Test
    fun `viewers can look but not change`() {
        answers["GET tournaments/$DOUBLE"] = ok(fixture("double").replace("\"permission\": \"owner\"", "\"permission\": \"view\"").replace("\"ExampleToken\"", "null"))
        open("Summer doubles")
        compose.onAllNodesWithContentDescription("More options").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Share").assertCountEquals(0)
        compose.onAllNodes(hasClickAction() and hasText("Otters")).assertCountEquals(0)
    }

    @Test
    fun `editors cannot delete`() {
        answers["GET tournaments/$DOUBLE"] = ok(fixture("double").replace("\"permission\": \"owner\"", "\"permission\": \"edit\""))
        open("Summer doubles")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Back to draft").assertIsDisplayed()
        compose.onAllNodesWithText("Delete tournament").assertCountEquals(0)
    }

    @Test
    fun `deleting asks first and returns to the list`() {
        answers["DELETE tournaments/$DOUBLE"] = ok("[]")
        open("Summer doubles")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Delete tournament").performClick()
        compose.onNodeWithText("Delete").performClick()
        waitForCall("DELETE tournaments/$DOUBLE")
        waitForText("My tournaments")
    }

    @Test
    fun `a draft can be reseeded by dragging and by menu`() {
        openDraft()
        shot("draft")
        val ids = DRAFT_IDS
        // Drag the first row's handle down past the second one.
        val row = compose.onNodeWithText("Alice").fetchSemanticsNode().boundsInRoot
        val density = compose.density.density
        val handleX = 400 * density - (4 + 48 + 12 + 24) * density
        compose.onRoot().performTouchInput {
            down(Offset(handleX, row.center.y))
            repeat(14) { moveBy(Offset(0f, 5 * density)) }
            up()
        }
        waitForCall("PUT tournaments/$CUP/seeding {\"order\":[${ids[1]},${ids[0]},${ids.drop(2).joinToString(",")}]}")

        compose.waitForIdle()
        calls.clear()
        compose.onAllNodesWithContentDescription("More options")[3].performClick()
        compose.onNodeWithText("Move up").performClick()
        compose.waitUntil(10_000) { calls.any { it.startsWith("PUT tournaments/$CUP/seeding") } }
    }

    @Test
    fun `a new seeding that could not be saved is undone`() {
        answers["PUT tournaments/$CUP/seeding"] =
            MockResponse.Builder().code(400).body(ocs("""{"message":"Not now"}""", 400)).build()
        openDraft()
        fun top(name: String) = compose.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.top
        compose.onAllNodesWithContentDescription("More options")[1].performClick()
        compose.onNodeWithText("Move down").performClick()
        waitForText("Not now")
        compose.waitForIdle()
        assertTrue(top("Alice") < top("Falcons"))
    }

    private fun openDraft() {
        cup = "draft"
        answers["GET tournaments"] = ok(fixture("list").replaceFirst("\"running\"", "\"draft\""))
        open("Spring cornhole cup")
        waitForText("Start tournament")
    }

    @Test
    fun `participants can be added from the directory and as guests`() {
        openDraft()
        compose.onNodeWithText("Add participants").performClick()
        waitForText("Crew")
        compose.onNodeWithText("Bob").performClick()
        waitForCall("POST tournaments/$CUP/participants {\"kind\":\"user\",\"ref\":\"bob\"}")
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("Zoe")
        shot("add_participants")
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Add “Zoe” as a guest") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Add “Zoe” as a guest").performClick()
        waitForCall("POST tournaments/$CUP/participants {\"kind\":\"guest\",\"displayName\":\"Zoe\",\"members\":[]}")
    }

    @Test
    fun `creating opens the new tournament`() {
        cup = "draft"
        answers["POST tournaments"] = ok(fixture("draft"))
        launch()
        waitForText("Office league")
        compose.onNodeWithContentDescription("New tournament").performClick()
        compose.onNodeWithText("Create").assertIsNotEnabled()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Chess")
        compose.onNodeWithText("Round robin").performClick()
        shot("create")
        compose.onNodeWithText("Create").performClick()
        waitForText("Start tournament")
        assertTrue(calls.any { it.startsWith("""POST tournaments {"name":"Chess","description":"","type":"round_robin"""") })
    }

    @Test
    fun `sharing changes people and the link`() {
        open("Summer doubles")
        compose.onNodeWithContentDescription("Share").performClick()
        compose.onNodeWithText("$base/index.php/apps/tournaments/s/ExampleToken").assertIsDisplayed()
        shot("share")
        compose.onNodeWithText("crew").performClick()
        compose.onNodeWithText("Can view").performClick()
        waitForCall("POST tournaments/$DOUBLE/shares {\"type\":\"group\",\"with\":\"crew\",\"permission\":\"view\"}")
        compose.waitForIdle()
        compose.onNodeWithText("Remove public link").performClick()
        waitForCall("DELETE tournaments/$DOUBLE/public-link")
    }

    @Test
    fun `round robin shows schedule and standings`() {
        open("Office league")
        waitForText("sits out this round")
        shot("schedule")
        compose.onNodeWithText("Standings").performClick()
        compose.onNodeWithText("Pts", useUnmergedTree = true).assertExists()
        shot("standings")
    }

    @Test
    fun `support links open in the browser`() {
        launch()
        waitForText("Office league")
        compose.onNodeWithContentDescription("Support the project").performClick()
        for (name in listOf("Patreon", "Buy Me a Coffee", "PayPal", "Venmo", "Cash App")) {
            compose.onNodeWithText(name).assertIsDisplayed()
        }
        shot("support")
        compose.onNodeWithText("Cash App").performClick()
        val intent: Intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("https://cash.app/\$mccarjac", intent.dataString)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("My tournaments").assertIsDisplayed()
    }

    @Test
    fun `dark bracket`() {
        open("Spring cornhole cup", dark = true)
        shot("single_dark")
    }

    @Test
    @Config(qualifiers = TABLET)
    fun `tablets show the list beside the tournament`() {
        launch()
        waitForText("Office league")
        compose.onNodeWithText("No tournament selected").assertIsDisplayed()
        compose.onNodeWithText("Summer doubles").performClick()
        waitForText("Winners bracket")
        compose.onNodeWithText("My tournaments").assertIsDisplayed()
        shot("tablet")
    }

    @Test
    fun `signing in goes through the browser`() {
        answers["GET status.php"] = MockResponse.Builder().body("""{"installed":true}""").build()
        answers["POST index.php/login/v2"] =
            MockResponse.Builder().body("""{"poll":{"token":"t","endpoint":"x"},"login":"$base/flow"}""").build()
        answers["POST index.php/login/v2/poll"] =
            MockResponse.Builder().body("""{"server":"$base","loginName":"alice","appPassword":"pw"}""").build()
        launch(signedIn = false)
        shot("sign_in")
        compose.onNode(hasSetTextAction()).performTextInput(base)
        compose.onNodeWithText("Sign in").performClick()
        // The test server only speaks http, so the warning has to be confirmed.
        compose.onNodeWithText("Connect anyway").performClick()
        waitForText("Office league")
        val intent: Intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("$base/flow", intent.dataString)
        assertEquals("alice", graph.accounts.state.value.active!!.loginName)
    }

    private companion object {
        const val CUP = 2
        const val DOUBLE = 3
        const val ROBIN = 4
        val DRAFT_IDS = Regex("\"id\": (\\d+),\\s+\"kind\"").findAll(fixture("draft")).map { it.groupValues[1] }.toList()
    }
}
