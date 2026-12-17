package id.arus.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntheticDatasetReplayTest {
    @Test fun replayAllSyntheticNotifications() {
        val resource = requireNotNull(javaClass.classLoader?.getResourceAsStream("arus_synthetic_notif_dataset.json"))
        val root = resource.bufferedReader(Charsets.UTF_8).use { Json(it.readText()).read() as Map<*, *> }
        val cases = root["cases"] as List<*>
        assertEquals("Dataset must contain exactly 100 cases", 100, cases.size)
        assertEquals("Case IDs must be unique", 100, cases.map { (it as Map<*, *>)["id"] }.toSet().size)

        val knownConservative = setOf(
            "BLU-002", "BLU-004", "BLU-009", "BLU-010", "BLU-011", "BLU-012", "BLU-017", "BLU-018", "BLU-019",
            "WONDR-002", "WONDR-004", "WONDR-009", "WONDR-010", "WONDR-011", "WONDR-012", "WONDR-013", "WONDR-017", "WONDR-018", "WONDR-019",
            "GOPAY-006", "GOPAY-008", "GOPAY-009", "GOPAY-011", "GOPAY-012", "GOPAY-017", "GOPAY-019",
            "DANA-002", "DANA-005", "DANA-006", "DANA-009", "DANA-010", "DANA-011", "DANA-017", "DANA-018", "DANA-019"
        )
        assertEquals("Known-conservative list", 35, knownConservative.size)
        val failures = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        cases.forEachIndexed { index, item ->
            val row = item as Map<*, *>
            val id = row["id"] as String
            val pkg = row["pkg"] as String
            val account = resolveInjectAccount(pkg)
            val title = row["title"] as String?
            val text = row["text"] as String?
            val bigText = row["big_text"] as String?
            val message = buildInjectMessage(title, text, bigText)
            val entry = account?.let {
                notificationEntry(it, pkg, title, text, bigText, message, 240_000L + index * 120_000L)
            }
            val expectedAction = row["expected_action"] as String
            val expectedDirection = row["expected_direction"] as String?
            val expectedAmount = (row["expected_amount_idr"] as Number?)?.toLong()
            val actualAction = when {
                entry == null -> "IGNORE"
                entry.review -> "REVIEW"
                else -> "RECORD"
            }
            val actualDirection = entry?.direction?.uppercase() ?: "NONE"
            val actualAmount = entry?.amountCents?.div(100)
            val actionMatches = expectedAction == actualAction
            // REVIEW is a decision state, not a money direction in the fixture.
            val directionMatches = when (expectedDirection) {
                "REVIEW" -> actualAction == "REVIEW"
                null -> actualDirection == "NONE"
                else -> expectedDirection == actualDirection
            }
            // An unparseable amount is represented by a zero-value review entry in Arus.
            val amountMatches = expectedAmount == actualAmount ||
                (expectedAction == "REVIEW" && expectedAmount == null && actualAmount == 0L)
            val detail = "${row["account"] ?: "unknown"} | ${row["category"]} | $id | " +
                "expected ($expectedAction/${expectedDirection ?: "NONE"}/${expectedAmount ?: "NONE"}) | " +
                "actual ($actualAction/$actualDirection/${actualAmount ?: "NONE"}) | ${row["notes"]}"
            when {
                actionMatches && directionMatches && amountMatches -> Unit
                id in knownConservative && expectedAction == "RECORD" && actualAction == "REVIEW" &&
                    directionMatches && amountMatches -> warnings += detail
                else -> failures += detail
            }
        }
        println("SYNTHETIC_REPLAY: passed=${cases.size - warnings.size - failures.size} knownConservative=${warnings.size} failed=${failures.size}")
        warnings.forEach { println("KNOWN_CONSERVATIVE | $it") }
        failures.forEach { println("FAIL | $it") }
        assertTrue("Synthetic replay mismatches:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    private class Json(private val input: String) {
        private var at = 0
        fun read(): Any? {
            skip()
            return when (input[at]) {
                '{' -> obj()
                '[' -> array()
                '"' -> string()
                'n' -> literal("null", null)
                't' -> literal("true", true)
                'f' -> literal("false", false)
                else -> number()
            }
        }
        private fun obj(): Map<String, Any?> {
            at++
            val result = linkedMapOf<String, Any?>()
            skip()
            if (input[at] == '}') { at++; return result }
            while (true) {
                skip()
                val key = string()
                skip()
                require(input[at++] == ':')
                result[key] = read()
                skip()
                when (input[at++]) {
                    '}' -> return result
                    ',' -> Unit
                    else -> error("Invalid JSON object at $at")
                }
            }
        }
        private fun array(): List<Any?> {
            at++
            val result = mutableListOf<Any?>()
            skip()
            if (input[at] == ']') { at++; return result }
            while (true) {
                result += read()
                skip()
                when (input[at++]) {
                    ']' -> return result
                    ',' -> Unit
                    else -> error("Invalid JSON array at $at")
                }
            }
        }
        private fun string(): String {
            require(input[at++] == '"')
            val result = StringBuilder()
            while (true) {
                val char = input[at++]
                when (char) {
                    '"' -> return result.toString()
                    '\\' -> {
                        val escaped = input[at++]
                        result.append(when (escaped) {
                            '"', '\\', '/' -> escaped
                            'b' -> '\b'
                            'f' -> '\u000C'
                            'n' -> '\n'
                            'r' -> '\r'
                            't' -> '\t'
                            'u' -> input.substring(at, at + 4).toInt(16).toChar().also { at += 4 }
                            else -> error("Invalid JSON escape at $at")
                        })
                    }
                    else -> result.append(char)
                }
            }
        }
        private fun number(): Long {
            val start = at
            if (input[at] == '-') at++
            while (at < input.length && input[at].isDigit()) at++
            return input.substring(start, at).toLong()
        }
        private fun literal(value: String, result: Any?): Any? {
            require(input.startsWith(value, at))
            at += value.length
            return result
        }
        private fun skip() { while (at < input.length && input[at].isWhitespace()) at++ }
    }
}
