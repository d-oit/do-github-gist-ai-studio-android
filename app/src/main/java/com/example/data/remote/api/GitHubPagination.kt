package com.example.data.remote.api

/**
 * GitHub REST API v3 pagination configuration and RFC 8288 `Link` header parser.
 *
 * GitHub enforces `page >= 1` and `1 <= per_page <= 100` (defaulting to `30`).
 */
object GitHubPagination {
  const val MIN_PAGE: Int = 1
  const val MIN_PER_PAGE: Int = 1
  const val DEFAULT_PER_PAGE: Int = 30
  const val MAX_PER_PAGE: Int = 100
  const val PREFETCH_SCROLL_THRESHOLD: Int = 4

  val SUPPORTED_PER_PAGE_OPTIONS: List<Int> = listOf(10, 20, 30, 50, 100)

  fun sanitizePage(page: Int): Int = page.coerceAtLeast(MIN_PAGE)

  fun sanitizePerPage(perPage: Int): Int = perPage.coerceIn(MIN_PER_PAGE, MAX_PER_PAGE)
}

/** Parsed pagination page numbers extracted from a GitHub REST API RFC 8288 `Link` header. */
data class GitHubPageLinks(
  val nextPage: Int? = null,
  val prevPage: Int? = null,
  val firstPage: Int? = null,
  val lastPage: Int? = null,
) {
  val hasNextPage: Boolean
    get() = nextPage != null

  val hasAnyLink: Boolean
    get() = nextPage != null || prevPage != null || firstPage != null || lastPage != null
}

/**
 * Parses GitHub API RFC 8288 `Link` headers such as:
 * `<https://api.github.com/gists?page=2&per_page=30>; rel="next",
 * <https://api.github.com/gists?page=5&per_page=30>; rel="last"`
 */
object GitHubLinkHeaderParser {
  private val LINK_ENTRY_REGEX = Regex("""<([^>]+)>\s*;\s*rel\s*=\s*"([^"]+)"""")
  private val PAGE_QUERY_REGEX = Regex("""(?:[?&])page=(\d+)""")

  fun parse(linkHeader: String?): GitHubPageLinks {
    if (linkHeader.isNullOrBlank()) return GitHubPageLinks()

    var nextPage: Int? = null
    var prevPage: Int? = null
    var firstPage: Int? = null
    var lastPage: Int? = null

    LINK_ENTRY_REGEX.findAll(linkHeader).forEach { match ->
      val url = match.groupValues[1]
      val rel = match.groupValues[2].lowercase()
      val pageNum = PAGE_QUERY_REGEX.find(url)?.groupValues?.getOrNull(1)?.toIntOrNull()
      if (pageNum != null && pageNum >= GitHubPagination.MIN_PAGE) {
        when (rel) {
          "next" -> nextPage = pageNum
          "prev" -> prevPage = pageNum
          "first" -> firstPage = pageNum
          "last" -> lastPage = pageNum
        }
      }
    }

    return GitHubPageLinks(
      nextPage = nextPage,
      prevPage = prevPage,
      firstPage = firstPage,
      lastPage = lastPage,
    )
  }

  /**
   * Resolves whether additional pages exist on GitHub. When a valid `Link` header is present,
   * `rel="next"` is authoritative (avoiding false positives when total gists is an exact multiple
   * of `per_page`). Otherwise falls back to checking whether a full page was returned.
   */
  fun resolveHasMorePages(linkHeader: String?, fetchedCount: Int, perPage: Int): Boolean {
    val parsed = parse(linkHeader)
    return if (parsed.hasAnyLink) {
      parsed.hasNextPage
    } else {
      fetchedCount >= GitHubPagination.sanitizePerPage(perPage)
    }
  }
}
