#@title 🧪 اختبار Gemini مع عرض التقدم { display-mode: "form" }
paid_and_approved = True #@param {type:"boolean"}
new_image = True #@param {type:"boolean"}
specialist_report = "" #@param {type:"string"}
import io, os, glob, time, base64, requests
from PIL import Image, ImageOps
from google.colab import files

def log(t): print(t, flush=True)

def run_test():
    if not paid_and_approved: log("⛔ فعّل paid_and_approved"); return
    if "show" not in globals(): log("⛔ شغّل خلية الأداة الثابتة أولاً"); return
    key = get_secret("GEMINI_API_KEY")
    if not key: log("⛔ المفتاح غير موجود"); return
    api = "https://generativelanguage.googleapis.com/v1beta/"
    h = {"x-goog-api-key": key}
    old = [f for f in glob.glob("/content/*") if f.lower().endswith((".jpg", ".jpeg", ".png"))]
    if old and not new_image:
        path = max(old, key=os.path.getmtime)
    else:
        path = next(iter(files.upload()), None)
    if not path: return
    log("1) الصورة: " + os.path.basename(path))
    img = ImageOps.exif_transpose(Image.open(path)).convert("RGB")
    img.thumbnail((2048, 2048))
    buf = io.BytesIO(); img.save(buf, "JPEG", quality=90)
    r = requests.get(api + "models?pageSize=1000", headers=h, timeout=30)
    log(f"2) قائمة النماذج: {r.status_code}")
    if r.status_code != 200: log(r.text[:500]); return
    skip = ("lite", "image", "tts", "live", "audio", "embedding")
    ms = [m["name"] for m in r.json()["models"]
          if "generateContent" in m.get("supportedGenerationMethods", [])
          and "flash" in m["name"] and not any(s in m["name"] for s in skip)]
    ms.sort(key=lambda n: (n.endswith("flash-latest"), n), reverse=True)
    prompt = ("صف هذه الصورة الشعاعية بالعربية للمناقشة العلمية. لا تذكر اسم المريض أو رقمه. "
              "اذكر نوع الفحص وحدود الصورة، والموجودات وجهتها، والاحتمالات ودرجة الثقة، "
              "وهل يوجد ما هو عاجل. لا تختلق، وقل إن تعذر الحكم.")
    body = {"contents": [{"parts": [{"text": prompt}, {"inline_data": {
        "mime_type": "image/jpeg", "data": base64.b64encode(buf.getvalue()).decode()}}]}]}
    for m in ms[:3]:
        log(f"3) أرسل إلى {m} ... انتظر حتى 90 ثانية")
        t = time.time()
        try:
            r = requests.post(api + m + ":generateContent", headers=h, json=body, timeout=90)
            log(f"   الرد: {r.status_code} بعد {time.time()-t:.0f} ثانية")
            if r.status_code != 200: log(r.text[:500]); continue
            text = "".join(p.get("text", "") for p in r.json()["candidates"][0]["content"]["parts"])
            show("نتيجة الاختبار", "للمعرفة والمناقشة العلمية فقط، وليس تشخيصاً.\n"
                 f"النموذج: {m}\n\n{text}\n\nتقرير الأخصائي: {specialist_report or 'لم يُدخل'}")
            return
        except Exception as e:
            log(f"   فشل: {type(e).__name__}")
    log("❌ لم ينجح أي نموذج. انسخ الأسطر أعلاه وأرسلها")

run_test()