package com.example.data.remote

import com.example.domain.model.ResearchArticle
import com.example.domain.model.SearchFilters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sprint 6 §1 — production wiring for the live chips.
 *
 * Separated from [LiveLiteratureSearch] so that class stays free of OkHttp, Firebase and raw
 * [ResearchArticle], and can therefore be executed by the headless verification probe. Only this
 * file knows the concrete client and the domain model.
 */
object LiveSearchFactory {

    fun create(clients: AcademicNetworkClients = AcademicNetworkClients()): LiveLiteratureSearch =
        LiveLiteratureSearch(
            fetch = { query, whoMsfMode ->
                val filters = SearchFilters(
                    query = if (whoMsfMode) {
                        "$query AND (WHO OR \"World Health Organization\" OR MSF)"
                    } else {
                        query
                    },
                    freeFullTextOnly = true
                )
                withContext(Dispatchers.IO) {
                    clients.searchPubMed(filters, pageSize = 8).map { it.toLiveArticle() }
                }
            }
        )

    private fun ResearchArticle.toLiveArticle() = LiveArticle(
        title = title,
        authors = authors,
        journal = journal,
        date = publicationDate,
        doi = doi,
        pmid = pmid,
        url = if (doi.isNotBlank()) "https://doi.org/$doi" else publisherUrl
    )
}
