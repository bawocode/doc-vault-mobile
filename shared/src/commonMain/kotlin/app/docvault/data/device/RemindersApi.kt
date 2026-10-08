package app.docvault.data.device

import app.docvault.data.remote.apiCall
import app.docvault.data.remote.bodyOrThrow
import app.docvault.data.remote.jsonBody
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.put
import kotlinx.serialization.Serializable

@Serializable
data class ReminderDto(
    val id: String,
    val documentId: String? = null,
    val factId: String? = null,
    val title: String,
    val dueDate: String,
    val leadDays: Int,
    val notifyAt: String,
    /** active | done | cancelled */
    val status: String,
    val snoozedUntil: String? = null,
    val updatedAt: String = "",
)

@Serializable data class ReminderListDto(val items: List<ReminderDto>)

@Serializable
data class SaveReminderRequest(
    val documentId: String?,
    val factId: String?,
    val title: String,
    val dueDate: String,
    val leadDays: Int,
    val notifyAt: String,
    val status: String = "active",
    val snoozedUntil: String? = null,
)

/** `/v1/reminders`: the account's reminders, so every phone shows (and notifies) the same ones. */
class RemindersApi(private val client: HttpClient) {
    suspend fun list(): List<ReminderDto> = apiCall { client.get("v1/reminders") }.bodyOrThrow<ReminderListDto>().items

    suspend fun save(id: String, body: SaveReminderRequest): ReminderDto =
        apiCall { client.put("v1/reminders/$id") { jsonBody(body) } }.bodyOrThrow()

    suspend fun delete(id: String) {
        apiCall { client.delete("v1/reminders/$id") }
    }
}
