package com.example.verification

import com.example.data.remote.ai.GatewayFailureText
import com.example.data.remote.vision.ClinicalVisionClient

/**
 * The client half of clinical vision (PR-013), executed headlessly.
 *
 * What is asserted, and why each one matters:
 *
 *  - the endpoint is the official domain, never `workers.dev` (PR-007);
 *  - the read budget is longer than the gateway's own 38 s ceiling, so the phone waits for a 504 rather
 *    than inventing a timeout of its own;
 *  - base64 is *correct*, not merely non-empty — checked against the RFC 4648 vectors, because a wrong
 *    encoder produces a body the server rejects with a message that looks like a client bug;
 *  - the limits in the app mirror the limits in `vision-clinical.js`, so an oversized photograph is
 *    refused before it is uploaded rather than after;
 *  - a question containing quotes and newlines cannot break the JSON body;
 *  - both envelope shapes are parsed, because this gateway sends `response` and an OpenAI-shaped client
 *    expects `choices[0].message.content`.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) { println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}"); failures++ }
    }

    // ------------------------------------------------------------------ endpoint contract
    check("vision.endpoint.official.domain",
        ClinicalVisionClient.ENDPOINT == "https://ai.alanharhospital.com/v1/chat/completions")
    check("vision.endpoint.https", ClinicalVisionClient.ENDPOINT.startsWith("https://"))
    check("vision.endpoint.no.workers.dev", !ClinicalVisionClient.ENDPOINT.contains("workers.dev"))
    check("vision.endpoint.is.the.vision.route",
        ClinicalVisionClient.ENDPOINT.endsWith("/v1/chat/completions"), "the vision path rides the same route")
    check("vision.read.budget.waits.for.the.gateway",
        ClinicalVisionClient.READ_TIMEOUT_MS > 38_000, "the gateway's ceiling is 38 s")
    check("vision.connect.budget.bounded",
        ClinicalVisionClient.CONNECT_TIMEOUT_MS in 5_000..30_000)

    // ------------------------------------------------------------------ limits mirror the server
    check("vision.limits.max.bytes", ClinicalVisionClient.MAX_IMAGE_BYTES == 5_000_000)
    check("vision.limits.mime.set",
        ClinicalVisionClient.ALLOWED_MIME ==
            setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/heic", "image/heif"))

    // ------------------------------------------------------------------ base64 is correct
    val vectors = listOf("" to "", "f" to "Zg==", "fo" to "Zm8=", "foo" to "Zm9v",
        "foob" to "Zm9vYg==", "fooba" to "Zm9vYmE=", "foobar" to "Zm9vYmFy")
    for ((plain, encoded) in vectors) {
        check("vision.base64.$plain",
            ClinicalVisionClient.base64(plain.toByteArray(Charsets.UTF_8)) == encoded,
            "expected $encoded")
    }
    check("vision.base64.binary.safe",
        ClinicalVisionClient.base64(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)) == "iVBORw==",
        "a PNG signature must encode, not throw")

    // ------------------------------------------------------------------ the body it builds
    val image = ByteArray(64) { (it * 3).toByte() }
    val ready = ClinicalVisionClient.buildRequest("اقرأ التخطيط: هل يوجد STEMI؟", image, "image/jpeg")
    check("vision.body.ready", ready is ClinicalVisionClient.Request.Ready, "a valid image must build")
    val body = (ready as? ClinicalVisionClient.Request.Ready)?.body ?: ""
    check("vision.body.is.object", body.startsWith("{") && body.endsWith("}"))
    check("vision.body.carries.prompt", body.contains("\"prompt\":\"اقرأ التخطيط"))
    check("vision.body.carries.images", body.contains("\"images\":[{\"mime\":\"image/jpeg\""))
    check("vision.body.carries.base64", body.contains(ClinicalVisionClient.base64(image)))
    check("vision.body.single.image", body.split("\"mime\"").size == 2, "one image object")

    val hostile = "قال الطبيب: \"جرعة؟\"\nثم سأل:\tهل نبدأ الآن؟"
    val hostileBody = (ClinicalVisionClient.buildRequest(hostile, image, "image/png")
        as? ClinicalVisionClient.Request.Ready)?.body ?: ""
    check("vision.body.escapes.quotes", hostileBody.contains("\\\""), "quotes must be escaped")
    check("vision.body.escapes.newline", hostileBody.contains("\\n") && !hostileBody.contains("\n"))
    check("vision.body.still.carries.image", hostileBody.contains("\"mime\":\"image/png\""))
    check("vision.json.escape.roundtrip",
        ClinicalVisionClient.jsonEscape("a\"b\\c") == "a\\\"b\\\\c")

    // ------------------------------------------------------------------ refusals, before upload
    check("vision.refuse.no.image",
        ClinicalVisionClient.buildRequest("سؤال", null, "image/jpeg") ==
            ClinicalVisionClient.Request.Refused(ClinicalVisionClient.Refusal.NO_IMAGE))
    check("vision.refuse.empty.image",
        ClinicalVisionClient.buildRequest("سؤال", ByteArray(0), "image/jpeg") ==
            ClinicalVisionClient.Request.Refused(ClinicalVisionClient.Refusal.NO_IMAGE))
    check("vision.refuse.tiff",
        ClinicalVisionClient.buildRequest("سؤال", image, "image/tiff") ==
            ClinicalVisionClient.Request.Refused(ClinicalVisionClient.Refusal.UNSUPPORTED_TYPE))
    check("vision.refuse.oversize",
        ClinicalVisionClient.buildRequest("سؤال", ByteArray(5_000_001), "image/jpeg") ==
            ClinicalVisionClient.Request.Refused(ClinicalVisionClient.Refusal.TOO_LARGE),
        "5 MB + 1 byte must never reach the network")
    check("vision.accept.at.the.boundary",
        ClinicalVisionClient.buildRequest("سؤال", ByteArray(5_000_000), "image/jpeg")
            is ClinicalVisionClient.Request.Ready)

    // ------------------------------------------------------------------ mime normalisation
    check("vision.mime.lowercased", ClinicalVisionClient.normaliseMime("IMAGE/PNG") == "image/png")
    check("vision.mime.drops.parameters",
        ClinicalVisionClient.normaliseMime("image/jpeg; charset=binary") == "image/jpeg")
    check("vision.mime.default", ClinicalVisionClient.normaliseMime(null) == "image/jpeg")

    // ------------------------------------------------------------------ reading the answer
    check("vision.parse.response.envelope",
        ClinicalVisionClient.extractAnswer("""{"response":"التشخيص: STEMI سفلي","status":"success"}""") ==
            "التشخيص: STEMI سفلي")
    check("vision.parse.choices.envelope",
        ClinicalVisionClient.extractAnswer(
            """{"choices":[{"message":{"role":"assistant","content":"LBBB مع تسارع"}}]}"""
        ) == "LBBB مع تسارع")
    check("vision.parse.escaped.newlines",
        ClinicalVisionClient.extractAnswer("""{"response":"سطر أول\nسطر ثانٍ"}""") == "سطر أول\nسطر ثانٍ")
    check("vision.parse.unicode.escape",
        ClinicalVisionClient.extractAnswer("""{"response":"\u0646\u0632\u0641"}""") == "نزف")
    check("vision.parse.junk.is.null", ClinicalVisionClient.extractAnswer("<html>challenge</html>") == null)
    check("vision.parse.empty.is.null", ClinicalVisionClient.extractAnswer("""{"response":"  "}""") == null)

    // ------------------------------------------------------------------ the default question
    val blankQuestion = (ClinicalVisionClient.buildRequest("  ", image, "image/jpeg")
        as? ClinicalVisionClient.Request.Ready)?.body ?: ""
    check("vision.default.prompt", blankQuestion.contains("التشخيص الصريح"),
        "a photograph alone must still ask for the diagnosis")

    // ------------------------------------------------------------------ account facts, in Arabic
    // The live run hit both of these. A clinician must read a sentence, not Workers AI's English.
    val quota = "\"response\":\"تعذّر إكمال الاستدلال: 4006: you have used up your daily free allocation of 10,000 neurons\""
    val licence = "\"response\":\"5016: Prior to using this model, you must submit the prompt 'agree'.\""
    check("gateway.quota.detected", GatewayFailureText.isQuota(quota))
    check("gateway.licence.detected", GatewayFailureText.isLicence(licence))
    check("gateway.quota.not.licence", !GatewayFailureText.isLicence(quota))
    check("gateway.plain.error.untouched",
        GatewayFailureText.explain("\"response\":\"HTTP 500 internal\"", true) == null,
        "an ordinary failure must stay an ordinary failure")
    check("gateway.quota.sentence.is.arabic",
        GatewayFailureText.explain(quota, true) == GatewayFailureText.QUOTA_ARABIC &&
            GatewayFailureText.QUOTA_ARABIC.contains("حصة"))
    check("gateway.quota.sentence.says.what.still.works",
        GatewayFailureText.QUOTA_ARABIC.contains("حاسبة الجرعات"),
        "the clinician must know the offline path still works")
    check("gateway.quota.sentence.clears.blame",
        GatewayFailureText.QUOTA_ARABIC.contains("لا شيء في سؤالك"))
    check("gateway.licence.sentence.is.arabic",
        GatewayFailureText.explain(licence, true) == GatewayFailureText.LICENCE_ARABIC)
    check("gateway.quota.english.exists",
        GatewayFailureText.explain(quota, false) == GatewayFailureText.QUOTA_ENGLISH)
    check("gateway.licence.english.exists",
        GatewayFailureText.explain(licence, false) == GatewayFailureText.LICENCE_ENGLISH)
    check("gateway.outcome.types.distinct",
        (ClinicalVisionClient.Outcome.Quota as ClinicalVisionClient.Outcome) is ClinicalVisionClient.Outcome.Quota &&
            (ClinicalVisionClient.Outcome.Licence as ClinicalVisionClient.Outcome) !is ClinicalVisionClient.Outcome.Quota)

    println()
    if (failures == 0) println("VISION CLIENT CHECKS PASSED") else {
        println("VISION CLIENT FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
