#@title 🧰 الأداة الثابتة + زر نسخ لكل الخلايا { display-mode: "form" }
import os, sys, re, html, traceback
from IPython import get_ipython
from IPython.display import HTML, display
from google.colab import userdata, drive
if not os.path.isdir("/content/drive/MyDrive"): drive.mount("/content/drive")

def get_secret(*names):
    for n in names:
        try:
            v = userdata.get(n)
            if v and v.strip(): return v.strip()
        except Exception: pass

def show(title, text):
    text = re.sub(r"(gsk_|AIza|ghp_|github_pat_)[A-Za-z0-9_\-]{8,}", r"\1***", text)
    display(HTML(
        '<div dir="rtl"><b>%s</b> (%d سطراً)'
        '<button style="width:100%%;padding:14px;margin:6px 0;background:#1d4ed8;color:#fff;border:0;border-radius:8px" '
        'onclick="var t=this.nextElementSibling;t.focus();t.select();'
        'this.innerText=document.execCommand(\'copy\')?\'✅ تم نسخ الكل\':\'حدد النص وانسخه\'">📋 نسخ الكل</button>'
        '<textarea readonly dir="auto" style="width:100%%;height:180px">%s</textarea></div>'
        % (html.escape(title), len(text.splitlines()), html.escape(text))))

_buf = []
for s in (sys.stdout, sys.stderr):
    if not hasattr(s, "_orig_write"): s._orig_write = s.write
    def w(t, s=s):
        _buf.append(t)
        return s._orig_write(t)
    s.write = w

ip = get_ipython()
for ev, fn in getattr(ip, "_copy_hooks", []):
    try: ip.events.unregister(ev, fn)
    except ValueError: pass

def _pre(*a): _buf.clear()
def _post(result=None):
    text = "".join(_buf)
    err = getattr(result, "error_in_exec", None) or getattr(result, "error_before_exec", None)
    if err: text += "\n" + "".join(traceback.format_exception(type(err), err, err.__traceback__))
    _buf.clear()
    if text.strip(): show("ناتج الخلية", text)

ip._copy_hooks = [("pre_run_cell", _pre), ("post_run_cell", _post)]
for ev, fn in ip._copy_hooks: ip.events.register(ev, fn)
print("✅ جاهزة")