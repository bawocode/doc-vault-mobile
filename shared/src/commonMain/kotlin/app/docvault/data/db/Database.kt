package app.docvault.data.db

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.docvault.db.DocVaultDatabase
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDatabaseType
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDriver

/** Platform-specific location of the database file (app-private storage). */
fun interface DatabasePath {
    fun resolve(name: String): String
}

/** The same bundled SQLite (with FTS5) on every platform — ADR-0011. */
fun createDatabase(path: DatabasePath): DocVaultDatabase =
    DocVaultDatabase(
        AndroidxSqliteDriver(
            driver = BundledSQLiteDriver(),
            databaseType = AndroidxSqliteDatabaseType.File(path.resolve("docvault.db")),
            schema = DocVaultDatabase.Schema,
        ),
    )
