package app.docvault.data.device

import app.docvault.platform.DeviceFile
import app.docvault.platform.Ymd
import app.docvault.ui.viewer.civilFromDays
import app.docvault.ui.viewer.labelOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeviceFeaturesTest {
    @Test fun findsDatesWrittenTheWaysDocumentsWriteThem() {
        val found = DateFinder.find(
            "Gas Bill Payment",
            "A £61.10 gas bill is due by 2 November 2026 for British Gas.",
            "Policy renews on Nov 30, 2026; the 2nd of December 2026 is the cut-off.",
            "Issued 2026-10-01. Pay before 15/01/2027.",
        )
        assertEquals(listOf(Ymd(2026, 11, 2), Ymd(2026, 11, 30), Ymd(2026, 12, 2), Ymd(2026, 10, 1), Ymd(2027, 1, 15)), found.map { it.date })
        assertEquals("A £61.10 gas bill is due by 2 November 2026", found[0].context)
    }

    @Test fun ignoresImpossibleDatesAndRepeats() {
        assertTrue(DateFinder.find("31 February 2026 and 32/01/2026 and 2026-13-01").isEmpty())
        assertEquals(1, DateFinder.find("Due 2 Nov 2026.", "Reminder: due 02/11/2026").size, "the same day once")
    }

    @Test fun reminderLabelsComeFromTheWordsBeforeTheDate() {
        assertEquals("due", labelOf("A £61.10 gas bill is due by 2 November 2026"))
        assertEquals("expires", labelOf("Your passport expires 3 March 2028"))
        assertEquals("date", labelOf("Meeting 4 May 2027"))
        assertEquals("due", labelOf("2027 requiring GBP 182.40 to be paid by 15 January 2027"))
    }

    @Test fun datePickerDaysBecomeCalendarDates() {
        assertEquals(Ymd(1970, 1, 1), civilFromDays(0))
        assertEquals(Ymd(2026, 11, 2), civilFromDays(20_759))
        assertEquals(Ymd(2024, 2, 29), civilFromDays(19_782))
    }

    @Test fun onlyFilesNotOfferedBeforeAreNew_newestFirst_onceEach() {
        fun f(uri: String, at: Long) = DeviceFile(uri, "$uri.pdf", 1, "application/pdf", at, "Bills")
        val files = listOf(f("a", 1), f("b", 3), f("c", 2), f("b", 3))
        assertEquals(listOf("b", "c"), DeviceImporter.newOnly(files, seen = setOf("a")).map { it.uri })
    }

    @Test fun theSameFileThroughTwoSourcesOrAlreadyInTheLibraryIsNotOfferedAgain() {
        val viaFolder = DeviceFile("content://tree/x/Bill.pdf", "Bill.pdf", 706, "application/pdf", 1_000_500, "Bills")
        val viaPhone = DeviceFile("file:///sdcard/Bills/Bill.pdf", "Bill.pdf", 706, "application/pdf", 1_000_900, "Bills")
        assertEquals(1, DeviceImporter.newOnly(listOf(viaFolder, viaPhone), emptySet()).size, "one entry for one file")
        assertTrue(DeviceImporter.newOnly(listOf(viaPhone), setOf(DeviceImporter.identity(viaFolder))).isEmpty(), "dismissed through the folder")
        assertTrue(DeviceImporter.newOnly(listOf(viaPhone), emptySet(), setOf(DeviceImporter.libraryKey("bill.pdf", 706))).isEmpty(), "already uploaded")
    }
}
