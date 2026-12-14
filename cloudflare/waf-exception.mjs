#!/usr/bin/env node
/**
 * PR-004 — exempt the clinical gateway API from Cloudflare's challenge, from the command line.
 *
 * The problem this solves is measured, not theoretical. On 2026-12-13 the probe job in
 * `.github/workflows/main.yml` recorded:
 *
 *     GET https://ai.alanharhospital.com/health  ->  403, text/html, "Just a moment..."
 *
 * That page is served by Cloudflare's *edge* before the request reaches the Worker, so no amount of
 * Worker code can fix it, and `available` inside `/health` can never describe it. The app survives by
 * detecting the challenge and falling back once to the workers.dev hostname — which is a workaround,
 * not the ordered architecture.
 *
 * What "exempt" means here, precisely: a **skip** rule in the zone's custom firewall ruleset that
 * matches only `ai.alanharhospital.com`, only `/health`, the `/v1/` prefix and the `/capsules/` prefix —
 * the three paths the app actually calls. Everything else on the domain keeps the challenge. That is a smaller hole than
 * turning on a page rule, a smaller hole than disabling Under Attack Mode, and it is reversible with
 * `--rollback`.
 *
 * Usage (dry by default — it prints, it does not write):
 *
 *     export CLOUDFLARE_API_TOKEN=...          # Zone:Firewall Services:Edit  (+ Zone:Zone:Read)
 *     node cloudflare/waf-exception.mjs --print          # payload + curl, no token needed
 *     node cloudflare/waf-exception.mjs                  # show current ruleset and the diff
 *     node cloudflare/waf-exception.mjs --apply          # create/update the skip rule
 *     node cloudflare/waf-exception.mjs --verify         # probe the domain from here
 *     node cloudflare/waf-exception.mjs --rollback --apply
 *
 * Token scopes, learned the expensive way elsewhere in this repo: **Edit**, not Read. A read-only
 * token passes every GET and fails on the first write, which is exactly the run you wanted.
 */

const API = "https://api.cloudflare.com/client/v4";
const DOMAIN = process.env.WAF_DOMAIN || "ai.alanharhospital.com";
const ZONE_NAME = process.env.WAF_ZONE_NAME || "alanharhospital.com";
const RULE_TAG = "PR-004";
// PR-006 added `/capsules/`: the assistant's four-quadrant reader fetches
// `GET /capsules/{disease}` from the app, so without this the reader would be answered with the
// challenge page instead of a capsule — and it would look like a server bug from the phone.
const EXPRESSION =
  `(http.host eq "${DOMAIN}" and ` +
  `(http.request.uri.path eq "/health" or starts_with(http.request.uri.path, "/v1/") ` +
  `or starts_with(http.request.uri.path, "/capsules/")))`;

/**
 * The skip payload.
 *
 * `ruleset: "current"` skips the rest of the *custom* ruleset. The `phases`/`products` lists are what
 * also reach the Managed Challenge: a challenge raised by the WAF managed rules, by Bot Fight Mode, by
 * Security Level, or by a rate limit is a different product, and skipping one of them is the mistake
 * that produces a script that "worked" and a domain that still answers 403.
 *
 * Some product names only exist on certain plans; the API answers `invalid action parameters` when one
 * does not. When that happens the script prints the API's own words and names the subset to drop —
 * and the dashboard route in cloudflare/WAF_EXCEPTION.md still works.
 */
const SKIP_PARAMETERS = {
  ruleset: "current",
  phases: ["http_ratelimit", "http_request_firewall_managed", "http_request_sbfm"],
  products: ["waf", "bic", "hot", "securityLevel", "rateLimit", "uaBlock", "botManagement", "contentScanning"],
};

function buildRule() {
  return {
    action: "skip",
    action_parameters: SKIP_PARAMETERS,
    expression: EXPRESSION,
    description: `${RULE_TAG}: exempt the clinical gateway API (/health, /v1/, /capsules/) from the challenge`,
    enabled: true,
  };
}

const args = process.argv.slice(2);
const flag = (name) => args.includes(name);
const apply = flag("--apply");
const verify = flag("--verify") || flag("--verify-only");
const rollback = flag("--rollback");
const printOnly = flag("--print");

function token() {
  const value = process.env.CLOUDFLARE_API_TOKEN || "";
  return value.trim();
}

async function api(path, init = {}) {
  const response = await fetch(`${API}${path}`, {
    ...init,
    headers: {
      Authorization: `Bearer ${token()}`,
      "Content-Type": "application/json",
      ...(init.headers || {}),
    },
  });
  const text = await response.text();
  let body;
  try {
    body = JSON.parse(text);
  } catch {
    body = { success: false, errors: [{ message: text.slice(0, 400) }] };
  }
  return { status: response.status, ok: response.ok && body.success !== false, body };
}

function explain(errorBody) {
  const errors = (errorBody && errorBody.errors) || [];
  return errors.map((e) => `${e.code ?? ""} ${e.message ?? ""}`.trim()).join(" | ") || "no error detail";
}

// ---------------------------------------------------------------------------------------- printing

function printPlan() {
  const rule = buildRule();
  console.log("zone:      ", ZONE_NAME, "(the API resolves the id from this name)");
  console.log("host:      ", DOMAIN);
  console.log("rule:      ", rule.description);
  console.log("expression:", rule.expression);
  console.log("action:    ", rule.action);
  console.log("parameters:", JSON.stringify(rule.action_parameters));
  console.log();
  console.log("--- the exact write this script performs -------------------------------------------");
  console.log(`PUT ${API}/zones/{zone_id}/rulesets/phases/http_request_firewall_custom/entrypoint`);
  console.log(JSON.stringify({ rules: [rule] }, null, 2));
  console.log();
  console.log("--- equivalent curl (paste-able, for a shell without Node) -------------------------");
  console.log(`ZONE=$(curl -sS -H "Authorization: Bearer $CLOUDFLARE_API_TOKEN" \\
  "${API}/zones?name=${ZONE_NAME}" | python3 -c 'import sys,json;print(json.load(sys.stdin)["result"][0]["id"])')`);
  console.log(`curl -sS -X PUT -H "Authorization: Bearer $CLOUDFLARE_API_TOKEN" \\
  -H 'Content-Type: application/json' \\
  "${API}/zones/$ZONE/rulesets/phases/http_request_firewall_custom/entrypoint" \\
  -d '${JSON.stringify({ rules: [buildRule()] })}'`);
  console.log();
  console.log("--- after applying, prove it -------------------------------------------------------");
  console.log(`curl -sS -o /dev/null -w 'GET /health -> %{http_code}\\n' https://${DOMAIN}/health`);
  console.log("expected: 200 with a JSON body containing \"available\"; 403 with \"Just a moment...\" means the skip did not reach the challenge.");
}

// ----------------------------------------------------------------------------------------- probing

async function probeDomain() {
  const targets = [
    { method: "GET", url: `https://${DOMAIN}/health`, expect: [200] },
    { method: "GET", url: `https://${DOMAIN}/v1/chat/completions`, expect: [200, 405, 404, 422] },
    // A capsule that has not been published yet answers 404 *without* a challenge once the skip
    // reaches this path; a 403 here means the exemption stopped at /v1/.
    // 200 (a capsule is stored), 404 (store bound, disease unknown) and 503 (route live, no KV bound
    // yet) all mean the same thing for *this* probe: the request reached the Worker instead of a
    // challenge. A 403 here would be the WAF, and a 405 would mean the route is missing.
    { method: "GET", url: `https://${DOMAIN}/capsules/malaria`, expect: [200, 404, 503], showBody: true },
    // The call the app actually makes, with the app's own single-field body. This is the row the
    // PR-003 acceptance criterion names ("403 → 200 with 2.4"); probing GET only would let a skip
    // rule that covers GET but not POST pass review.
    {
      method: "POST",
      url: `https://${DOMAIN}/v1/chat/completions`,
      expect: [200],
      headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
      body: JSON.stringify({ prompt: "probe: answer only with the number 2.4" }),
      showBody: true,
    },
  ];
  let blocked = false;
  for (const target of targets) {
    try {
      const response = await fetch(target.url, {
        method: target.method,
        redirect: "manual",
        headers: target.headers,
        body: target.body,
      });
      const body = await response.text();
      const challenged =
        response.status === 403 && /just a moment|challenge-platform|cf-chl/i.test(body);
      const ok = target.expect.includes(response.status) && !challenged;
      console.log(
        `${ok ? "PASS" : "FAIL"}  ${target.method} ${target.url} -> ${response.status}` +
          (challenged ? " (Cloudflare challenge page)" : "")
      );
      if (target.showBody) {
        // The one place a body is worth printing: it is the proof that the model answered, not that
        // a proxy returned 200 with an error envelope.
        // 400, not 160: the POST row is the one that must show the *answer*, and a completion envelope
        // spends its first 160 characters on metadata — the evidence would be cut off before the text.
        console.log(`      body: ${body.replace(/\s+/g, " ").slice(0, 400)}`);
      }
      if (!ok) blocked = true;
    } catch (error) {
      console.log(`FAIL  ${target.method} ${target.url} -> ${error.message}`);
      blocked = true;
    }
  }
  console.log(
    blocked
      ? "\nThe official domain is still not usable from this network. Apply the rule, then re-run --verify."
      : "\nThe official domain answers without a challenge, including POST /v1/chat/completions.\nNext: set the repository variable WAF_DOMAIN_EXEMPT=true so probe-official-domain becomes fatal instead of tolerant."
  );
  return !blocked;
}

// -------------------------------------------------------------------------------------- ruleset io

async function zoneId() {
  if (process.env.CLOUDFLARE_ZONE_ID) return process.env.CLOUDFLARE_ZONE_ID;
  const { ok, body } = await api(`/zones?name=${encodeURIComponent(ZONE_NAME)}&per_page=5`);
  if (!ok) throw new Error(`zone lookup failed: ${explain(body)}`);
  const zone = (body.result || []).find((z) => z.name === ZONE_NAME);
  if (!zone) throw new Error(`zone ${ZONE_NAME} is not visible to this token`);
  return zone.id;
}

const ENTRY = (zone) => `/zones/${zone}/rulesets/phases/http_request_firewall_custom/entrypoint`;

async function currentRuleset(zone) {
  const { status, ok, body } = await api(ENTRY(zone));
  if (status === 404) return { id: null, rules: [] }; // no custom rules yet
  if (!ok) throw new Error(`reading the custom ruleset failed: ${explain(body)}`);
  return { id: body.result.id, rules: body.result.rules || [] };
}

function isOurs(rule) {
  return (rule.description || "").startsWith(RULE_TAG);
}

// --------------------------------------------------------------------------------------------- main

async function main() {
  if (printOnly) {
    printPlan();
    return 0;
  }

  // Pure verification touches nothing but the domain.
  //
  // `--verify` used to list the ruleset before probing, which meant it needed a token to answer a
  // question ("does the domain still challenge?") that has nothing to do with the account API. That
  // put the check behind a credential the person who needs it usually does not have — the clinician
  // or the sysadmin holding only a phone. Now the probe runs first and the ruleset only when asked
  // for (`--ruleset`), so `--verify` is a true read-only smoke test.
  if (verify && !apply && !rollback && !flag("--ruleset") && !flag("--show-ruleset")) {
    return (await probeDomain()) ? 0 : 1;
  }

  // Everything past this line reads or writes the account, so it needs the credential. A probe does
  // not, and saying so here (instead of at the top of main) is what makes --verify usable without one.
  if (!token()) {
    console.error(
      "CLOUDFLARE_API_TOKEN is not set.\n" +
        "  The token needs Zone:Firewall Services:Edit for " + ZONE_NAME + " (Edit, not Read).\n" +
        "  Probing needs no token at all: node cloudflare/waf-exception.mjs --verify\n" +
        "  To see exactly what would be written without a token: node cloudflare/waf-exception.mjs --print"
    );
    return 2;
  }

  const zone = await zoneId();
  const ruleset = await currentRuleset(zone);
  const ours = ruleset.rules.filter(isOurs);
  console.log(`zone ${ZONE_NAME} (${zone}) — entrypoint ruleset ${ruleset.id || "(none yet)"}`);
  console.log(`rules currently in the custom ruleset: ${ruleset.rules.length}`);
  ruleset.rules.forEach((r) => console.log(`  - ${r.action.padEnd(6)} ${r.description || "(no description)"}`));

  if (verify && !apply && !rollback) {
    return (await probeDomain()) ? 0 : 1;
  }

  if (rollback) {
    if (!ours.length) {
      console.log("\nNothing to roll back: no rule from this script is present.");
      return 0;
    }
    if (!apply) {
      console.log(`\n[dry run] would delete ${ours.length} rule(s)`);
      return 0;
    }
    const remaining = ruleset.rules.filter((r) => !isOurs(r));
    const { ok, body } = await api(ENTRY(zone), {
      method: "PUT",
      body: JSON.stringify({ rules: remaining.map(stripRule) }),
    });
    if (!ok) {
      console.error(`rollback failed: ${explain(body)}`);
      return 1;
    }
    console.log(`\nrolled back: ${remaining.length} rule(s) remain`);
    return 0;
  }

  const wanted = buildRule();
  const next = ours.length
    ? ruleset.rules.map((r) => (isOurs(r) ? { ...stripRule(r), ...wanted, id: r.id } : stripRule(r)))
    : [...ruleset.rules.map(stripRule), wanted];

  console.log(`\n${ours.length ? "updating" : "creating"} the ${RULE_TAG} skip rule`);
  console.log(`  expression: ${wanted.expression}`);

  if (!apply) {
    console.log("\n[dry run] re-run with --apply to write this. Payload:");
    console.log(JSON.stringify({ rules: next }, null, 2));
    return 0;
  }

  const { ok, body } = await api(ENTRY(zone), {
    method: "PUT",
    body: JSON.stringify({ rules: next }),
  });
  if (!ok) {
    const detail = explain(body);
    console.error(`write failed: ${detail}`);
    if (/invalid action parameters|products|phases/i.test(detail)) {
      console.error(
        "The account's plan does not accept one of the skip products above. Drop the unsupported name\n" +
          "from SKIP_PARAMETERS in this file (the dashboard path in cloudflare/WAF_EXCEPTION.md does the same thing), or apply\n" +
          "the equivalent rule in Security -> WAF -> Custom rules."
      );
    }
    return 1;
  }

  console.log(`\nwritten: ${(body.result.rules || []).length} rule(s) in the custom ruleset`);
  if (verify) {
    console.log("\nprobing (the edge rule usually propagates in seconds)…");
    await new Promise((r) => setTimeout(r, 3000));
    return (await probeDomain()) ? 0 : 1;
  }
  console.log(`\nnext: node cloudflare/waf-exception.mjs --verify`);
  return 0;
}

/** The API rejects unknown keys on write; only these belong in a rule. */
function stripRule(rule) {
  const { id, action, action_parameters, expression, description, enabled } = rule;
  return { ...(id ? { id } : {}), action, action_parameters, expression, description, enabled };
}

main().then(
  (code) => process.exit(code),
  (error) => {
    console.error(`error: ${error.message}`);
    process.exit(1);
  }
);
