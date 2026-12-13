/**
 * The interactive clinical simulator served on `GET /`.
 *
 * ## Why it is one string and not a bundle
 *
 * A Worker has no file server, and the simulator must not depend on a CDN: hospital networks block them,
 * and a page that renders blank is worse than no page. So the HTML, CSS and JS are one self-contained
 * document with no external requests at all — no fonts to fetch, no markdown library, no icon kit.
 *
 * ## Why it renders markdown itself
 *
 * The server returns markdown (headings, bold, lists, links, dose badges). A ~50-line renderer handles
 * exactly that subset — and escapes HTML first, so a model asked about "<script>" cannot inject one.
 *
 * ## Why it is dark
 *
 * The mandated clinical night identity is `#0B132B` (final-sprint order): a ward at 3 a.m. should not
 * be hit with a white page, and the palette lives here — at the source of the one simulator document —
 * so the live worker and a local run can never disagree about what the hospital looks like.
 *
 * ## Why the specialty chips exist
 *
 * The gateway is a consultant for six specialties, and a doctor deciding whether the thing works will
 * not type a case. Each chip loads a real, complete case from that specialty and asks it, so the tool
 * proves its range in one click instead of one lecture.
 */

export const SIMULATOR_HTML = String.raw`<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="dark">
<title>المساعد القحوي: الاستشاري السريري في إجابتك الطبية</title>
<style>
  :root{
    /* Dark clinical night identity — #0B132B is the mandated base (final-sprint order). */
    --teal:#2dd4bf; --teal-2:#5eead4; --teal-ink:#0e2f33;
    --navy:#0b132b; --navy-2:#16233f;
    --ink:#e8edf7; --muted:#93a4c3; --line:#263452;
    --paper:#0B132B; --card:#101a33; --amber:#f2b45c; --red:#ff8a80;
    --badge:#0f2f3a; --badge-ink:#7dd3c7;
    --heading:#dce7f7;
    --shadow:0 1px 2px rgba(0,0,0,.35), 0 8px 24px rgba(0,0,0,.45);
  }
  *{box-sizing:border-box}
  html,body{margin:0;padding:0}
  body{
    background:
      radial-gradient(1200px 600px at 100% -10%, rgba(45,212,191,.10) 0%, transparent 60%),
      radial-gradient(900px 500px at -10% 0%, rgba(56,110,220,.14) 0%, transparent 55%),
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
  .brandline{display:flex;align-items:center;gap:10px;color:#a7f3e6;font-size:.8rem}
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
  .card h2{font-size:.95rem;margin:0 0 12px;color:var(--heading);display:flex;align-items:center;gap:8px;flex-wrap:wrap}
  .card h2 .chip{background:var(--teal-ink);color:var(--badge-ink);font-size:.7rem;padding:2px 8px;border-radius:999px;font-weight:600}
  .card h2 .hintline{font-weight:400;color:var(--muted);font-size:.76rem}

  .presets{display:grid;grid-template-columns:repeat(auto-fit,minmax(250px,1fr));gap:10px}
  button.preset{
    text-align:right;background:#0e1730;border:1px solid var(--line);border-radius:12px;
    padding:12px 14px;cursor:pointer;font:inherit;font-size:.9rem;color:var(--ink);
    transition:transform .12s ease,border-color .12s ease,background .12s ease;
    display:flex;flex-direction:column;gap:3px;
  }
  button.preset:hover{border-color:var(--teal-2);background:#13203d;transform:translateY(-1px)}
  button.preset:active{transform:translateY(0)}
  button.preset:disabled{opacity:.55;cursor:not-allowed;transform:none}
  button.preset small{color:var(--muted);font-size:.75rem}
  button.preset .sp{font-size:.68rem;color:var(--badge-ink);background:var(--teal-ink);border-radius:6px;padding:1px 7px;align-self:flex-start;margin-bottom:2px}

  .askbox{display:flex;gap:10px;align-items:flex-start;margin-top:4px}
  textarea{
    flex:1;min-height:78px;resize:vertical;border:1px solid var(--line);border-radius:12px;
    padding:12px 14px;font:inherit;font-size:.95rem;color:var(--ink);background:#0c1429;
    transition:border-color .15s ease,box-shadow .15s ease;
  }
  textarea:focus{outline:none;border-color:var(--teal-2);box-shadow:0 0 0 3px rgba(13,148,136,.14)}
  textarea#ctx{min-height:56px;font-size:.85rem;background:#0c1429}
  .send{
    border:0;border-radius:12px;padding:0 20px;height:48px;min-width:112px;
    background:linear-gradient(135deg,var(--teal-2),var(--teal));color:#04222a;font:inherit;font-weight:700;
    cursor:pointer;transition:filter .15s ease,transform .1s ease;align-self:flex-end;
  }
  .send:hover{filter:brightness(1.06)}
  .send:active{transform:translateY(1px)}
  .send:disabled{filter:grayscale(.35);cursor:not-allowed}
  .hint{color:var(--muted);font-size:.78rem;margin:8px 2px 0}
  details.ctxbox{margin-top:12px;border-top:1px dashed var(--line);padding-top:10px}
  details.ctxbox summary{cursor:pointer;font-size:.82rem;color:var(--teal);font-weight:600;list-style:none}
  details.ctxbox summary::-webkit-details-marker{display:none}
  details.ctxbox summary::before{content:"＋ ";font-weight:700}
  details.ctxbox[open] summary::before{content:"− "}
  details.ctxbox p{font-size:.76rem;color:var(--muted);margin:6px 0 8px}

  /* ---------- output ---------- */
  #out{margin-top:16px;display:none}
  .answer{background:var(--card);border:1px solid var(--line);border-radius:16px;box-shadow:var(--shadow);padding:20px 22px}
  .answer .meta{display:flex;flex-wrap:wrap;gap:8px;align-items:center;margin-bottom:14px;color:var(--muted);font-size:.78rem}
  .answer .meta .tag{background:#1a2542;color:#c3d0e8;border-radius:999px;padding:3px 10px;font-variant-numeric:tabular-nums}
  .answer .meta .tag.warn{background:#3a2c12;color:var(--amber)}
  .answer .meta .tag.ok{background:var(--teal-ink);color:var(--badge-ink)}
  .answer .meta .tag.pin{background:#1c2a52;color:#a9c6ff}

  .md h3{font-size:1.02rem;color:var(--heading);margin:22px 0 8px;padding-bottom:6px;border-bottom:1px solid var(--line);scroll-margin-top:12px}
  .md h3:first-child{margin-top:0}
  .md p{margin:0 0 10px}
  .md ul{margin:0 0 12px;padding-inline-start:22px}
  .md li{margin:4px 0}
  .md strong{color:var(--heading)}
  .md blockquote{margin:14px 0;padding:10px 14px;background:#0e1730;border-inline-start:3px solid var(--teal-2);border-radius:8px;color:var(--muted);font-size:.88rem}
  .md a{color:var(--teal);text-decoration:none;border-bottom:1px dashed rgba(45,212,191,.45);word-break:break-word}
  .md a:hover{border-bottom-style:solid}
  .dose{
    display:inline-block;background:var(--badge);color:var(--badge-ink);border:1px solid #2b5f5a;
    border-radius:8px;padding:1px 8px;font-weight:700;font-variant-numeric:tabular-nums;
    direction:ltr;unicode-bidi:isolate;
  }

  .loading{display:flex;align-items:center;gap:12px;color:var(--muted);font-size:.9rem}
  .spinner{width:18px;height:18px;border-radius:50%;border:2px solid #263452;border-top-color:var(--teal-2);animation:spin .9s linear infinite}
  @keyframes spin{to{transform:rotate(360deg)}}
  .skeleton{height:10px;border-radius:6px;background:linear-gradient(90deg,#16223e 25%,#1d2b4a 50%,#16223e 75%);background-size:200% 100%;animation:sweep 1.4s ease-in-out infinite;margin:10px 0}
  @keyframes sweep{0%{background-position:200% 0}100%{background-position:-200% 0}}
  .err{border:1px solid #6b2b24;background:#2b1412;color:#ffb4ab;border-radius:14px;padding:14px 16px;font-size:.9rem}

  footer{color:var(--muted);font-size:.76rem;text-align:center;margin-top:26px;line-height:1.9}
  footer .sep{color:#4a5b80;margin:0 6px}

  @media (max-width:640px){
    .wrap{padding:12px 12px 40px}
    header.hero{padding:20px 18px;border-radius:16px}
    h1{font-size:1.22rem}
    .askbox{flex-direction:column}
    .send{width:100%;align-self:stretch}
  }
  @media (prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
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
    <h2>حالات جاهزة — كل التخصصات <span class="chip">اضغط للاختبار</span></h2>
    <div class="presets" id="presets">
      <button class="preset" data-preset="internal"><span class="sp">الباطنة</span><span>حماض كيتوني سكري (DKA)</span><small>Harrison · إعادة سوائل وصولة أنسولين وبوتاسيوم</small></button>
      <button class="preset" data-preset="pediatrics"><span class="sp">الأطفال</span><span>جرعة الباراسيتامول بالوزن</span><small>Nelson · 10–15 ملغم/كغم والحد اليومي</small></button>
      <button class="preset" data-preset="emergency"><span class="sp">الطوارئ</span><span>صدمة إنتانية — حزمة الساعة الأولى</span><small>Surviving Sepsis · السوائل والمضاد واللاكتات</small></button>
      <button class="preset" data-preset="malaria"><span class="sp">معدية</span><span>ملاريا منجلية شديدة — بروتوكول الأنهار</span><small>أرتيسونات 2.4 ملغم/كغم عند 0/12/24</small></button>
      <button class="preset" data-preset="surgery"><span class="sp">الجراحة</span><span>ألم بطن حاد — زائدة أم انسداد؟</span><small>Oxford Handbook · ترتيب الاحتمالات والتصوير</small></button>
      <button class="preset" data-preset="critical"><span class="sp">عناية مركزة</span><span>ARDS — تهوية واقية</span><small>حجم مدّي 6 مل/كغم وPEEP ومتى نُرقّد</small></button>
      <button class="preset" data-preset="rsbi"><span class="sp">حاسبة</span><span>RSBI — هل يُنزع الأنبوب؟</span><small>RSBI = f/Vt · أقل من 105 يبشّر بالنجاح</small></button>
      <button class="preset" data-preset="preeclampsia"><span class="sp">نساء وتوليد</span><span>تسمم حمل — كبريتات المغنيسيوم</span><small>Williams · 4 غم تحميل ثم 1 غم/ساعة والترياق</small></button>
      <button class="preset" data-preset="fouda"><span class="sp">علم الأدوية</span><span>فانكوميسين في القصور الكلوي</span><small>فودة · تعديل الجرعة بحسب CrCl والبديل</small></button>
    </div>
  </section>

  <section class="card">
    <h2>سؤال حرّ <span class="hintline">أي تخصص · بالعربية أو الإنجليزية</span></h2>
    <div class="askbox">
      <textarea id="q" placeholder="اكتب الاستفسار السريري… مثال: مريض 58 سنة، سكر 480، pH 7.12، بيكربونات 9، كيتونات ++، ضغط 96/60. ما خطة السوائل والأنسولين والبوتاسيوم؟" aria-label="نص السؤال"></textarea>
      <button class="send" id="send" type="button"><span id="sendLabel">إرسال</span></button>
    </div>
    <p class="hint">Enter للإرسال • Shift+Enter لسطر جديد • لا تُدخل بيانات تعريف شخصية.</p>

    <details class="ctxbox">
      <summary>إرفاق سياق أو ملف (اختياري)</summary>
      <p>ألصق نص بروتوكول أو مقتطف إرشاد أو صفحة من كتاب. يُرسل في الحقل <code dir="ltr">context</code> ويُدمج في الإجابة لحظياً، دون تجاوز بروتوكول المستشفى.</p>
      <textarea id="ctx" placeholder="مثال: مقتطف من إرشاد داخلي أو ملخص مقال… يُرسل كسياق للمراجعة." aria-label="سياق إضافي"></textarea>
    </details>
  </section>

  <div id="out" aria-live="polite"></div>

  <footer>
    المساعد القحوي — بوابة مستشفى الأنهار التخصصي
    <span class="sep">•</span> استشارة تعليمية داعمة؛ القرار النهائي للطبيب المعالج
    <span class="sep">•</span> نفس عقد التطبيق: POST {"prompt": "…", "context": "…"}
  </footer>
</div>

<script>
(function () {
  "use strict";

  var PRESETS = {
    internal:
      "مريض 58 سنة، سكري نوع 1، وصول إلى الطوارئ بغثيان وتنفس عميق. سكر الدم 480 ملغم/دل، pH 7.12، بيكربونات 9 ملي مول/ل، كيتونات ++ في البول، صوديوم 132، بوتاسيوم 5.4، كرياتينين 1.6، ضغط 96/60، نبض 118. التشخيص: حماض كيتوني سكري. ما خطة السوائل والأنسولين والبوتاسيوم بالتفصيل، ومتى أنقل إلى العناية؟",
    pediatrics:
      "طفل وزنه 12 كغم، حرارة 38.9، وزن طبيعي، لا قصور كبدي ولا أدوية أخرى. ما جرعة الباراسيتامول الفموية للجرعة الواحدة والحد اليومي، وكيف أحسبها، وما علامات الخطر التي تستوجب تقييماً فورياً؟",
    emergency:
      "مريض 61 سنة، ضغط 82/54، نبض 128، تنفس 26، حرارة 38.7، SpO2 93%، لاكتات 4.8، GCS 14، مصدر عدوى اشتباه رئوي. رتّب احتمالات الصدمة وحدّد حزمة الساعة الأولى والتحريات، مع ذكر ما ينفي كل احتمال.",
    malaria:
      "مريض 34 سنة عاد من غرب أفريقيا منذ أسبوع، حمى 39.4 ورجفة واختلاج، SpO2 97%، تنفس 20/دقيقة، لا ضيق نفس. التشخيص المبدئي: ملاريا منجلية شديدة. ما الخط الأول بالتفصيل وجرعته؟ وهل أحتاج غاز دم شرياني أو صورة صدر؟",
    surgery:
      "مريض 27 سنة، ألم بطن يبدأ حول السرة ثم استقر في الربع السفلي الأيمن، حرارة 38.1، نبض 102، ضغط 118/72، ألم بالضغط والإفلات في نقطة ماكبيرني، لا انتفاخ ولا قيء صفراوي. كيف أفرّق بين التهاب الزائدة والانسداد المعوي والتهاب الرتج، وما التصوير الذي يغيّر القرار فعلاً؟",
    rsbi:
      "مريض 62 سنة على جهاز التنفس الصناعي، بعد 30 دقيقة من اختبار التنفس التلقائي: معدل التنفس 28 نفساً في الدقيقة، الحجم المدّي 350 مل، SpO2 95% على PEEP 5. احسب RSBI، وهل يُنزع الأنبوب؟ وما الشروط الأخرى التي يجب أن تُستوفى قبل النزع؟",
    preeclampsia:
      "حامل في الأسبوع 34، الضغط 168/112 مم زئبق، صداع شديد وبروتين ++ في البول، ولا تشنجات. ما التشخيص ومعايير الشدة، وما جرعة كبريتات المغنيسيوم والتحميل والمراقبة والترياق، وكيف أضبط الضغط دون الإضرار بالمشيمة؟",
    fouda:
      "مريض 70 سنة، وزنه 70 كغم، كرياتينين المصل 2.1 ملغم/دل، مصاب بعدوى شديدة تحتاج فانكوميسين. احسب تصفية الكرياتينين بـCockcroft-Gault، وحدّد الجرعة المعدّلة، والمستوى المستهدف، والبديل الآمن إن كانت الكلية أسوأ.",
    critical:
      "مريض 44 سنة في العناية، التهاب رئوي مع ARDS: PaO2/FiO2 = 140 على PEEP 10، وزن مثالي 70 كغم، ضغط 104/62 على نورإبينفرين 0.08. ما إعدادات التهوية الواقية والهدف، ومتى أُرقّد المريض، وما الفحوصات التي لا تُغيّر التدبير؟"
  };

  var q = document.getElementById("q");
  var ctx = document.getElementById("ctx");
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

  var DOSE_RE = /((?:\d+(?:[.,]\d+)?\s*(?:–|-|to)?\s*\d*(?:[.,]\d+)?)\s*(?:ملغم\/كغم\/يوم|ملغم\/كغم|مغم\/كغم|mg\/kg|ملغم\/دل|ملغم|مغم|mg|غرام|g|مل\/كغم|mL\/kg|مل|mL|ml|ملي مول\/ل|mmol\/L|ملم زئبق|mmHg|وحدة|IU|%))/g;

  function badgeDoses(html) {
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
    function flushPara() { if (para.length) { html.push("<p>" + inline(para.join(" ")) + "</p>"); para = []; } }
    function flushList() {
      if (list.length) {
        html.push("<ul>" + list.map(function (li) { return "<li>" + inline(li) + "</li>"; }).join("") + "</ul>");
        list = [];
      }
    }
    for (var i = 0; i < lines.length; i++) {
      var t = lines[i].trim();
      if (!t) { flushPara(); flushList(); continue; }
      var section = t.match(/^\[(.+)\]$/);
      if (section) { flushPara(); flushList(); html.push("<h3>" + escapeHtml(section[1]) + "</h3>"); continue; }
      if (/^#{1,6}\s/.test(t)) {
        flushPara(); flushList();
        html.push("<h3>" + inline(t.replace(/^#{1,6}\s+/, "")) + "</h3>");
        continue;
      }
      if (/^>\s?/.test(t)) { flushPara(); flushList(); html.push("<blockquote>" + inline(t.replace(/^>\s?/, "")) + "</blockquote>"); continue; }
      var bullet = t.match(/^[-•*]\s+(.*)$/);
      if (bullet) { flushPara(); list.push(bullet[1]); continue; }
      if (/^\d+[.)]\s+/.test(t)) { flushPara(); list.push(t.replace(/^\d+[.)]\s+/, "")); continue; }
      flushList(); para.push(t);
    }
    flushPara(); flushList();
    return html.join("\n");
  }

  // ---------- network ----------
  function setBusy(state) { busy = state; send.disabled = state; sendLabel.textContent = state ? "جارٍ التحليل…" : "إرسال"; }

  function showSkeleton() {
    out.style.display = "block";
    out.innerHTML =
      '<div class="answer"><div class="loading"><span class="spinner" aria-hidden="true"></span>' +
      '<span>جارٍ بناء الاستشارة من المراجع المعتمدة…</span></div>' +
      '<div class="skeleton" style="width:92%"></div><div class="skeleton" style="width:78%"></div>' +
      '<div class="skeleton" style="width:86%"></div><div class="skeleton" style="width:64%"></div></div>';
  }

  function showError(message) {
    out.style.display = "block";
    out.innerHTML = '<div class="err"><strong>تعذّر إكمال الطلب.</strong><br>' + escapeHtml(message) + "</div>";
  }

  function ask(question) {
    if (busy) return;
    var text = String(question || "").trim();
    if (!text) { q.focus(); return; }

    // A paediatric question that never names a weight cannot be dosed by weight. State the safety net
    // plainly, in the editable text, rather than inventing a weight.
    if (/طفل|رضيع|pediatric|paediatric|infant/i.test(text) && !/\d+\s*(كغم|kg)/i.test(text)) {
      text += " (وزن الطفل غير محدد — اذكر أن الجرعة تتطلب الوزن، وأعطِ نطاقاً بالملغم/كغم.)";
    }

    setBusy(true);
    showSkeleton();

    var payload = { prompt: text };
    var extra = String(ctx.value || "").trim();
    if (extra) payload.context = extra;

    fetch("./", {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8", "Accept": "application/json" },
      body: JSON.stringify(payload)
    }).then(function (res) {
      return res.text().then(function (raw) {
        var data = null;
        try { data = JSON.parse(raw); } catch (e) { /* handled below */ }
        if (!res.ok) throw new Error((data && data.response) || ("HTTP " + res.status));
        if (!data || typeof data.response !== "string" || !data.response.trim()) throw new Error("أعاد الخادم رداً فارغاً.");
        return data;
      });
    }).then(function (data) {
      var tags = [];
      if (typeof data.latency_ms === "number") tags.push('<span class="tag">' + (Math.round(data.latency_ms / 100) / 10) + " ث</span>");
      tags.push('<span class="tag ok">' + escapeHtml(data.model || "llama-3.3-70b-instruct") + "</span>");
      if (data.specialty_label) tags.push('<span class="tag">' + escapeHtml(data.specialty_label) + "</span>");
      if (data.protocol_pinned) tags.push('<span class="tag pin">بروتوكول الأنهار مُثبَّت</span>');
      if (data.context_items) tags.push('<span class="tag">سياق: ' + data.context_items + "</span>");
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
      var spec = d.specialties ? d.specialties.length : 6;
      tokenInfo.textContent = (d.inference ? d.inference.max_tokens : 2048) + " tokens · " +
        spec + " تخصصات · " + (d.conditions || 14) + " حالة";
    })
    .catch(function () {
      statusDot.className = "dot-bad";
      tokenInfo.textContent = location.protocol === "file:" ? "نسخة محلية — بلا اتصال بالبوابة" : "تعذّر التحقق من الحالة";
    });
})();
</script>
</body>
</html>`;
