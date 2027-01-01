package com.brothersmartprint.app.engine

sealed class PageRangeResult {
    data class Valid(val zeroBasedIndices: List<Int>) : PageRangeResult()
    data class Invalid(val errorMessage: String) : PageRangeResult()
}

object PageRangeParser {
    /**
     * Parses human-friendly 1-based page ranges such as "", "all", "1", "1-3, 5, 8-10"
     * into sorted, deduplicated 0-based page indices.
     */
    fun parse(input: String, totalPages: Int): PageRangeResult {
        if (totalPages <= 0) {
            return PageRangeResult.Invalid("Document has no printable pages.")
        }
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.equals("all", ignoreCase = true)) {
            return PageRangeResult.Valid((0 until totalPages).toList())
        }

        val indices = LinkedHashSet<Int>()
        val segments = trimmed.split(",")
        for (rawSegment in segments) {
            val segment = rawSegment.trim()
            if (segment.isEmpty()) {
                return PageRangeResult.Invalid("Empty segment in page range. Example: 1-3, 5")
            }
            if (segment.contains("-")) {
                val bounds = segment.split("-")
                if (bounds.size != 2) {
                    return PageRangeResult.Invalid("Invalid range '$segment'. Use start-end (e.g. 2-4).")
                }
                val start = bounds[0].trim().toIntOrNull()
                    ?: return PageRangeResult.Invalid("Invalid start page in '$segment'.")
                val end = bounds[1].trim().toIntOrNull()
                    ?: return PageRangeResult.Invalid("Invalid end page in '$segment'.")
                if (start < 1 || end < 1 || start > totalPages || end > totalPages) {
                    return PageRangeResult.Invalid("Pages in '$segment' must be between 1 and $totalPages.")
                }
                if (start > end) {
                    return PageRangeResult.Invalid("Range '$segment' start page cannot exceed end page.")
                }
                for (p in start..end) {
                    indices.add(p - 1)
                }
            } else {
                val page = segment.toIntOrNull()
                    ?: return PageRangeResult.Invalid("'$segment' is not a valid page number.")
                if (page < 1 || page > totalPages) {
                    return PageRangeResult.Invalid("Page $page is out of bounds (1-$totalPages).")
                }
                indices.add(page - 1)
            }
        }
        return PageRangeResult.Valid(indices.sorted())
    }
}
