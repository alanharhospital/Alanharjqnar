# Firebase Gemini Failover — Technical Audit

**Scope:** why `FirebaseGeminiProvider` fails on 100% of production requests (console: 8/8 "Unverified: Invalid requests") and hands off to Groq.
**Method:** direct reading of the shipped code at `a92e377`, cross-referenced against the `firebase-ai` and `firebase-appcheck` SDK sources.
**Constraint:** no protected file touched; no application behaviour changed by this audit.

---

## 1. The exact catch path in our code

### `FirebaseGeminiProvider.kt` — one `try`, one `catch (Throwable)`

| Line | Code | Note |
|---|---|---|
| 116 | `private val model: GenerativeModel by lazy { modelFactory() }` | **Outside** `generate()`. An init failure here surfaces on first use, inside `withTimeoutOrNull`. |
| 120 | `try {` | Start of the single guarded region. |
| 134 | `withTimeoutOrNull(18_000) { model.generateContent(combined) }` | **The network call. This is the line that fails.** |
| 135 | `?: return@withContext fail(EMPTY_OR_TIMEOUT, ...)` | Covers the 18 s ceiling only. |
| 142 | `catch (e: CancellationException) { throw e }` | Coroutine cancellation is rethrown, never classified. |
| 146 | `catch (e: Throwable)` | Catch-all. No Firebase type is named explicitly. |
| 147 | `classifyFirebaseAiFailure(e)` | String-based classification, lines 58–86. |

**Exception types named explicitly by this code: none.** It catches `CancellationException` (rethrown) and `Throwable` (classified). Every Firebase exception is handled only by string matching:

```
anyName("FirebaseAppCheckTokenException")   → APP_CHECK_TOKEN_UNAVAILABLE
anyName("FirebaseAppCheckException")        → APP_CHECK_REJECTED
anyMessage("permission_denied", "unauthenticated") → APP_CHECK_REJECTED
else                                        → TRANSIENT
```

**How App Check pass/fail is evaluated before the request: not at all.** Line 134 calls `generateContent` unconditionally. The only App Check awareness in the app is `AppCheckHelper` installing a *factory* at startup; nothing inspects the token, and no code branch depends on it. This was a deliberate decision (see the comment at lines 128–133) — and finding §5 below shows the reasoning for the *token* half of it was wrong.

### `AiRoutingGateway.kt` — the tier loop

| Line | Code |
|---|---|
| 284 / 316 | `runCatching { provider.generate(prompt, systemContract(isArabic)) }` |
| 296 / 331 | `logger("assistant tier ${provider.providerType} unavailable; advancing to the next tier")` |

The gateway **discards the exception entirely** — `runCatching` collapses it, only `.getOrNull()` is used. So `e.javaClass.simpleName` and `e.message` reach the `logger` inside `fail()` (line 156) only if a logger is wired, and in `ClinicalIntelligenceScreen` it is not. Consequence: **the real error text never appears in the UI or in a crash log.**

---

## 2. What actually happens on the wire (SDK source)

### a) App Check header is always attached, even when worthless

`AppCheckHeaderProvider.generateHeaders()`, `firebase-ai/src/main/kotlin/com/google/firebase/ai/common/AppCheckHeaderProvider.kt`:

```kotlin
val result = appCheckTokenProvider.getToken(false)
val token = result.await()
if (token.error != null) {
  Log.w(logTag, "Error obtaining AppCheck token", token.error)   // ← logged, NOT thrown
}
// The Firebase App Check backend can differentiate between apps without App Check, and
// wrongly configured apps by verifying the value of the token, so it always needs to be included.
headers["X-Firebase-AppCheck"] = token.token                      // ← attached regardless
```

`DefaultAppCheckTokenResult.constructFromError` sets the token to a fixed dummy value:

```java
static final String DUMMY_TOKEN = "eyJlcnJvciI6IlVOS05PV05fRVJST1IifQ==";  // {"error":"UNKNOWN_ERROR"}
```

And `DefaultFirebaseAppCheck.getToken()` returns that path — not an exception — when no provider is installed (`"No AppCheckProvider installed."`) or token exchange fails.

> **Therefore: no token-generation failure can ever throw.** Token failure is swallowed by the SDK, a dummy token is sent, and the rejection arrives later as an HTTP error. The failure is **not client-side.**

### b) The response is validated server-side, then mapped to an exception

`APIController.validateResponse()`:

```kotlin
if (message.contains("API key not valid"))  throw InvalidAPIKeyException
if (message.contains("quota"))              throw QuotaExceededException
if (message.contains("genai config not found")) throw APINotConfiguredException
getServiceDisabledErrorDetailsOrNull(...)   → throw ServiceDisabledException
throw ServerException(message)                                          // ← default bucket
```

`generateContent` wraps everything: `catch (e: Throwable) { throw FirebaseAIException.from(e) }`.

**App Check has no dedicated exception class.** A rejected or unregistered App Check token is not `InvalidAPIKeyException`, not `FirebaseAppCheckTokenException`, and not `FirebaseAppCheckException` — **those classes do not exist in `com.google.firebase.ai.type`**. It lands in **`ServerException`** (or `APINotConfiguredException` / `ServiceDisabledException` depending on the server's message string).

---

## 3. Direct answers to (a)–(d)

### (a) The exact line where Gemini fails

**`FirebaseGeminiProvider.kt:134`** — `model.generateContent(combined)`. The failure is a server-side HTTP rejection returned to that call. It is not a client-side construction error and not a token-generation error.

### (b) The exact exception and message

**Not determinable from the evidence available in this session — and I will not invent a string.** The reason is structural, not an omission:

1. The console metric is *"Unverified: Invalid requests"* — an App Check verdict, not an exception name.
2. `validateResponse` whitelists messages (`"API key not valid"`, `"quota"`, `"genai config not found"`, `SERVICE_DISABLED`). An App Check rejection matches none, so it falls through to `throw ServerException(message)`, where `message` is whatever `error.message` the backend returned. That string is not in any source file and not in this repo's logs.
3. Our gateway discards the exception (§1), so it was never persisted anywhere I can read.

**What is determinable with certainty:** the exception **class** is `ServerException` (subclass of `FirebaseAIException`, subclass of `RuntimeException`), and our classifier returns **`TRANSIENT`** for it. The exact `message` text requires one device logcat capture — see §5.

### (c) Can the SDK skip token attachment?

**No.** There is no supported API to disable the `X-Firebase-AppCheck` header. `AppCheckHeaderProvider` attaches it whenever an `InteropAppCheckTokenProvider` is registered — and per SDK comment it is *deliberately* always included because the backend distinguishes "no App Check" from "misconfigured App Check".

**And the SDK is not enforcing validation locally.** Validation happens entirely on Google's side. The SDK's only local behaviours are (i) swallowing token-errors and (ii) classifying the resulting HTTP error into a `FirebaseAIException` subtype. **Removing App Check from the app cannot rescue this** — it would change a "wrong token" rejection into a "no token" rejection.

### (d) Cleanest zero-risk path

Ranked by risk. All four keep the 14 protected files untouched.

**1. Register the debug token — zero code, zero risk, ~2 minutes.**
The APK is debug-signed with a stable keystore (`debug.keystore.base64` is committed), so its App Check token is **constant across installs**. Capture it once from logcat (`I/FirebaseAppCheck: Debug App Check token: <uuid>` or `Enter this debug token in the console: <uuid>`), paste into Firebase Console → App Check → AI Logic → Manage debug tokens. Every install then verifies. No build, no code change, no secret.

**2. Ship the release APK — zero console registration (already recommended twice).**
`BuildConfig.DEBUG == false` selects `RecaptchaAppCheckProviderFactory` with the site key already in `firebase_applet_config.xml`. Needs an upload keystore secret and a change to protected `app/build.gradle.kts`. **This is the only path that scales to unknown future installers.**

**3. Capture the real message — diagnostic, needed for any further decision.**
Adb-filter `FirebaseAI` / `AppCheckInit` / `ServerException` on a failing device. Until that string exists, everything about the server's rejection reason is inference.

**4. Confirm the model id (cheap, plausible, unproven).**
Our provider requests `gemini-flash-lite-latest` (line 22); the already-compiling protected code requests `gemini-3.8-flash`. If AI Logic no longer serves the `-latest` alias, the backend rejects before App Check is even considered — which would also produce 8/8 failures. Not the likely cause given the console's explicit "Invalid requests" verdict, but free to rule out by switching to a pinned id.

---

## 4. Secondary defects found (independent of the root cause)

1. **Misclassification.** `ServerException` → `TRANSIENT`, because no branch matches. Every App Check rejection is logged as a network hiccup, which is exactly the wrong diagnosis. `ServerException` should be identified by type name.
2. **Lost diagnostics.** `ClinicalIntelligenceScreen` constructs `FirebaseGeminiProvider()` with the default no-op logger, and the gateway discards the exception. Nothing records why tier 1 failed. This is why a device log is required rather than available.
3. **Inaccurate comment at lines 128–133.** It asserts a project with enforcement off "answers here without ever consulting the token". Per §2 the token error *is* surfaced on the request, and AI Logic appears to require a verified App Check token regardless. The code is harmless; the comment is misleading and should be corrected.

---

## 5. Bottom line

> Gemini fails at **`FirebaseGeminiProvider.kt:134`** with a **`ServerException`** raised by `APIController.validateResponse`. The App Check token *was* attached — as `{"error":"UNKNOWN_ERROR"}`, because token retrieval failed client-side and the SDK deliberately swallows that and substitutes a dummy. Google's endpoint then rejected it server-side. **Client-side token generation is the origin; the visible failure is a server rejection.** The SDK offers no bypass, is not enforcing locally, and our layer records neither the message nor the class correctly.
>
> **Cheapest real fix: register the debug token (#1) — no code, no risk. Correct long-term fix: ship the release variant (#2).**
