package com.alanhar.journal.data.repository

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.withContext
import okio.Buffer
import java.io.File
import java.net.URI
import java.util.Locale

/**
 * 7-Tier Global Medical Evidence & Authority Taxonomy covering all 376 verified institutions,
 * specialty societies, peer-reviewed journals, indexing archives, and guideline portals.
 */
enum class GlobalAuthorityTier(
    val tierNumber: Int,
    val labelEn: String,
    val labelAr: String
) {
    TIER_1_GOV_HTA(
        tierNumber = 1,
        labelEn = "Tier 1 • Gov / WHO / HTA",
        labelAr = "المستوى 1 • هيئات حكومية وعالمية"
    ),
    TIER_2_CRITICAL_CARDIO_SURGERY(
        tierNumber = 2,
        labelEn = "Tier 2 • Critical Care & Surgery Society",
        labelAr = "المستوى 2 • جمعيات العناية الحرجة والقلب"
    ),
    TIER_3_SPECIALTY_SOCIETIES(
        tierNumber = 3,
        labelEn = "Tier 3 • Subspecialty Society",
        labelAr = "المستوى 3 • جمعيات التخصصات الدقيقة"
    ),
    TIER_4_NURSING_SAFETY_QUALITY(
        tierNumber = 4,
        labelEn = "Tier 4 • Nursing, Quality & Safety",
        labelAr = "المستوى 4 • التمريض وسلامة المرضى"
    ),
    TIER_5_TOP_JOURNALS(
        tierNumber = 5,
        labelEn = "Tier 5 • Premier Peer-Reviewed Journal",
        labelAr = "المستوى 5 • مجلة طبية محكّمة رائدة"
    ),
    TIER_6_INDEXING_DATABASES(
        tierNumber = 6,
        labelEn = "Tier 6 • Indexing & Trial Registry",
        labelAr = "المستوى 6 • قواعد البيانات والتجارب"
    ),
    TIER_7_GUIDELINE_INTEGRITY(
        tierNumber = 7,
        labelEn = "Tier 7 • Official Guideline & Integrity Portal",
        labelAr = "المستوى 7 • بوابات الإرشادات ونزاهة البحث"
    )
}

data class GlobalMedicalAuthority(
    val id: Int,
    val name: String,
    val nameAr: String,
    val scope: String,
    val scopeAr: String,
    val url: String,
    val normalizedHost: String,
    val rawCategory: String,
    val tier: GlobalAuthorityTier
) {
    fun displayName(isArabic: Boolean): String = if (isArabic) nameAr else name
    fun displayScope(isArabic: Boolean): String = if (isArabic) scopeAr else scope
    fun tierLabel(isArabic: Boolean): String = if (isArabic) tier.labelAr else tier.labelEn
}

data class GlobalRegistrySnapshot(
    val vaultName: String,
    val totalSourcesCount: Int,
    val edition: String,
    val sources: List<GlobalMedicalAuthority>,
    val countByTier: Map<GlobalAuthorityTier, Int>
)

/**
 * Lazy, thread-safe, Dispatchers.IO loader and authority matcher for the 376-source
 * Global Medical Registry (`app/src/main/assets/global_376_medical_registry.json`).
 * Zero external JSON libraries required (uses platform org.json for 60 FPS startup).
 */
object GlobalMedicalRegistryLoader {

    private const val ASSET_FILE_NAME = "global_376_medical_registry.json"

    private val loadMutex = Mutex()

    @Volatile
    private var cachedSnapshot: GlobalRegistrySnapshot? = null

    @Volatile
    private var sourcesByNameLower: Map<String, GlobalMedicalAuthority> = emptyMap()

    @Volatile
    private var sourcesByHost: Map<String, List<GlobalMedicalAuthority>> = emptyMap()

    private val AGGREGATOR_HOSTS = setOf(
        "pubmed.ncbi.nlm.nih.gov",
        "pmc.ncbi.nlm.nih.gov",
        "ncbi.nlm.nih.gov",
        "europepmc.org",
        "doi.org",
        "dx.doi.org",
        "crossref.org",
        "openalex.org",
        "semanticscholar.org",
        "doaj.org",
        "unpaywall.org"
    )

    private val ARABIC_NAME_OVERRIDES: Map<String, String> = mapOf(
        "WHO" to "منظمة الصحة العالمية (WHO)",
        "WHO - EMRO" to "منظمة الصحة العالمية – شرق المتوسط",
        "CDC" to "مراكز مكافحة الأمراض (CDC)",
        "FDA" to "هيئة الغذاء والدواء الأمريكية (FDA)",
        "NIH" to "المعاهد الوطنية للصحة (NIH)",
        "NLM" to "المكتبة الوطنية للطب (NLM)",
        "NICE" to "المعهد الوطني للتميز الصحي (NICE)",
        "SIGN" to "الشبكة الاسكتلندية للإرشادات (SIGN)",
        "ECDC" to "المركز الأوروبي لمكافحة الأمراض (ECDC)",
        "EMA" to "وكالة الأدوية الأوروبية (EMA)",
        "SFDA" to "الهيئة العامة للغذاء والدواء السعودية (SFDA)",
        "Saudi MOH" to "وزارة الصحة السعودية",
        "SCCM" to "جمعية طب العناية المركزة (SCCM)",
        "ESICM" to "الجمعية الأوروبية للعناية المركزة (ESICM)",
        "ATS" to "الجمعية الأمريكية لأمراض الصدر (ATS)",
        "ERS" to "الجمعية الأوروبية للجهاز التنفسي (ERS)",
        "CHEST" to "الكلية الأمريكية لأطباء الصدر (CHEST)",
        "BTS" to "الجمعية البريطانية لأمراض الصدر (BTS)",
        "AARC" to "الجمعية الأمريكية للرعاية التنفسية (AARC)",
        "GOLD" to "المبادرة العالمية لمرض الانسداد الرئوي (GOLD)",
        "GINA" to "المبادرة العالمية للربو (GINA)",
        "ELSO" to "منظمة دعم الحياة خارج الجسم (ELSO)",
        "ILCOR" to "اللجنة الدولية للإنعاش (ILCOR)",
        "ERC" to "المجلس الأوروبي للإنعاش (ERC)",
        "ACC" to "الكلية الأمريكية لأمراض القلب (ACC)",
        "AHA" to "جمعية القلب الأمريكية (AHA)",
        "ESC" to "الجمعية الأوروبية لأمراض القلب (ESC)",
        "ACS" to "الكلية الأمريكية للجراحين (ACS)",
        "ACP" to "الكلية الأمريكية للأطباء (ACP)",
        "KDIGO" to "مؤسسة إرشادات أمراض الكلى العالمية (KDIGO)",
        "AASLD" to "الجمعية الأمريكية لدراسة أمراض الكبد (AASLD)",
        "EASL" to "الجمعية الأوروبية لدراسة الكبد (EASL)",
        "ADA" to "الجمعية الأمريكية للسكري (ADA)",
        "Endocrine Society" to "جمعية الغدد الصماء العالمية",
        "IDSA" to "جمعية الأمراض المعدية الأمريكية (IDSA)",
        "ESCMID" to "الجمعية الأوروبية للأمراض المعدية (ESCMID)",
        "ASH" to "الجمعية الأمريكية لأمراض الدم (ASH)",
        "ASCO" to "الجمعية الأمريكية لعلم الأورام (ASCO)",
        "NCCN" to "الشبكة الوطنية الشاملة للسرطان (NCCN)",
        "AAP" to "الأكاديمية الأمريكية لطب الأطفال (AAP)",
        "ACOG" to "الكلية الأمريكية لأمراض النساء والتوليد (ACOG)",
        "AAN" to "الأكاديمية الأمريكية لطب الأعصاب (AAN)",
        "ANA" to "جمعية الممرضين الأمريكية (ANA)",
        "AACN" to "جمعية ممرضي العناية الحرجة (AACN)",
        "ISMP" to "معهد ممارسات الدواء الآمن (ISMP)",
        "Joint Commission" to "اللجنة المشتركة لاعتماد المستشفيات (JCI)",
        "NEJM" to "مجلة نيو إنغلاند الطبية (NEJM)",
        "The Lancet" to "مجلة ذا لانسيت (The Lancet)",
        "The Lancet Respiratory" to "مجلة لانسيت للطب التنفسي",
        "The Lancet Infectious" to "مجلة لانسيت للأمراض المعدية",
        "The Lancet Oncology" to "مجلة لانسيت للأورام",
        "The Lancet Neurology" to "مجلة لانسيت للأعصاب",
        "JAMA" to "مجلة الجمعية الطبية الأمريكية (JAMA)",
        "The BMJ" to "المجلة الطبية البريطانية (BMJ)",
        "Annals of Internal Medicine" to "حوليات الطب الباطني (Annals)",
        "Critical Care (BMC)" to "مجلة العناية الحرجة (Critical Care)",
        "Intensive Care Medicine" to "مجلة طب العناية المركزة (ICM)",
        "Critical Care Medicine" to "مجلة طب العناية الحرجة (CCM)",
        "AJRCCM" to "المجلة الأمريكية لطب التنفس والعناية الحرجة (AJRCCM)",
        "ERJ" to "المجلة الأوروبية للجهاز التنفسي (ERJ)",
        "CHEST Journal" to "مجلة CHEST لأمراض الصدر والعناية الحرجة",
        "Respiratory Care" to "مجلة الرعاية التنفسية (Respiratory Care)",
        "Cochrane Database (CDSR)" to "مكتبة كوكرين للمراجعات المنهجية",
        "JACC" to "مجلة الكلية الأمريكية للقلب (JACC)",
        "Circulation" to "مجلة Circulation لأمراض القلب",
        "European Heart Journal" to "مجلة القلب الأوروبية (EHJ)",
        "Kidney International" to "مجلة الكلى الدولية (Kidney Int)",
        "Hepatology" to "مجلة أمراض الكبد (Hepatology)",
        "Journal of Hepatology" to "المجلة الأوروبية لأمراض الكبد",
        "Diabetes Care" to "مجلة رعاية السكري (Diabetes Care)",
        "CID" to "مجلة الأمراض المعدية السريرية (CID)",
        "Blood" to "مجلة أمراض الدم (Blood)",
        "JCO" to "مجلة علم الأورام السريري (JCO)",
        "Surviving Sepsis Campaign" to "حملة النجاة من الإنتان (SSC)",
        "PubMed" to "قاعدة PubMed الطبية",
        "Europe PMC" to "أرشيف Europe PMC المفتوح",
        "Cochrane Library" to "مكتبة كوكرين العالمية"
    )

    /**
     * Maps common MEDLINE / PubMed journal abbreviations and full titles to canonical source names in the 376 registry.
     */
    private val JOURNAL_AND_ORG_ALIASES: Map<String, String> = mapOf(
        "n engl j med" to "NEJM",
        "new england journal of medicine" to "NEJM",
        "nejm" to "NEJM",
        "lancet" to "The Lancet",
        "the lancet" to "The Lancet",
        "lancet respir med" to "The Lancet Respiratory",
        "the lancet respiratory medicine" to "The Lancet Respiratory",
        "lancet infect dis" to "The Lancet Infectious",
        "the lancet infectious diseases" to "The Lancet Infectious",
        "lancet oncol" to "The Lancet Oncology",
        "the lancet oncology" to "The Lancet Oncology",
        "lancet neurol" to "The Lancet Neurology",
        "the lancet neurology" to "The Lancet Neurology",
        "lancet child adolesc health" to "The Lancet Child Health",
        "lancet public health" to "The Lancet Public Health",
        "jama" to "JAMA",
        "journal of the american medical association" to "JAMA",
        "jama surg" to "JAMA Surgery",
        "jama surgery" to "JAMA Surgery",
        "jama pediatr" to "JAMA Pediatrics",
        "jama pediatrics" to "JAMA Pediatrics",
        "bmj" to "The BMJ",
        "the bmj" to "The BMJ",
        "british medical journal" to "The BMJ",
        "ann intern med" to "Annals of Internal Medicine",
        "annals of internal medicine" to "Annals of Internal Medicine",
        "plos med" to "PLOS Medicine",
        "plos medicine" to "PLOS Medicine",
        "crit care" to "Critical Care (BMC)",
        "critical care" to "Critical Care (BMC)",
        "intensive care med" to "Intensive Care Medicine",
        "intensive care medicine" to "Intensive Care Medicine",
        "crit care med" to "Critical Care Medicine",
        "critical care medicine" to "Critical Care Medicine",
        "ann intensive care" to "Annals of Intensive Care",
        "annals of intensive care" to "Annals of Intensive Care",
        "am j respir crit care med" to "AJRCCM",
        "ajrccm" to "AJRCCM",
        "eur respir j" to "ERJ",
        "european respiratory journal" to "ERJ",
        "erj" to "ERJ",
        "chest" to "CHEST Journal",
        "chest journal" to "CHEST Journal",
        "respir care" to "Respiratory Care",
        "respiratory care" to "Respiratory Care",
        "thorax" to "Thorax",
        "am j crit care" to "AJCC",
        "cochrane database syst rev" to "Cochrane Database (CDSR)",
        "cochrane" to "Cochrane Database (CDSR)",
        "euro surveill" to "Eurosurveillance",
        "eurosurveillance" to "Eurosurveillance",
        "mmwr" to "MMWR",
        "j am coll cardiol" to "JACC",
        "jacc" to "JACC",
        "circulation" to "Circulation",
        "eur heart j" to "European Heart Journal",
        "european heart journal" to "European Heart Journal",
        "heart rhythm" to "Heart Rhythm",
        "ann emerg med" to "Annals of Emergency Med",
        "anesthesiology" to "Anesthesiology",
        "br j anaesth" to "BJA",
        "ann surg" to "Annals of Surgery",
        "br j surg" to "BJS",
        "brain" to "Brain",
        "neurology" to "Neurology",
        "pediatrics" to "Pediatrics",
        "am j obstet gynecol" to "AJOG",
        "kidney int" to "Kidney International",
        "kidney international" to "Kidney International",
        "j am soc nephrol" to "JASN",
        "jasn" to "JASN",
        "gastroenterology" to "Gastroenterology",
        "gut" to "Gut",
        "hepatology" to "Hepatology",
        "j hepatol" to "Journal of Hepatology",
        "journal of hepatology" to "Journal of Hepatology",
        "diabetes care" to "Diabetes Care",
        "j clin endocrinol metab" to "JCEM",
        "clin infect dis" to "CID",
        "clinical infectious diseases" to "CID",
        "blood" to "Blood",
        "j clin oncol" to "JCO",
        "journal of clinical oncology" to "JCO",
        "ann oncol" to "Annals of Oncology",
        "ann rheum dis" to "ARD",
        "br j dermatol" to "BJD",
        "am j psychiatry" to "AJP",
        "ophthalmology" to "Ophthalmology",
        "laryngoscope" to "The Laryngoscope",
        "eur urol" to "European Urology",
        "radiology" to "Radiology",
        "clin chem" to "Clinical Chemistry",
        "clin nutr" to "Clinical Nutrition",
        "world health organization" to "WHO",
        "who" to "WHO",
        "centers for disease control" to "CDC",
        "cdc" to "CDC",
        "fda" to "FDA",
        "nice" to "NICE",
        "sfda" to "SFDA",
        "surviving sepsis campaign" to "Surviving Sepsis Campaign",
        "ssc" to "Surviving Sepsis Campaign",
        "sccm" to "SCCM",
        "esicm" to "ESICM",
        "ats" to "ATS",
        "ers" to "ERS",
        "gold" to "GOLD",
        "gina" to "GINA",
        "acc" to "ACC",
        "aha" to "AHA",
        "esc" to "ESC",
        "kdigo" to "KDIGO",
        "aasld" to "AASLD",
        "easl" to "EASL",
        "idsa" to "IDSA",
        "escmid" to "ESCMID",
        "nccn" to "NCCN",
        "asco" to "ASCO",
        "ada" to "ADA",
        "aap" to "AAP",
        "acog" to "ACOG",
        "aan" to "AAN",
        "elso" to "ELSO"
    )

    fun getCachedOrNull(): GlobalRegistrySnapshot? = cachedSnapshot

    suspend fun loadFromAssetsOnIo(context: Context?): GlobalRegistrySnapshot {
        cachedSnapshot?.let { return it }
        return loadMutex.withLock {
            cachedSnapshot?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                val jsonText = readAssetJson(context)
                val parsed = parseRegistryJson(jsonText)
                rebuildIndexes(parsed)
                cachedSnapshot = parsed
                parsed
            }
        }
    }

    /**
     * Synchronous cache-first lookup for UI rendering once preloaded on Dispatchers.IO.
     * In JVM tests where context is null and cache isn't warm yet, loads from local asset file safely.
     */
    fun matchAuthorityForArticle(
        articleUrl: String,
        journalTitle: String,
        meshKeywords: List<String> = emptyList(),
        context: Context? = null
    ): GlobalMedicalAuthority? {
        val snapshot = cachedSnapshot ?: run {
            if (context == null) {
                val parsed = parseRegistryJson(readAssetJson(null))
                rebuildIndexes(parsed)
                cachedSnapshot = parsed
                parsed
            } else {
                return null
            }
        }
        if (snapshot.sources.isEmpty()) return null

        val normJournal = normalizeIdentifier(journalTitle)
        val urlHost = extractNormalizedHost(articleUrl)
        val normKeywords = meshKeywords.map { normalizeIdentifier(it) }.filter { it.isNotBlank() }

        // 1. Exact MEDLINE journal/society alias or direct source name match on journalTitle
        if (normJournal.isNotBlank()) {
            JOURNAL_AND_ORG_ALIASES[normJournal]?.let { canonical ->
                sourcesByNameLower[canonical.lowercase(Locale.ROOT)]?.let { return it }
            }
            sourcesByNameLower[normJournal]?.let { return it }

            // Check prefix/sub-title match (e.g. "ATS Clinical Practice Guideline (2024)", "NEJM Catalyst")
            val journalWithoutParen = normJournal.substringBefore("(").trim()
            JOURNAL_AND_ORG_ALIASES[journalWithoutParen]?.let { canonical ->
                sourcesByNameLower[canonical.lowercase(Locale.ROOT)]?.let { return it }
            }
            sourcesByNameLower[journalWithoutParen]?.let { return it }

            // Match longest alias appearing as whole phrase inside journalTitle
            val matchedJournalAlias = JOURNAL_AND_ORG_ALIASES.entries
                .asSequence()
                .filter { (alias, _) -> alias.length >= 3 && containsWholeWordOrPhrase(normJournal, alias) }
                .sortedByDescending { it.key.length }
                .firstOrNull()
            if (matchedJournalAlias != null) {
                sourcesByNameLower[matchedJournalAlias.value.lowercase(Locale.ROOT)]?.let { return it }
            }
        }

        // 2. Non-aggregator URL host match (e.g., nejm.org, thelancet.com, kdigo.org, who.int, nice.org.uk)
        if (urlHost.isNotBlank() && urlHost !in AGGREGATOR_HOSTS) {
            findByHost(urlHost)?.let { return it }
        }

        // 3. Authoritative organization / guideline body match in meshKeywords or journalTitle tokens
        val keywordBag = (normKeywords + listOfNotNull(normJournal.takeIf { it.isNotBlank() })).distinct()
        for (kw in keywordBag) {
            JOURNAL_AND_ORG_ALIASES[kw]?.let { canonical ->
                sourcesByNameLower[canonical.lowercase(Locale.ROOT)]?.let { return it }
            }
            sourcesByNameLower[kw]?.let { return it }
        }
        for (kw in keywordBag) {
            val matched = JOURNAL_AND_ORG_ALIASES.entries
                .asSequence()
                .filter { (alias, _) -> alias.length >= 3 && containsWholeWordOrPhrase(kw, alias) }
                .sortedByDescending { it.key.length }
                .firstOrNull()
            if (matched != null) {
                sourcesByNameLower[matched.value.lowercase(Locale.ROOT)]?.let { return it }
            }
        }

        // 4. Direct match against any of the 376 source names (for long names >= 5 chars)
        val combinedMeta = "$normJournal ${normKeywords.joinToString(" ")}".trim()
        if (combinedMeta.isNotBlank()) {
            snapshot.sources.firstOrNull { src ->
                val srcNorm = normalizeIdentifier(src.name)
                srcNorm.length >= 5 && containsWholeWordOrPhrase(combinedMeta, srcNorm)
            }?.let { return it }
        }

        // 5. Fallback to aggregator host match (PubMed, Europe PMC, PMC, Crossref, OpenAlex, DOAJ)
        if (urlHost.isNotBlank()) {
            findByHost(urlHost)?.let { return it }
        }

        return null
    }

    private fun findByHost(host: String): GlobalMedicalAuthority? {
        sourcesByHost[host]?.firstOrNull()?.let { return it }
        // Suffix match (e.g., publications.ersnet.org -> ersnet.org or sub.who.int -> who.int)
        val parts = host.split('.')
        if (parts.size >= 2) {
            val rootDomain = parts.takeLast(2).joinToString(".")
            sourcesByHost[rootDomain]?.firstOrNull()?.let { return it }
            sourcesByHost.entries.firstOrNull { (k, _) ->
                k == rootDomain || k.endsWith(".$rootDomain") || host.endsWith(".$k")
            }?.value?.firstOrNull()?.let { return it }
        }
        return null
    }

    private fun resolveTier(id: Int): GlobalAuthorityTier = when (id) {
        in 1..47 -> GlobalAuthorityTier.TIER_1_GOV_HTA
        in 48..98 -> GlobalAuthorityTier.TIER_2_CRITICAL_CARDIO_SURGERY
        in 99..176 -> GlobalAuthorityTier.TIER_3_SPECIALTY_SOCIETIES
        in 177..226 -> GlobalAuthorityTier.TIER_4_NURSING_SAFETY_QUALITY
        in 227..310 -> GlobalAuthorityTier.TIER_5_TOP_JOURNALS
        in 311..342 -> GlobalAuthorityTier.TIER_6_INDEXING_DATABASES
        else -> GlobalAuthorityTier.TIER_7_GUIDELINE_INTEGRITY
    }

    private fun parseRegistryJson(rawJson: String): GlobalRegistrySnapshot {
        if (rawJson.isBlank()) {
            return GlobalRegistrySnapshot(
                vaultName = "Al-Anhar Master Global Medical Directory & Evidence Registry",
                totalSourcesCount = 0,
                edition = "",
                sources = emptyList(),
                countByTier = emptyMap()
            )
        }
        var vaultName = "Al-Anhar Master Global Medical Directory"
        var edition = ""
        var declaredTotal: Int? = null
        val list = ArrayList<GlobalMedicalAuthority>(384)

        val buffer = Buffer().writeUtf8(rawJson)
        val reader = JsonReader.of(buffer)
        reader.isLenient = true
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "vault_name" -> vaultName = if (reader.peek() == JsonReader.Token.NULL) { reader.nextNull<Unit>(); vaultName } else reader.nextString()
                "edition" -> edition = if (reader.peek() == JsonReader.Token.NULL) { reader.nextNull<Unit>(); "" } else reader.nextString()
                "total_sources_count" -> declaredTotal = if (reader.peek() == JsonReader.Token.NULL) { reader.nextNull<Unit>(); null } else reader.nextInt()
                "sources" -> {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        var id = list.size + 1
                        var name = ""
                        var scope = ""
                        var url = ""
                        var rawCategory = ""
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "id" -> id = if (reader.peek() == JsonReader.Token.NULL) { reader.nextNull<Unit>(); id } else reader.nextInt()
                                "name" -> name = if (reader.peek() == JsonReader.Token.NULL) { reader.nextNull<Unit>(); "" } else reader.nextString().trim()
                                "scope" -> scope = if (reader.peek() == JsonReader.Token.NULL) { reader.nextNull<Unit>(); "" } else reader.nextString().trim()
                                "url" -> url = if (reader.peek() == JsonReader.Token.NULL) { reader.nextNull<Unit>(); "" } else reader.nextString().trim()
                                "category" -> rawCategory = if (reader.peek() == JsonReader.Token.NULL) { reader.nextNull<Unit>(); "" } else reader.nextString().trim()
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                        if (name.isNotEmpty()) {
                            val tier = resolveTier(id)
                            list.add(
                                GlobalMedicalAuthority(
                                    id = id,
                                    name = name,
                                    nameAr = ARABIC_NAME_OVERRIDES[name] ?: "$name (${tier.labelAr.substringAfter("• ").trim()})",
                                    scope = scope,
                                    scopeAr = scope,
                                    url = url,
                                    normalizedHost = extractNormalizedHost(url),
                                    rawCategory = rawCategory.ifBlank { tier.name },
                                    tier = tier
                                )
                            )
                        }
                    }
                    reader.endArray()
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        reader.close()

        val byTier = list.groupingBy { it.tier }.eachCount()
        return GlobalRegistrySnapshot(
            vaultName = vaultName,
            totalSourcesCount = declaredTotal ?: list.size,
            edition = edition,
            sources = list,
            countByTier = byTier
        )
    }

    private fun rebuildIndexes(snapshot: GlobalRegistrySnapshot) {
        val byName = HashMap<String, GlobalMedicalAuthority>(snapshot.sources.size * 2)
        val byHost = HashMap<String, MutableList<GlobalMedicalAuthority>>()
        for (src in snapshot.sources) {
            byName[src.name.lowercase(Locale.ROOT)] = src
            byName[normalizeIdentifier(src.name)] = src
            if (src.normalizedHost.isNotBlank()) {
                byHost.getOrPut(src.normalizedHost) { mutableListOf() }.add(src)
            }
        }
        sourcesByNameLower = byName
        sourcesByHost = byHost
    }

    private fun readAssetJson(context: Context?): String {
        if (context != null) {
            runCatching {
                return context.assets.open(ASSET_FILE_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        }
        val candidatePaths = listOf(
            "app/src/main/assets/$ASSET_FILE_NAME",
            "src/main/assets/$ASSET_FILE_NAME",
            "../app/src/main/assets/$ASSET_FILE_NAME"
        )
        for (path in candidatePaths) {
            val f = File(path)
            if (f.exists() && f.isFile) {
                return f.readText(Charsets.UTF_8)
            }
        }
        return ""
    }

    private fun extractNormalizedHost(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        return runCatching {
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
            URI(withScheme).host.orEmpty()
                .lowercase(Locale.ROOT)
                .removePrefix("www.")
                .trim()
        }.getOrDefault("")
    }

    private fun normalizeIdentifier(raw: String): String =
        raw.trim()
            .lowercase(Locale.ROOT)
            .replace('.', ' ')
            .replace(Regex("[^a-z0-9\\u0600-\\u06FF\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun containsWholeWordOrPhrase(haystack: String, needle: String): Boolean {
        if (needle.isBlank() || !haystack.contains(needle)) return false
        val regex = Regex("(^|[^a-z0-9\\u0600-\\u06FF])${Regex.escape(needle)}([^a-z0-9\\u0600-\\u06FF]|$)")
        return regex.containsMatchIn(haystack)
    }
}
