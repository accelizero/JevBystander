package io.github.nisaka520.jevbystander

import kotlin.math.abs

/** Interprets text bounds from a full portrait screenshot of a WeChat single chat. */
internal object ScreenshotDigest {
    private val keyboardRow = Regex("qwert|asdfg|zxcvb", RegexOption.IGNORE_CASE)
    private val singleKeyboardKey = Regex("^[a-zA-Z]$")

    fun build(lines: List<RawLine>, width: Int, height: Int): Digest? {
        if (height <= 0 || width.toFloat() / height !in 0.32f..0.72f) return null
        val title = lines
            .filter { it.top >= height * 0.042f && it.bottom <= height * 0.125f }
            .filter { abs(it.centerX / width - 0.5f) <= 0.15f }
            .filterNot { ScreenRules.isNoise(it.text) }
            .minByOrNull { abs(it.centerX / width - 0.5f) }
            ?: return null

        val lowerLines = lines.filter { it.top > height * 0.65f }
        if (lowerLines.any { keyboardRow.containsMatchIn(it.text.replace(" ", "")) } ||
            lowerLines.count { singleKeyboardKey.matches(it.text.trim()) } >= 6
        ) return null

        val body = lines.filter {
            it.top >= maxOf(title.bottom + height * 0.012f, height * 0.10f) &&
                it.bottom <= height * 0.91f && !ScreenRules.isNoise(it.text)
        }
        val digest = Digest(
            cleanOcr(title.text),
            joinWrappedLines(body, width).mapNotNull { line ->
                outgoing(line, width)?.let { line to it }
            }.let(ScreenRules::dedupeLines).map { (line, mine) ->
                ScreenMsg(mine, cleanOcr(line.text))
            }
        )
        return digest.takeUnless { it.isGroup || it.latestPeerMessage() == null }
    }

    private fun cleanOcr(text: String): String = ScreenRules.clean(text).trim('|', '｜').trim()

    private fun joinWrappedLines(lines: List<RawLine>, width: Int): List<RawLine> {
        val result = ArrayList<RawLine>()
        for (line in lines.sortedBy { it.top }) {
            val previous = result.lastOrNull()
            val wrapped = previous != null && abs(previous.left - line.left) <= width * 0.015f &&
                line.top - previous.bottom in 0..((line.bottom - line.top) * 0.75f).toInt()
            if (previous != null && wrapped) {
                result[result.lastIndex] = RawLine(
                    previous.text + "\n" + line.text, minOf(previous.left, line.left), previous.top,
                    maxOf(previous.right, line.right), line.bottom
                )
            } else {
                result.add(line)
            }
        }
        return result
    }

    private fun outgoing(line: RawLine, width: Int): Boolean? {
        val leftGap = line.left.toFloat() / width
        val rightGap = (width - line.right).toFloat() / width
        val couldBeIncoming = leftGap in 0.105f..0.29f
        val couldBeOutgoing = rightGap in 0.105f..0.29f
        return when {
            couldBeIncoming && couldBeOutgoing -> {
                val distanceLeft = abs(leftGap - 0.16f)
                val distanceRight = abs(rightGap - 0.16f)
                if (abs(distanceLeft - distanceRight) < 0.02f) null else distanceRight < distanceLeft
            }
            couldBeIncoming -> false
            couldBeOutgoing -> true
            else -> null
        }
    }
}
