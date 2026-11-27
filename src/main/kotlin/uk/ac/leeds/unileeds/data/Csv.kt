package uk.ac.leeds.unileeds.data

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

/** Minimal CSV reading/writing: commas, double quotes and "" escapes. One record per line. */
object Csv {
    fun parseLine(line: String): List<String> {
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    cells.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        cells.add(current.toString())
        return cells
    }

    fun escape(value: String): String {
        val clean = value.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(',') || clean.contains('"')) {
            "\"" + clean.replace("\"", "\"\"") + "\""
        } else {
            clean
        }
    }
}

/** One CSV file used as a table. Every row is a map from column name to value. */
class CsvTable(private val file: Path, private val headers: List<String>) {

    @Synchronized
    fun readAll(): List<Map<String, String>> {
        if (!Files.exists(file)) return emptyList()
        val lines = Files.readAllLines(file, UTF_8).filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val header = Csv.parseLine(lines[0]).map { it.trim() }
        return lines.drop(1).map { line ->
            val cells = Csv.parseLine(line)
            header.mapIndexed { index, name -> name to (cells.getOrNull(index) ?: "") }.toMap()
        }
    }

    @Synchronized
    fun writeAll(rows: List<Map<String, String>>) {
        file.parent?.let { Files.createDirectories(it) }
        val text = buildString {
            append(headers.joinToString(",") { Csv.escape(it) })
            append('\n')
            for (row in rows) {
                append(headers.joinToString(",") { Csv.escape(row[it] ?: "") })
                append('\n')
            }
        }
        Files.writeString(file, text, UTF_8)
    }

    @Synchronized
    fun append(row: Map<String, String>) {
        writeAll(readAll() + row)
    }

    @Synchronized
    fun update(transform: (List<Map<String, String>>) -> List<Map<String, String>>) {
        writeAll(transform(readAll()))
    }
}
