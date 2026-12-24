package com.example.domain.model

/**
 * PR-022 — one tappable research link from the case route.
 *
 * `url` is `https` on an allowlisted host by the time it reaches the UI ([com.example.domain.vision.CaseFusionRules]
 * re-checks what the gateway filtered), and `source` says where it came from: `"model"` for a link the
 * engine returned, `"search"` for a live PubMed/Europe PMC query the server generated from the case's own
 * words. The distinction matters to a reader — a search is not a study — so it is carried in the record
 * rather than inferred from the shape of the URL.
 */
data class CaseResearchLink(
    val title: String,
    val url: String,
    val source: String = ""
)
