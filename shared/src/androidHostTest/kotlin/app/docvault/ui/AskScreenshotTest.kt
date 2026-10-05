package app.docvault.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.docvault.data.ask.AnswerState
import app.docvault.data.ask.AskEvent
import app.docvault.data.ask.AskSuggestionDto
import app.docvault.data.ask.BasedOnDto
import app.docvault.data.ask.CheckedDocumentDto
import app.docvault.data.ask.ConversationDto
import app.docvault.data.ask.RetrievedDto
import app.docvault.data.ask.ScopeDto
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.ui.ask.AskHomeContent
import app.docvault.ui.ask.AskHomeState
import app.docvault.ui.ask.ConversationContent
import app.docvault.ui.ask.ConversationState
import app.docvault.ui.ask.Turn
import app.docvault.ui.theme.DocVaultTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual baselines for Ask (SCR-p28–31): home, cited answer with a gap, streaming, not found, connection lost. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class AskScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { DocVaultTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("src/androidHostTest/screenshots/$name.png")
    }

    private val finance = CategoryDto("c2", "Finance", "finance", "wallet", null, 1, 12)
    private fun doc(id: String, title: String) = DocumentDto(
        id = id, title = title, titleSource = "user", originalFilename = "$title.pdf", fileType = "pdf", mimeType = "application/pdf",
        sizeBytes = 1_000_000, sha256 = id.repeat(64).take(64), pageCount = 9, status = "ready", stage = "done",
        summaryStatus = "done", indexStatus = "done", createdAt = "2026-09-28T10:00:00.000Z", updatedAt = "2026-09-28T10:00:00.000Z",
    )
    private val docs = listOf(doc("d1", "Home Insurance Policy"), doc("d2", "Lease Agreement — Flat 4B"), doc("d3", "Employment Contract"))

    private fun cite(i: Int, docId: String, title: String, page: Int, heading: String, quote: String) =
        AskEvent.Cite(i, "c$i", docId, title, page, quote, listOf(heading), listOf(0, 40))

    private val answered: AnswerState = listOf(
        AskEvent.Start("m1", 4, 2),
        AskEvent.Text("Your excess is ₦250,000 per claim, except glass breakage, which has no excess."),
        cite(1, "d1", "Home Insurance Policy", 3, "2 What you pay", "An excess of ₦250,000 applies to each claim under this policy, except claims for glass breakage where no excess is payable."),
        AskEvent.Text(" The policy renews on 1 September 2027 unless you cancel in writing at least 14 days before."),
        cite(2, "d1", "Home Insurance Policy", 7, "5 Renewal", "This policy runs for 12 months and renews on 1 September 2027 unless you cancel in writing at least 14 days before that date."),
        AskEvent.Gap("the policy doesn't say whether the excess changes at renewal."),
        AskEvent.End("complete", BasedOnDto(4, 2)),
    ).fold(AnswerState()) { s, e -> s.reduce(e) }.copy(
        retrieved = listOf(RetrievedDto(1, "c1", "d1", true), RetrievedDto(2, "c2", "d1", true), RetrievedDto(3, "c3", "d1", false), RetrievedDto(4, "c4", "d2", false)),
    )

    private fun conversation(state: ConversationState, dark: Boolean = false, name: String) = snap(name, dark) {
        ConversationContent(state, docs, listOf(finance), {}, {}, {}, { _, _ -> }, {}, {}, {})
    }

    @Test fun home() = snap("ask_home") {
        AskHomeContent(
            AskHomeState(
                suggestions = listOf(
                    AskSuggestionDto("What does \"Home Insurance Policy\" cover, and what is the excess?", "d1"),
                    AskSuggestionDto("How much notice do I need to give under \"Lease Agreement — Flat 4B\"?", "d2"),
                ),
                recent = listOf(
                    ConversationDto("k1", ScopeDto.All, "How do I force-restart the Nova X2?", "2026-09-28T10:00:00.000Z", "2026-09-28T10:00:00.000Z"),
                    ConversationDto("k2", ScopeDto.category("c2"), "Is the budget on track in the Q3 report?", "2026-09-29T10:00:00.000Z", "2026-09-29T10:00:00.000Z"),
                ),
            ),
            docs, listOf(finance), {}, {}, {},
        )
    }

    @Test fun answerWithCitationsAndGap() = conversation(
        ConversationState(loading = false, scope = ScopeDto.category("c2"), turns = listOf(Turn("t1", "What's my excess and when does the policy renew?", answered))),
        name = "ask_answer",
    )

    @Test fun answerDark() = conversation(
        ConversationState(loading = false, scope = ScopeDto.category("c2"), turns = listOf(Turn("t1", "What's my excess and when does the policy renew?", answered))),
        dark = true, name = "ask_answer_dark",
    )

    @Test fun streaming() = conversation(
        ConversationState(loading = false, turns = listOf(Turn("t1", "When does my lease end?", AnswerState(messageId = "m2", passageCount = 4, documentCount = 2)))),
        name = "ask_streaming",
    )

    @Test fun notFound() = conversation(
        ConversationState(
            loading = false, scope = ScopeDto.category("c2"),
            turns = listOf(
                Turn(
                    "t1", "What's the interest rate on my car loan?",
                    listOf(
                        AskEvent.Start("m3", 3, 3),
                        AskEvent.End("not_found", BasedOnDto(3, 3), listOf(CheckedDocumentDto("d2", "Lease Agreement — Flat 4B"), CheckedDocumentDto("d3", "Employment Contract"))),
                    ).fold(AnswerState()) { s, e -> s.reduce(e) },
                ),
            ),
        ),
        name = "ask_not_found",
    )

    @Test fun connectionLost() = conversation(
        ConversationState(
            loading = false,
            turns = listOf(
                Turn(
                    "t1", "Is the Atlas budget on track?",
                    listOf(
                        AskEvent.Start("m4", 3, 1),
                        AskEvent.Text("Spend is 6 % under forecast as of the end of September."),
                        cite(1, "d3", "Q3 Project Report", 11, "Budget", "Spend is 6 percent under forecast."),
                        AskEvent.Text(" Although the two-week slip in the data layer"),
                    ).fold(AnswerState()) { s, e -> s.reduce(e) }.interrupted(),
                ),
            ),
            connectionLost = true,
        ),
        name = "ask_connection_lost",
    )
}
