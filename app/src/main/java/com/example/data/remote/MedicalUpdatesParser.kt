package com.example.data.remote

import com.example.domain.updates.MedicalUpdateDeduplicator
import com.example.domain.updates.MedicalUpdateDraft
import com.example.domain.updates.MedicalUpdateStudyType
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

object MedicalUpdatesParser {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val mapType = Types.newParameterizedType(
        Map::class.java,
        String::class.java,
        Any::class.java
    )
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)

    private val htmlTagRegex = Regex("<[^>]+>")

    fun parsePubMedEsearchIds(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        val root = mapAdapter.fromJson(json) ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        val esearchResult = root["esearchresult"] as? Map<String, Any?> ?: return emptyList()
        val idList = esearchResult["idlist"] as? List<*> ?: return emptyList()
        return idList.mapNotNull { it?.toString()?.trim()?.takeIf { id -> id.isNotEmpty() } }
    }

    fun parsePubMedXml(
        xml: String,
        sourceId: String,
        topicKeys: Set<String>,
        fetchedAtMillis: Long
    ): List<MedicalUpdateDraft> {
        if (xml.isBlank()) return emptyList()

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            try {
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            } catch (_: Exception) {
            }
            try {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            } catch (_: Exception) {
            }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val articleNodes = doc.getElementsByTagName("PubmedArticle")
        val drafts = mutableListOf<MedicalUpdateDraft>()

        for (i in 0 until articleNodes.length) {
            val articleEl = articleNodes.item(i) as? Element ?: continue
            val medlineEl = firstChildElement(articleEl, "MedlineCitation") ?: continue
            val pmid = directChildText(medlineEl, "PMID")
            val innerArticleEl = firstChildElement(medlineEl, "Article") ?: continue

            val title = directChildText(innerArticleEl, "ArticleTitle")
                .replace(Regex("\\s+"), " ")
                .trim()
                .removeSuffix(".")
            if (title.isBlank()) continue

            val journalEl = firstChildElement(innerArticleEl, "Journal")
            val journalTitle = journalEl?.let {
                directChildText(it, "Title").ifBlank { directChildText(it, "ISOAbbreviation") }
            }.orEmpty().ifBlank { directChildText(medlineEl, "MedlineTA") }

            val pubDateEl = journalEl?.let { firstChildElement(it, "JournalIssue") }
                ?.let { firstChildElement(it, "PubDate") }
            val publishedDate = parsePubMedDate(pubDateEl)

            val authors = parsePubMedAuthors(firstChildElement(innerArticleEl, "AuthorList"))

            val pubTypeListEl = firstChildElement(innerArticleEl, "PublicationTypeList")
            val pubTypes = childElements(pubTypeListEl, "PublicationType")
                .mapNotNull { it.textContent?.trim()?.takeIf { s -> s.isNotEmpty() } }

            val pubmedDataEl = firstChildElement(articleEl, "PubmedData")
            val articleIdListEl = pubmedDataEl?.let { firstChildElement(it, "ArticleIdList") }
            var doi = ""
            for (idEl in childElements(articleIdListEl, "ArticleId")) {
                if (idEl.getAttribute("IdType").equals("doi", ignoreCase = true)) {
                    doi = MedicalUpdateDeduplicator.normalizeDoi(idEl.textContent.orEmpty())
                    if (doi.isNotEmpty()) break
                }
            }
            if (doi.isEmpty()) {
                for (eloc in childElements(innerArticleEl, "ELocationID")) {
                    if (eloc.getAttribute("EIdType").equals("doi", ignoreCase = true)) {
                        doi = MedicalUpdateDeduplicator.normalizeDoi(eloc.textContent.orEmpty())
                        if (doi.isNotEmpty()) break
                    }
                }
            }

            val url = when {
                pmid.isNotBlank() -> "https://pubmed.ncbi.nlm.nih.gov/$pmid/"
                doi.isNotBlank() -> "https://doi.org/$doi"
                else -> ""
            }

            val studyType = MedicalUpdateStudyType.fromPublicationTypeTags(pubTypes)
            val isGuideline = studyType == MedicalUpdateStudyType.GUIDELINE
            val isRetracted = MedicalUpdateStudyType.isRetractionFromTags(pubTypes)

            drafts.add(
                MedicalUpdateDraft(
                    title = title,
                    authors = authors.ifBlank { "Authors indexed in PubMed" },
                    journalOrSource = journalTitle.ifBlank { "PubMed Indexed Journal" },
                    publishedDate = publishedDate,
                    doi = doi,
                    pmid = pmid,
                    url = url,
                    sourceId = sourceId,
                    studyType = studyType,
                    isGuideline = isGuideline,
                    isRetractionFlag = isRetracted,
                    topicKeys = topicKeys,
                    fetchedAtMillis = fetchedAtMillis
                )
            )
        }
        return drafts
    }

    fun parseEuropePmcJson(
        json: String,
        sourceId: String,
        topicKeys: Set<String>,
        fetchedAtMillis: Long
    ): List<MedicalUpdateDraft> {
        if (json.isBlank()) return emptyList()
        val root = mapAdapter.fromJson(json) ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        val resultList = root["resultList"] as? Map<String, Any?> ?: return emptyList()
        val results = resultList["result"] as? List<*> ?: return emptyList()

        val drafts = mutableListOf<MedicalUpdateDraft>()
        for (rawItem in results) {
            @Suppress("UNCHECKED_CAST")
            val item = rawItem as? Map<String, Any?> ?: continue
            val rawTitle = item["title"]?.toString().orEmpty()
            val title = rawTitle.replace(htmlTagRegex, "").replace(Regex("\\s+"), " ").trim().removeSuffix(".")
            if (title.isBlank()) continue

            val doi = MedicalUpdateDeduplicator.normalizeDoi(item["doi"]?.toString().orEmpty())
            val pmid = item["pmid"]?.toString()?.trim().orEmpty()
            val pmcid = item["pmcid"]?.toString()?.trim().orEmpty()
            val authors = item["authorString"]?.toString()?.trim().orEmpty()
                .ifBlank { "Authors listed in Europe PMC" }
            val journal = item["journalTitle"]?.toString()?.trim().orEmpty()
                .ifBlank { "Europe PMC" }
            val pubDate = item["firstPublicationDate"]?.toString()?.trim().orEmpty()
                .ifBlank { item["pubYear"]?.toString()?.trim().orEmpty() }

            @Suppress("UNCHECKED_CAST")
            val pubTypeObj = item["pubTypeList"] as? Map<String, Any?>
            val pubTypesRaw = pubTypeObj?.get("pubType")
            val pubTypes: List<String> = when (pubTypesRaw) {
                is List<*> -> pubTypesRaw.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                is String -> listOfNotNull(pubTypesRaw.trim().takeIf { it.isNotEmpty() })
                else -> emptyList()
            }

            val studyType = MedicalUpdateStudyType.fromPublicationTypeTags(pubTypes)
            val isGuideline = studyType == MedicalUpdateStudyType.GUIDELINE
            val isRetracted = MedicalUpdateStudyType.isRetractionFromTags(pubTypes)

            val url = when {
                pmcid.isNotBlank() -> "https://europepmc.org/article/PMC/$pmcid"
                pmid.isNotBlank() -> "https://europepmc.org/article/MED/$pmid"
                doi.isNotBlank() -> "https://doi.org/$doi"
                else -> "https://europepmc.org/"
            }

            drafts.add(
                MedicalUpdateDraft(
                    title = title,
                    authors = authors,
                    journalOrSource = journal,
                    publishedDate = pubDate,
                    doi = doi,
                    pmid = pmid,
                    url = url,
                    sourceId = sourceId,
                    studyType = studyType,
                    isGuideline = isGuideline,
                    isRetractionFlag = isRetracted,
                    topicKeys = topicKeys,
                    fetchedAtMillis = fetchedAtMillis
                )
            )
        }
        return drafts
    }

    private fun parsePubMedDate(pubDateEl: Element?): String {
        if (pubDateEl == null) return ""
        val year = directChildText(pubDateEl, "Year")
        val month = directChildText(pubDateEl, "Month")
        val day = directChildText(pubDateEl, "Day")
        if (year.isNotBlank()) {
            val normMonth = normalizeMonth(month)
            val normDay = day.padStart(2, '0').takeIf { day.all { c -> c.isDigit() } && day.isNotBlank() } ?: day
            return listOfNotNull(
                year,
                normMonth.takeIf { it.isNotBlank() },
                normDay.takeIf { it.isNotBlank() }
            ).joinToString("-")
        }
        val medlineDate = directChildText(pubDateEl, "MedlineDate")
        return medlineDate.trim()
    }

    private fun normalizeMonth(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        if (t.all { it.isDigit() }) return t.padStart(2, '0')
        return when (t.lowercase()) {
            "jan", "january" -> "01"
            "feb", "february" -> "02"
            "mar", "march" -> "03"
            "apr", "april" -> "04"
            "may" -> "05"
            "jun", "june" -> "06"
            "jul", "july" -> "07"
            "aug", "august" -> "08"
            "sep", "sept", "september" -> "09"
            "oct", "october" -> "10"
            "nov", "november" -> "11"
            "dec", "december" -> "12"
            else -> t
        }
    }

    private fun parsePubMedAuthors(authorListEl: Element?): String {
        if (authorListEl == null) return ""
        val authors = mutableListOf<String>()
        for (authorEl in childElements(authorListEl, "Author")) {
            val last = directChildText(authorEl, "LastName")
            val initials = directChildText(authorEl, "Initials")
            val collective = directChildText(authorEl, "CollectiveName")
            when {
                last.isNotBlank() && initials.isNotBlank() -> authors.add("$last $initials")
                last.isNotBlank() -> authors.add(last)
                collective.isNotBlank() -> authors.add(collective)
            }
        }
        return if (authors.size > 6) {
            authors.take(6).joinToString(", ") + ", et al."
        } else {
            authors.joinToString(", ")
        }
    }

    private fun firstChildElement(parent: Element, tagName: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && (node as Element).tagName == tagName) {
                return node
            }
        }
        return null
    }

    private fun childElements(parent: Element?, tagName: String): List<Element> {
        if (parent == null) return emptyList()
        val list = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && (node as Element).tagName == tagName) {
                list.add(node)
            }
        }
        return list
    }

    private fun directChildText(parent: Element, tagName: String): String =
        firstChildElement(parent, tagName)?.textContent?.trim().orEmpty()
}
