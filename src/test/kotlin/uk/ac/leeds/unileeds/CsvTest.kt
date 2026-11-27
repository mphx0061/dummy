package uk.ac.leeds.unileeds

import uk.ac.leeds.unileeds.data.Csv
import uk.ac.leeds.unileeds.data.CsvTable
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class CsvTest {

    @Test
    fun `parses plain and quoted cells`() {
        assertEquals(listOf("a", "b", "c"), Csv.parseLine("a,b,c"))
        assertEquals(listOf("x", "hello, world", "y"), Csv.parseLine("x,\"hello, world\",y"))
        assertEquals(listOf("say \"hi\"", ""), Csv.parseLine("\"say \"\"hi\"\"\","))
    }

    @Test
    fun `escape and parse round trip`() {
        val values = listOf("simple", "with, comma", "with \"quotes\"", "")
        val line = values.joinToString(",") { Csv.escape(it) }
        assertEquals(values, Csv.parseLine(line))
    }

    @Test
    fun `newlines are flattened so one record stays on one line`() {
        assertEquals("line one line two", Csv.escape("line one\nline two"))
    }

    @Test
    fun `table writes and reads rows`() {
        val dir = Files.createTempDirectory("csvtest")
        val table = CsvTable(dir.resolve("t.csv"), listOf("id", "name"))
        table.append(mapOf("id" to "1", "name" to "Room, big"))
        table.append(mapOf("id" to "2", "name" to "Lab"))
        val rows = table.readAll()
        assertEquals(2, rows.size)
        assertEquals("Room, big", rows[0]["name"])
        table.update { all -> all.filterNot { it["id"] == "1" } }
        assertEquals(listOf("2"), table.readAll().map { it["id"] })
    }
}
