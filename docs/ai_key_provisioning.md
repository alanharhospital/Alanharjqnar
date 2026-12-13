# AI key provisioning (IT only)

The hospital's Groq key is provisioned at **build time**. Clinicians never type a key: the provider
settings sheet only shows a key field to an administrator, and only when no key is working.

## Sources, in precedence order

1. A key an administrator saved on the device (`AiKeyVault.saveKey`). Always wins, including over a
   revocation.
2. The provisioned default, resolved from the manifest entry
   `com.example.alanhar.groq_api_key` (`HospitalDefaultKeys`).
3. Nothing — the provider sheet asks IT once, and the offline vault deck answers meanwhile.

## Rotating the key

Change the secret and rebuild. No code change is involved. Revoking a default requires
`AiKeyVault.revokeHospitalDefault()`, which writes a marker file so the deletion survives restarts;
`restoreHospitalDefault()` undoes it.

## How to supply it

Set `GROQ_API_KEY` as a CI secret (the Secrets Gradle Plugin reads `.env`, whose format is `.env.example`),
or inject the manifest entry directly at build time.

## Hard constraint on `.env` and `.env.example`

**These files must stay plain ASCII with no double quotes, single quotes, backticks or backslashes.**

The Secrets plugin folds their contents into *generated Java*. A quote character in a comment lands
inside a generated Java string literal and fails `compileDebugJavaWithJavac` with
`illegal start of expression` — a build error whose message points at no file. This already cost one
red CI run, so `verification/ApiAudit.py` (`check_secrets_input_safety`) now rejects such a character
before it can reach CI.

Consequence: build-time documentation lives here, in Markdown, not in `.env.example`.
