#!/usr/bin/env node
/**
 * Writes the Worker's provisional capsule to the fixture the Kotlin suite reads.
 *
 * The fixture is generated from `provisionalCapsule()` itself rather than copied by hand, for the same
 * reason the PR-006 fixtures come from the bot: a parser tested against invented JSON tests nothing.
 * Run after changing the fallback document:
 *
 *   node toolbox/capsules/emit_provisional_fixture.mjs
 */
import { writeFileSync } from "node:fs";
import { provisionalCapsule } from "../../cloudflare-worker/src/gateway.js";

const target = process.argv[2] || "verification/fixtures/capsules/provisional_malaria.json";
// A fixed timestamp: the fixture is compared byte-for-byte by nothing, but a diff that only moves
// `generated_at` is noise in every review.
const body = provisionalCapsule("malaria", Date.UTC(2026, 11, 13, 0, 0, 0));
writeFileSync(target, `${JSON.stringify(body, null, 2)}\n`, "utf8");
console.log(`wrote ${target}`);
