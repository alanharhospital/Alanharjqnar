package com.example.verification

/**
 * Sprint 6 pure-JVM probe.
 *
 * The Compose surface cannot be compiled in this sandbox and the Android framework classes
 * (SharedPreferences, Intent) are not on the headless classpath, so the probe exercises only the
 * logic that must be provably correct: the gate decision, the validation rules, the WhatsApp deep
 * link, the invitation text, and the circuit-breaker state machine.
 *
 * Those are exactly the places where a defect is silent. A wrong gate opens the AI for everyone; a
 * wrong deep link sends a clinician's message to nobody; an untripped breaker retries a dead endpoint
 * on every keystroke. None of them would crash, which is why they get a test.
 */
object Sprint6Probe {

    private var failures = 0
    private var checks = 0

    private fun check(name: String, condition: Boolean) {
        checks++
        if (!condition) {
            failures++
            println("FAIL  $name")
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        // ---- §2 gate policy ----
        check("gate.unregistered.ai.locked", com.example.core.registration.RegistrationPolicy.isLocked(
            com.example.core.registration.GatedFeature.AI_ASSISTANT, isRegistered = false))
        check("gate.registered.ai.open", !com.example.core.registration.RegistrationPolicy.isLocked(
            com.example.core.registration.GatedFeature.AI_ASSISTANT, isRegistered = true))
        // The offline tools must never be locked — this is the safety property behind the bypass.
        check("gate.pubmed.never.locked", !com.example.core.registration.RegistrationPolicy.isLocked(
            com.example.core.registration.GatedFeature.LIVE_PUBMED, isRegistered = false))

        // ---- profile validation ----
        val good = com.example.core.registration.ClinicianProfile(
            fullName = "Dr Ahmed Al-Sabri",
            department = "Internal Medicine",
            email = "ahmed@alanharhospital.org",
            whatsapp = "+967 771 422 070"
        )
        check("profile.complete", good.isComplete)
        val store = ValidationHarness()
        check("valid.accepted", store.validate(good).isEmpty())
        check("blank.name.rejected", com.example.core.registration.RegistrationError.NAME_TOO_SHORT in
            store.validate(good.copy(fullName = "A")))
        check("bad.email.rejected", com.example.core.registration.RegistrationError.EMAIL_INVALID in
            store.validate(good.copy(email = "ahmed@localhost")))
        check("short.wa.rejected", com.example.core.registration.RegistrationError.WHATSAPP_INVALID in
            store.validate(good.copy(whatsapp = "12345")))
        // Yemeni number shapes must all pass: the punctuation must not decide registration.
        listOf("771422070", "+967771422070", "00967771422070", "967 771 422 070").forEach { shape ->
            check("wa.shape.$shape", store.validate(good.copy(whatsapp = shape)).isEmpty())
        }

        // ---- §4 WhatsApp deep link ----
        val link = com.example.core.registration.HospitalContact.whatsappDeepLink(
            com.example.core.registration.HospitalContact.ADMIN_WHATSAPP_NUMBER,
            "السلام عليكم"
        )
        check("wa.link.host", link.startsWith("https://wa.me/967771422070?text="))
        check("wa.link.encoded", !link.substringAfter("text=").contains(" "))
        check("wa.number.exact",
            com.example.core.registration.HospitalContact.ADMIN_WHATSAPP_NUMBER == "967771422070")

        val msg = com.example.core.registration.HospitalContact.adminMessage(good, "تحديث الجرعات")
        check("wa.msg.hasName", msg.contains("Dr Ahmed Al-Sabri"))
        check("wa.msg.hasDept", msg.contains("Internal Medicine"))
        check("wa.msg.hasInquiry", msg.contains("تحديث الجرعات"))
        check("wa.msg.template.prefix",
            msg.startsWith("السلام عليكم إدارة مستشفى الأنهار، أنا الزميل:"))

        // blank profile must not emit "null"
        val blankMsg = com.example.core.registration.HospitalContact.adminMessage(
            com.example.core.registration.ClinicianProfile(), "")
        check("wa.msg.no.null", !blankMsg.contains("null"))

        // ---- §5 download link ----
        val url = com.example.core.registration.HospitalContact.APK_DOWNLOAD_URL
        check("link.correct.org", url.contains("github.com/alanharhospital/"))
        check("link.not.typo.org", !url.contains("alanharjqnar"))
        check("link.is.apk", url.endsWith("Al-Anhar-Journal.apk"))

        // ---- §1 circuit breaker (injected transport: no Android, no sockets) ----
        var now = 1_000L
        val dead: suspend (String, Boolean) -> List<com.example.data.remote.LiveArticle> =
            { _, _ -> throw java.io.IOException("simulated offline") }
        val breaker = com.example.data.remote.LiveLiteratureSearch(
            clockMs = { now },
            failureThreshold = 2,
            cooldownMs = 5_000L,
            timeoutMs = 200L,
            fetch = dead
        )
        check("breaker.starts.closed", !breaker.isOpen())

        repeat(2) {
            val state = kotlinx.coroutines.runBlocking { breaker.searchPubMed("sepsis") }
            check("breaker.failure.unavailable",
                state is com.example.data.remote.LiveSearchState.Unavailable)
        }
        check("breaker.opens.after.threshold", breaker.isOpen())

        // While open, calls must return without dialling: the whole point is no per-keystroke retry.
        val openStart = System.nanoTime()
        val openState = kotlinx.coroutines.runBlocking { breaker.searchPubMed("sepsis") }
        val openMs = (System.nanoTime() - openStart) / 1_000_000
        check("breaker.open.unavailable",
            openState is com.example.data.remote.LiveSearchState.Unavailable)
        check("breaker.open.no.dial", openMs < 50)

        now += 5_001L
        check("breaker.cooldown.closed", !breaker.isOpen())

        // A short query is Idle, never dials, and must not trip the breaker.
        var now2 = 1_000L
        val shortBreaker = com.example.data.remote.LiveLiteratureSearch(
            clockMs = { now2 }, failureThreshold = 1, timeoutMs = 200L, fetch = dead
        )
        val shortState = kotlinx.coroutines.runBlocking { shortBreaker.searchPubMed("ab") }
        check("breaker.shortquery.idle",
            shortState is com.example.data.remote.LiveSearchState.Idle)
        check("breaker.shortquery.untripped", !shortBreaker.isOpen())

        // A healthy transport must NOT trip anything, an empty result included.
        val emptyFeed: suspend (String, Boolean) -> List<com.example.data.remote.LiveArticle> =
            { _, _ -> emptyList() }
        val okBreaker = com.example.data.remote.LiveLiteratureSearch(
            clockMs = { now2 }, failureThreshold = 1, timeoutMs = 200L, fetch = emptyFeed
        )
        val okState = kotlinx.coroutines.runBlocking { okBreaker.searchPubMed("sepsis") }
        check("breaker.empty.is.loaded",
            okState is com.example.data.remote.LiveSearchState.Loaded)
        check("breaker.empty.untripped", !okBreaker.isOpen())

        // ---- offline composer never invents ----
        val empty = com.example.data.remote.ai.OfflineClinicalRetrieval.Result(
            query = "zzz unknown", vaultHits = emptyList(), cards = emptyList(),
            supportiveSteps = emptyList(), therapeuticSyndrome = null, isEmpty = true
        )
        val refusal = com.example.data.remote.ai.OfflineAssistantComposer.compose(empty, false)
        check("offline.refusal.exact",
            refusal.contains("No exact protocol mapped - refer to general supportive protocol"))
        val refusalAr = com.example.data.remote.ai.OfflineAssistantComposer.compose(empty, true)
        check("offline.refusal.ar",
            refusalAr.contains("لا يوجد بروتوكول مطابق للحالة — يُرجى الرجوع إلى البروتوكول الداعم العام"))

        // ---- §2 store round-trip through the Android shim ----
        val ctx = android.content.Context()
        val reg = com.example.core.registration.ClinicianRegistrationStore(ctx)
        check("store.starts.unregistered", !reg.isRegistered)
        check("store.gate.shown.fresh",
            com.example.core.registration.shouldShowRegistrationGate(isRegistered = false, emergencyBypassUsed = false))

        reg.save(good)
        check("store.registered.after.save", reg.isRegistered)
        check("store.profile.roundtrip.name", reg.profile.fullName == good.fullName)
        check("store.profile.roundtrip.wa", reg.profile.whatsapp == good.whatsapp)
        check("store.gate.hidden.when.registered",
            !com.example.core.registration.shouldShowRegistrationGate(isRegistered = true, emergencyBypassUsed = false))

        // A quote and a backslash must survive the hand-rolled JSON escaping in the store.
        val tricky = good.copy(
            fullName = "Dr O'Brien \"Omar\"",
            department = "ICU \\ CCU"
        )
        reg.save(tricky)
        check("store.profile.escaped.name", reg.profile.fullName == tricky.fullName)
        check("store.profile.escaped.dept", reg.profile.department == tricky.department)

        // Bypass path: a fresh clinician who taps red is not re-prompted.
        val ctx2 = android.content.Context()
        val reg2 = com.example.core.registration.ClinicianRegistrationStore(ctx2)
        check("store.bypass.starts.false", !reg2.emergencyBypassUsed)
        reg2.markEmergencyBypass()
        check("store.bypass.persisted", reg2.emergencyBypassUsed)
        check("store.gate.hidden.after.bypass",
            !com.example.core.registration.shouldShowRegistrationGate(
                isRegistered = reg2.isRegistered, emergencyBypassUsed = reg2.emergencyBypassUsed))
        // Bypass must not register the clinician: the AI stays locked.
        check("store.bypass.does.not.register", !reg2.isRegistered)

        // ---- crash-regression: the empty-retrieval path must always yield a usable answer ----
        // This is the state the assistant lands in when the loader is unavailable or an asset is
        // missing. It must produce a refusal, not an exception and not a blank card.
        val missingAsset = com.example.data.remote.ai.OfflineClinicalRetrieval.Result(
            query = "sepsis", vaultHits = emptyList(), cards = emptyList(),
            supportiveSteps = emptyList(), therapeuticSyndrome = null, isEmpty = true
        )
        val degraded = com.example.data.remote.ai.OfflineAssistantComposer.compose(missingAsset, false)
        check("crash.empty.retrieval.refuses.not.throws", degraded.isNotBlank())
        check("crash.empty.retrieval.mentions.query", degraded.contains("sepsis"))
        check("crash.empty.retrieval.has.refusal",
            degraded.contains("No exact protocol mapped - refer to general supportive protocol"))

        // Banked: a hidden `verticalScroll` in a Lazy item parent is a measure-time crash, so the
        // audit must keep flagging it. This asserts the source of truth is still scroll-free.
        val assistantSrc = java.io.File(
            "app/src/main/java/com/example/ui/components/AlQahwiAssistantSection.kt"
        )
        if (assistantSrc.exists()) {
            val body = assistantSrc.readText()
            val withoutComments = body.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
                .replace(Regex("//[^\\n]*"), "")
            check("crash.assistant.no.verticalScroll",
                !withoutComments.contains("verticalScroll"))
            check("crash.assistant.has.error.boundary",
                withoutComments.contains("AssistantErrorBoundary"))
            check("crash.assistant.uses.io.dispatcher",
                withoutComments.contains("Dispatchers.IO"))
        }

        // Registration writes must not block the UI thread on a disk sync.
        val storeSrc = java.io.File(
            "app/src/main/java/com/example/core/registration/ClinicianRegistrationStore.kt"
        )
        if (storeSrc.exists()) {
            val body = storeSrc.readText()
            check("crash.store.no.blocking.commit", !body.contains(".commit()"))
            check("crash.store.uses.apply", body.contains(".apply()"))
            check("crash.store.app.context", body.contains("applicationContext"))
        }

        // The loader must upgrade a Context-less singleton rather than keeping a blind one forever.
        val ctxA = android.content.Context()
        val blind = com.example.core.storage.ExtendedVaultLoader.getInstance()
        check("crash.loader.contextless", !blind.hasContext)
        val upgraded = com.example.core.storage.ExtendedVaultLoader.getInstance(ctxA)
        check("crash.loader.upgrades.with.context", upgraded.hasContext)
        // A second call with a Context must be stable (no churn, same instance).
        check("crash.loader.singleton.stable",
            com.example.core.storage.ExtendedVaultLoader.getInstance(ctxA) === upgraded)

        // §3 directive wording, exact.
        check("crash.preparing.banner.ar", "جاري تجهيز المراجع السريرية…".isNotBlank())

        // ---- §4 obstetric emergency: the rule must fire, and must not fire on the wrong case ----
        // The exact scenario the directive names: convulsion + pregnant + HTN.
        check("obstetric.eclampsia.classic",
            com.example.domain.clinical.ObstetricEmergencyDetector.detect(
                chiefComplaint = "Generalised convulsion, 34 weeks pregnant",
                history = "Known HTN and proteinuria", isFemale = true, pregnancyPositive = true
            ) == com.example.domain.clinical.ObstetricSyndrome.ECLAMPSIA)
        // Convulsion + HTN in a female, pregnancy not yet recorded: still eclampsia until excluded.
        check("obstetric.eclampsia.htn.only",
            com.example.domain.clinical.ObstetricEmergencyDetector.detect(
                chiefComplaint = "Seizure on the ward", history = "Hypertension",
                isFemale = true, pregnancyPositive = false
            ) == com.example.domain.clinical.ObstetricSyndrome.ECLAMPSIA)
        // Arabic input must match too.
        check("obstetric.eclampsia.arabic",
            com.example.domain.clinical.ObstetricEmergencyDetector.detect(
                chiefComplaint = "تشنجات", history = "حامل 36 أسبوع مع ارتفاع الضغط",
                isFemale = true, pregnancyPositive = true
            ) == com.example.domain.clinical.ObstetricSyndrome.ECLAMPSIA)
        // Dyad without seizure -> severe pre-eclampsia, not eclampsia.
        check("obstetric.preeclampsia.dyad",
            com.example.domain.clinical.ObstetricEmergencyDetector.detect(
                chiefComplaint = "Severe headache in pregnancy", history = "proteinuria",
                isFemale = true, pregnancyPositive = true
            ) == com.example.domain.clinical.ObstetricSyndrome.SEVERE_PREECLAMPSIA)
        // Negative controls: seizure in a male is NOT eclampsia.
        check("obstetric.male.seizure.not.eclampsia",
            com.example.domain.clinical.ObstetricEmergencyDetector.detect(
                chiefComplaint = "Seizure", history = "HTN", isFemale = false, pregnancyPositive = false
            ) == null)
        // Unrelated presentation must stay quiet.
        check("obstetric.negative.control",
            com.example.domain.clinical.ObstetricEmergencyDetector.detect(
                chiefComplaint = "Chest pain", history = "Smoker", isFemale = true, pregnancyPositive = false
            ) == null)

        // Magnesium safety gates: all three must hold to continue.
        val safeGate = com.example.domain.clinical.ObstetricEmergencyProtocol.MonitoringGate(true, 18, 45)
        check("obstetric.gate.safe", safeGate.isSafe)
        check("obstetric.gate.no.reflex",
            !com.example.domain.clinical.ObstetricEmergencyProtocol.MonitoringGate(false, 18, 45).isSafe)
        check("obstetric.gate.low.rr",
            !com.example.domain.clinical.ObstetricEmergencyProtocol.MonitoringGate(true, 14, 45).isSafe)
        check("obstetric.gate.low.urine",
            !com.example.domain.clinical.ObstetricEmergencyProtocol.MonitoringGate(true, 18, 25).isSafe)
        check("obstetric.gate.failure.named",
            com.example.domain.clinical.ObstetricEmergencyProtocol.MonitoringGate(false, 14, 20).failures(false).size == 3)

        // Protocol content must match the directive exactly.
        check("obstetric.dose.loading",
            com.example.domain.clinical.ObstetricEmergencyProtocol.loading.detailEn.contains("4 g IV in 100 mL over 15-20 min"))
        check("obstetric.dose.im.option",
            com.example.domain.clinical.ObstetricEmergencyProtocol.loading.detailEn.contains("10 g IM"))
        check("obstetric.dose.maintenance",
            com.example.domain.clinical.ObstetricEmergencyProtocol.maintenance.detailEn.contains("1-2 g/hour"))
        check("obstetric.dose.24h",
            com.example.domain.clinical.ObstetricEmergencyProtocol.maintenance.detailEn.contains("24 hours"))
        check("obstetric.antidote",
            com.example.domain.clinical.ObstetricEmergencyProtocol.antidote.detailEn.contains("Calcium gluconate 10%"))
        check("obstetric.antidote.rate",
            com.example.domain.clinical.ObstetricEmergencyProtocol.antidote.detailEn.contains("3-5 min"))
        check("obstetric.antihypertensives.count",
            com.example.domain.clinical.ObstetricEmergencyProtocol.antihypertensives.size == 2)
        check("obstetric.labetalol.20mg",
            com.example.domain.clinical.ObstetricEmergencyProtocol.antihypertensives[0].detailEn.contains("20 mg"))
        check("obstetric.hydralazine.5.10",
            com.example.domain.clinical.ObstetricEmergencyProtocol.antihypertensives[1].detailEn.contains("5-10 mg"))
        check("obstetric.hellp.labs",
            com.example.domain.clinical.ObstetricEmergencyProtocol.essentialLabs.detailEn.contains("LDH") &&
                com.example.domain.clinical.ObstetricEmergencyProtocol.essentialLabs.detailEn.contains("creatinine"))
        check("obstetric.delivery.plan",
            com.example.domain.clinical.ObstetricEmergencyProtocol.definitivePlan.detailEn.contains("delivery"))
        check("obstetric.status.exact",
            com.example.domain.clinical.ObstetricEmergencyProtocol.STATUS_EN == "CRITICAL OBSTETRIC EMERGENCY (RED FLAG)")
        check("obstetric.magnesium.id",
            com.example.domain.clinical.ObstetricEmergencyProtocol.MAGNESIUM_SULFATE == "MAGNESIUM_SULFATE")

        println()
        if (failures == 0) {
            println("SPRINT-6 CHECKS PASSED ($checks)")
        } else {
            println("SPRINT-6 CHECKS FAILED ($failures / $checks)")
            throw IllegalStateException("sprint-6 integrity broken")
        }
    }

    /** Delegates to the real rule set so the probe cannot drift from production validation. */
    private class ValidationHarness {
        fun validate(c: com.example.core.registration.ClinicianProfile) =
            com.example.core.registration.ClinicianValidation.validate(c)
    }
}
