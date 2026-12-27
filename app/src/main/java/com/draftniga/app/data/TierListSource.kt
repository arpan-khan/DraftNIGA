package com.draftniga.app.data








object TierListSource {
    const val OWNER = "arpan-khan"
    const val REPOSITORY = "DraftNIGA"
    const val BRANCH = "main"
    const val FILE = "tierlist.json"

    const val RAW_URL =
        "https://raw.githubusercontent.com/$OWNER/$REPOSITORY/$BRANCH/$FILE"

    const val PAGE_URL =
        "https://github.com/$OWNER/$REPOSITORY/blob/$BRANCH/$FILE"

    const val SCHEMA = "mlbb-tierlist-export-v1"

    
    const val CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L

    private val GITHUB_PAGE = Regex(
        """^https?://(?:www\.)?github\.com/([^/]+)/([^/]+)/(?:blob|raw)/([^/]+)/(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    




    fun normalizeUrl(input: String): String {
        val url = input.trim()
        if (url.isBlank()) return url
        val match = GITHUB_PAGE.find(url.trimEnd('/')) ?: return url
        val (owner, repo, branch, path) = match.destructured
        return "https://raw.githubusercontent.com/$owner/$repo/$branch/$path"
    }
}
