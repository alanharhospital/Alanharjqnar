/**
 * Prints the Workers AI text-generation catalogue for one account.
 *
 * Exists because "the model id is right" was an assumption that only a real deployment could falsify:
 * the live gateway answered 5007 «No such model @cf/meta/llama-3.3-70b-instruct». This turns the correct
 * id into a fact.
 *
 * Usage: CLOUDFLARE_API_TOKEN=… node list-models.mjs <account-id>
 */
const token = process.env.CLOUDFLARE_API_TOKEN;
const account = process.argv[2];
if (!token || !account) {
  console.error("usage: CLOUDFLARE_API_TOKEN=… node list-models.mjs <account-id>");
  process.exit(2);
}

const res = await fetch(`https://api.cloudflare.com/client/v4/accounts/${account}/ai/models/search?per_page=100`, {
  headers: { Authorization: `Bearer ${token}` },
});
const body = await res.json().catch(() => null);
if (res.status !== 200 || !body) {
  console.log(`::error title=MODELS::search failed HTTP ${res.status}`);
  console.log(JSON.stringify(body).slice(0, 400));
  process.exit(1);
}

const models = body.result || [];
const names = models.map((m) => m.name || "").filter(Boolean);
const llama = names.filter((n) => /llama/i.test(n));
const generation = names.filter((n) => /instruct|chat|3\.[13]|qwen|mistral|gemma/i.test(n));

console.log(`total models: ${names.length}`);
console.log(`llama: ${llama.join(", ") || "(none)"}`);
console.log(`chat/instruct: ${generation.slice(0, 20).join(", ")}`);
console.log(`::notice title=MODELS::${names.length} models; llama: ${llama.slice(0, 8).join(", ") || "none"}`);
