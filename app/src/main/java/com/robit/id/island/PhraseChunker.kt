package com.robit.id.island

/**
 * Splits long text into short, readable phrases along word boundaries so
 * HyperIsland displays smooth phrase-by-phrase updates instead of choppy
 * character-by-character marquee notifications.
 */
object PhraseChunker {
    fun splitIntoPhrases(text: String, maxChars: Int = 20): List<String> {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return emptyList()
        val limit = maxChars.coerceAtLeast(4)
        if (clean.length <= limit) return listOf(clean)

        val words = clean.split(' ')
        val out = ArrayList<String>()
        val cur = StringBuilder()

        for (word in words) {
            if (cur.isEmpty()) {
                if (word.length <= limit) {
                    cur.append(word)
                } else {
                    // Single word longer than limit: split defensively so it never overflows
                    var idx = 0
                    while (idx < word.length) {
                        val end = (idx + limit).coerceAtMost(word.length)
                        out.add(word.substring(idx, end))
                        idx = end
                    }
                }
            } else if (cur.length + 1 + word.length <= limit) {
                cur.append(' ').append(word)
            } else {
                out.add(cur.toString())
                cur.setLength(0)
                if (word.length <= limit) {
                    cur.append(word)
                } else {
                    var idx = 0
                    while (idx < word.length) {
                        val end = (idx + limit).coerceAtMost(word.length)
                        out.add(word.substring(idx, end))
                        idx = end
                    }
                }
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}
