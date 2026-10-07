package app.docvault.data.device

/** Platform background work for device features: periodic folder checks and reminder notifications. */
interface DeviceScheduler {
    /** About every 6 hours while enabled: look in watched folders, notify when new documents are there. */
    fun scheduleFolderChecks(enabled: Boolean)
    fun scheduleReminder(r: Reminder, body: String)
    fun cancelReminder(id: String)
}

/** Platforms without background scheduling yet (iOS for now): checks run only while the app is open. */
object NoDeviceScheduler : DeviceScheduler {
    override fun scheduleFolderChecks(enabled: Boolean) = Unit
    override fun scheduleReminder(r: Reminder, body: String) = Unit
    override fun cancelReminder(id: String) = Unit
}
