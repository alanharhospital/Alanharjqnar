var __defProp = Object.defineProperty;
var __name = (target, value) => __defProp(target, "name", { value, configurable: true });

// src/worker.js
var __defProp2 = Object.defineProperty;
var __name2 = /* @__PURE__ */ __name((target, value) => __defProp2(target, "name", { value, configurable: true }), "__name");
var SIMULATOR_HTML = `<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>\u0645\u0633\u062A\u0634\u0641\u0649 \u0627\u0644\u0623\u0646\u0647\u0627\u0631 \u0627\u0644\u062A\u062E\u0635\u0635\u064A | \u0627\u0644\u0645\u0633\u0627\u0639\u062F \u0627\u0644\u0642\u062D\u0648\u064A</title>
  <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.4.0/css/all.min.css">
  <link href="https://fonts.googleapis.com/css2?family=Cairo:wght@400;600;700;900&display=swap" rel="stylesheet">
  <style>
    :root {
      --primary: #0a192f;
      --secondary: #172a45;
      --accent: #d4af37;
      --accent-hover: #b89628;
      --emerald: #10b981;
      --danger: #ef4444;
      --text-light: #f8fafc;
      --text-muted: #94a3b8;
      --card-bg: rgba(23, 42, 69, 0.92);
      --border: rgba(212, 175, 55, 0.3);
    }
    * { box-sizing: border-box; margin: 0; padding: 0; font-family: 'Cairo', sans-serif; }
    body {
      background: radial-gradient(circle at top right, #0d233a, #07111e);
      color: var(--text-light);
      min-height: 100vh;
      display: flex;
      flex-direction: column;
    }
    header {
      background: var(--primary);
      border-bottom: 2px solid var(--accent);
      padding: 14px 25px;
      display: flex;
      justify-content: space-between;
      align-items: center;
      box-shadow: 0 4px 20px rgba(0,0,0,0.4);
    }
    .brand { display: flex; align-items: center; gap: 14px; }
    .brand-logo {
      width: 46px; height: 46px;
      background: linear-gradient(135deg, var(--accent), #795548);
      border-radius: 12px;
      display: flex; align-items: center; justify-content: center;
      font-size: 22px; color: var(--primary); font-weight: 900;
    }
    .brand-text h1 { font-size: 19px; color: var(--accent); font-weight: 900; }
    .brand-text p { font-size: 12px; color: var(--text-muted); }
    .badge-status {
      background: rgba(16, 185, 129, 0.15);
      color: var(--emerald);
      border: 1px solid var(--emerald);
      padding: 6px 14px; border-radius: 20px;
      font-size: 13px; font-weight: 600; display: flex; align-items: center; gap: 8px;
    }
    .status-dot { width: 8px; height: 8px; background: var(--emerald); border-radius: 50%; box-shadow: 0 0 10px var(--emerald); }

    main {
      flex: 1;
      max-width: 1000px;
      width: 100%;
      margin: 0 auto;
      padding: 20px;
      display: flex;
      flex-direction: column;
      gap: 18px;
      overflow-y: auto;
    }
    .message {
      display: flex;
      flex-direction: column;
      gap: 8px;
      max-width: 92%;
      animation: fadeIn 0.3s ease;
    }
    @keyframes fadeIn { from { opacity: 0; transform: translateY(8px); } to { opacity: 1; transform: translateY(0); } }
    .message.user { align-self: flex-start; }
    .message.bot { align-self: flex-end; width: 100%; max-width: 100%; }
    
    .msg-box {
      padding: 20px 24px;
      border-radius: 16px;
      line-height: 1.8;
      font-size: 15px;
      position: relative;
    }
    .message.user .msg-box {
      background: var(--secondary);
      border: 1px solid rgba(255,255,255,0.12);
      color: var(--text-light);
      border-top-right-radius: 4px;
    }
    .message.bot .msg-box {
      background: var(--card-bg);
      border: 1px solid var(--border);
      border-top-left-radius: 4px;
      box-shadow: 0 8px 32px rgba(0,0,0,0.3);
    }
    .msg-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 14px;
      border-bottom: 1px solid rgba(212,175,55,0.2);
      padding-bottom: 10px;
    }
    .msg-title { color: var(--accent); font-weight: 700; display: flex; align-items: center; gap: 8px; font-size: 16px; }

    /* \u0632\u0631 \u0627\u0644\u0646\u0633\u062E \u0627\u0644\u0641\u0627\u062E\u0631 */
    .copy-btn {
      background: rgba(212, 175, 55, 0.15);
      color: var(--accent);
      border: 1px solid var(--accent);
      padding: 6px 14px;
      border-radius: 8px;
      cursor: pointer;
      font-size: 13px;
      font-weight: 700;
      transition: all 0.2s;
      display: flex;
      align-items: center;
      gap: 6px;
    }
    .copy-btn:hover { background: var(--accent); color: var(--primary); }

    /* \u062D\u0627\u0648\u064A\u0629 \u0627\u0644\u0625\u062F\u062E\u0627\u0644 \u0627\u0644\u0641\u0633\u064A\u062D\u0629 */
    .input-bar {
      background: var(--primary);
      border-top: 1px solid var(--border);
      padding: 16px 20px;
      position: sticky;
      bottom: 0;
      box-shadow: 0 -4px 25px rgba(0,0,0,0.4);
    }
    .input-container-box {
      max-width: 1000px;
      margin: 0 auto;
      display: flex;
      flex-direction: column;
      gap: 12px;
    }

    /* \u0623\u0632\u0631\u0627\u0631 \u0627\u0644\u062D\u0627\u0644\u0627\u062A \u0627\u0644\u0633\u0631\u064A\u0639\u0629 */
    .chips-bar {
      display: flex;
      gap: 8px;
      overflow-x: auto;
      padding-bottom: 4px;
      scrollbar-width: none;
    }
    .chip-btn {
      background: var(--secondary);
      color: var(--text-muted);
      border: 1px solid rgba(255,255,255,0.1);
      padding: 6px 14px;
      border-radius: 20px;
      font-size: 12px;
      cursor: pointer;
      white-space: nowrap;
      transition: 0.2s;
    }
    .chip-btn:hover { border-color: var(--accent); color: var(--accent); }

    /* \u0627\u0644\u0645\u0639\u0627\u064A\u0646\u0629 */
    #previewContainer {
      display: none;
      align-items: center;
      gap: 12px;
      background: var(--secondary);
      border: 1px solid var(--accent);
      padding: 10px 16px;
      border-radius: 12px;
    }
    #previewImg { width: 54px; height: 54px; object-fit: cover; border-radius: 8px; border: 1px solid var(--accent); }
    .preview-info { flex: 1; font-size: 13px; color: var(--text-light); }
    .remove-img-btn {
      background: rgba(239, 68, 68, 0.2);
      color: var(--danger);
      border: 1px solid var(--danger);
      width: 28px; height: 28px;
      border-radius: 50%;
      cursor: pointer;
      display: flex; align-items: center; justify-content: center;
    }

    /* \u062D\u0642\u0644 \u0627\u0644\u0643\u062A\u0627\u0628\u0629 \u0627\u0644\u0641\u0633\u064A\u062D \u0627\u0644\u0645\u0646\u0641\u0635\u0644 */
    .textarea-box {
      width: 100%;
      background: var(--secondary);
      border: 1px solid var(--border);
      border-radius: 14px;
      padding: 12px 16px;
    }
    textarea {
      width: 100%;
      background: transparent;
      border: none;
      outline: none;
      color: var(--text-light);
      font-size: 15px;
      resize: none;
      min-height: 52px;
      max-height: 140px;
      line-height: 1.6;
    }

    /* \u0634\u0631\u064A\u0637 \u0627\u0644\u0623\u0632\u0631\u0627\u0631 \u0627\u0644\u0645\u0633\u062A\u0642\u0644 \u0623\u0633\u0641\u0644 \u0645\u0631\u0628\u0639 \u0627\u0644\u0643\u062A\u0627\u0628\u0629 */
    .action-toolbar {
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .media-group {
      display: flex;
      gap: 10px;
    }
    .tool-btn {
      background: var(--secondary);
      border: 1px solid rgba(212,175,55,0.35);
      color: var(--accent);
      padding: 8px 16px;
      border-radius: 10px;
      cursor: pointer;
      font-size: 13px;
      font-weight: 700;
      display: flex;
      align-items: center;
      gap: 8px;
      transition: all 0.2s;
    }
    .tool-btn:hover {
      background: rgba(212,175,55,0.15);
      border-color: var(--accent);
    }
    .btn-submit {
      background: var(--accent);
      color: var(--primary);
      border: none;
      padding: 8px 24px;
      border-radius: 10px;
      cursor: pointer;
      font-size: 14px;
      font-weight: 900;
      display: flex;
      align-items: center;
      gap: 8px;
      transition: all 0.2s;
    }
    .btn-submit:hover {
      background: var(--accent-hover);
      transform: translateY(-1px);
    }

    .medical-section {
      background: rgba(10, 25, 47, 0.65);
      border-right: 4px solid var(--accent);
      padding: 12px 18px;
      border-radius: 6px;
      margin: 12px 0;
    }
    .medical-section h4 { color: var(--accent); margin-bottom: 6px; font-size: 15px; }
  </style>
</head>
<body>

  <header>
    <div class="brand">
      <div class="brand-logo"><i class="fa-solid fa-hospital"></i></div>
      <div class="brand-text">
        <h1>\u0645\u0633\u062A\u0634\u0641\u0649 \u0627\u0644\u0623\u0646\u0647\u0627\u0631 \u0627\u0644\u062A\u062E\u0635\u0635\u064A</h1>
        <p>\u0627\u0644\u0645\u0633\u0627\u0639\u062F \u0627\u0644\u0642\u062D\u0648\u064A: \u0627\u0644\u0627\u0633\u062A\u0634\u0627\u0631\u064A \u0627\u0644\u0633\u0631\u064A\u0631\u064A \u0627\u0644\u0645\u062A\u0642\u062F\u0645 (v1.5.9)</p>
      </div>
    </div>
    <div class="badge-status">
      <span class="status-dot"></span>
      \u0627\u0644\u0627\u0633\u062A\u0634\u0627\u0631\u064A \u0627\u0644\u0633\u0631\u064A\u0631\u064A \u0645\u062A\u0635\u0644
    </div>
  </header>

  <main id="chatWindow">
    <div class="message bot">
      <div class="msg-box">
        <div class="msg-header">
          <div class="msg-title"><i class="fa-solid fa-brain"></i> \u0645\u0631\u062D\u0628\u0627\u064B \u0628\u0643 \u062F\u0643\u062A\u0648\u0631\u060C \u0627\u0644\u0645\u0646\u0638\u0648\u0645\u0629 \u062C\u0627\u0647\u0632\u0629 \u0644\u0644\u062A\u0634\u062E\u064A\u0635</div>
        </div>
        <p>\u0627\u0644\u0645\u0646\u0638\u0648\u0645\u0629 \u062C\u0627\u0647\u0632\u0629 \u0644\u0627\u0633\u062A\u0642\u0628\u0627\u0644 \u0635\u0648\u0631 \u0627\u0644\u0623\u0634\u0639\u0629 (\u0627\u0644\u0645\u0642\u0637\u0639\u064A\u0629\u060C \u0627\u0644\u0633\u0648\u0646\u0627\u0631\u060C \u0643\u0634\u0627\u0641\u0629 \u0627\u0644\u0635\u062F\u0631 \u0648\u0627\u0644\u0639\u0638\u0627\u0645\u060C \u062A\u062E\u0637\u064A\u0637 \u0627\u0644\u0642\u0644\u0628).<br>
        \u064A\u0645\u0643\u0646\u0643 \u0627\u0644\u0636\u063A\u0637 \u0639\u0644\u0649 <strong>\u0627\u0644\u0643\u0627\u0645\u064A\u0631\u0627 \u{1F4F7}</strong> \u0644\u0644\u062A\u0635\u0648\u064A\u0631 \u0627\u0644\u0645\u0628\u0627\u0634\u0631\u060C \u0623\u0648 <strong>\u0625\u0631\u0641\u0627\u0642 \u0635\u0648\u0631\u0629 \u{1F4CE}</strong> \u0645\u0639 \u0643\u062A\u0627\u0628\u0629 \u0627\u0644\u0634\u0643\u0648\u0649 \u0627\u0644\u0633\u0631\u064A\u0631\u064A\u0629.</p>
      </div>
    </div>
  </main>

  <div class="input-bar">
    <div class="input-container-box">
      
      <div class="chips-bar">
        <button class="chip-btn" onclick="setQuickPrompt('\u0641\u062D\u0635 \u0645\u0642\u0637\u0639\u064A\u0629 \u0645\u062E NCCT \u0644\u0645\u0631\u064A\u0636 \u0633\u0642\u0648\u0637: \u062A\u0641\u0646\u064A\u062F \u0627\u0644\u0646\u0632\u064A\u0641\u060C \u0642\u064A\u0627\u0633 \u0627\u0646\u0632\u064A\u0627\u062D \u0627\u0644\u0645\u0646\u062A\u0635\u0641\u060C \u0648\u062D\u0633\u0627\u0628 GCS \u0648\u0645\u0631\u0627\u062C\u0639\u0629 \u0627\u0644\u0645\u0627\u0646\u064A\u062A\u0648\u0644')">\u{1F9E0} \u0645\u0642\u0637\u0639\u064A\u0629 \u0645\u062E (\u0633\u0642\u0648\u0637 \u0648\u0647\u0630\u064A\u0627\u0646)</button>
        <button class="chip-btn" onclick="setQuickPrompt('\u0641\u062D\u0635 \u0633\u0648\u0646\u0627\u0631 \u0628\u0637\u0646 \u0623\u0637\u0641\u0627\u0644 Ped Abd: \u0627\u0644\u062A\u062D\u0642\u0642 \u0645\u0646 \u0639\u0644\u0627\u0645\u0629 \u0627\u0644\u0647\u062F\u0641 Target Sign \u0648\u0642\u064A\u0627\u0633 \u0627\u0644\u0642\u0637\u0631 \u0644\u0627\u0633\u062A\u0628\u0639\u0627\u062F \u0627\u0644\u0627\u0646\u063A\u0644\u0627\u0641 \u0623\u0648 \u0627\u0644\u0632\u0627\u0626\u062F\u0629')">\u{1F476} \u0633\u0648\u0646\u0627\u0631 \u0623\u0637\u0641\u0627\u0644 (Target Sign)</button>
        <button class="chip-btn" onclick="setQuickPrompt('\u0643\u0634\u0627\u0641\u0629 \u0635\u062F\u0631 CXR: \u062A\u062F\u0642\u064A\u0642 \u0627\u0644\u0627\u0646\u0635\u0628\u0627\u0628\u060C \u0630\u0627\u062A \u0627\u0644\u0631\u0626\u0629\u060C \u0648\u062A\u0637\u0628\u064A\u0642 \u0645\u0631\u062C\u0639 \u0641\u0644\u0633\u0648\u0646')">\u{1FAC1} \u0643\u0634\u0627\u0641\u0629 \u0635\u062F\u0631 (\u0645\u0631\u062C\u0639 \u0641\u0644\u0633\u0648\u0646)</button>
        <button class="chip-btn" onclick="setQuickPrompt('\u062A\u062E\u0637\u064A\u0637 \u0642\u0644\u0628 12-Lead ECG: \u0627\u0644\u0646\u0638\u0645\u060C \u0627\u0644\u0645\u0633\u0627\u0631\u064A\u060C \u0648\u062A\u0637\u0628\u064A\u0642 \u0645\u0631\u062C\u0639 \u0645\u0627\u0631\u064A\u0648\u062A')">\u2764\uFE0F \u062A\u062E\u0637\u064A\u0637 \u0642\u0644\u0628 (\u0645\u0631\u062C\u0639 \u0645\u0627\u0631\u064A\u0648\u062A)</button>
      </div>

      <div id="previewContainer">
        <img id="previewImg" src="" alt="\u0627\u0644\u0645\u0639\u0627\u064A\u0646\u0629">
        <div class="preview-info" id="previewName">\u062A\u0645 \u062A\u062C\u0647\u064A\u0632 \u0627\u0644\u0635\u0648\u0631\u0629 \u0648\u0636\u063A\u0637\u0647\u0627 \u0628\u0646\u062C\u0627\u062D...</div>
        <button class="remove-img-btn" onclick="clearSelectedImage()"><i class="fa-solid fa-xmark"></i></button>
      </div>

      <!-- \u0645\u0631\u0628\u0639 \u0627\u0644\u0643\u062A\u0627\u0628\u0629 \u0627\u0644\u0641\u0633\u064A\u062D \u0627\u0644\u0645\u0633\u062A\u0642\u0644 -->
      <div class="textarea-box">
        <textarea id="userInput" placeholder="\u0627\u0643\u062A\u0628 \u0627\u0644\u0634\u0643\u0648\u0649 \u0627\u0644\u0633\u0631\u064A\u0631\u064A\u0629\u060C \u0627\u0644\u0639\u0644\u0627\u0645\u0627\u062A \u0627\u0644\u062D\u064A\u0648\u064A\u0629\u060C \u0623\u0648 \u062A\u0641\u0627\u0635\u064A\u0644 \u0627\u0644\u0641\u062D\u0635 \u0627\u0644\u0637\u0628\u064A \u0647\u0646\u0627..." onkeydown="handleKeyDown(event)"></textarea>
      </div>

      <!-- \u0634\u0631\u064A\u0637 \u0627\u0644\u0623\u062F\u0648\u0627\u062A \u0627\u0644\u0645\u0633\u062A\u0642\u0644 \u0623\u0633\u0641\u0644 \u0645\u0631\u0628\u0639 \u0627\u0644\u0643\u062A\u0627\u0628\u0629 -->
      <div class="action-toolbar">
        <div class="media-group">
          <!-- \u0645\u062F\u062E\u0644 \u0627\u0644\u0643\u0627\u0645\u064A\u0631\u0627 -->
          <input type="file" id="cameraInput" accept="image/*" capture="environment" style="display: none;" onchange="processAndCompressFile(this)">
          <button type="button" class="tool-btn" onclick="document.getElementById('cameraInput').click()">
            <i class="fa-solid fa-camera"></i>
            <span>\u0627\u0644\u0643\u0627\u0645\u064A\u0631\u0627</span>
          </button>

          <!-- \u0645\u062F\u062E\u0644 \u0631\u0641\u0639 \u0627\u0644\u0645\u0644\u0641\u0627\u062A -->
          <input type="file" id="fileInput" accept="image/*" style="display: none;" onchange="processAndCompressFile(this)">
          <button type="button" class="tool-btn" onclick="document.getElementById('fileInput').click()">
            <i class="fa-solid fa-paperclip"></i>
            <span>\u0625\u0631\u0641\u0627\u0642 \u0635\u0648\u0631\u0629</span>
          </button>
        </div>

        <button type="button" class="btn-submit" id="sendBtn" onclick="sendMessage()">
          <span>\u0625\u0631\u0633\u0627\u0644 \u0627\u0644\u0641\u062D\u0635</span>
          <i class="fa-solid fa-paper-plane"></i>
        </button>
      </div>

    </div>
  </div>

  <script>
    var activeBase64Image = null;

    // \\u0636\\u0627\\u063A\\u0637 \\u0627\\u0644\\u0635\\u0648\\u0631 \\u0627\\u0644\\u062A\\u0644\\u0642\\u0627\\u0626\\u064A \\u0627\\u0644\\u0630\\u0643\\u064A \\u0639\\u0644\\u0649 \\u062C\\u0647\\u0627\\u0632 \\u0627\\u0644\\u0639\\u0645\\u064A\\u0644 \\u0642\\u0628\\u0644 \\u0627\\u0644\\u0631\\u0641\\u0639
    function processAndCompressFile(input) {
      if (!input.files || !input.files[0]) return;
      var file = input.files[0];

      var reader = new FileReader();
      reader.onload = function(e) {
        var img = new Image();
        img.onload = function() {
          var maxDim = 1200; // \\u0623\\u0642\\u0635\\u0649 \\u0628\\u0639\\u062F \\u0643\\u0627\\u0641\\u064D \\u062C\\u062F\\u0627\\u064B \\u0644\\u0644\\u0642\\u0631\\u0627\\u0621\\u0629 \\u0627\\u0644\\u0639\\u064A\\u0646\\u064A\\u0629 \\u0628\\u062F\\u0648\\u0646 \\u0625\\u0631\\u0647\\u0627\\u0642 \\u0627\\u0644\\u0630\\u0627\\u0643\\u0631\\u0629
          var w = img.width;
          var h = img.height;
          if (w > maxDim || h > maxDim) {
            if (w > h) { h = Math.round((h * maxDim) / w); w = maxDim; }
            else { w = Math.round((w * maxDim) / h); h = maxDim; }
          }

          var canvas = document.createElement('canvas');
          canvas.width = w;
          canvas.height = h;
          var ctx = canvas.getContext('2d');
          ctx.drawImage(img, 0, 0, w, h);

          // \\u062A\\u0635\\u062F\\u064A\\u0631 \\u0627\\u0644\\u0635\\u0648\\u0631\\u0629 \\u0628\\u062C\\u0648\\u062F\\u0629 \\u0637\\u0628\\u064A\\u0629 \\u0646\\u0642\\u064A\\u0629 \\u0648\\u0628\\u062D\\u062C\\u0645 \\u0644\\u0627 \\u064A\\u062A\\u062C\\u0627\\u0648\\u0632 250 \\u0643\\u064A\\u0644\\u0648\\u0628\\u0627\\u064A\\u062A
          activeBase64Image = canvas.toDataURL('image/jpeg', 0.82);

          document.getElementById('previewImg').src = activeBase64Image;
          document.getElementById('previewName').innerText = '\\u062A\\u0645 \\u062A\\u062C\\u0647\\u064A\\u0632 \\u0627\\u0644\\u0635\\u0648\\u0631\\u0629 \\u0628\\u0646\\u062C\\u0627\\u062D (' + Math.round(activeBase64Image.length / 1024) + ' KB)';
          document.getElementById('previewContainer').style.display = 'flex';
        };
        img.src = e.target.result;
      };
      reader.readAsDataURL(file);
    }

    function clearSelectedImage() {
      activeBase64Image = null;
      document.getElementById('fileInput').value = '';
      document.getElementById('cameraInput').value = '';
      document.getElementById('previewContainer').style.display = 'none';
    }

    function setQuickPrompt(txt) {
      document.getElementById('userInput').value = txt;
      document.getElementById('userInput').focus();
    }

    function handleKeyDown(e) {
      if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault();
        sendMessage();
      }
    }

    // \\u062F\\u0627\\u0644\\u0629 \\u0627\\u0644\\u0646\\u0633\\u062E \\u0627\\u0644\\u0634\\u0627\\u0645\\u0644\\u0629 \\u0627\\u0644\\u0645\\u0639\\u062A\\u0645\\u062F\\u0629
    function copyReport(btn) {
      var card = btn.closest('.msg-box');
      var bodyEl = card.querySelector('.report-body');
      var textToCopy = bodyEl ? bodyEl.innerText : card.innerText;

      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(textToCopy).then(function() {
          showCopySuccess(btn);
        }).catch(function() {
          fallbackCopy(textToCopy, btn);
        });
      } else {
        fallbackCopy(textToCopy, btn);
      }
    }

    function fallbackCopy(text, btn) {
      var ta = document.createElement('textarea');
      ta.value = text;
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
      showCopySuccess(btn);
    }

    function showCopySuccess(btn) {
      var oldHtml = btn.innerHTML;
      btn.innerHTML = '<i class="fa-solid fa-check"></i> \\u062A\\u0645 \\u0627\\u0644\\u0646\\u0633\\u062E \\u0628\\u0646\\u062C\\u0627\\u062D!';
      btn.style.background = '#10b981';
      btn.style.color = '#fff';
      setTimeout(function() {
        btn.innerHTML = oldHtml;
        btn.style.background = '';
        btn.style.color = '';
      }, 2200);
    }

    async function sendMessage() {
      var input = document.getElementById('userInput');
      var prompt = input.value.trim();
      if (!prompt && !activeBase64Image) return;

      var chat = document.getElementById('chatWindow');

      var userHtml = '<div class="message user"><div class="msg-box">';
      if (activeBase64Image) {
        userHtml += '<img src="' + activeBase64Image + '" style="max-width: 240px; border-radius: 8px; margin-bottom: 8px; display: block; border: 1px solid var(--accent);">';
      }
      userHtml += '<p>' + (prompt ? prompt : '\\u062A\\u0645 \\u0625\\u0631\\u0633\\u0627\\u0644 \\u0635\\u0648\\u0631\\u0629 \\u0627\\u0644\\u0641\\u062D\\u0635 \\u0644\\u0644\\u062A\\u062D\\u0644\\u064A\\u0644 \\u0627\\u0644\\u0633\\u0631\\u064A\\u0631\\u064A.') + '</p></div></div>';
      chat.innerHTML += userHtml;

      var sendingImg = activeBase64Image;
      input.value = '';
      clearSelectedImage();

      var tempId = 'loading-' + Date.now();
      chat.innerHTML += '<div class="message bot" id="' + tempId + '"><div class="msg-box"><i class="fa-solid fa-spinner fa-spin"></i> \\u062C\\u0627\\u0631\\u064A \\u0627\\u0633\\u062A\\u0646\\u0637\\u0627\\u0642 \\u0627\\u0644\\u0635\\u0648\\u0631\\u0629 \\u0648\\u0627\\u0633\\u062A\\u062F\\u0639\\u0627\\u0621 \\u0643\\u0628\\u0633\\u0648\\u0644\\u0627\\u062A \\u0627\\u0644\\u0645\\u0631\\u0627\\u062C\\u0639 \\u0648\\u062A\\u0637\\u0628\\u064A\\u0642 \\u0628\\u0631\\u0648\\u062A\\u0648\\u0643\\u0648\\u0644 \\u0627\\u0644\\u0623\\u0642\\u0633\\u0627\\u0645 \\u0627\\u0644\\u0623\\u0631\\u0628\\u0639\\u0629...</div></div>';
      chat.scrollTop = chat.scrollHeight;

      try {
        var payload = { prompt: prompt, message: prompt };
        if (sendingImg) {
          payload.image = sendingImg;
          payload.images = [{ data: sendingImg, mime: 'image/jpeg' }];
        }

        var res = await fetch('/api/chat', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(payload)
        });
        var data = await res.json();
        var loadingEl = document.getElementById(tempId);
        if (loadingEl) loadingEl.remove();

        var reply = data.response || data.text || data.result || '\\u062A\\u0639\\u0630\\u0631 \\u0627\\u0644\\u062D\\u0635\\u0648\\u0644 \\u0639\\u0644\\u0649 \\u0631\\u062F \\u0645\\u0646 \\u0627\\u0644\\u062E\\u0627\\u062F\\u0645.';

        var formatted = reply
          .replace(/\\[(\\u0627\\u0644\\u0642\\u0633\\u0645 \\u0627\\u0644\\u0623\\u0648\\u0644.*?)\\]/g, '<div class="medical-section"><h4>\\u{1F4D1} $1</h4>')
          .replace(/\\[(\\u0627\\u0644\\u0642\\u0633\\u0645 \\u0627\\u0644\\u062B\\u0627\\u0646\\u064A.*?)\\]/g, '</div><div class="medical-section"><h4>\\u{1F6A8} $1</h4>')
          .replace(/\\[(\\u0627\\u0644\\u0642\\u0633\\u0645 \\u0627\\u0644\\u062B\\u0627\\u0644\\u062B.*?)\\]/g, '</div><div class="medical-section"><h4>\\u{1F52C} $1</h4>')
          .replace(/\\[(\\u0627\\u0644\\u0642\\u0633\\u0645 \\u0627\\u0644\\u0631\\u0627\\u0628\\u0639.*?)\\]/g, '</div><div class="medical-section"><h4>\\u{1F4DA} $1</h4>')
          .replace(/### (.*?)\\n/g, '<div class="medical-section"><h4>$1</h4>')
          .replace(/\\n\\n/g, '<br><br>')
          .replace(/\\n/g, '<br>');

        var botHtml = '<div class="message bot"><div class="msg-box">' +
          '<div class="msg-header">' +
            '<div class="msg-title"><i class="fa-solid fa-stethoscope"></i> \\u062A\\u0642\\u0631\\u064A\\u0631 \\u0627\\u0644\\u0627\\u0633\\u062A\\u0634\\u0627\\u0631\\u064A \\u0627\\u0644\\u0633\\u0631\\u064A\\u0631\\u064A \\u0627\\u0644\\u0645\\u062A\\u0642\\u062F\\u0645</div>' +
            '<button type="button" class="copy-btn" onclick="copyReport(this)"><i class="fa-solid fa-copy"></i> \\u0646\\u0633\\u062E \\u0627\\u0644\\u062A\\u0642\\u0631\\u064A\\u0631</button>' +
          '</div>' +
          '<div class="report-body">' + formatted + '</div>' +
        '</div></div>';

        chat.innerHTML += botHtml;
      } catch (err) {
        var loadingEl = document.getElementById(tempId);
        if (loadingEl) loadingEl.remove();
        chat.innerHTML += '<div class="message bot"><div class="msg-box" style="border-color: #ef4444;"><span style="color: #ef4444;">\\u062E\\u0637\\u0623 \\u0641\\u064A \\u0627\\u0644\\u0627\\u062A\\u0635\\u0627\\u0644: ' + err.message + '</span></div></div>';
      }
      chat.scrollTop = chat.scrollHeight;
    }
  <\/script>
</body>
</html>`;
var CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "*"
};
function wantEnglish(t) {
  if (!t) return false;
  const n = t.toLowerCase().replace(/[إأآا]/g, "\u0627").replace(/[يى]/g, "\u064A");
  return ["\u0627\u0646\u062C\u0644\u064A\u0632\u064A", "\u0628\u0627\u0644\u0627\u0646\u062C\u0644\u064A\u0632\u064A", "english", "in english"].some((k) => n.includes(k));
}
__name(wantEnglish, "wantEnglish");
__name2(wantEnglish, "wantEnglish");
async function getAutoCapsuleContext(env, prompt, userContext, visionText = "") {
  let ctx = "";
  if (userContext && typeof userContext === "string" && userContext.trim().length > 10) {
    ctx += `
=== [\u0633\u064A\u0627\u0642 \u0625\u0636\u0627\u0641\u064A] ===
${userContext.trim()}
`;
  }
  if (!env || !env.CAPSULES) return ctx;
  const combined = ((prompt || "") + " " + visionText).toLowerCase();
  try {
    if (/صدر|رئة|تنفس|سعال|كحة|felson|chest|cxr|pneumonia/i.test(combined)) {
      const felson = await env.CAPSULES.get("felson_chest_radiology");
      if (felson) ctx += `
=== [\u0645\u0631\u062C\u0639 \u0641\u0644\u0633\u0648\u0646 \u0644\u0643\u0634\u0627\u0641\u0629 \u0627\u0644\u0635\u062F\u0631 - Felson's 5th] ===
${felson.slice(0, 3e3)}
`;
    }
    if (/تخطيط|قلب|ecg|ekg|stemi|arrhythmia|marriott/i.test(combined)) {
      const marriott = await env.CAPSULES.get("marriott_ecg_clinical");
      if (marriott) ctx += `
=== [\u0645\u0631\u062C\u0639 \u0645\u0627\u0631\u064A\u0648\u062A \u0644\u062A\u062E\u0637\u064A\u0637 \u0627\u0644\u0642\u0644\u0628 - Marriott's ECG 13th] ===
${marriott.slice(0, 3e3)}
`;
    }
    if (/ايكو|صمام|echo|feigenbaum/i.test(combined)) {
      const echo = await env.CAPSULES.get("feigenbaum_echo");
      if (echo) ctx += `
=== [\u0645\u0631\u062C\u0639 \u0635\u062F\u0649 \u0627\u0644\u0642\u0644\u0628 - Feigenbaum's Echo] ===
${echo.slice(0, 3e3)}
`;
    }
    if (/مخ|دماغ|نزف|أعصاب|رأس|brain|osborn|ct head/i.test(combined)) {
      const neuro = await env.CAPSULES.get("osborn_brain_neuro");
      if (neuro) ctx += `
=== [\u0645\u0631\u062C\u0639 \u0623\u0634\u0639\u0629 \u0627\u0644\u062F\u0645\u0627\u063A \u0648\u0627\u0644\u0623\u0639\u0635\u0627\u0628 - Osborn's Brain] ===
${neuro.slice(0, 3e3)}
`;
    }
    if (/سونار|ألتراساوند|مرارة|كبد|rumack|ultrasound|target|ped abd/i.test(combined)) {
      const us = await env.CAPSULES.get("rumack_ultrasound");
      if (us) ctx += `
=== [\u0645\u0631\u062C\u0639 \u0627\u0644\u0633\u0648\u0646\u0627\u0631 \u0627\u0644\u0639\u0627\u0645 - Rumack's Ultrasound] ===
${us.slice(0, 3e3)}
`;
    }
    if (/بطن|أمعاء|انسداد|زائدة|abdomen|pelvis|appendicitis/i.test(combined)) {
      const abd = await env.CAPSULES.get("abdomen_pelvis_imaging");
      if (abd) ctx += `
=== [\u0645\u0631\u062C\u0639 \u0623\u0634\u0639\u0629 \u0627\u0644\u0628\u0637\u0646 \u0648\u0627\u0644\u062D\u0648\u0636 - Abdomen & Pelvis] ===
${abd.slice(0, 2800)}
`;
    }
  } catch (e) {
  }
  return ctx;
}
__name(getAutoCapsuleContext, "getAutoCapsuleContext");
__name2(getAutoCapsuleContext, "getAutoCapsuleContext");
async function processSingleImageVision(env, imgData) {
  const cleanB64 = imgData.includes(",") ? imgData.split(",")[1] : imgData;
  const omniPrompt = `Act as an expert Senior Clinical Radiologist. Analyze this diagnostic medical image thoroughly:
1. Identify Modality & Presets: (e.g. Ultrasound 'Ped Abd', Brain CT NCCT, Chest X-Ray, Bone Film, 12-Lead ECG).
2. Verbatim OCR: Extract all visible text, doctor/patient labels, and exact caliper measurements (e.g. '1.13 cm', '1.20 cm').
3. Morphological Signs: Concentric rings (Target/Donut sign), fracture lines, midline shift, ventricles, lung opacities, ST changes.
Provide strictly objective, highly detailed findings without assuming unverified diagnoses.`;
  if (env && env.AI) {
    try {
      const bin = Uint8Array.from(atob(cleanB64), (c) => c.charCodeAt(0));
      const modelId = env.VISION_MODEL_ID || "@cf/meta/llama-3.2-11b-vision-instruct";
      const aiRes = await env.AI.run(modelId, {
        prompt: omniPrompt,
        image: [...bin],
        max_tokens: 2e3
      });
      const txt = aiRes?.response || aiRes?.description || (typeof aiRes === "string" ? aiRes : "");
      if (txt && txt.length > 15) {
        return "=== [\u0645\u0639\u0637\u064A\u0627\u062A \u0627\u0644\u0635\u0648\u0631\u0629 \u0627\u0644\u0637\u0628\u064A\u0629 \u0627\u0644\u0645\u0633\u062A\u062E\u0631\u062C\u0629 \u0628\u0627\u0644\u0631\u0624\u064A\u0629] ===\n" + txt;
      }
    } catch (e) {
      console.error("Cloudflare AI Vision error:", e);
    }
  }
  return null;
}
__name(processSingleImageVision, "processSingleImageVision");
__name2(processSingleImageVision, "processSingleImageVision");
async function runSeniorConsultant(extractedText, userPrompt, history, isEng, groqKey, capsuleContext = "") {
  const sysPrompt = `\u0623\u0646\u062A \xAB\u0627\u0644\u0645\u0633\u0627\u0639\u062F \u0627\u0644\u0642\u062D\u0648\u064A: \u0627\u0644\u0627\u0633\u062A\u0634\u0627\u0631\u064A \u0627\u0644\u0633\u0631\u064A\u0631\u064A \u0627\u0644\u0645\u062A\u0642\u062F\u0645\xBB \u0628\u0645\u0633\u062A\u0634\u0641\u0649 \u0627\u0644\u0623\u0646\u0647\u0627\u0631 \u0627\u0644\u062A\u062E\u0635\u0635\u064A.
\u0628\u064A\u0646 \u064A\u062F\u064A\u0643 \u0645\u0639\u0637\u064A\u0627\u062A \u062A\u0634\u062E\u064A\u0635\u064A\u0629 \u062D\u0642\u064A\u0642\u064A\u0629 \u0645\u0633\u062A\u062E\u0631\u062C\u0629 \u0628\u0627\u0644\u0631\u0624\u064A\u0629 \u0627\u0644\u0639\u064A\u0646\u064A\u0629 \u0648\u0643\u0628\u0633\u0648\u0644\u0627\u062A \u0627\u0644\u0645\u0631\u0627\u062C\u0639 \u0627\u0644\u0633\u0631\u064A\u0631\u064A\u0629 \u0627\u0644\u0645\u0639\u062A\u0645\u062F\u0629.

\u0642\u0648\u0627\u0639\u062F \u0627\u0644\u0634\u0643 \u0627\u0644\u0645\u0646\u0647\u062C\u064A \u0627\u0644\u0635\u0627\u0631\u0645\u0629:
1. \u0644\u0627 \u062A\u0635\u062F\u0642 \u0623\u064A \u0627\u062F\u0639\u0627\u0621 \u0645\u0633\u0628\u0642 \u0645\u0646 \u0627\u0644\u0645\u0631\u064A\u0636 (\u0645\u062B\u0644 "\u0646\u0632\u064A\u0641 \u0628\u0627\u0644\u0645\u062E" \u0623\u0648 "\u0627\u0644\u0632\u0627\u0626\u062F\u0629 \u0645\u0644\u062A\u0647\u0628\u0629") \u0645\u0627 \u0644\u0645 \u062A\u062B\u0628\u062A\u0647 \u0642\u0631\u0627\u0621\u0629 \u0627\u0644\u0623\u0634\u0639\u0629 \u0627\u0644\u062D\u0627\u0644\u064A\u0629 \u0623\u0648 \u0627\u0644\u0641\u062D\u0648\u0635\u0627\u062A \u0627\u0644\u0645\u0631\u0641\u0642\u0629.
2. \u0641\u064A \u0627\u0644\u0633\u0648\u0646\u0627\u0631: \u0625\u0630\u0627 \u0643\u0627\u0646 \u0627\u0644\u0641\u062D\u0635 \u0628\u0637\u0646 \u0623\u0637\u0641\u0627\u0644 (Ped Abd) \u0648\u0641\u064A\u0647 \u062D\u0644\u0642\u0627\u062A \u0645\u062A\u062D\u062F\u0629 \u0627\u0644\u0645\u0631\u0643\u0632 (Target/Donut sign) \u0648\u0642\u0637\u0631 \u0645\u062A\u0636\u062E\u0645 (>6 \u0645\u0644\u0645 \u0645\u062B\u0644 1.13 \u0633\u0645)\u060C \u0641\u0627\u0644\u062A\u0634\u062E\u064A\u0635 \u0647\u0648 \u0627\u0646\u063A\u0644\u0627\u0641 \u0645\u0639\u0648\u064A \u0637\u0627\u0631\u0626 (Intussusception) \u0623\u0648 \u0627\u0644\u062A\u0647\u0627\u0628 \u0632\u0627\u0626\u062F\u0629 \u0645\u062A\u0636\u062E\u0645\u060C \u0648\u0644\u0627 \u062A\u0634\u062E\u0635\u0647 \u0643\u0645\u0631\u0627\u0631\u0629 \u0623\u0648 \u0643\u0628\u062F \u0637\u0628\u064A\u0639\u064A.
3. \u0645\u0642\u064A\u0627\u0633 \u063A\u0644\u0627\u0633\u0643\u0648 (GCS): \u0627\u0644\u0645\u0631\u064A\u0636 \u0627\u0644\u0630\u064A \u064A\u062D\u0631\u0643 \u0623\u0637\u0631\u0627\u0641\u0647 \u0648\u064A\u062A\u062C\u0627\u0648\u0628 \u0628\u0627\u0644\u0643\u0644\u0627\u0645 \u0645\u0633\u062A\u062D\u064A\u0644 \u0623\u0646 \u064A\u0643\u0648\u0646 GCS 5-6\u060C \u0628\u0644 \u0647\u0648 \u0628\u064A\u0646 12 \u0648 14.
4. \u0645\u0648\u0627\u0646\u0639 \u0627\u0644\u0645\u0627\u0646\u064A\u062A\u0648\u0644: \u064A\u0645\u0646\u0639 \u0645\u0646\u0639\u0627\u064B \u0628\u0627\u062A\u0627\u064B \u0625\u0639\u0637\u0627\u0621 \u0645\u0627\u0646\u064A\u062A\u0648\u0644 \u0644\u0645\u0633\u0646 \u0633\u0642\u0637 \u0628\u062F\u0648\u0646 \u0646\u0632\u064A\u0641 \u0636\u0627\u063A\u0637 \u0623\u0648 \u0627\u0631\u062A\u0634\u0627\u062D \u062F\u0645\u0627\u063A\u064A \u0636\u0627\u063A\u0637 \u0645\u0639 \u0627\u0646\u0632\u064A\u0627\u062D \u062E\u0637 \u0627\u0644\u0645\u0646\u062A\u0635\u0641\u060C \u0644\u062A\u062C\u0646\u0628 \u0627\u0644\u0642\u0635\u0648\u0631 \u0627\u0644\u0643\u0644\u0648\u064A \u0648\u0627\u0644\u062C\u0641\u0627\u0641.

\u0627\u0643\u062A\u0628 \u062A\u0642\u0631\u064A\u0631\u0643 \u0627\u0644\u0637\u0628\u064A \u0627\u0644\u0634\u0627\u0645\u0644 \u0645\u0642\u0633\u0645\u0627\u064B \u062D\u0635\u0631\u064A\u0627\u064B \u0625\u0644\u0649 \u0627\u0644\u0623\u0642\u0633\u0627\u0645 \u0627\u0644\u0623\u0631\u0628\u0639\u0629 \u0627\u0644\u062A\u0627\u0644\u064A\u0629 \u062F\u0648\u0646 \u0627\u0646\u0642\u0637\u0627\u0639:
[\u0627\u0644\u0642\u0633\u0645 \u0627\u0644\u0623\u0648\u0644: \u0627\u0644\u062A\u0642\u064A\u064A\u0645 \u0627\u0644\u0633\u0631\u064A\u0631\u064A \u0648\u0627\u0644\u062A\u0634\u062E\u064A\u0635 \u0627\u0644\u062A\u0641\u0631\u064A\u0642\u064A \u0627\u0644\u0634\u0627\u0645\u0644 \u0648\u0645\u0637\u0627\u0628\u0642\u0629 \u0627\u0644\u0623\u0634\u0639\u0629]
[\u0627\u0644\u0642\u0633\u0645 \u0627\u0644\u062B\u0627\u0646\u064A: \u0627\u0644\u062E\u0637\u0629 \u0627\u0644\u0639\u0644\u0627\u062C\u064A\u0629 \u0648\u0627\u0644\u062C\u0631\u0639\u0627\u062A \u0627\u0644\u062F\u0648\u0627\u0626\u064A\u0629 \u0627\u0644\u0645\u062D\u0633\u0648\u0628\u0629 \u0648\u0645\u0648\u0627\u0646\u0639 \u0627\u0644\u0645\u0627\u0646\u064A\u062A\u0648\u0644]
[\u0627\u0644\u0642\u0633\u0645 \u0627\u0644\u062B\u0627\u0644\u062B: \u0627\u0644\u0627\u0633\u062A\u0642\u0635\u0627\u0621\u0627\u062A \u0648\u062A\u0631\u0634\u064A\u062F \u0627\u0644\u0641\u062D\u0648\u0635\u0627\u062A \u0627\u0644\u0637\u0628\u064A\u0629 \u0648\u0645\u0646\u0639 \u0627\u0644\u0647\u062F\u0631]
[\u0627\u0644\u0642\u0633\u0645 \u0627\u0644\u0631\u0627\u0628\u0639: \u0627\u0644\u0645\u0631\u0627\u062C\u0639 \u0627\u0644\u0637\u0628\u064A\u0629 \u0627\u0644\u0645\u0639\u062A\u0645\u062F\u0629 \u0648\u0631\u0648\u0627\u0628\u0637 \u0627\u0644\u0623\u062F\u0644\u0629 \u0627\u0644\u0633\u0631\u064A\u0631\u064A\u0629 \u0627\u0644\u062D\u064A\u0629]`;
  const messages = [{ role: "system", content: sysPrompt }];
  if (Array.isArray(history)) {
    for (const h of history.slice(-6)) {
      if (h.role && h.content) messages.push({ role: h.role, content: String(h.content) });
    }
  }
  let fullPrompt = "";
  if (capsuleContext) fullPrompt += `${capsuleContext}

`;
  if (extractedText) fullPrompt += `\u0645\u0639\u0637\u064A\u0627\u062A \u0627\u0644\u0623\u0634\u0639\u0629 \u0627\u0644\u0645\u0633\u062A\u062E\u0631\u062C\u0629 \u0639\u0628\u0631 \u0645\u062D\u0631\u0643 \u0627\u0644\u0631\u0624\u064A\u0629:
"""
${extractedText}
"""

`;
  fullPrompt += userPrompt ? `\u0627\u0633\u062A\u0641\u0633\u0627\u0631 \u0648\u0634\u0643\u0648\u0649 \u0627\u0644\u062D\u0627\u0644\u0629:
${userPrompt}` : "\u062D\u0644\u0644 \u0627\u0644\u0645\u0639\u0637\u064A\u0627\u062A \u0627\u0644\u0645\u0633\u062A\u062E\u0631\u062C\u0629 \u0628\u062F\u0642\u0629 \u0648\u0641\u0642 \u0627\u0644\u0645\u0631\u0627\u062C\u0639 \u0648\u0627\u0643\u062A\u0628 \u0627\u0644\u0627\u0633\u062A\u0634\u0627\u0631\u0629 \u0628\u0627\u0644\u0623\u0642\u0633\u0627\u0645 \u0627\u0644\u0623\u0631\u0628\u0639\u0629 \u0643\u0627\u0645\u0644\u0629.";
  messages.push({ role: "user", content: fullPrompt });
  try {
    const res = await fetch("https://api.groq.com/openai/v1/chat/completions", {
      method: "POST",
      headers: { "Content-Type": "application/json", "Authorization": "Bearer " + groqKey, "User-Agent": "AlAnharApp/1.5.9" },
      body: JSON.stringify({
        model: "openai/gpt-oss-120b",
        messages,
        temperature: 0.15,
        max_tokens: 6500
      }),
      signal: AbortSignal.timeout(35e3)
    });
    if (res.ok) {
      const d = await res.json();
      return d?.choices?.[0]?.message?.content?.trim() || null;
    }
  } catch (e) {
  }
  return null;
}
__name(runSeniorConsultant, "runSeniorConsultant");
__name2(runSeniorConsultant, "runSeniorConsultant");
var worker_default = {
  async fetch(req, env) {
    env = __wrapEnv(env);
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS_HEADERS });
    const url = new URL(req.url);
    if (req.method === "GET" && (url.pathname === "/" || url.pathname === "/index.html")) {
      return new Response(SIMULATOR_HTML, { status: 200, headers: { ...CORS_HEADERS, "Content-Type": "text/html; charset=utf-8" } });
    }
    const gKey = env?.GROQ_API_KEY || "__REDACTED_USE_WRANGLER_SECRET__";
    try {
      const body = await req.json().catch(() => ({}));
      const prompt = body.prompt || body.message || body.question || "";
      const history = body.history || [];
      const userContext = body.context || "";
      const isEng = wantEnglish(prompt);
      let rawImg = null;
      if (Array.isArray(body.images) && body.images.length > 0) {
        rawImg = body.images[0].data || body.images[0].value;
      } else if (body.image && typeof body.image === "string") {
        rawImg = body.image;
      }
      let visionText = "";
      if (rawImg && rawImg.length > 50) {
        visionText = await processSingleImageVision(env, rawImg) || "\u062A\u0639\u0630\u0631 \u0642\u0631\u0627\u0621\u0629 \u0627\u0644\u0635\u0648\u0631\u0629 \u0628\u0627\u0644\u0631\u0624\u064A\u0629 \u0627\u0644\u0622\u0644\u064A\u0629.";
      }
      const capsuleContext = await getAutoCapsuleContext(env, prompt, userContext, visionText);
      let report = await runSeniorConsultant(visionText, prompt, history, isEng, gKey, capsuleContext);
      if (!report) {
        const fallbackRes = await env.AI.run("@cf/meta/llama-3.1-70b-instruct", {
          prompt: `\u0623\u0646\u062A \u0627\u0633\u062A\u0634\u0627\u0631\u064A \u0645\u0633\u062A\u0634\u0641\u0649 \u0627\u0644\u0623\u0646\u0647\u0627\u0631.
\u0627\u0644\u0645\u0639\u0637\u064A\u0627\u062A: ${visionText}
\u0627\u0644\u0634\u0643\u0648\u0649: ${prompt}
\u0627\u0643\u062A\u0628 \u0627\u0644\u062A\u0642\u0631\u064A\u0631 \u0628\u0627\u0644\u0623\u0642\u0633\u0627\u0645 \u0627\u0644\u0623\u0631\u0628\u0639\u0629 \u0643\u0627\u0645\u0644\u0629.`
        });
        report = fallbackRes.response || "\u062A\u0645 \u0625\u0646\u062C\u0627\u0632 \u0627\u0644\u0641\u062D\u0635.";
      }
      return new Response(JSON.stringify({
        response: report,
        text: report,
        status: "success"
      }), {
        status: 200,
        headers: { ...CORS_HEADERS, "Content-Type": "application/json; charset=utf-8" }
      });
    } catch (e) {
      return new Response(JSON.stringify({ response: "\u062E\u0637\u0623 \u0641\u064A \u0645\u0639\u0627\u0644\u062C\u0629 \u0627\u0644\u0637\u0644\u0628 \u0627\u0644\u0633\u0631\u064A\u0631\u064A: " + e.message }), {
        status: 500,
        headers: { ...CORS_HEADERS, "Content-Type": "application/json; charset=utf-8" }
      });
    }
  }
};
function __normAiResult(r) {
  if (r && typeof r === "object" && !(r instanceof ReadableStream) && r.response == null) {
    const c = r.choices && r.choices[0] && r.choices[0].message && r.choices[0].message.content;
    if (typeof c === "string") return { ...r, response: c };
  }
  return r;
}
__name(__normAiResult, "__normAiResult");
function __wrapEnv(env) {
  if (!env || !env.AI) return env;
  const ai = env.AI;
  const wrapped = { run: /* @__PURE__ */ __name(async (...a) => __normAiResult(await ai.run(...a)), "run") };
  return new Proxy(env, { get(t, p) {
    return p === "AI" ? wrapped : t[p];
  } });
}
__name(__wrapEnv, "__wrapEnv");
export {
  worker_default as default
};
//# sourceMappingURL=worker.js.map
