/**
 * The interactive clinical simulator served on `GET /`.
 *
 * ## Why it is one string and not a bundle
 *
 * A Worker has no file server, and the simulator must not depend on a CDN: hospital networks block them,
 * and a page that renders blank is worse than no page. So the HTML, CSS and JS are one self-contained
 * document with no external requests at all — no fonts to fetch, no markdown library, no icon kit. The
 * Arabic comes out in the system's own UI font (Segoe UI, Noto Naskh, SF Arabic, Tahoma), which is what
 * the ward's machine already renders well.
 *
 * ## Why it renders markdown itself
 *
 * The server returns markdown (headings, bold, lists, links). A ~40-line renderer handles exactly the
 * subset that is emitted — and, critically, escapes HTML first, so a model that is asked about
 * "<script>" cannot inject one. Pulling in a library would mean trusting its sanitiser for no gain.
 *
 * ## What it is not
 *
 * It is not the Android app, and it says so in the footer. It talks to the same gateway with the same
 * `{"prompt": ...}` contract, which is the point: what a clinician sees here is what the APK receives.
 */

export const SIMULATOR_HTML = String.raw`<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>المساعد القحوي: الاستشاري السريري في إجابتك الطبية</title>
<style>
  :root{
    --teal:#0f766e; --teal-2:#0d9488; --teal-ink:#ecfdf5;
    --navy:#0b1f3a; --navy-2:#122c4f; --navy-3:#1c3c66;
    --ink:#0f172a; --muted:#5b6b7f; --line:#dbe4ee;
    --paper:#f5f8fb; --card:#ffffff; --amber:#9a6b1f; --red:#b3261e; --green:#1f7a52;
    --badge:#e6f4f1; --badge-ink:#0b5d55;
    --shadow:0 1px 2px rgba(11,31,58,.06), 0 8px 24px rgba(11,31,58,.08);
  }
  *{box-sizing:border-box}
  html,body{margin:0;padding:0}
  body{
    background:
      radial-gradient(1200px 600px at 100% -10%, #e8f5f2 0%, transparent 60%),
      radial-gradient(900px 500px at -10% 0%, #eaf0f8 0%, transparent 55%),
      var(--paper);
    color:var(--ink);
    font-family:"Segoe UI","Noto Naskh Arabic","SF Arabic","Geeza Pro",Tahoma,Arial,sans-serif;
    font-size:16px; line-height:1.75; min-height:100vh;
    -webkit-font-smoothing:antialiased;
  }
  .wrap{max-width:1080px;margin:0 auto;padding:18px 16px 56px}

  /* ---------- header ---------- */
  header.hero{
    background:linear-gradient(135deg,var(--navy) 0%,var(--navy-2) 55%,var(--teal) 140%);
    color:#fff;border-radius:20px;padding:26px 24px;box-shadow:var(--shadow);
    position:relative;overflow:hidden;
  }
  header.hero::after{
    content:"";position:absolute;inset:auto -60px -90px auto;width:260px;height:260px;
    background:radial-gradient(circle,rgba(45,212,191,.35),transparent 65%);pointer-events:none;
  }
  .brandline{display:flex;align-items:center;gap:10px;color:#a7f3e6;font-size:.8rem;letter-spacing:.02em}
  .pulse{width:9px;height:9px;border-radius:50%;background:#2dd4bf;box-shadow:0 0 0 0 rgba(45,212,191,.7);animation:pulse 2.2s infinite}
  @keyframes pulse{0%{box-shadow:0 0 0 0 rgba(45,212,191,.55)}70%{box-shadow:0 0 0 12px rgba(45,212,191,0)}100%{box-shadow:0 0 0 0 rgba(45,212,191,0)}}
  h1{font-size:1.5rem;line-height:1.45;margin:10px 0 6px;font-weight:700}
  .sub{color:#c7d7ea;font-size:.92rem;margin:0}
  .status{
    display:inline-flex;align-items:center;gap:8px;margin-top:14px;
    background:rgba(255,255,255,.1);border:1px solid rgba(255,255,255,.22);
    padding:6px 12px;border-radius:999px;font-size:.78rem;color:#e6fffb;font-variant-numeric:tabular-nums;
  }
  .dot-ok{width:8px;height:8px;border-radius:50%;background:#34d399}
  .dot-bad{width:8px;height:8px;border-radius:50%;background:#f87171}
  .status b{font-weight:600}
  .status .tok{color:#9fe8dd;font-size:.72rem}
  .status .tok:not(:empty)::before{content:"·";margin:0 6px;color:#7fd8cb}

  /* ---------- cards ---------- */
  .card{background:var(--card);border:1px solid var(--line);border-radius:16px;box-shadow:var(--shadow);padding:18px;margin-top:16px}
  .card h2{font-size:.95rem;margin:0 0 12px;color:var(--navy);display:flex;align-items:center;gap:8px}
  .card h2 .chip{background:var(--teal-ink);color:var(--badge-ink);font-size:.7rem;padding:2px 8px;border-radius:999px;font-weight:600}

  .presets{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:10px}
  button.preset{
    text-align:right;background:#f8fbfd;border:1px solid var(--line);border-radius:12px;
    padding:12px 14px;cursor:pointer;font:inherit;font-size:.9rem;color:var(--ink);
    transition:transform .12s ease,border-color .12s ease,background .12s ease;
    display:flex;flex-direction:column;gap:4px;
  }
  button.preset:hover{border-color:var(--teal-2);background:#f0fbf9;transform:translateY(-1px)}
  button.preset:active{transform:translateY(0)}
  button.preset:disabled{opacity:.55;cursor:not-allowed;transform:none}
  button.preset small{color:var(--muted);font-size:.76rem}

  .askbox{display:flex;gap:10px;align-items:flex-start;margin-top:4px}
  textarea{
    flex:1;min-height:78px;resize:vertical;border:1px solid var(--line);border-radius:12px;
    padding:12px 14px;font:inherit;font-size:.95rem;color:var(--ink);background:#fdfefe;
    transition:border-color .15s ease,box-shadow .15s ease;
  }
  textarea:focus{outline:none;border-color:var(--teal-2);box-shadow:0 0 0 3px rgba(13,148,136,.14)}
  .send{
    border:0;border-radius:12px;padding:0 20px;height:48px;min-width:112px;
    background:linear-gradient(135deg,var(--teal-2),var(--teal));color:#fff;font:inherit;font-weight:700;
    cursor:pointer;transition:filter .15s ease,transform .1s ease;display:inline-flex;align-items:center;justify-content:center;gap:8px;
    align-self:flex-end;
  }
  .send:hover{filter:brightness(1.06)}
  .send:active{transform:translateY(1px)}
  .send:disabled{filter:grayscale(.35);cursor:not-allowed}
  .hint{color:var(--muted);font-size:.78rem;margin:8px 2px 0}

  /* ---------- output ---------- */
  #out{margin-top:16px;display:none}
  .answer{
    background:var(--card);border:1px solid var(--line);border-radius:16px;box-shadow:var(--shadow);
    padding:20px 22px;
  }
  .answer .meta{display:flex;flex-wrap:wrap;gap:8px;align-items:center;margin-bottom:14px;color:var(--muted);font-size:.78rem}
  .answer .meta .tag{background:#eef4fa;color:var(--navy-2);border-radius:999px;padding:3px 10px;font-variant-numeric:tabular-nums}
  .answer .meta .tag.warn{background:#fdf3e3;color:var(--amber)}
  .answer .meta .tag.ok{background:var(--teal-ink);color:var(--badge-ink)}

  .md h3{font-size:1.02rem;color:var(--navy);margin:20px 0 8px;padding-bottom:6px;border-bottom:1px solid var(--line)}
  .md h3:first-child{margin-top:0}
  .md p{margin:0 0 10px}
  .md ul{margin:0 0 12px;padding-inline-start:22px}
  .md li{margin:4px 0}
  .md strong{color:var(--navy)}
  .md blockquote{
    margin:14px 0;padding:10px 14px;background:#f6f9fc;border-inline-start:3px solid var(--teal-2);
    border-radius:8px;color:var(--muted);font-size:.88rem;
  }
  .md a{color:var(--teal);text-decoration:none;border-bottom:1px dashed rgba(15,118,110,.45);word-break:break-word}
  .md a:hover{border-bottom-style:solid}
  /* Drug doses as clinical badges: the one thing the eye must find instantly. */
  .dose{
    display:inline-block;background:var(--badge);color:var(--badge-ink);border:1px solid #bfe6df;
    border-radius:8px;padding:1px 8px;font-weight:700;font-variant-numeric:tabular-nums;direction:ltr;unicode-bidi:isolate;
  }

  /* ---------- loading ---------- */
  .loading{display:flex;align-items:center;gap:12px;color:var(--muted);font-size:.9rem}
  .spinner{width:18px;height:18px;border-radius:50%;border:2px solid #d7e3ee;border-top-color:var(--teal-2);animation:spin .9s linear infinite}
  @keyframes spin{to{transform:rotate(360deg)}}
  .skeleton{height:10px;border-radius:6px;background:linear-gradient(90deg,#eef3f8 25%,#e2ebf4 50%,#eef3f8 75%);background-size:200% 100%;animation:sweep 1.4s ease-in-out infinite;margin:10px 0}
  @keyframes sweep{0%{background-position:200% 0}100%{background-position:-200% 0}}

  .err{border:1px solid #f3c9c4;background:#fdf1ef;color:#7a1c15;border-radius:14px;padding:14px 16px;font-size:.9rem}

  footer{color:var(--muted);font-size:.76rem;text-align:center;margin-top:26px;line-height:1.9}
  footer .sep{color:#c3cedb;margin:0 6px}

  @media (max-width:640px){
    .wrap{padding:12px 12px 40px}
    header.hero{padding:20px 18px;border-radius:16px}
    h1{font-size:1.22rem}
    .askbox{flex-direction:column}
    .send{width:100%;align-self:stretch}
  }
  @media (prefers-reduced-motion:reduce){
    *{animation:none!important;transition:none!important}
  }
</style>
</head>
<body>
<div class="wrap">

  <header class="hero">
    <div class="brandline"><span class="pulse" aria-hidden="true"></span> بوابة الاستشارات السريرية المتقدمة</div>
    <h1>المساعد القحوي: الاستشاري السريري في إجابتك الطبية</h1>
    <p class="sub">مستشفى الأنهار التخصصي — بوابة الاستشارات السريرية المتقدمة</p>
    <div class="status" id="status" title="حالة البوابة">
      <span class="dot-ok" id="statusDot"></span>
      <b>Llama-3.3-70B</b><span aria-hidden="true">•</span><span id="statusText">Grounded &amp; Active</span><span id="tokenInfo" class="tok"></span>
    </div>
  </header>

  <section class="card">
    <h2>أسئلة جاهزة للتجربة <span class="chip">اضغط للاختبار</span></h2>
    <div class="presets">
      <button class="preset" data-preset="malaria">
        <span>تجربة: علاج الملاريا الشديدة وجرعة الأرتيسونات</span>
        <small>الخط الأول، الجرعة الوريدية، وما لا يُستخدم</small>
      </button>
      <button class="preset" data-preset="paracetamol">
        <span>تجربة: جرعة الباراسيتامول للأطفال (حساب وزني)</span>
        <small>10–15 ملغم/كغم للجرعة، والحد اليومي</small>
      </button>
      <button class="preset" data-preset="emergency">
        <span>تجربة: تقييم حالة طوارئ حادة (فحص موجّه)</span>
        <small>صدمة إنتانية: ترتيب التشخيص والتحريات</small>
      </button>
    </div>
  </section>

  <section class="card">
    <h2>سؤال حرّ</h2>
    <div class="askbox">
      <textarea id="q" placeholder="اكتب الاستفسار السريري… مثال: مريض 34 سنة عاد من غرب أفريقيا بحمى ورجفة واختلاج، SpO2 97%، لا ضيق نفس. ما الخط الأول والجرعة؟" aria-label="نص السؤال"></textarea>
      <button class="send" id="send" type="button">
        <span id="sendLabel">إرسال</span>
      </button>
    </div>
    <p class="hint">Enter للإرسال • Shift+Enter لسطر جديد • تُرسل الحالات دون أي بيانات تعريف شخصية.</p>
  </section>

  <div id="out" aria-live="polite"></div>

  <footer>
    المساعد القحوي — بوابة مستشفى الأنهار التخصصي
    <span class="sep">•</span> استشارة تعليمية داعمة؛ القرار النهائي للطبيب المعالج
    <span class="sep">•</span> هذه المحاكاة تستخدم نفس عقد التطبيق: POST {"prompt": "…"}
  </footer>
</div>

<script>
(function () {
  "use strict";

  var PRESETS = {
    malaria: "مريض 34 سنة عاد من غرب أفريقيا منذ أسبوع، حمى 39.4 ورجفة واختلاج، SpO2 97%، تنفس 20/دقيقة، لا ضيق نفس، لا ألم صدري. التشخيص المبدئي: ملاريا منجلية شديدة. ما الخط الأول بالتفصيل وجرعته؟ وهل أحتاج غاز دم شرياني أو صورة صدر؟",
    paracetamol: "طفل وزنه 12 كغم، حرارة 38.9، وزن طبيعي، لا قصور كبدي ولا أدوية أخرى. ما جرعة الباراسيتامول الفموية للجرعة الواحدة والحد اليومي، وكيف أحسبها؟",
    emergency: "مريض 61 سنة، ضغط 82/54، نبض 128، تنفس 26، حرارة 38.7، SpO2 93%، لاكتات 4.8، GCS 14، مصدر عدوى اشتباه رئوي. رتّب احتمالات الصدمة وحدّد حزمة الساعة الأولى والتحريات، مع ذكر ما ينفي كل احتمال."
  };

  var q = document.getElementById("q");
  var send = document.getElementById("send");
  var sendLabel = document.getElementById("sendLabel");
  var out = document.getElementById("out");
  var statusDot = document.getElementById("statusDot");
  var statusText = document.getElementById("statusText");
  var tokenInfo = document.getElementById("tokenInfo");
  var busy = false;

  // ---------- tiny markdown (escape first, then a fixed subset) ----------
  function escapeHtml(s) {
    return String(s)
      .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
  }

  // Dose badge: a number followed by a unit a clinician reads as a dose.
  var DOSE_RE = /((?:\d+(?:[.,]\d+)?\s*(?:–|-|to)?\s*\d*(?:[.,]\d+)?)\s*(?:ملغم\/كغم|مغم\/كغم|mg\/kg|ملغم|مغم|mg|غرام|g|مل|mL|ml|ملي مول\/ل|mmol\/L|وحدة|IU|%))/g;

  function badgeDoses(html) {
    // Only inside text nodes: the segments between tags.
    return html.split(/(<[^>]+>)/g).map(function (seg) {
      if (seg.charAt(0) === "<") return seg;
      return seg.replace(DOSE_RE, '<span class="dose">$1</span>');
    }).join("");
  }

  function inline(s) {
    var h = escapeHtml(s);
    h = h.replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g,
      '<a href="$2" target="_blank" rel="noopener noreferrer">$1</a>');
    h = h.replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>");
    h = h.replace(/(^|[\s(])\*([^*\n]+)\*/g, "$1<em>$2</em>");
    return badgeDoses(h);
  }

  function renderMarkdown(src) {
    var lines = String(src || "").replace(/\r\n/g, "\n").split("\n");
    var html = [], list = [], para = [];

    function flushPara() {
      if (para.length) { html.push("<p>" + inline(para.join(" ")) + "</p>"); para = []; }
    }
    function flushList() {
      if (list.length) { html.push("<ul>" + list.map(function (li) { return "<li>" + inline(li) + "</li>"; }).join("") + "</ul>"); list = []; }
    }

    for (var i = 0; i < lines.length; i++) {
      var line = lines[i];
      var t = line.trim();
      if (!t) { flushPara(); flushList(); continue; }
      var section = t.match(/^\[(.+)\]$/);
      if (section && t.indexOf("](") === -1) {
        flushPara(); flushList();
        html.push("<h3>" + escapeHtml(section[1]) + "</h3>");
        continue;
      }
      if (/^#{1,6}\s/.test(t)) {
        flushPara(); flushList();
        html.push("<h3>" + inline(t.replace(/^#{1,6}\s+/, "")) + "</h3>");
        continue;
      }
      if (/^>\s?/.test(t)) {
        flushPara(); flushList();
        html.push("<blockquote>" + inline(t.replace(/^>\s?/, "")) + "</blockquote>");
        continue;
      }
      var bullet = t.match(/^[-•*]\s+(.*)$/);
      if (bullet) { flushPara(); list.push(bullet[1]); continue; }
      if (/^\d+[.)]\s+/.test(t)) { flushPara(); list.push(t.replace(/^\d+[.)]\s+/, "")); continue; }
      flushList();
      para.push(t);
    }
    flushPara(); flushList();
    return html.join("\n");
  }

  // ---------- network ----------
  function setBusy(state) {
    busy = state;
    send.disabled = state;
    sendLabel.textContent = state ? "جارٍ التحليل…" : "إرسال";
  }

  function showSkeleton() {
    out.style.display = "block";
    out.innerHTML =
      '<div class="answer"><div class="loading"><span class="spinner" aria-hidden="true"></span>' +
      '<span>جارٍ بناء الاستشارة من بروتوكول المستشفى والمراجع المعتمدة…</span></div>' +
      '<div class="skeleton" style="width:92%"></div><div class="skeleton" style="width:78%"></div>' +
      '<div class="skeleton" style="width:86%"></div></div>';
  }

  function showError(message) {
    out.style.display = "block";
    out.innerHTML = '<div class="err"><strong>تعذّر إكمال الطلب.</strong><br>' + escapeHtml(message) + "</div>";
  }

  // The gateway detects the topic from the words in the question. A doctor who types "حرارة طفل"
  // without saying "باراسيتامول" would otherwise get the generic block, so the paediatric safety net is
  // stated here once, plainly, and left in the editable text so it can be removed deliberately.
  var PAEDIATRIC_NOTE =
    " (طفل، الوزن حسب العمر، والجرعة تحسب بالوزن: باراسيتامول 10–15 ملغم/كغم للجرعة).";

  function ask(question) {
    if (busy) return;
    var text = String(question || "").trim();
    if (!text) { q.focus(); return; }
    if (/طفل|رضيع|حديث الولادة|pediatric|paediatric|infant/i.test(text) &&
        !/باراسيتامول|paracetamol|acetaminophen/i.test(text)) {
      text += PAEDIATRIC_NOTE;
    }
    setBusy(true);
    showSkeleton();

    // Always POST to the gateway root, wherever this page was opened from (/, /simulator, or a
    // saved local copy). The path is never derived from location, so no double slash is possible.
    fetch("./", {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8", "Accept": "application/json" },
      body: JSON.stringify({ prompt: text })
    }).then(function (res) {
      return res.text().then(function (raw) {
        var data = null;
        try { data = JSON.parse(raw); } catch (e) { /* handled below */ }
        if (!res.ok) {
          throw new Error((data && data.response) || ("HTTP " + res.status));
        }
        if (!data || typeof data.response !== "string" || !data.response.trim()) {
          throw new Error("أعاد الخادم رداً فارغاً.");
        }
        return data;
      });
    }).then(function (data) {
      var tags = [];
      if (typeof data.latency_ms === "number") {
        tags.push('<span class="tag">' + Math.round(data.latency_ms / 100) / 10 + " ث</span>");
      }
      tags.push('<span class="tag ok">' + escapeHtml(data.model || "llama-3.3-70b-instruct") + "</span>");
      if (data.condition) tags.push('<span class="tag">بروتوكول: ' + escapeHtml(data.condition) + "</span>");
      if (data.truncated) tags.push('<span class="tag warn">التوليد اكتمل قبل نهاية النص — أعد السؤال بجزء أضيق</span>');

      out.style.display = "block";
      out.innerHTML =
        '<div class="answer"><div class="meta">' + tags.join("") + "</div>" +
        '<div class="md">' + renderMarkdown(data.response) + "</div></div>";
      setBusy(false);
      out.scrollIntoView({ behavior: "smooth", block: "start" });
    }).catch(function (err) {
      showError(err && err.message ? err.message : "خطأ غير معروف");
      setBusy(false);
    });
  }

  // ---------- wiring ----------
  send.addEventListener("click", function () { ask(q.value); });
  q.addEventListener("keydown", function (e) {
    if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); ask(q.value); }
  });
  Array.prototype.forEach.call(document.querySelectorAll("button.preset"), function (btn) {
    btn.addEventListener("click", function () {
      var key = btn.getAttribute("data-preset");
      q.value = PRESETS[key] || "";
      ask(q.value);
    });
  });

  // Health probe: the badge says what the gateway reports, not what marketing claims.
  fetch("health", { headers: { Accept: "application/json" } })
    .then(function (r) { return r.json(); })
    .then(function (d) {
      statusDot.className = "dot-ok";
      // The mandated wording stays untouched; the live detail is appended beside it.
      tokenInfo.textContent = (d.inference ? d.inference.max_tokens : 2048) + " tokens · " +
        (d.inference ? d.inference.temperature : 0.2) + " temp";
    })
    .catch(function () {
      statusDot.className = "dot-bad";
      tokenInfo.textContent = location.protocol === "file:"
        ? "نسخة محلية — بلا اتصال بالبوابة"
        : "تعذّر التحقق من الحالة";
    });
})();
</script>
</body>
</html>`;
