package app.docvault

import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.util.Log
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * ADR-0011 spike (OQ-24): offline keyword search needs SQLite FTS5 with bm25() ranking and a
 * diacritic-folding tokenizer. Checks (1) what the platform SQLite offers on this API level and
 * (2) that the bundled SQLite (androidx.sqlite:sqlite-bundled) provides it everywhere.
 */
@RunWith(AndroidJUnit4::class)
class Fts5SpikeTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun reportPlatformSqliteFts5Support() {
        val db = SQLiteDatabase.create(null)
        val version = db.rawQuery("select sqlite_version()", null).use { it.moveToFirst(); it.getString(0) }
        val fts5 = runCatching { db.execSQL("create virtual table t using fts5(x)") }.isSuccess
        Log.i("Fts5Spike", "platform API=${Build.VERSION.SDK_INT} sqlite=$version fts5=$fts5")
        db.close()
        // Informational only: the decision must not depend on the platform build.
    }

    @Test
    fun bundledSqliteProvidesFts5Bm25AndDiacriticFolding() {
        val file = File(ctx.cacheDir, "fts5-spike.db").apply { delete() }
        val conn = BundledSQLiteDriver().open(file.path)
        try {
            val version = conn.prepare("select sqlite_version()").use { it.step(); it.getText(0) }
            conn.execSQL(
                "create virtual table card_fts using fts5(title, summary, tokenize = 'unicode61 remove_diacritics 2')",
            )
            conn.execSQL("insert into card_fts values ('Home Insurance Policy', 'excess of 250,000 per claim; glass excess none')")
            conn.execSQL("insert into card_fts values ('Employment Contract', 'thirty days notice after probation')")
            conn.execSQL("insert into card_fts values ('Café receipts', 'expenses for the excess baggage')")

            // bm25 ranking: the document mentioning "excess" most strongly ranks first.
            val ranked = mutableListOf<String>()
            conn.prepare("select title from card_fts where card_fts match 'excess' order by bm25(card_fts)").use {
                while (it.step()) ranked += it.getText(0)
            }
            assertEquals(listOf("Home Insurance Policy", "Café receipts"), ranked)

            // remove_diacritics 2: "cafe" matches "Café".
            val folded = conn.prepare("select count(*) from card_fts where card_fts match 'cafe'").use { it.step(); it.getLong(0) }
            assertEquals(1L, folded)

            // Prefix query for type-ahead search.
            val prefix = conn.prepare("select count(*) from card_fts where card_fts match 'proba*'").use { it.step(); it.getLong(0) }
            assertEquals(1L, prefix)

            assertTrue(version.isNotEmpty())
            Log.i("Fts5Spike", "bundled API=${Build.VERSION.SDK_INT} sqlite=$version fts5=true bm25=true diacritics=true")
        } finally {
            conn.close()
            file.delete()
        }
    }
}
