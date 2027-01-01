package com.codeskraps.freqdroid.core.local.driver

import app.cash.sqldelight.db.QueryResult
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopDatabaseDriverFactoryTest {

    private val dir = Files.createTempDirectory("freqdroid-db").toFile()
    private val file = File(dir, "freqdroid.db")

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun userVersion(): Long {
        val driver = DesktopDatabaseDriverFactory(file).createDriver()
        return try {
            driver.executeQuery(null, "PRAGMA user_version", { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getLong(0)!!)
            }, 0).value
        } finally {
            driver.close()
        }
    }

    @Test
    fun createsTheSchemaOnFirstRunAndKeepsTheFileAfter() {
        assertEquals(FreqDroidDatabase.Schema.version, userVersion())
        assertTrue(file.length() > 0)
        val size = file.length()
        // Opening it again neither re-creates nor migrates: the same version, the same file.
        assertEquals(FreqDroidDatabase.Schema.version, userVersion())
        assertEquals(size, file.length())
    }
}
