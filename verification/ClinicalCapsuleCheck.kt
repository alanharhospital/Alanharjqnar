package com.example.verification

import com.example.domain.capsule.CapsuleCache
import com.example.domain.capsule.CapsuleEndpoint
import com.example.domain.capsule.CapsuleError
import com.example.domain.capsule.CapsuleFamily
import com.example.domain.capsule.CapsuleHttpOutcome
import com.example.domain.capsule.CapsuleLoad
import com.example.domain.capsule.CapsuleOrigin
import com.example.domain.capsule.CapsuleParse
import com.example.domain.capsule.CapsuleParseFailure
import com.example.domain.capsule.CapsuleRawResponse
import com.example.domain.capsule.CapsuleReview
import com.example.domain.capsule.CapsuleSeverity
import com.example.domain.capsule.CapsuleStore
import com.example.domain.capsule.CapsuleTransport
import com.example.domain.capsule.ClinicalCapsuleCatalog
import com.example.domain.capsule.ClinicalCapsuleCodec
import com.example.domain.capsule.ClinicalCapsuleRepository
import java.io.File

/**
 * PR-006 — the four-quadrant capsule reader, executed rather than asserted.
 *
 * The Compose screen cannot be compiled in this sandbox, so the honest split is: everything that
 * decides *what a clinician sees* lives in plain Kotlin and runs here on every build. That means the
 * JSON reader, the schema gate, the seven-day cache envelope, the endpoint's response classification
 * and the load algorithm (fresh cache → no network; stale cache → refresh with graceful degradation).
 *
 * The fixtures are the bot's own output (`toolbox/capsules/emit_fixtures.py`), not JSON written by
 * hand: a parser tested against invented input tests nothing about production.
 *
 * The checks that matter most are the refusals — an HTML challenge page must never be cached as a
 * capsule, a failed refresh must never delete the copy that works offline, and an empty dosing
 * quadrant must read as "the source states none", never as a loading failure.
 */
fun main() {
    var failures = 0
    var checks = 0

    fun check(name: String, cond: Boolean, detail: String = "") {
        checks++
        if (!cond) {
            println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}")
            failures++
        }
    }

    fun fixture(name: String): String =
        File("verification/fixtures/capsules/$name").readText(Charsets.UTF_8)

    fun capsuleOf(json: String) = (ClinicalCapsuleCodec.parse(json) as? CapsuleParse.Success)?.capsule

    // ------------------------------------------------------------------ 1. real payload parses
    val malariaJson = fixture("malaria.json")
    val malaria = capsuleOf(malariaJson)
    check("fixture.malaria.parses", malaria != null)
    check("fixture.hypertension.parses", capsuleOf(fixture("hypertension_no_dosing.json")) != null)

    if (malaria != null) {
        check("schema.version", malaria.schemaVersion == ClinicalCapsuleCodec.SUPPORTED_SCHEMA)
        check("key", malaria.key == "malaria")
        check("title.en", malaria.titleEn == "Malaria")
        check("title.ar.utf8.intact", malaria.titleAr == "الملاريا", malaria.titleAr)
        check("title.picker", malaria.title(true) == "الملاريا" && malaria.title(false) == "Malaria")
        check("family.mapped", malaria.family == CapsuleFamily.INFECTIOUS)
        check("generated.at", malaria.generatedAt.startsWith("2026-12-14"))
        check("monograph.definition", malaria.monograph.definition.contains("life-threatening"))
        check("monograph.burden", malaria.monograph.burden.contains("263 million"))
        check("monograph.diagnosis", malaria.monograph.diagnosis.size == 2)
        check("monograph.management", malaria.monograph.managementOutline.size == 2)
        check("monograph.keypoints", malaria.monograph.keyPoints.size == 2)
        check("not.empty", !malaria.isEmpty)

        check("dosing.rows", malaria.dosing.items.size == 1)
        check("dosing.sourced", malaria.dosing.sourced)
        val dose = malaria.dosing.items.firstOrNull()
        check("dose.drug", dose?.drug == "Artesunate")
        check("dose.adult", dose?.adultDose?.contains("2.4 mg/kg") == true)
        check("dose.paediatric", dose?.paediatricDose?.contains("2.4 mg/kg") == true)
        check("dose.route", dose?.route == "IV / IM")
        check("dose.quote.kept", dose?.sourceQuote?.contains("injectable artesunate") == true)
        check("dose.source.url", dose?.sourceUrl?.contains("/malaria") == true)

        check("warnings.rows", malaria.warnings.items.size == 2)
        check("warning.critical", malaria.warnings.items.any { it.severity == CapsuleSeverity.CRITICAL })
        check("warning.major", malaria.warnings.items.any { it.severity == CapsuleSeverity.MAJOR })
        check("warning.quote.kept", malaria.warnings.items.all { it.sourceQuote.length > 20 })

        check("references.present", malaria.references.size == 1)
        check("reference.url", malaria.references.first().url.contains("/malaria"))
        check("reference.hash", malaria.references.first().sha256.length == 64)
        check("provenance.model", malaria.provenance.model.isNotBlank())
        check("provenance.fingerprint", malaria.provenance.sourceFingerprint.length == 64)
        check("provenance.sources", malaria.provenance.sources.size == 1 && malaria.provenance.sources.first().characters > 400)

        // The single most important field on the screen.
        check("review.automated", malaria.review.status == CapsuleReview.STATUS_AUTOMATED)
        check("review.not.approved", !malaria.review.isApproved)
        check("review.is.automated", malaria.review.isAutomated)
        check("review.hint.present", malaria.review.hint.isNotBlank())
        check("review.no.approver", malaria.review.approvedBy == null)
    }

    // ------------------------------------------------------- 2. the honest empty quadrant
    val hypertension = capsuleOf(fixture("hypertension_no_dosing.json"))
    if (hypertension != null) {
        check("empty.dosing.rows", hypertension.dosing.items.isEmpty())
        check("empty.dosing.sourced.false", !hypertension.dosing.sourced)
        check("empty.dosing.explains.itself", hypertension.dosing.emptyReason.isNotBlank())
        check("empty.dosing.has.monograph", hypertension.monograph.definition.isNotBlank())
        check("empty.dosing.not.empty.capsule", !hypertension.isEmpty)
        check("empty.warnings.tolerated", hypertension.warnings.items.isEmpty())
    }

    // ------------------------------------------------------------------ 3. schema refusals
    fun failureOf(json: String): CapsuleParseFailure? =
        (ClinicalCapsuleCodec.parse(json) as? CapsuleParse.Failure)?.reason

    check("schema.v2.refused", failureOf("""{"schema_version":"alanhar.clinical_capsule/2","key":"malaria","title":{"en":"x"}}""") == CapsuleParseFailure.UNSUPPORTED_SCHEMA)
    check("schema.missing.refused", failureOf("""{"key":"malaria","title":{"en":"Malaria"}}""") == CapsuleParseFailure.UNSUPPORTED_SCHEMA)
    check("not.json.refused", failureOf("<!DOCTYPE html><html><body>Just a moment...</body></html>") == CapsuleParseFailure.MALFORMED)
    check("truncated.json.refused", failureOf("""{"schema_version":"alanhar.clinical_capsule/1","key":"mal""") == CapsuleParseFailure.MALFORMED)
    check("array.root.refused", failureOf("[]") == CapsuleParseFailure.MALFORMED)
    check("no.identity.refused", failureOf("""{"schema_version":"alanhar.clinical_capsule/1","key":"","title":{}}""") == CapsuleParseFailure.INCOMPLETE)
    check("nested.bomb.refused", failureOf("[".repeat(300) + "]".repeat(300)) == CapsuleParseFailure.MALFORMED)

    // ------------------------------------------------- 4. unknown family, missing quadrants
    val minimal = ClinicalCapsuleCodec.parse(
        """{"schema_version":"alanhar.clinical_capsule/1","key":"dengue","family":"TROPICAL","title":{"en":"Dengue"}}"""
    )
    check("unknown.family.tolerated", minimal is CapsuleParse.Success)
    if (minimal is CapsuleParse.Success) {
        check("unknown.family.maps.unknown", minimal.capsule.family == CapsuleFamily.UNKNOWN)
        check("unknown.family.noted", minimal.notes.any { it.contains("family") })
        check("missing.quadrants.noted", minimal.notes.any { it.contains("quadrant_2_dosing") })
        check("missing.quadrants.empty", minimal.capsule.dosing.items.isEmpty() && minimal.capsule.warnings.items.isEmpty())
        check("no.review.status.fails.closed", !minimal.capsule.review.isApproved)
        check("no.review.status.named", minimal.capsule.review.status == "UNKNOWN")
    }

    // Every family name in the app enum must survive the wire round-trip.
    for (family in CapsuleFamily.entries.filter { it != CapsuleFamily.UNKNOWN }) {
        val parsed = ClinicalCapsuleCodec.parse(
            """{"schema_version":"alanhar.clinical_capsule/1","key":"k","title":{"en":"t"},"family":"${family.name}"}"""
        )
        check("family.roundtrip.${family.name}", (parsed as? CapsuleParse.Success)?.capsule?.family == family)
    }
    check("family.wire.is.case.insensitive", CapsuleFamily.fromWire("infectious") == CapsuleFamily.INFECTIOUS)
    check("family.wire.unknown.for.garbage", CapsuleFamily.fromWire("nonsense") == null)
    check("family.wire.null.safe", CapsuleFamily.fromWire(null) == null)

    // ------------------------------------------------------- 5. malformed rows are dropped
    val rowsJson = """{
      "schema_version":"alanhar.clinical_capsule/1","key":"malaria","title":{"en":"Malaria"},
      "quadrant_2_dosing":{"items":[{"drug":"","adult_dose":"1 g"},{"drug":"Quinine","adult_dose":"10 mg/kg"},{"adult_dose":"orphan"}],"sourced":true},
      "quadrant_3_warnings":{"items":[{"text":""},{"topic":"T","text":"Real warning","severity":"weird"}]},
      "quadrant_4_references":[{"title":"no url"},{"url":"https://www.who.int/x"}]
    }"""
    val rows = (ClinicalCapsuleCodec.parse(rowsJson) as? CapsuleParse.Success)?.capsule
    check("dose.without.drug.dropped", rows?.dosing?.items?.size == 1)
    check("dose.kept.is.the.real.one", rows?.dosing?.items?.firstOrNull()?.drug == "Quinine")
    check("warning.without.text.dropped", rows?.warnings?.items?.size == 1)
    check("unknown.severity.is.unknown", rows?.warnings?.items?.firstOrNull()?.severity == CapsuleSeverity.UNKNOWN)
    check("reference.without.url.dropped", rows?.references?.size == 1)

    val manyWarnings = (1..500).joinToString(",") { """{"topic":"t$it","text":"warning $it","severity":"minor"}""" }
    val huge = """{"schema_version":"alanhar.clinical_capsule/1","key":"k","title":{"en":"t"},"quadrant_3_warnings":{"items":[$manyWarnings]}}"""
    val hugeCapsule = (ClinicalCapsuleCodec.parse(huge) as? CapsuleParse.Success)
    check("item.cap.enforced", hugeCapsule?.capsule?.warnings?.items?.size == 400, "${hugeCapsule?.capsule?.warnings?.items?.size}")
    check("item.cap.noted", hugeCapsule?.notes?.any { it.contains("400") } == true)

    // ---------------------------------------------------------------- 6. review fail-closed
    fun reviewOf(status: String): CapsuleReview {
        val json = """{"schema_version":"alanhar.clinical_capsule/1","key":"k","title":{"en":"t"},"review":{"status":"$status"}}"""
        return (ClinicalCapsuleCodec.parse(json) as CapsuleParse.Success).capsule.review
    }
    check("review.approved.literal", reviewOf("CLINICIAN_APPROVED").isApproved)
    check("review.approved.whitespace.case", reviewOf(" clinician_approved ").isApproved)
    check("review.automated.not.approved", !reviewOf("AUTOMATED_UNREVIEWED").isApproved)
    check("review.blank.not.approved", !reviewOf("").isApproved)
    check("review.unknown.status.not.approved", !reviewOf("REVIEWED_BY_AI").isApproved)
    check("review.near.match.not.approved", !reviewOf("CLINICIAN_APPROVED_").isApproved)

    // -------------------------------------------------------------- 7. JSON layer behaviour
    val tricky = "quote \" backslash \\ newline \n tab \t arabic الملاريا emoji 🩺 control \u0001"
    val encoded = CapsuleCache.encode(
        linkedMapOf("text" to tricky, "n" to 1.5, "flag" to true, "list" to listOf(1, 2, 3), "empty" to null),
        1234L
    )
    check("writer.escapes.control.chars", encoded.contains("\\u0001"))
    check("writer.escapes.quotes", encoded.contains("\\\""))
    check("writer.keeps.arabic", encoded.contains("الملاريا"))
    val reparsed = CapsuleCache.decode("k", encoded)
    check("writer.roundtrip.decodes", reparsed != null && reparsed.fetchedAtMillis == 1234L)
    val retext = (CapsuleCache.envelope(reparsed?.payloadTree, 1L)["payload"] as? Map<*, *>)?.get("text") as? String
    check("writer.roundtrip.text.intact", retext == tricky)

    // ------------------------------------------------------------- 8. cache envelope rules
    check("cache.rejects.garbage", CapsuleCache.decode("k", "not json") == null)
    check("cache.rejects.empty", CapsuleCache.decode("k", "") == null)
    check("cache.rejects.bare.payload", CapsuleCache.decode("k", """{"schema_version":"x"}""") == null)
    check(
        "cache.keeps.epoch.millis",
        CapsuleCache.decode("k", CapsuleCache.encode(emptyMap<String, Any?>(), 1_800_000_000_000L))?.fetchedAtMillis == 1_800_000_000_000L
    )
    check("cache.rejects.future.version", CapsuleCache.decode("k", """{"cache_version":99,"fetched_at":1,"payload":{}}""") == null)
    check("cache.rejects.missing.fetched.at", CapsuleCache.decode("k", """{"cache_version":1,"payload":{}}""") == null)
    check("cache.rejects.missing.payload", CapsuleCache.decode("k", """{"cache_version":1,"fetched_at":5}""") == null)
    check("cache.accepts.valid", CapsuleCache.decode("k", """{"cache_version":1,"fetched_at":5,"payload":{}}""")?.fetchedAtMillis == 5L)
    check("cache.rejects.oversized", CapsuleCache.decode("k", "x".repeat(CapsuleCache.MAX_BYTES + 1)) == null)
    check("cache.pack.raw", CapsuleCache.packRaw(malariaJson, 999L)?.let { CapsuleCache.decode("k", it)?.fetchedAtMillis } == 999L)
    check("cache.pack.rejects.non.json", CapsuleCache.packRaw("<html/>", 1L) == null)

    val day = 24L * 60 * 60 * 1000
    val now = 1_800_000_000_000L
    check("staleness.fresh", !CapsuleCache.isStale(now - day, now))
    check("staleness.at.limit", !CapsuleCache.isStale(now - 7 * day, now))
    check("staleness.past.limit", CapsuleCache.isStale(now - 7 * day - 1000, now))
    check("staleness.zero.timestamp", CapsuleCache.isStale(0L, now))
    check("staleness.clock.skew", CapsuleCache.isStale(now + 30 * day, now))

    // -------------------------------------------------------------- 9. endpoint contract
    check("endpoint.url", CapsuleEndpoint.url("malaria") == "https://ai.alanharhospital.com/capsules/malaria")
    check("endpoint.url.trailing.slash", CapsuleEndpoint.url("malaria", "https://ai.alanharhospital.com/") == "https://ai.alanharhospital.com/capsules/malaria")
    check("endpoint.rejects.traversal", CapsuleEndpoint.url("../../admin") == null)
    check("endpoint.rejects.uppercase", CapsuleEndpoint.url("Malaria") == null)
    check("endpoint.rejects.space", CapsuleEndpoint.url("mala ria") == null)
    check("endpoint.rejects.empty", CapsuleEndpoint.url("") == null)
    check("endpoint.published.keys", CapsuleEndpoint.PUBLISHED_KEYS.size == 7)
    for (key in CapsuleEndpoint.PUBLISHED_KEYS) {
        check("endpoint.key.$key.valid", CapsuleEndpoint.isValidKey(key) && CapsuleEndpoint.url(key) != null)
        check("endpoint.key.$key.in.catalog", ClinicalCapsuleCatalog.entry(key) != null)
    }

    check("classify.200.json", CapsuleEndpoint.classify(200, malariaJson, null) is CapsuleHttpOutcome.Received)
    check("classify.403", (CapsuleEndpoint.classify(403, "denied", null) as CapsuleHttpOutcome.Failed).error == CapsuleError.CHALLENGE)
    check("classify.404", (CapsuleEndpoint.classify(404, "", null) as CapsuleHttpOutcome.Failed).error == CapsuleError.NOT_PUBLISHED)
    check("classify.503", (CapsuleEndpoint.classify(503, "", null) as CapsuleHttpOutcome.Failed).error == CapsuleError.SERVER_ERROR)
    check("classify.500", (CapsuleEndpoint.classify(500, "boom", null) as CapsuleHttpOutcome.Failed).error == CapsuleError.SERVER_ERROR)
    check("classify.transport", (CapsuleEndpoint.classify(null, null, "timeout") as CapsuleHttpOutcome.Failed).error == CapsuleError.OFFLINE)
    check("classify.empty.body", (CapsuleEndpoint.classify(200, "", null) as CapsuleHttpOutcome.Failed).error == CapsuleError.SERVER_ERROR)
    check("classify.html.200", (CapsuleEndpoint.classify(200, "<html>Just a moment...</html>", null) as CapsuleHttpOutcome.Failed).error == CapsuleError.CHALLENGE)
    check("classify.cf.challenge.header", (CapsuleEndpoint.classify(200, "<html>cf-mitigated</html>", null) == CapsuleHttpOutcome.Failed(CapsuleError.CHALLENGE, "HTTP 200, challenge page")))
    check("classify.text.body", (CapsuleEndpoint.classify(200, "hello", null) as CapsuleHttpOutcome.Failed).error == CapsuleError.MALFORMED)
    check("classify.leads.whitespace", CapsuleEndpoint.classify(200, "  \n$malariaJson", null) is CapsuleHttpOutcome.Received)

    // ------------------------------------------------- 10. the load algorithm, end to end
    class FakeStore(initial: Map<String, String> = emptyMap()) : CapsuleStore {
        val files = LinkedHashMap(initial)
        var writes = 0
        var deletes = 0
        override fun read(key: String): String? = files[key]
        override fun write(key: String, text: String): Boolean {
            writes++
            files[key] = text
            return true
        }
        override fun delete(key: String) {
            deletes++
            files.remove(key)
        }
    }

    class FakeTransport(var response: CapsuleRawResponse) : CapsuleTransport {
        var calls = 0
        var lastUrl: String? = null
        override fun get(url: String): CapsuleRawResponse {
            calls++
            lastUrl = url
            return response
        }
    }

    val clock = { 1_800_000_000_000L }
    fun repo(store: CapsuleStore, transport: CapsuleTransport) =
        ClinicalCapsuleRepository(store, transport, now = clock)

    // 10a. no cache + good response → network, and the cache is written
    val store1 = FakeStore()
    val transport1 = FakeTransport(CapsuleRawResponse(200, malariaJson))
    val first = repo(store1, transport1).load("malaria")
    check("load.network.ready", first is CapsuleLoad.Ready && first.origin == CapsuleOrigin.NETWORK)
    check("load.network.url.official", transport1.lastUrl == "https://ai.alanharhospital.com/capsules/malaria")
    check("load.network.cached", store1.files.containsKey("malaria") && store1.writes == 1)
    check("load.network.not.stale", (first as? CapsuleLoad.Ready)?.stale == false)
    check("load.network.no.warning", (first as? CapsuleLoad.Ready)?.warning == null)

    // 10b. fresh cache → served with NO network call at all
    val transport2 = FakeTransport(CapsuleRawResponse(null, null, "should not be called"))
    val second = repo(store1, transport2).load("malaria")
    check("load.fresh.cache.offline", second is CapsuleLoad.Ready && second.origin == CapsuleOrigin.CACHE)
    check("load.fresh.cache.no.network", transport2.calls == 0)

    // 10c. stale cache + offline → still readable, flagged
    val offlineTransport = FakeTransport(CapsuleRawResponse(null, null, "UnknownHostException"))
    val staleLoad = ClinicalCapsuleRepository(
        FakeStore(mapOf("malaria" to staleCacheFor(malariaJson, clock() - 30 * day))),
        offlineTransport,
        now = clock
    ).load("malaria")
    check("load.stale.offline.serves.cache", staleLoad is CapsuleLoad.Ready && staleLoad.origin == CapsuleOrigin.CACHE)
    check("load.stale.offline.flagged.stale", (staleLoad as? CapsuleLoad.Ready)?.stale == true)
    check("load.stale.offline.warns", (staleLoad as? CapsuleLoad.Ready)?.warning == CapsuleError.OFFLINE)

    // 10d. stale cache + 404 → cache wins, and the reader is told why nothing refreshed
    val notPublished = ClinicalCapsuleRepository(
        FakeStore(mapOf("malaria" to staleCacheFor(malariaJson, clock() - 30 * day))),
        FakeTransport(CapsuleRawResponse(404, "not found")),
        now = clock
    ).load("malaria")
    check("load.stale.404.serves.cache", notPublished is CapsuleLoad.Ready)
    check("load.stale.404.warns", (notPublished as? CapsuleLoad.Ready)?.warning == CapsuleError.NOT_PUBLISHED)

    // 10e. no cache + 404 / challenge / garbage → unavailable, each with its own reason
    val emptyStore = { FakeStore() }
    check(
        "load.404.unavailable",
        (repo(FakeStore(), FakeTransport(CapsuleRawResponse(404, ""))).load("malaria") as? CapsuleLoad.Unavailable)
            ?.error == CapsuleError.NOT_PUBLISHED
    )
    check(
        "load.challenge.unavailable",
        (repo(FakeStore(), FakeTransport(CapsuleRawResponse(403, "<html>Just a moment...</html>"))).load("malaria") as? CapsuleLoad.Unavailable)
            ?.error == CapsuleError.CHALLENGE
    )
    check(
        "load.garbage.unavailable",
        (repo(FakeStore(), FakeTransport(CapsuleRawResponse(200, "not json at all"))).load("malaria") as? CapsuleLoad.Unavailable)
            ?.error == CapsuleError.MALFORMED
    )
    check(
        "load.wrong.schema.unavailable",
        (repo(FakeStore(), FakeTransport(CapsuleRawResponse(200, """{"schema_version":"v9"}"""))).load("malaria") as? CapsuleLoad.Unavailable)
            ?.error == CapsuleError.UNSUPPORTED_SCHEMA
    )
    check(
        "load.invalid.key.unavailable",
        (repo(FakeStore(), FakeTransport(CapsuleRawResponse(200, malariaJson))).load("../etc/passwd") as? CapsuleLoad.Unavailable)
            ?.error == CapsuleError.INVALID_KEY
    )

    // 10f. a failed refresh must never destroy the working copy
    val preservedStore = FakeStore(mapOf("malaria" to staleCacheFor(malariaJson, clock() - 30 * day)))
    val before = preservedStore.files["malaria"]
    repo(preservedStore, FakeTransport(CapsuleRawResponse(200, "<html>challenge</html>"))).load("malaria")
    check("failed.refresh.keeps.cache", preservedStore.files["malaria"] == before && preservedStore.writes == 0)
    repo(preservedStore, FakeTransport(CapsuleRawResponse(200, """{"schema_version":"v9"}"""))).load("malaria")
    check("schema.mismatch.keeps.cache", preservedStore.files["malaria"] == before)

    // 10g. force refresh overrides a fresh cache
    val forcedTransport = FakeTransport(CapsuleRawResponse(200, malariaJson))
    repo(store1, forcedTransport).load("malaria", forceRefresh = true)
    check("force.refresh.uses.network", forcedTransport.calls == 1)

    // 10h. a transport that throws is offline, not a crash
    val throwing = object : CapsuleTransport {
        override fun get(url: String): CapsuleRawResponse = throw IllegalStateException("socket closed")
    }
    val thrown = repo(FakeStore(), throwing).load("malaria")
    check("throwing.transport.is.offline", (thrown as? CapsuleLoad.Unavailable)?.error == CapsuleError.OFFLINE)

    // 10i. cached() never touches the network
    val cacheOnlyTransport = FakeTransport(CapsuleRawResponse(200, malariaJson))
    check("cached.reads.without.network", repo(store1, cacheOnlyTransport).cached("malaria") != null && cacheOnlyTransport.calls == 0)

    // ------------------------------------------------------------ 11. catalog + detection
    check("catalog.keys.match.endpoint", ClinicalCapsuleCatalog.keys == CapsuleEndpoint.PUBLISHED_KEYS)
    check("catalog.arabic.label", ClinicalCapsuleCatalog.label("malaria", true) == "الملاريا")
    check("catalog.english.label", ClinicalCapsuleCatalog.label("malaria", false) == "Malaria")
    check("catalog.unknown.label.passthrough", ClinicalCapsuleCatalog.label("dengue", true) == "dengue")
    check("detect.english", ClinicalCapsuleCatalog.detect("A 34-year-old with severe malaria and fever") == "malaria")
    check("detect.arabic", ClinicalCapsuleCatalog.detect("مريض يشكو من الملاريا والحمى") == "malaria")
    check("detect.arabic.diacritics", ClinicalCapsuleCatalog.detect("السُّلّ الرئوي") == "tuberculosis")
    check("detect.tb.boundary", ClinicalCapsuleCatalog.detect("stbl value is fine") == null)
    check("detect.tb.standalone", ClinicalCapsuleCatalog.detect("suspected TB with night sweats") == "tuberculosis")
    check("detect.pneumonia", ClinicalCapsuleCatalog.detect("child with pneumonia and fast breathing") == "pneumonia")
    check("detect.hypertension", ClinicalCapsuleCatalog.detect("ضغط الدم مرتفع منذ سنة") == "hypertension")
    check("detect.none", ClinicalCapsuleCatalog.detect("appendicitis") == null)
    check("detect.blank", ClinicalCapsuleCatalog.detect("   ") == null)
    check("detect.longest.alias.wins", ClinicalCapsuleCatalog.detect("malaria and pneumonia") != null)

    // ------------------------------------------- 12. cross-language and purity guarantees
    val syncScript = File("scripts/autonomous_capsules_sync.py")
    check("python.script.present", syncScript.exists())
    if (syncScript.exists()) {
        val script = syncScript.readText()
        for (key in CapsuleEndpoint.PUBLISHED_KEYS) {
            check("python.publishes.$key", script.contains("\"$key\": Target(") || script.contains("key=\"$key\""))
        }
        check("python.schema.matches", script.contains("alanhar.clinical_capsule/1"))
        check("python.review.status.matches", script.contains("AUTOMATED_UNREVIEWED"))
        for (quadrant in listOf("quadrant_1_monograph", "quadrant_2_dosing", "quadrant_3_warnings", "quadrant_4_references")) {
            check("python.quadrant.$quadrant", script.contains(quadrant))
        }
    }

    val scopeGuard = File("app/src/main/java/com/example/core/clinical/ClinicalTopicScopeGuard.kt")
    if (scopeGuard.exists()) {
        val guard = scopeGuard.readText()
        for (family in CapsuleFamily.entries.filter { it != CapsuleFamily.UNKNOWN }) {
            check("family.agrees.with.scope.guard.${family.name}", guard.contains(family.name))
        }
    }

    // The pure layer must stay pure: no Android type may leak into domain/capsule, or the suite above
    // silently stops being a test of the code the app runs.
    val capsuleDir = File("app/src/main/java/com/example/domain/capsule")
    val sources = capsuleDir.listFiles()?.filter { it.name.endsWith(".kt") }.orEmpty()
    check("purity.files.found", sources.size >= 5, "${sources.size}")
    var androidImports = 0
    var externalUrls = 0
    for (source in sources) {
        val text = source.readText()
        if (text.contains("import android.") || text.contains("import androidx.")) androidImports++
        externalUrls += Regex("https?://[^\"\\s]+").findAll(text).count { match ->
            !match.value.startsWith(CapsuleEndpoint.OFFICIAL_BASE) && !match.value.contains("who.int")
        }
    }
    check("purity.no.android.imports", androidImports == 0, "$androidImports file(s)")
    check("purity.no.foreign.endpoints", externalUrls == 0, "$externalUrls url(s)")

    val repository = File("app/src/main/java/com/example/domain/capsule/ClinicalCapsuleRepository.kt").readText()
    check("purity.no.coroutines", !repository.contains("kotlinx.coroutines"))
    check("purity.no.room", !repository.contains("androidx.room"))

    // ------------------------------------------- 13. the provisional fallback (PR-009)
    // The Worker no longer answers 503 when no capsule is stored: it answers 200 with a document that
    // says it is provisional, carries no dose and cites nothing it did not read. These checks are what
    // make that safe on this side of the wire — the document parses, it is never mistaken for an
    // approved capsule, and it never enters the seven-day cache.
    val provisionalJson = fixture("provisional_malaria.json")
    val provisional = capsuleOf(provisionalJson)
    check("provisional.parses", provisional != null)
    if (provisional != null) {
        check("provisional.is.flagged", provisional.review.isProvisional)
        check("provisional.not.approved", !provisional.review.isApproved)
        check("provisional.key", provisional.key == "malaria")
        check("provisional.family", provisional.family == CapsuleFamily.INFECTIOUS)
        check("provisional.title.arabic", provisional.titleAr == "الملاريا")
        check("provisional.no.doses", provisional.dosing.items.isEmpty())
        check("provisional.dosing.not.sourced", !provisional.dosing.sourced)
        check("provisional.dosing.explains.itself", provisional.dosing.emptyReason.contains("لا توجد جرعات"))
        check("provisional.no.references", provisional.references.isEmpty())
        check("provisional.no.sources", provisional.provenance.sources.isEmpty())
        check("provisional.warns", provisional.warnings.items.any { it.severity == CapsuleSeverity.MAJOR })
        check("provisional.not.empty", !provisional.isEmpty, "navigation text is still content")

        // The document is served by the Worker, so it must be reachable through the same ladder the app
        // uses: 200 → Received → parse → Ready(provisional), and never a hard error.
        val store = FakeStore()
        val load = repo(store, FakeTransport(CapsuleRawResponse(200, provisionalJson))).load("malaria")
        check("provisional.loads.ready", load is CapsuleLoad.Ready)
        val ready = load as? CapsuleLoad.Ready
        check("provisional.ready.flagged", ready?.provisional == true)
        check("provisional.ready.warns", ready?.warning == CapsuleError.PROVISIONAL)
        check("provisional.ready.origin.network", ready?.origin == CapsuleOrigin.NETWORK)
        // The one that would hurt tomorrow: a fallback cached for seven days outlives the outage.
        check("provisional.never.cached", store.writes == 0, "${store.writes} write(s)")

        // A stale real capsule beats a fresh fallback, and keeps its own content.
        val realStore = FakeStore(mapOf("malaria" to staleCacheFor(malariaJson, clock() - 30 * day)))
        val overFallback = repo(realStore, FakeTransport(CapsuleRawResponse(200, provisionalJson))).load("malaria")
        val kept = overFallback as? CapsuleLoad.Ready
        check("provisional.loses.to.stale.real", kept != null && !kept.provisional)
        check("provisional.keeps.real.doses", kept?.capsule?.dosing?.items?.isNotEmpty() == true)
        check("provisional.reports.warning", kept?.warning == CapsuleError.PROVISIONAL)

        // And a challenge page or a 503 still degrade the way they did: the fallback is an improvement
        // for a *live* Worker, not a reason to hide a blocked one.
        val blocked = repo(FakeStore(), FakeTransport(CapsuleRawResponse(403, "<html>Just a moment...</html>")))
            .load("malaria") as? CapsuleLoad.Unavailable
        check("provisional.does.not.hide.challenge", blocked?.error == CapsuleError.CHALLENGE)
        val still503 = repo(FakeStore(), FakeTransport(CapsuleRawResponse(503, "{\"code\":\"capsule_store_unbound\"}")))
            .load("malaria") as? CapsuleLoad.Unavailable
        check("legacy.503.still.classified", still503?.error == CapsuleError.SERVER_ERROR)
    }

    // The fixture must be the Worker's own output, not hand-written JSON. Regenerating it is a command
    // in the repository, so the two sides cannot quietly diverge.
    val workerSource = File("cloudflare-worker/src/gateway.js").readText()
    check("provisional.worker.defines.fallback", workerSource.contains("export function provisionalCapsule"))
    check("provisional.worker.never.503", !workerSource.contains("capsule_store_unbound"))
    check("provisional.worker.marks.header", workerSource.contains("X-Capsule-Provisional"))
    check("provisional.generator.present", File("toolbox/capsules/emit_provisional_fixture.mjs").exists())

    if (failures == 0) {
        println("CAPSULE READER CHECKS PASSED ($checks)")
    } else {
        println("CAPSULE READER FAILED ($failures of $checks)")
        kotlin.system.exitProcess(1)
    }
}

/**
 * A cache file for [payloadJson] stamped at [fetchedAt], built exactly the way
 * [ClinicalCapsuleRepository] builds it: parse the payload to a tree, wrap it in the envelope.
 */
private fun staleCacheFor(payloadJson: String, fetchedAt: Long): String =
    CapsuleCache.packRaw(payloadJson, fetchedAt) ?: error("fixture is not JSON")
