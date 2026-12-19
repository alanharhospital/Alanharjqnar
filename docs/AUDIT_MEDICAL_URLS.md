# فحص الروابط والمراجع الطبية — Read-Only Audit (PR-015)

**التاريخ:** 2026-12-13 · **الفرع:** `arena/133d409d-alanharjqnar` · **الوضع:** فحص للقراءة فقط

## ٠. إثبات عدم التعديل

| البند | النتيجة |
|---|---|
| بصمات `docs/gate_hashes.txt` | **14/14 مطابقة** (أُعيد حساب SHA-256 لكل ملف) |
| تعديل أي كود | **صفر** — `git status` فارغ قبل إنشاء هذا الملف |
| جداول Room v3 | لم تُفتح ولم تُمسّ |
| أضيف في هذا الفحص | ملف التوثيق هذا فقط (`docs/AUDIT_MEDICAL_URLS.md`) — غير مُودَع في Git، ولا يمسّ أي بصمة |

## ١. الأرقام

- **764** رابطاً فريداً موزّعاً على **474** نطاقاً و**47** ملفاً داخل نطاق الفحص.
- **95** رابطاً يبدأ من الشيفرة (Kotlin/JS/Python) و**669** من كتالوجات الأصول.
- **19** رابطاً بلا TLS (`http://`) — كلها إما داخل نصوص PDF مُستخرجة أو قوالب قديمة.
- **26** رابطاً موجود في ملفات اختبار فقط (بيانات شكلية مثل PMIDs وهمية) ولا يُستدعى في الإنتاج.

| التصنيف السريري | العدد |
|---|---|
| إرشادات وبروتوكولات سريرية | 259 |
| بحث ببليوغرافي وأدلة | 164 |
| دوريات محكّمة | 90 |
| معلومات دوائية/سلامة دواء | 32 |
| حاسبات ومقاييس (مرجع خارجي) | 64 |
| شبكة المستشفى الداخلية | 6 |
| هيئات وجمعيات (كتالوج) | 149 |

## ٢. الروابط التي تُستدعى من الشيفرة (الأهم تشغيلياً)

هذه ليست كتالوجاً: كل سطر هنا يمثّل نداءً أو رابطاً يبنيه الكود فعلاً. الرمز `$` يعني متغيّراً يُركَّب وقت التشغيل (`$pmid`، `$query`…)، لا رابطاً ناقصاً.

### `app/src/main/java/com/example/core/search/ClinicalDeepLinks.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://icd.who.int/browse11/l-m/en` | 47 | icd.who.int | إرشادات وبروتوكولات سريرية | ClinicalDeepLinks.kt:47 |
| 2 | `https://pubmed.ncbi.nlm.nih.gov/mesh/` | 50 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalDeepLinks.kt:50 |
| 3 | `https://pubmed.ncbi.nlm.nih.gov/?term=$` | 81 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalDeepLinks.kt:81، ClinicalDeepLinks.kt:85، ClinicalDeepLinks.kt:94… |
| 4 | `https://pubmed.ncbi.nlm.nih.gov/$it/` | 99 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalDeepLinks.kt:99 |
| 5 | `http://doi.org/` | 104 | doi.org | بحث ببليوغرافي وأدلة | ClinicalDeepLinks.kt:104، AcademicNetworkClients.kt:366، AcademicNetworkClients.kt:643… |
| 6 | `https://doi.org/` | 104 | doi.org | بحث ببليوغرافي وأدلة | ClinicalDeepLinks.kt:104، AcademicNetworkClients.kt:366، AcademicNetworkClients.kt:643… |
| 7 | `https://doi.org/$it` | 106 | doi.org | بحث ببليوغرافي وأدلة | ClinicalDeepLinks.kt:106، ClinicalReportPdfExporter.kt:524 |

### `app/src/main/java/com/example/data/remote/AcademicNetworkClients.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi` | 110 | eutils.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:110، MedicalUpdatesFetcher.kt:87، MedicalUpdatesFetcher.kt:104 |
| 2 | `https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi` | 121 | eutils.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:121، MedicalUpdatesFetcher.kt:111 |
| 3 | `https://europepmc.org/backend/ptpmcrender.fcgi?accid=$pmcid&blobtype=pdf` | 223 | europepmc.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:223، AcademicNetworkClients.kt:296 |
| 4 | `https://doi.org/$doi` | 240 | doi.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:240، AcademicNetworkClients.kt:326، AcademicNetworkClients.kt:557… |
| 5 | `https://pubmed.ncbi.nlm.nih.gov/$pmid/` | 240 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:240، MedicalUpdatesParser.kt:109 |
| 6 | `https://www.ebi.ac.uk/europepmc/webservices/rest/search` | 277 | www.ebi.ac.uk | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:277، MedicalUpdatesFetcher.kt:128، MedicalUpdatesFetcher.kt:145… |
| 7 | `https://europepmc.org/article/PMC/$pmcid` | 324 | europepmc.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:324، MedicalUpdatesParser.kt:183 |
| 8 | `https://europepmc.org/article/MED/$pmid` | 325 | europepmc.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:325، MedicalUpdatesParser.kt:184 |
| 9 | `https://api.openalex.org/works?search=$` | 357 | api.openalex.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:357 |
| 10 | `https://doi.org/$rawDoi` | 411 | doi.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:411 |
| 11 | `https://api.semanticscholar.org/graph/v1/paper/search?query=$` | 443 | api.semanticscholar.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:443 |
| 12 | `https://api.crossref.org/works?query=$` | 502 | api.crossref.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:502 |
| 13 | `https://doaj.org/api/search/articles/$` | 573 | doaj.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:573 |
| 14 | `https://api.unpaywall.org/v2/$` | 646 | api.unpaywall.org | بحث ببليوغرافي وأدلة | AcademicNetworkClients.kt:646 |

### `app/src/main/java/com/example/data/remote/AppUpdateClient.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://ai.alanharhospital.com/v1/app-version` | 14 | ai.alanharhospital.com | شبكة المستشفى الداخلية | AppUpdateClient.kt:14، AppUpdateClient.kt:70 |

### `app/src/main/java/com/example/data/remote/MultiDatabaseSearchService.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://europepmc.org/backend/ptpmcrender.fcgi?accid=$` | 704 | europepmc.org | بحث ببليوغرافي وأدلة | MultiDatabaseSearchService.kt:704 |
| 2 | `https://scholar.google.com/scholar?q=$encoded` | 997 | scholar.google.com | بحث ببليوغرافي وأدلة | MultiDatabaseSearchService.kt:997 |

### `app/src/main/java/com/example/data/remote/PdfDownloadService.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://doi.org/$trimmed` | 60 | doi.org | بحث ببليوغرافي وأدلة | PdfDownloadService.kt:60 |
| 2 | `https://doi.org/$` | 94 | doi.org | بحث ببليوغرافي وأدلة | PdfDownloadService.kt:94، CommonComponents.kt:201، SafeIntents.kt:34… |

### `app/src/main/java/com/example/data/remote/ai/AiRoutingGateway.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://ai.alanharhospital.com/v1/chat/completions` | 756 | ai.alanharhospital.com | شبكة المستشفى الداخلية | AiRoutingGateway.kt:756، CloudflareWorkersAiProvider.kt:260، ClinicalVisionClient.kt:31… |
| 2 | `https://ai.alanharhospital.com/health` | 757 | ai.alanharhospital.com | شبكة المستشفى الداخلية | AiRoutingGateway.kt:757، CloudflareWorkersAiProvider.kt:263، waf-exception.mjs:8… |

### `app/src/main/java/com/example/data/remote/ai/CloudflareWorkersAiProvider.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://ai.alanharhospital.com` | 118 | ai.alanharhospital.com | شبكة المستشفى الداخلية | main.yml:327، CloudflareWorkersAiProvider.kt:118، AiProviderModels.kt:45… |

### `app/src/main/java/com/example/data/repository/GeminiScientificAssistant.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://alanhar-hospital.org` | 892 | alanhar-hospital.org | شبكة المستشفى الداخلية | GeminiScientificAssistant.kt:892 |

### `app/src/main/java/com/example/domain/taxonomy/MedicalTaxonomy.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://www.atsjournals.org/doi/10.1164/rccm.202311-2011ST` | 117 | www.atsjournals.org | دورية محكّمة — مصدر أدلة | MedicalTaxonomy.kt:117 |
| 2 | `https://link.springer.com/article/10.1007/s00134-023-07050-7` | 137 | link.springer.com | دورية محكّمة — مصدر أدلة | MedicalTaxonomy.kt:137 |
| 3 | `https://link.springer.com/article/10.1007/s00134-021-06506-y` | 157 | link.springer.com | دورية محكّمة — مصدر أدلة | MedicalTaxonomy.kt:157 |
| 4 | `https://erj.ersjournals.com/content/59/4/2101574` | 177 | erj.ersjournals.com | دورية محكّمة — مصدر أدلة | MedicalTaxonomy.kt:177 |
| 5 | `https://goldcopd.org/` | 197 | goldcopd.org | إرشادات وبروتوكولات سريرية | MedicalTaxonomy.kt:197، MedicalUpdatesModels.kt:280 |
| 6 | `https://kdigo.org/guidelines/acute-kidney-injury/` | 257 | kdigo.org | إرشادات وبروتوكولات سريرية | MedicalTaxonomy.kt:257، MasterSurgicalVerificationTest.kt:273، gateway.js:1055 |
| 7 | `https://www.journal-of-hepatology.eu/` | 277 | www.journal-of-hepatology.eu | دورية محكّمة — مصدر أدلة | MedicalTaxonomy.kt:277 |

### `app/src/main/java/com/example/domain/updates/MedicalUpdatesModels.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://eutils.ncbi.nlm.nih.gov/entrez/eutils/` | 166 | eutils.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | MedicalUpdatesModels.kt:166، MedicalUpdatesModels.kt:214 |
| 2 | `https://www.sccm.org/` | 232 | www.sccm.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:232 |
| 3 | `https://www.esicm.org/` | 240 | www.esicm.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:240 |
| 4 | `https://www.thoracic.org/` | 248 | www.thoracic.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:248 |
| 5 | `https://www.ersnet.org/` | 256 | www.ersnet.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:256 |
| 6 | `https://www.aarc.org/` | 264 | www.aarc.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:264 |
| 7 | `https://www.chestnet.org/` | 272 | www.chestnet.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:272 |
| 8 | `https://ginasthma.org/` | 288 | ginasthma.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:288 |
| 9 | `https://kdigo.org/` | 296 | kdigo.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:296، MedicalUpdatesEngineTest.kt:275 |
| 10 | `https://www.neurocriticalcare.org/` | 304 | www.neurocriticalcare.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:304 |
| 11 | `https://www.braintrauma.org/` | 312 | www.braintrauma.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:312 |
| 12 | `https://www.aans.org/` | 320 | www.aans.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:320 |
| 13 | `https://www.cns.org/` | 328 | www.cns.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:328 |
| 14 | `https://www.wfns.org/` | 336 | www.wfns.org | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:336 |
| 15 | `https://www.nice.org.uk/` | 352 | www.nice.org.uk | إرشادات وبروتوكولات سريرية | MedicalUpdatesModels.kt:352 |

### `app/src/main/java/com/example/ui/components/SafeIntents.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://pubmed.ncbi.nlm.nih.gov/$` | 35 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | SafeIntents.kt:35، GuidelinesRegistryScreen.kt:1348، ClinicalIntelligenceExplorerTabs.kt:516… |

### `app/src/test/java/com/example/ClinicalAndSearchUnitTest.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://doi.org/10.1000/ortho.2026` | 449 | doi.org | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:449 |
| 2 | `https://doi.org/10.1000/nmv.2026` | 461 | doi.org | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:461 |
| 3 | `https://doi.org/10.1056/NEJMoa2601` | 472 | doi.org | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:472 |
| 4 | `https://pubmed.ncbi.nlm.nih.gov/39001001/` | 485 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:485، ClinicalAndSearchUnitTest.kt:545، MasterSurgicalVerificationTest.kt:254 |
| 5 | `https://pubmed.ncbi.nlm.nih.gov/39001002/` | 498 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:498 |
| 6 | `https://pubmed.ncbi.nlm.nih.gov/39001003/` | 510 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:510 |
| 7 | `https://pubmed.ncbi.nlm.nih.gov/39001004/` | 522 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:522 |
| 8 | `https://pubmed.ncbi.nlm.nih.gov/39001005/` | 534 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:534 |
| 9 | `https://pubmed.ncbi.nlm.nih.gov/411001$` | 1205 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:1205 |
| 10 | `https://pubmed.ncbi.nlm.nih.gov/412002$` | 1248 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:1248 |
| 11 | `https://pubmed.ncbi.nlm.nih.gov/41005555/` | 1394 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | ClinicalAndSearchUnitTest.kt:1394 |

### `app/src/test/java/com/example/ClinicalZeroNoiseAndInlineAiTest.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://scholar.google.com/?q=$it` | 276 | scholar.google.com | بحث ببليوغرافي وأدلة | ClinicalZeroNoiseAndInlineAiTest.kt:276، ImeAndSearchLayoutTest.kt:165 |

### `app/src/test/java/com/example/DirectiveFixRegressionTest.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://pubmed.ncbi.nlm.nih.gov/12345678/` | 208 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | DirectiveFixRegressionTest.kt:208 |

### `app/src/test/java/com/example/JournalDatabaseMigrationTest.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://doi.org/10.1000/v2-stay` | 61 | doi.org | بحث ببليوغرافي وأدلة | JournalDatabaseMigrationTest.kt:61 |
| 2 | `https://doi.org/10.1000/g1` | 116 | doi.org | بحث ببليوغرافي وأدلة | JournalDatabaseMigrationTest.kt:116 |
| 3 | `https://doi.org/10.1000/g2` | 135 | doi.org | بحث ببليوغرافي وأدلة | JournalDatabaseMigrationTest.kt:135 |
| 4 | `https://doi.org/10.1000/a$i` | 155 | doi.org | بحث ببليوغرافي وأدلة | JournalDatabaseMigrationTest.kt:155 |

### `app/src/test/java/com/example/MasterSurgicalVerificationTest.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://www.who.int/publications/guidelines` | 264 | www.who.int | إرشادات وبروتوكولات سريرية | MasterSurgicalVerificationTest.kt:264 |
| 2 | `https://journal-of-hepatology.eu/article/123` | 281 | journal-of-hepatology.eu | دورية محكّمة — مصدر أدلة | MasterSurgicalVerificationTest.kt:281 |

### `app/src/test/java/com/example/MedicalUpdatesEngineTest.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://doi.org/10.1000/ARDS.1` | 226 | doi.org | بحث ببليوغرافي وأدلة | MedicalUpdatesEngineTest.kt:226 |
| 2 | `https://pubmed.ncbi.nlm.nih.gov/99001/` | 228 | pubmed.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | MedicalUpdatesEngineTest.kt:228 |
| 3 | `https://www.ebi.ac.uk/europepmc/webservices/rest/search?query=ards` | 352 | www.ebi.ac.uk | بحث ببليوغرافي وأدلة | MedicalUpdatesEngineTest.kt:352، MedicalUpdatesEngineTest.kt:364 |
| 4 | `https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=pubmed&term=sepsis` | 380 | eutils.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | MedicalUpdatesEngineTest.kt:380 |

### `app/src/test/java/com/example/Phase1DatabaseAndPdfTest.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://doi.org/10.1000/ards-2025` | 74 | doi.org | بحث ببليوغرافي وأدلة | Phase1DatabaseAndPdfTest.kt:74 |
| 2 | `https://doi.org/10.1001/jama.2025.00$idx` | 175 | doi.org | بحث ببليوغرافي وأدلة | Phase1DatabaseAndPdfTest.kt:175 |
| 3 | `https://doi.org/10.1007/s00134-024-07123-4` | 198 | doi.org | بحث ببليوغرافي وأدلة | Phase1DatabaseAndPdfTest.kt:198، Phase1DatabaseAndPdfTest.kt:284 |

### `cloudflare-worker/src/gateway.js`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://www.who.int/publications/i?healthtopics=malaria` | 1037 | www.who.int | إرشادات وبروتوكولات سريرية | gateway.js:1037 |
| 2 | `https://diabetesjournals.org/care/issue/47/Supplement_1` | 1043 | diabetesjournals.org | إرشادات وبروتوكولات سريرية | gateway.js:1043 |
| 3 | `https://www.who.int/publications/i?healthtopics=diabetes` | 1045 | www.who.int | إرشادات وبروتوكولات سريرية | gateway.js:1045 |
| 4 | `https://www.sccm.org/clinical-resources/guidelines/guidelines/surviving-sepsis-guidelines-2021` | 1050 | www.sccm.org | إرشادات وبروتوكولات سريرية | gateway.js:1050 |
| 5 | `https://www.who.int/publications/i?healthtopics=sepsis` | 1052 | www.who.int | إرشادات وبروتوكولات سريرية | gateway.js:1052، gateway.js:1069 |
| 6 | `https://www.who.int/publications/i?healthtopics=child%20health` | 1060 | www.who.int | إرشادات وبروتوكولات سريرية | gateway.js:1060 |
| 7 | `https://www.who.int/publications/i?healthtopics=emergency%20care%20(trauma%2C%20injuries` | 1066 | www.who.int | إرشادات وبروتوكولات سريرية | gateway.js:1066، gateway.js:1073 |
| 8 | `https://www.ncbi.nlm.nih.gov/books/?term=$` | 1106 | www.ncbi.nlm.nih.gov | بحث ببليوغرافي وأدلة | gateway.js:1106 |
| 9 | `https://www.who.int/publications/i?healthtopics=$` | 1110 | www.who.int | إرشادات وبروتوكولات سريرية | gateway.js:1110 |

### `scripts/autonomous_capsules_sync.py`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://www.who.int/` | 47 | www.who.int | إرشادات وبروتوكولات سريرية | SourceRegistryTest.kt:97، autonomous_capsules_sync.py:47، autonomous_sync_check.py:123 |
| 2 | `https://www.who.int/news-room/fact-sheets/detail/` | 124 | www.who.int | إرشادات وبروتوكولات سريرية | autonomous_capsules_sync.py:124 |
| 3 | `https://www.who.int/news-room/fact-sheets/detail/malaria]` | 996 | www.who.int | إرشادات وبروتوكولات سريرية | autonomous_capsules_sync.py:996 |
| 4 | `https://www.who.int/news-room/fact-sheets/detail/malaria` | 1021 | www.who.int | إرشادات وبروتوكولات سريرية | autonomous_capsules_sync.py:1021، autonomous_capsules_sync.py:1031، autonomous_capsules_sync.py:1043… |

### `verification/ClinicalPreflightCheck.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://doi.org/10.1000/xyz` | 230 | doi.org | بحث ببليوغرافي وأدلة | ClinicalPreflightCheck.kt:230 |

### `verification/UpdateCheckerCheck.kt`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://cdn.ai.alanharhospital.com` | 66 | cdn.ai.alanharhospital.com | شبكة المستشفى الداخلية | UpdateCheckerCheck.kt:66 |

### `verification/autonomous_sync_check.py`

| # | الرابط | السطر | الهيئة | الغرض السريري/التقني | مواضع أخرى |
|---|---|---|---|---|---|
| 1 | `https://www.who.int/news-room/fact-sheets/detail/pneumonia` | 158 | www.who.int | إرشادات وبروتوكولات سريرية | autonomous_sync_check.py:158 |

## ٣. الكتالوجات المرجعية داخل الأصول (`app/src/main/assets`)

### ٣.١ `source_registry.json` — سجل المصادر (228 مدخلاً)

كل مدخل: `id`, `name_en`, `url`, `access`, `use_policy`, `verification_status`.
**كل الـ228 مدخلاً بحالة `UNVERIFIED` وسياسة `LINK_ONLY`** — أي أن التطبيق يعرض الرابط ولا يدّعي التحقق.

| # | الهيئة | الرابط | السطر | الوصول | الغرض |
|---|---|---|---|---|---|
| 1 | WHO | `https://www.who.int/publications/who-guidelines` | 6 | FT | إرشادات وبروتوكولات سريرية |
| 2 | WHO IRIS | `https://iris.who.int/` | 28 | OA | إرشادات وبروتوكولات سريرية |
| 3 | NICE | `https://www.nice.org.uk/guidance` | 50 | FT | إرشادات وبروتوكولات سريرية |
| 4 | CDC | `https://www.cdc.gov/clinical-guidance/` | 72 | FT | إرشادات وبروتوكولات سريرية |
| 5 | CDC MMWR | `https://www.cdc.gov/mmwr/` | 94 | FT | إرشادات وبروتوكولات سريرية |
| 6 | CDC Stacks | `https://stacks.cdc.gov/` | 116 | FT | إرشادات وبروتوكولات سريرية |
| 7 | ECDC | `https://www.ecdc.europa.eu/en/publications-data/guidance-and-advice` | 138 | FT | إرشادات وبروتوكولات سريرية |
| 8 | AHRQ | `https://effectivehealthcare.ahrq.gov/` | 160 | FT | إرشادات وبروتوكولات سريرية |
| 9 | NIH | `https://www.nih.gov/` | 182 | FT | إرشادات وبروتوكولات سريرية |
| 10 | NIH ClinicalInfo | `https://clinicalinfo.hiv.gov/en/guidelines` | 204 | FT | إرشادات وبروتوكولات سريرية |
| 11 | NCBI | `https://www.ncbi.nlm.nih.gov/` | 226 | FT | بحث ببليوغرافي وأدلة |
| 12 | NCBI API | `https://www.ncbi.nlm.nih.gov/home/develop/api/` | 248 | FT | بحث ببليوغرافي وأدلة |
| 13 | SIGN | `https://www.sign.ac.uk/our-guidelines/` | 270 | FT | إرشادات وبروتوكولات سريرية |
| 14 | USPSTF | `https://www.uspreventiveservicestaskforce.org/uspstf/recommendation-topics/uspstf-a-and-b-recommendations` | 292 | FT | إرشادات وبروتوكولات سريرية |
| 15 | Canadian Task Force | `https://canadiantaskforce.ca/guidelines/` | 314 | FT | إرشادات وبروتوكولات سريرية |
| 16 | GIN | `https://g-i-n.net/` | 336 | MIX | إرشادات وبروتوكولات سريرية |
| 17 | NHMRC | `https://www.nhmrc.gov.au/` | 358 | FT | إرشادات وبروتوكولات سريرية |
| 18 | VA/DoD | `https://www.healthquality.va.gov/guidelines/` | 380 | FT | إرشادات وبروتوكولات سريرية |
| 19 | Cochrane | `https://www.cochranelibrary.com/` | 402 | MIX | بحث ببليوغرافي وأدلة |
| 20 | SCCM | `https://www.sccm.org/clinical-resources/guidelines` | 424 | MIX | إرشادات وبروتوكولات سريرية |
| 21 | Surviving Sepsis Campaign | `https://www.sccm.org/SurvivingSepsisCampaign/Guidelines/Adult-Patients` | 446 | OA | إرشادات وبروتوكولات سريرية |
| 22 | SSC 2026 | `https://www.sccm.org/clinical-resources/guidelines/guidelines/surviving-sepsis-campaign-international-guidelines-for-management-of-sepsis-and-septic-shock-2026` | 468 | — | إرشادات وبروتوكولات سريرية |
| 23 | ESICM | `https://www.esicm.org/resources/guidelines/` | 488 | MIX | إرشادات وبروتوكولات سريرية |
| 24 | Neurocritical Care Society | `https://www.neurocriticalcare.org/Resources-Publications/Guidelines` | 510 | MIX | إرشادات وبروتوكولات سريرية |
| 25 | ASPEN | `https://nutritioncare.org/` | 532 | MIX | إرشادات وبروتوكولات سريرية |
| 26 | ESPEN | `https://www.espen.org/` | 554 | MIX | إرشادات وبروتوكولات سريرية |
| 27 | ATS | `https://www.thoracic.org/statements/clinical-practice-guidelines/` | 576 | MIX | إرشادات وبروتوكولات سريرية |
| 28 | ERS | `https://www.ersnet.org/guidelines/` | 598 | MIX | إرشادات وبروتوكولات سريرية |
| 29 | CHEST | `https://www.chestnet.org/Guidelines-and-Topic-Collections` | 620 | MIX | إرشادات وبروتوكولات سريرية |
| 30 | AARC | `https://www.aarc.org/resources/clinical-resources/clinical-practice-guidelines/` | 642 | MIX | إرشادات وبروتوكولات سريرية |
| 31 | GINA | `https://ginasthma.org/reports/` | 664 | FT | إرشادات وبروتوكولات سريرية |
| 32 | GINA 2026 | `https://ginasthma.org/2026-gina-strategy-report/` | 686 | — | إرشادات وبروتوكولات سريرية |
| 33 | GOLD | `https://goldcopd.org/gold-reports/` | 706 | FT | إرشادات وبروتوكولات سريرية |
| 34 | GOLD 2026 | `https://goldcopd.org/2026-gold-report-and-pocket-guide/` | 728 | — | إرشادات وبروتوكولات سريرية |
| 35 | BTS | `https://www.brit-thoracic.org.uk/quality-improvement/guidelines/` | 748 | FT/MIX | إرشادات وبروتوكولات سريرية |
| 36 | AASM | `https://aasm.org/clinical-resources/practice-standards/practice-guidelines/` | 771 | MIX | إرشادات وبروتوكولات سريرية |
| 37 | ACC | `https://www.acc.org/guidelines` | 793 | MIX | إرشادات وبروتوكولات سريرية |
| 38 | AHA | `https://professional.heart.org/en/guidelines-and-statements` | 815 | FT | إرشادات وبروتوكولات سريرية |
| 39 | AHA CPR & ECC | `https://cpr.heart.org/en/resuscitation-science/cpr-and-ecc-guidelines` | 837 | FT | إرشادات وبروتوكولات سريرية |
| 40 | ESC | `https://www.escardio.org/Guidelines/Clinical-Practice-Guidelines` | 859 | FT | إرشادات وبروتوكولات سريرية |
| 41 | KDIGO | `https://kdigo.org/guidelines/` | 881 | FT | إرشادات وبروتوكولات سريرية |
| 42 | NKF/KDOQI | `https://www.kidney.org/professionals/guidelines` | 903 | FT | إرشادات وبروتوكولات سريرية |
| 43 | ADA | `https://professional.diabetes.org/standards-of-care` | 925 | MIX | إرشادات وبروتوكولات سريرية |
| 44 | Endocrine Society | `https://www.endocrine.org/clinical-practice-guidelines` | 947 | MIX | إرشادات وبروتوكولات سريرية |
| 45 | ACP | `https://www.acponline.org/clinical-information/guidelines` | 969 | MIX | إرشادات وبروتوكولات سريرية |
| 46 | IDSA | `https://www.idsociety.org/practice-guideline/practice-guidelines/` | 991 | FT/MIX | إرشادات وبروتوكولات سريرية |
| 47 | ESCMID | `https://www.escmid.org/guidelines-publications/escmid-guidelines/` | 1014 | MIX | إرشادات وبروتوكولات سريرية |
| 48 | EUCAST | `https://www.eucast.org/` | 1036 | FT | إرشادات وبروتوكولات سريرية |
| 49 | CLSI | `https://clsi.org/standards/` | 1058 | SUB | إرشادات وبروتوكولات سريرية |
| 50 | AGA | `https://gastro.org/clinical-guidance/` | 1080 | MIX | إرشادات وبروتوكولات سريرية |
| 51 | ACG | `https://gi.org/clinical-guidelines/` | 1102 | MIX | إرشادات وبروتوكولات سريرية |
| 52 | AASLD | `https://www.aasld.org/practice-guidelines` | 1124 | MIX | إرشادات وبروتوكولات سريرية |
| 53 | NCCN | `https://www.nccn.org/guidelines/category_1` | 1146 | REG | إرشادات وبروتوكولات سريرية |
| 54 | ASCO | `https://www.asco.org/guidelines` | 1168 | MIX | إرشادات وبروتوكولات سريرية |
| 55 | ESMO | `https://www.esmo.org/guidelines` | 1190 | MIX | إرشادات وبروتوكولات سريرية |
| 56 | ASH | `https://www.hematology.org/education/clinicians/guidelines-and-quality-care/clinical-practice-guidelines` | 1212 | FT/MIX | إرشادات وبروتوكولات سريرية |
| 57 | AAN | `https://www.aan.com/Guidelines/home/Guidelines` | 1235 | MIX | إرشادات وبروتوكولات سريرية |
| 58 | ESO | `https://eso-stroke.org/` | 1257 | MIX | إرشادات وبروتوكولات سريرية |
| 59 | ACR Rheumatology | `https://rheumatology.org/clinical-practice-guidelines` | 1279 | MIX | إرشادات وبروتوكولات سريرية |
| 60 | EULAR | `https://www.eular.org/recommendations_management.cfm` | 1301 | MIX | إرشادات وبروتوكولات سريرية |
| 61 | ACEP | `https://www.acep.org/patient-care/clinical-policies` | 1323 | MIX | إرشادات وبروتوكولات سريرية |
| 62 | ILCOR | `https://costr.ilcor.org/` | 1345 | FT | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 63 | ERC | `https://www.erc.edu/` | 1367 | OA | إرشادات وبروتوكولات سريرية |
| 64 | ACS TQIP | `https://www.facs.org/quality-programs/trauma/quality/trauma-quality-improvement-program/` | 1389 | FT | إرشادات وبروتوكولات سريرية |
| 65 | EAST | `https://www.east.org/education-resources/practice-management-guidelines` | 1411 | FT/MIX | إرشادات وبروتوكولات سريرية |
| 66 | WSES | `https://www.wses.org.uk/guidelines` | 1434 | OA | إرشادات وبروتوكولات سريرية |
| 67 | SAGES | `https://www.sages.org/publications/guidelines/` | 1456 | MIX | إرشادات وبروتوكولات سريرية |
| 68 | AAOS | `https://www.aaos.org/quality/quality-programs/clinical-practice-guidelines/` | 1478 | MIX | إرشادات وبروتوكولات سريرية |
| 69 | AANS | `https://www.aans.org/clinical-resources/clinical-guidelines/` | 1500 | MIX | إرشادات وبروتوكولات سريرية |
| 70 | CNS | `https://www.cns.org/guidelines` | 1522 | MIX | إرشادات وبروتوكولات سريرية |
| 71 | ASA | `https://www.asahq.org/standards-and-practice-parameters` | 1544 | MIX | إرشادات وبروتوكولات سريرية |
| 72 | ERAS Society | `https://erassociety.org/guidelines/list-of-guidelines/` | 1566 | MIX | إرشادات وبروتوكولات سريرية |
| 73 | AAP | `https://www.aap.org/en/patient-care/clinical-practice-guidelines/` | 1588 | MIX | إرشادات وبروتوكولات سريرية |
| 74 | Canadian Paediatric Society | `https://cps.ca/en/documents` | 1610 | FT | إرشادات وبروتوكولات سريرية |
| 75 | RCPCH | `https://www.rcpch.ac.uk/resources` | 1632 | FT | إرشادات وبروتوكولات سريرية |
| 76 | PIDS | `https://pids.org/clinical-guidelines/` | 1654 | MIX | إرشادات وبروتوكولات سريرية |
| 77 | ESPNIC | `https://espnic-online.org/` | 1676 | MIX | إرشادات وبروتوكولات سريرية |
| 78 | ACOG | `https://www.acog.org/clinical/clinical-guidance` | 1698 | MIX | إرشادات وبروتوكولات سريرية |
| 79 | RCOG | `https://www.rcog.org.uk/guidance/browse-all-guidance/green-top-guidelines/` | 1720 | FT | إرشادات وبروتوكولات سريرية |
| 80 | APA Psychiatry | `https://www.psychiatry.org/psychiatrists/practice/clinical-practice-guidelines` | 1742 | MIX | إرشادات وبروتوكولات سريرية |
| 81 | ACR Radiology | `https://acsearch.acr.org/list` | 1764 | MIX | إرشادات وبروتوكولات سريرية |
| 82 | CAP | `https://www.cap.org/protocols-and-guidelines/cap-guidelines/current-cap-guidelines` | 1786 | MIX | إرشادات وبروتوكولات سريرية |
| 83 | ASHP | `https://www.ashp.org/clinical-practice` | 1808 | MIX | إرشادات وبروتوكولات سريرية |
| 84 | AAO | `https://www.aao.org/education/preferred-practice-pattern` | 1830 | MIX | إرشادات وبروتوكولات سريرية |
| 85 | PubMed | `https://pubmed.ncbi.nlm.nih.gov/` | 1852 | FT | بحث ببليوغرافي وأدلة |
| 86 | PubMed Central | `https://pmc.ncbi.nlm.nih.gov/` | 1874 | OA/FT | بحث ببليوغرافي وأدلة |
| 87 | Europe PMC | `https://europepmc.org/` | 1897 | FT/OA | بحث ببليوغرافي وأدلة |
| 88 | OpenAlex | `https://openalex.org/` | 1920 | FT | بحث ببليوغرافي وأدلة |
| 89 | Crossref | `https://www.crossref.org/` | 1942 | FT | بحث ببليوغرافي وأدلة |
| 90 | Semantic Scholar | `https://www.semanticscholar.org/` | 1964 | FT | بحث ببليوغرافي وأدلة |
| 91 | DOAJ | `https://doaj.org/` | 1986 | OA | بحث ببليوغرافي وأدلة |
| 92 | CORE | `https://core.ac.uk/` | 2008 | OA | بحث ببليوغرافي وأدلة |
| 93 | BASE | `https://www.base-search.net/` | 2030 | FT/OA | بحث ببليوغرافي وأدلة |
| 94 | Google Scholar | `https://scholar.google.com/` | 2053 | MIX | بحث ببليوغرافي وأدلة |
| 95 | Scopus | `https://www.scopus.com/` | 2075 | SUB | بحث ببليوغرافي وأدلة |
| 96 | Web of Science | `https://www.webofscience.com/` | 2097 | SUB | بحث ببليوغرافي وأدلة |
| 97 | Embase | `https://www.embase.com/` | 2119 | SUB | بحث ببليوغرافي وأدلة |
| 98 | CINAHL | `https://www.ebsco.com/products/research-databases/cinahl-database` | 2141 | SUB | بحث ببليوغرافي وأدلة |
| 99 | Unpaywall | `https://unpaywall.org/` | 2163 | FT | بحث ببليوغرافي وأدلة |
| 100 | Zenodo | `https://zenodo.org/` | 2185 | OA | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 101 | OSF | `https://osf.io/` | 2207 | MIX | بحث ببليوغرافي وأدلة |
| 102 | medRxiv | `https://www.medrxiv.org/` | 2229 | OA | بحث ببليوغرافي وأدلة |
| 103 | bioRxiv | `https://www.biorxiv.org/` | 2251 | OA | بحث ببليوغرافي وأدلة |
| 104 | ClinicalTrials.gov | `https://clinicaltrials.gov/` | 2273 | FT | بحث ببليوغرافي وأدلة |
| 105 | EU CTIS | `https://euclinicaltrials.eu/` | 2295 | FT | بحث ببليوغرافي وأدلة |
| 106 | ISRCTN | `https://www.isrctn.com/` | 2317 | MIX | بحث ببليوغرافي وأدلة |
| 107 | WHO ICTRP | `https://trialsearch.who.int/` | 2339 | FT | بحث ببليوغرافي وأدلة |
| 108 | DailyMed | `https://dailymed.nlm.nih.gov/dailymed/` | 2361 | FT | معلومات دوائية وسلامة دواء |
| 109 | openFDA | `https://open.fda.gov/apis/` | 2383 | FT | معلومات دوائية وسلامة دواء |
| 110 | Drugs@FDA | `https://www.accessdata.fda.gov/scripts/cder/daf/` | 2405 | FT | معلومات دوائية وسلامة دواء |
| 111 | RxNorm | `https://www.nlm.nih.gov/research/umls/rxnorm/` | 2427 | FT/MIX | بحث ببليوغرافي وأدلة |
| 112 | RxNav | `https://rxnav.nlm.nih.gov/REST` | 2450 | FT | معلومات دوائية وسلامة دواء |
| 113 | EMA Medicines | `https://www.ema.europa.eu/en/medicines` | 2472 | FT | معلومات دوائية وسلامة دواء |
| 114 | LactMed | `https://www.ncbi.nlm.nih.gov/books/NBK501922/` | 2494 | FT | بحث ببليوغرافي وأدلة |
| 115 | LiverTox | `https://www.ncbi.nlm.nih.gov/books/NBK547852/` | 2516 | FT | بحث ببليوغرافي وأدلة |
| 116 | ChEMBL | `https://www.ebi.ac.uk/chembl/` | 2538 | OA | بحث ببليوغرافي وأدلة |
| 117 | CPIC | `https://cpicpgx.org/` | 2560 | FT | معلومات دوائية وسلامة دواء |
| 118 | ClinPGx | `https://www.clinpgx.org/` | 2582 | FT/MIX | معلومات دوائية وسلامة دواء |
| 119 | WHO ATC/DDD | `https://atcddd.fhi.no/` | 2605 | MIX | معلومات دوائية وسلامة دواء |
| 120 | MedlinePlus | `https://medlineplus.gov/` | 2627 | FT | معلومات دوائية وسلامة دواء |
| 121 | BNF | `https://bnf.nice.org.uk/` | 2649 | SUB | معلومات دوائية وسلامة دواء |
| 122 | FDA | `https://www.fda.gov/` | 2671 | FT | معلومات دوائية وسلامة دواء |
| 123 | EMA | `https://www.ema.europa.eu/` | 2693 | FT | معلومات دوائية وسلامة دواء |
| 124 | MHRA | `https://www.gov.uk/drug-safety-update` | 2715 | FT | إرشادات وبروتوكولات سريرية |
| 125 | Health Canada | `https://recalls-rappels.canada.ca/en` | 2737 | FT | إرشادات وبروتوكولات سريرية |
| 126 | TGA | `https://www.tga.gov.au/safety/safety-alerts` | 2759 | FT | معلومات دوائية وسلامة دواء |
| 127 | VigiAccess | `https://www.vigiaccess.org/` | 2781 | FT | معلومات دوائية وسلامة دواء |
| 128 | EudraVigilance | `https://www.adrreports.eu/` | 2803 | FT | معلومات دوائية وسلامة دواء |
| 129 | ISMP | `https://www.ismp.org/` | 2825 | FT/MIX | معلومات دوائية وسلامة دواء |
| 130 | NEJM | `https://www.nejm.org/` | 2848 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 131 | JAMA Network | `https://jamanetwork.com/` | 2871 | MIX | دورية محكّمة — مصدر أدلة |
| 132 | The Lancet | `https://www.thelancet.com/` | 2893 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 133 | BMJ | `https://www.bmj.com/` | 2916 | MIX | دورية محكّمة — مصدر أدلة |
| 134 | Nature Medicine | `https://www.nature.com/nm/` | 2938 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 135 | PLOS Medicine | `https://journals.plos.org/plosmedicine/` | 2961 | OA | دورية محكّمة — مصدر أدلة |
| 136 | BMC Medicine | `https://bmcmedicine.biomedcentral.com/` | 2983 | OA | دورية محكّمة — مصدر أدلة |
| 137 | Critical Care Medicine | `https://journals.lww.com/ccmjournal/` | 3005 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 138 | Critical Care | `https://ccforum.biomedcentral.com/` | 3028 | OA | دورية محكّمة — مصدر أدلة |
| 139 | Intensive Care Medicine | `https://link.springer.com/journal/134` | 3050 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 140 | Annals of Intensive Care | `https://annalsofintensivecare.springeropen.com/` | 3073 | OA | دورية محكّمة — مصدر أدلة |
| 141 | Respiratory Care | `https://rc.rcjournal.com/` | 3095 | MIX | دورية محكّمة — مصدر أدلة |
| 142 | European Respiratory Journal | `https://erj.ersjournals.com/` | 3117 | MIX | دورية محكّمة — مصدر أدلة |
| 143 | CHEST Journal | `https://journal.chestnet.org/` | 3139 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 144 | JACC | `https://www.jacc.org/` | 3162 | SUB/MIX | إرشادات وبروتوكولات سريرية |
| 145 | Circulation | `https://www.ahajournals.org/journal/circ` | 3185 | SUB/MIX | إرشادات وبروتوكولات سريرية |
| 146 | Kidney International | `https://www.kidney-international.org/` | 3208 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 147 | Diabetes Care | `https://diabetesjournals.org/care` | 3231 | SUB/MIX | إرشادات وبروتوكولات سريرية |
| 148 | Gastroenterology | `https://www.gastrojournal.org/` | 3254 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 149 | Blood | `https://ashpublications.org/blood` | 3277 | MIX | دورية محكّمة — مصدر أدلة |
| 150 | Journal of Clinical Oncology | `https://ascopubs.org/journal/jco` | 3299 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 151 | Clinical Infectious Diseases | `https://academic.oup.com/cid` | 3322 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 152 | Neurology | `https://www.neurology.org/` | 3345 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 153 | Annals of Emergency Medicine | `https://www.annemergmed.com/` | 3368 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 154 | Anesthesiology | `https://journals.lww.com/anesthesiology/` | 3391 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 155 | Pediatrics | `https://publications.aap.org/pediatrics` | 3414 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 156 | Neonatology | `https://karger.com/neo` | 3437 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 157 | AJOG | `https://www.ajog.org/` | 3460 | SUB/MIX | دورية محكّمة — مصدر أدلة |
| 158 | JMIR | `https://www.jmir.org/` | 3483 | OA | دورية محكّمة — مصدر أدلة |
| 159 | EQUATOR Network | `https://www.equator-network.org/` | 3505 | FT | بحث ببليوغرافي وأدلة |
| 160 | GRADE Working Group | `https://www.gradeworkinggroup.org/` | 3527 | FT | بحث ببليوغرافي وأدلة |
| 161 | AGREE Trust | `https://www.agreetrust.org/` | 3549 | FT | بحث ببليوغرافي وأدلة |
| 162 | CASP | `https://casp-uk.net/` | 3571 | FT/MIX | بحث ببليوغرافي وأدلة |
| 163 | Retraction Watch | `https://retractionwatch.com/` | 3594 | FT | بحث ببليوغرافي وأدلة |
| 164 | PubPeer | `https://pubpeer.com/` | 3616 | FT | بحث ببليوغرافي وأدلة |
| 165 | COPE | `https://publicationethics.org/` | 3638 | FT | بحث ببليوغرافي وأدلة |
| 166 | SCImago | `https://www.scimagojr.com/` | 3660 | FT | بحث ببليوغرافي وأدلة |
| 167 | Clarivate JCR | `https://jcr.clarivate.com/` | 3682 | SUB | بحث ببليوغرافي وأدلة |
| 168 | PROSPERO | `https://www.crd.york.ac.uk/prospero/` | 3704 | FT | بحث ببليوغرافي وأدلة |
| 169 | JBI | `https://jbi.global/` | 3726 | MIX | بحث ببليوغرافي وأدلة |
| 170 | Epistemonikos | `https://www.epistemonikos.org/` | 3748 | FT | بحث ببليوغرافي وأدلة |
| 171 | PEDro | `https://pedro.org.au/` | 3770 | FT | بحث ببليوغرافي وأدلة |
| 172 | MAGICapp | `https://app.magicapp.org/` | 3792 | MIX | بحث ببليوغرافي وأدلة |
| 173 | TRIP Database | `https://www.tripdatabase.com/` | 3814 | MIX | بحث ببليوغرافي وأدلة |
| 174 | LITFL | `https://litfl.com/` | 3836 | FT | بحث ببليوغرافي وأدلة |
| 175 | EMCrit | `https://emcrit.org/` | 3858 | FT | بحث ببليوغرافي وأدلة |
| 176 | REBEL EM | `https://rebelem.com/` | 3880 | FT | بحث ببليوغرافي وأدلة |
| 177 | SGEM | `https://thesgem.com/` | 3902 | FT | بحث ببليوغرافي وأدلة |
| 178 | Feedly | `https://feedly.com/` | 3924 | MIX | بحث ببليوغرافي وأدلة |
| 179 | Inoreader | `https://www.inoreader.com/` | 3946 | MIX | بحث ببليوغرافي وأدلة |
| 180 | Zotero | `https://www.zotero.org/` | 3968 | FT/MIX | بحث ببليوغرافي وأدلة |
| 181 | ResearchRabbit | `https://www.researchrabbit.ai/` | 3991 | MIX | بحث ببليوغرافي وأدلة |
| 182 | Connected Papers | `https://www.connectedpapers.com/` | 4013 | MIX | بحث ببليوغرافي وأدلة |
| 183 | Litmaps | `https://www.litmaps.com/` | 4035 | MIX | بحث ببليوغرافي وأدلة |
| 184 | scite | `https://scite.ai/` | 4057 | MIX | بحث ببليوغرافي وأدلة |
| 185 | Elicit | `https://elicit.com/` | 4079 | MIX | بحث ببليوغرافي وأدلة |
| 186 | Consensus | `https://consensus.app/` | 4101 | MIX | بحث ببليوغرافي وأدلة |
| 187 | OpenEvidence | `https://www.openevidence.com/` | 4123 | REG/MIX | بحث ببليوغرافي وأدلة |
| 188 | Medscape | `https://www.medscape.com/` | 4146 | REG/MIX | إرشادات وبروتوكولات سريرية |
| 189 | Univadis | `https://www.univadis.com/` | 4169 | REG/MIX | بحث ببليوغرافي وأدلة |
| 190 | DOAB | `https://www.doabooks.org/` | 4192 | OA | بحث ببليوغرافي وأدلة |
| 191 | OAPEN | `https://www.oapen.org/` | 4214 | OA | بحث ببليوغرافي وأدلة |
| 192 | MSD Manuals | `https://www.msdmanuals.com/professional` | 4236 | FT | معلومات دوائية وسلامة دواء |
| 193 | AccessMedicine | `https://accessmedicine.mhmedical.com/` | 4258 | SUB | معلومات دوائية وسلامة دواء |
| 194 | ClinicalKey | `https://www.clinicalkey.com/` | 4280 | SUB | معلومات دوائية وسلامة دواء |
| 195 | UpToDate | `https://www.uptodate.com/` | 4302 | SUB | إرشادات وبروتوكولات سريرية |
| 196 | DynaMed | `https://www.dynamed.com/` | 4324 | SUB | معلومات دوائية وسلامة دواء |
| 197 | BMJ Best Practice | `https://bestpractice.bmj.com/` | 4346 | SUB | دورية محكّمة — مصدر أدلة |
| 198 | Lexicomp | `https://www.wolterskluwer.com/en/solutions/lexicomp` | 4368 | SUB | معلومات دوائية وسلامة دواء |
| 199 | Micromedex | `https://www.micromedexsolutions.com/` | 4390 | SUB | معلومات دوائية وسلامة دواء |
| 200 | DrugBank | `https://go.drugbank.com/` | 4412 | MIX | معلومات دوائية وسلامة دواء |
| 201 | Internet Archive | `https://archive.org/` | 4434 | REG | بحث ببليوغرافي وأدلة |
| 202 | Libby/OverDrive | `https://www.overdrive.com/apps/libby` | 4456 | REG | بحث ببليوغرافي وأدلة |
| 203 | SpringerOpen | `https://www.springeropen.com/` | 4478 | OA | دورية محكّمة — مصدر أدلة |
| 204 | Open Textbook Library | `https://open.umn.edu/opentextbooks` | 4500 | OA | بحث ببليوغرافي وأدلة |
| 205 | JournalTOCs | `https://www.journaltocs.ac.uk/` | 4522 | FT | بحث ببليوغرافي وأدلة |
| 206 | J-STAGE | `https://www.jstage.jst.go.jp/` | 4544 | OA/MIX | بحث ببليوغرافي وأدلة |
| 207 | KoreaMed | `https://koreamed.org/` | 4567 | FT | بحث ببليوغرافي وأدلة |
| 208 | CNKI | `https://www.cnki.net/` | 4589 | SUB/MIX | بحث ببليوغرافي وأدلة |
| 209 | Wanfang Data | `https://www.wanfangdata.com.cn/` | 4612 | SUB/MIX | بحث ببليوغرافي وأدلة |
| 210 | Global Index Medicus | `https://globalindexmedicus.net/` | 4635 | FT | بحث ببليوغرافي وأدلة |
| 211 | LILACS/BVS | `https://bvsalud.org/` | 4657 | FT | بحث ببليوغرافي وأدلة |
| 212 | IMEMR | `https://emro.who.int/information-resources/imemr.html` | 4679 | FT | إرشادات وبروتوكولات سريرية |
| 213 | Research Square | `https://www.researchsquare.com/` | 4701 | MIX | بحث ببليوغرافي وأدلة |
| 214 | SSRN | `https://www.ssrn.com/` | 4723 | MIX | بحث ببليوغرافي وأدلة |
| 215 | PAHO | `https://www.paho.org/` | 4745 | OA | إرشادات وبروتوكولات سريرية |
| 216 | Africa CDC | `https://africacdc.org/` | 4767 | FT | إرشادات وبروتوكولات سريرية |
| 217 | UKHSA | `https://www.gov.uk/government/organisations/uk-health-security-agency` | 4789 | FT | إرشادات وبروتوكولات سريرية |
| 218 | HAS France | `https://www.has-sante.fr/` | 4811 | FT | إرشادات وبروتوكولات سريرية |
| 219 | AWMF | `https://www.awmf.org/` | 4833 | FT | إرشادات وبروتوكولات سريرية |
| 220 | WFPICCS | `https://wfpiccs.org/` | 4855 | — | إرشادات وبروتوكولات سريرية |
| 221 | PAHO IRIS | `https://iris.paho.org/` | 4875 | OA | إرشادات وبروتوكولات سريرية |
| 222 | DailyMed Web Services | `https://dailymed.nlm.nih.gov/dailymed/app-support-web-services.cfm` | 4897 | FT | معلومات دوائية وسلامة دواء |
| 223 | WHO Essential Medicines | `https://www.who.int/teams/health-product-policy-and-standards/essential-medicines` | 4919 | FT | إرشادات وبروتوكولات سريرية |
| 224 | FDA MedWatch | `https://www.fda.gov/safety/medwatch-fda-safety-information-and-adverse-event-reporting-program` | 4941 | FT | معلومات دوائية وسلامة دواء |
| 225 | WHO-UMC | `https://who-umc.org/` | 4963 | MIX | إرشادات وبروتوكولات سريرية |
| 226 | PMDA | `https://www.pmda.go.jp/english/` | 4985 | FT | إرشادات وبروتوكولات سريرية |
| 227 | NMPA | `https://www.nmpa.gov.cn/` | 5007 | FT | إرشادات وبروتوكولات سريرية |
| 228 | CDSCO | `https://cdsco.gov.in/` | 5029 | FT | إرشادات وبروتوكولات سريرية |

### ٣.٢ `global_376_medical_registry.json` — دليل 376 مصدراً عالمياً (نسختان)

النسخة الجذرية يقرأها `GlobalMedicalRegistryLoader.kt`، ونسخة `clinical_vaults/` يقرأها `ExtendedVaultLoader.kt`؛ الثانية تحمل حقل `access = OFFLINE_SAFE_EXTERNAL_INTENT`.

| # | الهيئة | الرابط | السطر (clinical_vaults) | النطاق المعلن | الغرض |
|---|---|---|---|---|---|
| 1 | WHO | `https://www.who.int` | 20 | Global Health Guidelines | إرشادات وبروتوكولات سريرية |
| 2 | WHO - EMRO | `https://www.emro.who.int` | 28 | Eastern Mediterranean Health | إرشادات وبروتوكولات سريرية |
| 3 | PAHO | `https://www.paho.org` | 36 | Pan American Health Organization | إرشادات وبروتوكولات سريرية |
| 4 | WHO IRIS | `https://iris.who.int/` | 44 | Digital Documents Repository | إرشادات وبروتوكولات سريرية |
| 5 | CDC | `https://www.cdc.gov` | 52 | Infection Control & MMWR | إرشادات وبروتوكولات سريرية |
| 6 | NIOSH (CDC) | `https://www.cdc.gov/niosh/` | 60 | Occupational Safety and Health | إرشادات وبروتوكولات سريرية |
| 7 | FDA | `https://www.fda.gov` | 68 | Drug & Device Safety Alerts | معلومات دوائية وسلامة دواء |
| 8 | NIH | `https://www.nih.gov` | 76 | National Institutes of Health | إرشادات وبروتوكولات سريرية |
| 9 | NLM | `https://www.nlm.nih.gov` | 84 | National Library of Medicine | بحث ببليوغرافي وأدلة |
| 10 | AHRQ | `https://www.ahrq.gov` | 92 | Healthcare Quality and PSNet | إرشادات وبروتوكولات سريرية |
| 11 | USPSTF | `https://www.uspreventiveservicestaskforce.org/uspstf/` | 100 | Preventive Services Task Force | إرشادات وبروتوكولات سريرية |
| 12 | VA/DoD Guidelines | `https://www.healthquality.va.gov/` | 108 | Military Clinical Guidelines | إرشادات وبروتوكولات سريرية |
| 13 | NICE | `https://www.nice.org.uk` | 116 | National Institute for Health & Care | إرشادات وبروتوكولات سريرية |
| 14 | SIGN | `https://www.sign.ac.uk` | 124 | Scottish Intercollegiate Guidelines | إرشادات وبروتوكولات سريرية |
| 15 | MHRA | `https://www.gov.uk/mhra` | 132 | Medicines & Healthcare Products (UK) | إرشادات وبروتوكولات سريرية |
| 16 | ECDC | `https://www.ecdc.europa.eu` | 140 | Disease Prevention (Europe) | إرشادات وبروتوكولات سريرية |
| 17 | EMA | `https://www.ema.europa.eu` | 148 | European Medicines Agency | معلومات دوائية وسلامة دواء |
| 18 | HAS | `https://www.has-sante.fr` | 156 | Haute Autorité de Santé (France) | إرشادات وبروتوكولات سريرية |
| 19 | AWMF | `https://www.awmf.org` | 164 | Scientific Medical Societies (Germany) | إرشادات وبروتوكولات سريرية |
| 20 | IQWiG | `https://www.iqwig.de` | 172 | Quality & Efficiency in Health (Germany) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 21 | Health Canada | `https://www.canada.ca/en/health-canada.html` | 180 | Federal Health & Drug Agency | إرشادات وبروتوكولات سريرية |
| 22 | PHAC | `https://www.canada.ca/en/public-health.html` | 188 | Public Health Agency of Canada | إرشادات وبروتوكولات سريرية |
| 23 | CDA-AMC (CADTH) | `https://www.cda-amc.ca/` | 196 | Health Technology Assessment | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 24 | Canadian Task Force | `https://canadiantaskforce.ca/` | 204 | Preventive Health Care | إرشادات وبروتوكولات سريرية |
| 25 | NHMRC | `https://www.nhmrc.gov.au` | 212 | National Health & Medical Research (Aus) | إرشادات وبروتوكولات سريرية |
| 26 | ACSQHC | `https://www.safetyandquality.gov.au` | 220 | Quality & Safety in Healthcare (Aus) | إرشادات وبروتوكولات سريرية |
| 27 | PMDA | `https://www.pmda.go.jp` | 228 | Pharmaceuticals & Medical Devices (Japan) | إرشادات وبروتوكولات سريرية |
| 28 | Minds | `https://minds.jcqhc.or.jp` | 236 | Clinical Practice Guidelines (Japan) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 29 | SFDA | `https://www.sfda.gov.sa` | 244 | Saudi Food and Drug Authority | معلومات دوائية وسلامة دواء |
| 30 | Saudi MOH | `https://www.moh.gov.sa` | 252 | Ministry of Health Saudi Arabia | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 31 | MOH Singapore | `https://www.moh.gov.sg/` | 260 | Ministry of Health Singapore | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 32 | HSA | `https://www.hsa.gov.sg/` | 268 | Health Sciences Authority (Singapore) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 33 | KDCA | `https://www.kdca.go.kr/` | 276 | Disease Control and Prevention (Korea) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 34 | NECA | `https://www.neca.re.kr/` | 284 | Evidence-based Healthcare (Korea) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 35 | NHC China | `https://www.nhc.gov.cn/` | 292 | National Health Commission (China) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 36 | China CDC | `https://www.chinacdc.cn/` | 300 | Chinese Center for Disease Control | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 37 | Africa CDC | `https://africacdc.org/` | 308 | Africa Centres for Disease Control | إرشادات وبروتوكولات سريرية |
| 38 | NDoH | `https://www.health.gov.za/` | 316 | National Department of Health (South Africa) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 39 | ICMR | `https://www.icmr.gov.in/` | 324 | Indian Council of Medical Research | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 40 | NCDC India | `https://ncdc.mohfw.gov.in/` | 332 | National Centre for Disease Control | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 41 | CONITEC | `https://www.gov.br/conitec/pt-br` | 340 | Health Tech Incorporation (Brazil) | إرشادات وبروتوكولات سريرية |
| 42 | Ministério da Saúde | `https://www.gov.br/saude/pt-br` | 348 | Ministry of Health Brazil | إرشادات وبروتوكولات سريرية |
| 43 | Käypä hoito | `https://www.kaypahoito.fi/en/` | 356 | Clinical Guidelines (Finland) | إرشادات وبروتوكولات سريرية |
| 44 | GuíaSalud | `https://portal.guiasalud.es/` | 364 | Clinical Practice Guidelines (Spain) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 45 | SBU | `https://www.sbu.se/en/` | 372 | HTA Agency (Sweden) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 46 | Helsedirektoratet | `https://www.helsedirektoratet.no/` | 380 | Directorate of Health (Norway) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 47 | NHG | `https://www.nhg.org/` | 388 | Dutch College of General Practitioners | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 48 | SCCM | `https://www.sccm.org` | 396 | Society of Critical Care Medicine | إرشادات وبروتوكولات سريرية |
| 49 | ESICM | `https://www.esicm.org` | 404 | European Intensive Care Medicine | إرشادات وبروتوكولات سريرية |
| 50 | WFSICCM | `https://wfsiccm.org` | 412 | World Intensive Care Federation | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 51 | ANZICS | `https://www.anzics.org` | 420 | Intensive Care (Aus/NZ) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 52 | Intensive Care Society | `https://ics.ac.uk` | 428 | Critical Care (UK) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 53 | FICM | `https://www.ficm.ac.uk` | 436 | Faculty of Intensive Care Medicine (UK) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 54 | ESPNIC | `https://www.espnic.org` | 444 | Paediatric and Neonatal ICU | إرشادات وبروتوكولات سريرية |
| 55 | ELSO | `https://www.elso.org` | 452 | Extracorporeal Life Support (ECMO) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 56 | ATS | `https://www.thoracic.org` | 460 | American Thoracic Society | إرشادات وبروتوكولات سريرية |
| 57 | ERS | `https://www.ersnet.org` | 468 | European Respiratory Society | إرشادات وبروتوكولات سريرية |
| 58 | CHEST | `https://www.chestnet.org` | 476 | American College of Chest Physicians | إرشادات وبروتوكولات سريرية |
| 59 | BTS | `https://www.brit-thoracic.org.uk/` | 484 | British Thoracic Society | إرشادات وبروتوكولات سريرية |
| 60 | TSANZ | `https://thoracic.org.au/` | 492 | Thoracic Society (Aus/NZ) | إرشادات وبروتوكولات سريرية |
| 61 | AARC | `https://www.aarc.org` | 500 | American Association for Respiratory Care | إرشادات وبروتوكولات سريرية |
| 62 | GOLD | `https://goldcopd.org` | 508 | Global Initiative for Chronic Obstructive Lung Disease | إرشادات وبروتوكولات سريرية |
| 63 | GINA | `https://ginasthma.org` | 516 | Global Initiative for Asthma | إرشادات وبروتوكولات سريرية |
| 64 | AASM | `https://aasm.org/` | 524 | American Academy of Sleep Medicine | إرشادات وبروتوكولات سريرية |
| 65 | World Sleep Society | `https://worldsleepsociety.org/` | 532 | Sleep Research and Medicine | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 66 | ACEP | `https://www.acep.org` | 540 | American College of Emergency Physicians | إرشادات وبروتوكولات سريرية |
| 67 | EUSEM | `https://eusem.org` | 548 | European Society for Emergency Medicine | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 68 | IFEM | `https://www.ifem.cc/` | 556 | International Federation for Emergency Medicine | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 69 | RCEM | `https://rcem.ac.uk/` | 564 | Royal College of Emergency Medicine (UK) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 70 | ASA | `https://www.asahq.org` | 572 | American Society of Anesthesiologists | إرشادات وبروتوكولات سريرية |
| 71 | ESAIC | `https://www.esaic.org` | 580 | Anaesthesiology & Intensive Care (Europe) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 72 | WFSA | `https://wfsahq.org/` | 588 | World Federation of Societies of Anaesthesiologists | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 73 | Association of Anaesthetists | `https://anaesthetists.org/` | 596 | Anaesthesia (UK & Ireland) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 74 | ILCOR | `https://www.ilcor.org` | 604 | International Liaison Committee on Resuscitation | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 75 | ERC | `https://www.erc.edu` | 612 | European Resuscitation Council | إرشادات وبروتوكولات سريرية |
| 76 | ACC | `https://www.acc.org` | 620 | American College of Cardiology | إرشادات وبروتوكولات سريرية |
| 77 | AHA | `https://www.heart.org` | 628 | American Heart Association | إرشادات وبروتوكولات سريرية |
| 78 | ESC | `https://www.escardio.org` | 636 | European Society of Cardiology | إرشادات وبروتوكولات سريرية |
| 79 | HRS | `https://www.hrsonline.org/` | 644 | Heart Rhythm Society | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 80 | SCAI | `https://www.scai.org/` | 652 | Society for Cardiovascular Angiography & Interventions | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 81 | HFSA | `https://hfsa.org/` | 660 | Heart Failure Society of America | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 82 | SVS | `https://vascular.org` | 668 | Society for Vascular Surgery (USA) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 83 | ESVS | `https://www.esvs.org` | 676 | European Society for Vascular Surgery | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 84 | STS | `https://sts.org` | 684 | Society of Thoracic Surgeons (USA) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 85 | EACTS | `https://eacts.org` | 692 | European Association for Cardio-Thoracic Surgery | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 86 | ACS | `https://www.facs.org` | 700 | American College of Surgeons | إرشادات وبروتوكولات سريرية |
| 87 | SAGES | `https://www.sages.org/` | 708 | Society of American Gastrointestinal & Endoscopic Surgeons | إرشادات وبروتوكولات سريرية |
| 88 | EAES | `https://eaes.eu/` | 716 | European Association for Endoscopic Surgery | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 89 | WSES | `https://www.wses.org.uk/` | 724 | World Society of Emergency Surgery | إرشادات وبروتوكولات سريرية |
| 90 | ERAS Society | `https://erassociety.org/` | 732 | Enhanced Recovery After Surgery | إرشادات وبروتوكولات سريرية |
| 91 | AAOS | `https://www.aaos.org` | 740 | American Academy of Orthopaedic Surgeons | إرشادات وبروتوكولات سريرية |
| 92 | AO Foundation | `https://www.aofoundation.org/` | 748 | Trauma and Orthopaedic Surgery | إرشادات وبروتوكولات سريرية |
| 93 | AO Spine | `https://aospine.org/` | 756 | Spine Care and Surgery | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 94 | BOA | `https://www.boa.ac.uk/` | 764 | British Orthopaedic Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 95 | EFORT | `https://www.efort.org/` | 772 | Orthopaedics and Traumatology (Europe) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 96 | AANS | `https://www.aans.org` | 780 | American Association of Neurological Surgeons | إرشادات وبروتوكولات سريرية |
| 97 | CNS | `https://cns.org` | 788 | Congress of Neurological Surgeons | إرشادات وبروتوكولات سريرية |
| 98 | EANS | `https://www.eans.org/` | 796 | European Association of Neurosurgical Societies | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 99 | ACP | `https://www.acponline.org` | 804 | American College of Physicians | إرشادات وبروتوكولات سريرية |
| 100 | KDIGO | `https://kdigo.org` | 812 | Kidney Disease: Improving Global Outcomes | إرشادات وبروتوكولات سريرية |
| 101 | ASN | `https://www.asn-online.org` | 820 | American Society of Nephrology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 102 | ERA | `https://www.era-online.org` | 828 | European Renal Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 103 | AGA | `https://gastro.org` | 836 | American Gastroenterological Association | إرشادات وبروتوكولات سريرية |
| 104 | ACG | `https://gi.org` | 844 | American College of Gastroenterology | إرشادات وبروتوكولات سريرية |
| 105 | UEG | `https://ueg.eu` | 852 | United European Gastroenterology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 106 | WGO | `https://www.worldgastroenterology.org/` | 860 | World Gastroenterology Organisation | إرشادات وبروتوكولات سريرية |
| 107 | BSG | `https://www.bsg.org.uk/` | 868 | British Society of Gastroenterology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 108 | AASLD | `https://www.aasld.org` | 876 | American Association for Study of Liver | إرشادات وبروتوكولات سريرية |
| 109 | EASL | `https://easl.eu` | 884 | European Association for Study of the Liver | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 110 | ECCO | `https://www.ecco-ibd.eu/` | 892 | European Crohn's and Colitis Organisation | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 111 | ADA | `https://diabetes.org` | 900 | American Diabetes Association | إرشادات وبروتوكولات سريرية |
| 112 | Endocrine Society | `https://www.endocrine.org` | 908 | Global Endocrine Clinical Guidelines | إرشادات وبروتوكولات سريرية |
| 113 | EASD | `https://www.easd.org` | 916 | European Association for Study of Diabetes | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 114 | IDSA | `https://www.idsociety.org` | 924 | Infectious Diseases Society of America | إرشادات وبروتوكولات سريرية |
| 115 | ESCMID | `https://www.escmid.org` | 932 | Clinical Microbiology & Infectious Diseases | إرشادات وبروتوكولات سريرية |
| 116 | EACS | `https://www.eacsociety.org/` | 940 | European AIDS Clinical Society | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 117 | BHIVA | `https://bhiva.org/` | 948 | British HIV Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 118 | DHHS ClinicalInfo | `https://clinicalinfo.hiv.gov/` | 956 | Federal HIV/AIDS Guidelines | إرشادات وبروتوكولات سريرية |
| 119 | ASH | `https://www.hematology.org` | 964 | American Society of Hematology | إرشادات وبروتوكولات سريرية |
| 120 | EHA | `https://ehaweb.org` | 972 | European Hematology Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 121 | AABB | `https://www.aabb.org` | 980 | Blood Banking & Cellular Therapies | إرشادات وبروتوكولات سريرية |
| 122 | ISBT | `https://www.isbtweb.org` | 988 | International Society of Blood Transfusion | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 123 | AAAAI | `https://www.aaaai.org` | 996 | Allergy, Asthma & Immunology | إرشادات وبروتوكولات سريرية |
| 124 | EAACI | `https://eaaci.org` | 1004 | Allergy & Clinical Immunology (Europe) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 125 | ACR (Rheum) | `https://www.rheumatology.org` | 1012 | American College of Rheumatology | إرشادات وبروتوكولات سريرية |
| 126 | EULAR | `https://www.eular.org` | 1020 | European Alliance of Associations for Rheumatology | إرشادات وبروتوكولات سريرية |
| 127 | ASAS | `https://www.asas-group.org/` | 1028 | Assessment of SpondyloArthritis | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 128 | ASCO | `https://www.asco.org` | 1036 | American Society of Clinical Oncology | إرشادات وبروتوكولات سريرية |
| 129 | ESMO | `https://esmo.org` | 1044 | European Society for Medical Oncology | إرشادات وبروتوكولات سريرية |
| 130 | NCCN | `https://www.nccn.org` | 1052 | National Comprehensive Cancer Network | إرشادات وبروتوكولات سريرية |
| 131 | ASTRO | `https://www.astro.org/` | 1060 | American Society for Radiation Oncology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 132 | IASLC | `https://iaslc.org/` | 1068 | International Association for Study of Lung Cancer | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 133 | EORTC | `https://eortc.org` | 1076 | Research and Treatment of Cancer (Europe) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 134 | SIOP | `https://siop-online.org/` | 1084 | International Society of Paediatric Oncology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 135 | SIOG | `https://siog.org/` | 1092 | International Society of Geriatric Oncology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 136 | AAP | `https://www.aap.org` | 1100 | American Academy of Pediatrics | إرشادات وبروتوكولات سريرية |
| 137 | CPS | `https://cps.ca/` | 1108 | Canadian Paediatric Society | إرشادات وبروتوكولات سريرية |
| 138 | ESPGHAN | `https://www.espghan.org` | 1116 | Paediatric Gastroenterology & Nutrition | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 139 | ESPID | `https://espid.org/` | 1124 | European Society for Paediatric Infectious Diseases | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 140 | IPNA | `https://theipna.org/` | 1132 | International Pediatric Nephrology Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 141 | ACOG | `https://www.acog.org` | 1140 | American College of Obstetricians & Gynecologists | إرشادات وبروتوكولات سريرية |
| 142 | RCOG | `https://www.rcog.org.uk` | 1148 | Royal College of Obstetricians & Gynaecologists | إرشادات وبروتوكولات سريرية |
| 143 | FIGO | `https://figo.org` | 1156 | International Federation of Gynecology & Obstetrics | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 144 | SMFM | `https://www.smfm.org/` | 1164 | Society for Maternal-Fetal Medicine | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 145 | ASRM | `https://asrm.org/` | 1172 | American Society for Reproductive Medicine | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 146 | SOGC | `https://sogc.org/` | 1180 | Society of Obstetricians & Gynaecologists of Canada | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 147 | RANZCOG | `https://ranzcog.edu.au/` | 1188 | Obstetrics & Gynaecology (Aus/NZ) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 148 | AAN | `https://www.aan.com` | 1196 | American Academy of Neurology | إرشادات وبروتوكولات سريرية |
| 149 | EAN | `https://www.ean.org` | 1204 | European Academy of Neurology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 150 | APA (Psychiatry) | `https://www.psychiatry.org` | 1212 | American Psychiatric Association | إرشادات وبروتوكولات سريرية |
| 151 | WPA | `https://www.wpanet.org/` | 1220 | World Psychiatric Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 152 | RCPsych | `https://www.rcpsych.ac.uk/` | 1228 | Royal College of Psychiatrists (UK) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 153 | AAD | `https://www.aad.org` | 1236 | American Academy of Dermatology | إرشادات وبروتوكولات سريرية |
| 154 | EADV | `https://eadv.org/` | 1244 | European Academy of Dermatology & Venereology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 155 | AAO | `https://www.aao.org` | 1252 | American Academy of Ophthalmology | إرشادات وبروتوكولات سريرية |
| 156 | AAO-HNSF | `https://www.entnet.org` | 1260 | American Academy of Otolaryngology | إرشادات وبروتوكولات سريرية |
| 157 | AUA | `https://www.auanet.org` | 1268 | American Urological Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 158 | EAU | `https://uroweb.org` | 1276 | European Association of Urology | إرشادات وبروتوكولات سريرية |
| 159 | ACR (Radiology) | `https://www.acr.org` | 1284 | American College of Radiology | إرشادات وبروتوكولات سريرية |
| 160 | RSNA | `https://www.rsna.org` | 1292 | Radiological Society of North America | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 161 | ESR | `https://www.myesr.org` | 1300 | European Society of Radiology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 162 | CIRSE | `https://www.cirse.org/` | 1308 | Cardiovascular & Interventional Radiology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 163 | SNMMI | `https://www.snmmi.org/` | 1316 | Society of Nuclear Medicine & Molecular Imaging | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 164 | EANM | `https://eanm.org/` | 1324 | European Association of Nuclear Medicine | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 165 | AAPM | `https://aapm.org/` | 1332 | American Association of Physicists in Medicine | إرشادات وبروتوكولات سريرية |
| 166 | CAP | `https://www.cap.org` | 1340 | College of American Pathologists | إرشادات وبروتوكولات سريرية |
| 167 | ADLM (AACC) | `https://www.myadlm.org` | 1348 | Association for Diagnostics & Lab Medicine | إرشادات وبروتوكولات سريرية |
| 168 | IFCC | `https://ifcc.org/` | 1356 | Clinical Chemistry & Laboratory Medicine | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 169 | EFLM | `https://eflm.eu/` | 1364 | European Federation of Clinical Chemistry | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 170 | CLSI | `https://clsi.org/` | 1372 | Clinical and Laboratory Standards Institute | إرشادات وبروتوكولات سريرية |
| 171 | ACMG | `https://www.acmg.net` | 1380 | American College of Medical Genetics | إرشادات وبروتوكولات سريرية |
| 172 | ESHG | `https://eshg.org/` | 1388 | European Society of Human Genetics | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 173 | ClinGen | `https://clinicalgenome.org/` | 1396 | Clinical Genome Resource | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 174 | ASHP | `https://www.ashp.org` | 1404 | American Society of Health-System Pharmacists | إرشادات وبروتوكولات سريرية |
| 175 | ACCP | `https://www.accp.com` | 1412 | American College of Clinical Pharmacy | إرشادات وبروتوكولات سريرية |
| 176 | CPIC | `https://cpicpgx.org/guidelines/` | 1420 | Clinical Pharmacogenetics Implementation Consortium | معلومات دوائية وسلامة دواء |
| 177 | ANA | `https://www.nursingworld.org` | 1428 | American Nurses Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 178 | ICN | `https://icn.ch` | 1436 | International Council of Nurses | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 179 | AACN | `https://www.aacn.org` | 1444 | American Association of Critical-Care Nurses | إرشادات وبروتوكولات سريرية |
| 180 | WFCCN | `https://wfccn.org` | 1452 | World Federation of Critical Care Nurses | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 181 | EfCCNa | `https://efccna.org` | 1460 | European federation of Critical Care Nursing | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 182 | RNAO | `https://rnao.ca` | 1468 | Registered Nurses' Association of Ontario (BPG) | إرشادات وبروتوكولات سريرية |
| 183 | RCN | `https://www.rcn.org.uk/` | 1476 | Royal College of Nursing (UK) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 184 | ENA | `https://ena.org/` | 1484 | Emergency Nurses Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 185 | ONS | `https://ons.org/` | 1492 | Oncology Nursing Society | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 186 | NAPNAP | `https://napnap.org/` | 1500 | National Association of Pediatric Nurse Practitioners | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 187 | NANN | `https://nann.org/` | 1508 | National Association of Neonatal Nurses | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 188 | Sigma Nursing | `https://sigmanursing.org/` | 1516 | Sigma Theta Tau International Honor Society | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 189 | NCSBN | `https://ncsbn.org/` | 1524 | National Council of State Boards of Nursing | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 190 | WOCN | `https://wocn.org/` | 1532 | Wound, Ostomy, and Continence Nursing | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 191 | EWMA | `https://ewma.org/` | 1540 | European Wound Management Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 192 | JBI | `https://jbi.global` | 1548 | Joanna Briggs Institute (Evidence-Based Practice) | بحث ببليوغرافي وأدلة |
| 193 | APTA | `https://www.apta.org` | 1556 | American Physical Therapy Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 194 | World Physiotherapy | `https://world.physio` | 1564 | Global Physical Therapy Body | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 195 | ISPRM | `https://isprm.org/` | 1572 | Physical and Rehabilitation Medicine | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 196 | ACRM | `https://acrm.org/` | 1580 | American Congress of Rehabilitation Medicine | إرشادات وبروتوكولات سريرية |
| 197 | ASPEN | `https://www.nutritioncare.org` | 1588 | American Society for Parenteral & Enteral Nutrition | إرشادات وبروتوكولات سريرية |
| 198 | ESPEN | `https://espen.org` | 1596 | European Society for Clinical Nutrition & Metabolism | إرشادات وبروتوكولات سريرية |
| 199 | AAFP | `https://www.aafp.org` | 1604 | American Academy of Family Physicians | إرشادات وبروتوكولات سريرية |
| 200 | RACGP | `https://racgp.org.au/` | 1612 | Royal Australian College of General Practitioners | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 201 | WONCA | `https://globalfamilydoctor.com/` | 1620 | World Organization of Family Doctors | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 202 | WONCA Europe | `https://woncaeurope.org/` | 1628 | European Family Doctors | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 203 | AGS | `https://www.americangeriatrics.org` | 1636 | American Geriatrics Society | إرشادات وبروتوكولات سريرية |
| 204 | BGS | `https://bgs.org.uk/` | 1644 | British Geriatrics Society | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 205 | IAGG | `https://iagg.info/` | 1652 | International Association of Gerontology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 206 | EAPC | `https://eapcnet.eu/` | 1660 | European Association for Palliative Care | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 207 | IAHPC | `https://hospicecare.com/` | 1668 | International Association for Hospice & Palliative | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 208 | AAHPM | `https://aahpm.org/` | 1676 | American Academy of Hospice and Palliative Medicine | إرشادات وبروتوكولات سريرية |
| 209 | IASP | `https://iasp-pain.org/` | 1684 | International Association for the Study of Pain | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 210 | ADA (Dental) | `https://www.ada.org` | 1692 | American Dental Association | إرشادات وبروتوكولات سريرية |
| 211 | FDI | `https://www.fdiworlddental.org` | 1700 | World Dental Federation | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 212 | AAOMS | `https://aaoms.org/` | 1708 | Oral and Maxillofacial Surgeons | إرشادات وبروتوكولات سريرية |
| 213 | AAPD | `https://aapd.org/` | 1716 | American Academy of Pediatric Dentistry | إرشادات وبروتوكولات سريرية |
| 214 | EFP | `https://efp.org/` | 1724 | European Federation of Periodontology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 215 | APHA | `https://apha.org/` | 1732 | American Public Health Association | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 216 | WFPHA | `https://wfpha.org/` | 1740 | World Federation of Public Health Associations | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 217 | IUHPE | `https://iuhpe.org/` | 1748 | Health Promotion and Education | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 218 | ACSM | `https://acsm.org/` | 1756 | American College of Sports Medicine | إرشادات وبروتوكولات سريرية |
| 219 | ICOH | `https://icohweb.org/` | 1764 | International Commission on Occupational Health | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 220 | SHEA | `https://shea-online.org` | 1772 | Society for Healthcare Epidemiology of America | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 221 | APIC | `https://apic.org` | 1780 | Infection Control and Epidemiology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 222 | ISMP | `https://www.ismp.org` | 1788 | Institute for Safe Medication Practices | معلومات دوائية وسلامة دواء |
| 223 | APSF | `https://apsf.org/` | 1796 | Anesthesia Patient Safety Foundation | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 224 | Joint Commission | `https://www.jointcommission.org` | 1804 | International Healthcare Accreditation | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 225 | IHI | `https://www.ihi.org` | 1812 | Institute for Healthcare Improvement | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 226 | ICNARC | `https://icnarc.org/` | 1820 | Intensive Care National Audit & Research Centre | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 227 | NEJM | `https://www.nejm.org` | 1828 | New England Journal of Medicine | دورية محكّمة — مصدر أدلة |
| 228 | The Lancet | `https://www.thelancet.com` | 1836 | General Medicine & Global Health | دورية محكّمة — مصدر أدلة |
| 229 | JAMA | `https://jamanetwork.com` | 1844 | Journal of the American Medical Association | دورية محكّمة — مصدر أدلة |
| 230 | The BMJ | `https://www.bmj.com` | 1852 | British Medical Journal | دورية محكّمة — مصدر أدلة |
| 231 | Annals of Internal Medicine | `https://acpjournals.org/journal/aim` | 1860 | American College of Physicians | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 232 | PLOS Medicine | `https://journals.plos.org/plosmedicine` | 1868 | Open Access General Medical Journal | دورية محكّمة — مصدر أدلة |
| 233 | Critical Care (BMC) | `https://ccforum.biomedcentral.com` | 1876 | Critical Care Research (Open Access) | دورية محكّمة — مصدر أدلة |
| 234 | Intensive Care Medicine | `https://link.springer.com/journal/134` | 1884 | European Society of Intensive Care | دورية محكّمة — مصدر أدلة |
| 235 | Critical Care Medicine | `https://journals.lww.com/ccmjournal` | 1892 | Society of Critical Care Medicine (USA) | دورية محكّمة — مصدر أدلة |
| 236 | Annals of Intensive Care | `https://annalsofintensivecare.springeropen.com` | 1900 | Open Access Intensive Care Journal | دورية محكّمة — مصدر أدلة |
| 237 | AJRCCM | `https://atsjournals.org/journal/ajrccm` | 1908 | Respiratory & Critical Care Medicine (ATS) | دورية محكّمة — مصدر أدلة |
| 238 | ERJ | `https://publications.ersnet.org/content/erj` | 1916 | European Respiratory Journal (ERS) | إرشادات وبروتوكولات سريرية |
| 239 | CHEST Journal | `https://journal.chestnet.org` | 1924 | Cardiopulmonary & Critical Care Medicine | دورية محكّمة — مصدر أدلة |
| 240 | Respiratory Care | `https://rc.rcjournal.com` | 1932 | American Association for Respiratory Care | دورية محكّمة — مصدر أدلة |
| 241 | The Lancet Respiratory | `https://thelancet.com/lanres` | 1940 | Pulmonary & Critical Care Medicine | دورية محكّمة — مصدر أدلة |
| 242 | Thorax | `https://thorax.bmj.com/` | 1948 | Respiratory Medicine (BMJ / BTS) | دورية محكّمة — مصدر أدلة |
| 243 | AJCC | `https://aacnjournals.org/ajcc` | 1956 | American Journal of Critical Care (AACN) | دورية محكّمة — مصدر أدلة |
| 244 | Cochrane Database (CDSR) | `https://cochranelibrary.com/cdsr/reviews` | 1964 | Systematic Reviews & Meta-Analyses | بحث ببليوغرافي وأدلة |
| 245 | Eurosurveillance | `https://eurosurveillance.org` | 1972 | Infectious Disease Epidemiology (ECDC) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 246 | MMWR | `https://cdc.gov/mmwr` | 1980 | Morbidity & Mortality Weekly Report (CDC) | إرشادات وبروتوكولات سريرية |
| 247 | JACC | `https://jacc.org/` | 1988 | Journal of the American College of Cardiology | إرشادات وبروتوكولات سريرية |
| 248 | Circulation | `https://ahajournals.org/journal/circ` | 1996 | American Heart Association Research | إرشادات وبروتوكولات سريرية |
| 249 | European Heart Journal | `https://academic.oup.com/eurheartj` | 2004 | European Society of Cardiology | دورية محكّمة — مصدر أدلة |
| 250 | Heart Rhythm | `https://heartrhythmjournal.com/` | 2012 | Cardiac Electrophysiology Journal | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 251 | Annals of Emergency Med | `https://annemergmed.com/` | 2020 | American College of Emergency Physicians | دورية محكّمة — مصدر أدلة |
| 252 | Anesthesiology | `https://journals.lww.com/anesthesiology` | 2028 | American Society of Anesthesiologists | دورية محكّمة — مصدر أدلة |
| 253 | BJA | `https://bjanaesthesia.org/` | 2036 | British Journal of Anaesthesia | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 254 | Annals of Surgery | `https://journals.lww.com/annalsofsurgery` | 2044 | Surgical Science and Practice | دورية محكّمة — مصدر أدلة |
| 255 | BJS | `https://academic.oup.com/bjs` | 2052 | British Journal of Surgery | دورية محكّمة — مصدر أدلة |
| 256 | JAMA Surgery | `https://jamanetwork.com/journals/jamasurgery` | 2060 | Surgical Interventions & Research | دورية محكّمة — مصدر أدلة |
| 257 | Brain | `https://academic.oup.com/brain` | 2068 | Clinical and Experimental Neurology | دورية محكّمة — مصدر أدلة |
| 258 | Neurology | `https://neurology.org/` | 2076 | American Academy of Neurology | دورية محكّمة — مصدر أدلة |
| 259 | The Lancet Neurology | `https://thelancet.com/laneur` | 2084 | Advanced Clinical Neurology | دورية محكّمة — مصدر أدلة |
| 260 | JBJS | `https://journals.lww.com/jbjsjournal` | 2092 | Journal of Bone and Joint Surgery | دورية محكّمة — مصدر أدلة |
| 261 | CORR | `https://journals.lww.com/clinorthop` | 2100 | Clinical Orthopaedics and Related Research | دورية محكّمة — مصدر أدلة |
| 262 | Pediatrics | `https://publications.aap.org/pediatrics` | 2108 | American Academy of Pediatrics Journal | دورية محكّمة — مصدر أدلة |
| 263 | JAMA Pediatrics | `https://jamanetwork.com/journals/jamapediatrics` | 2116 | Child and Adolescent Health | دورية محكّمة — مصدر أدلة |
| 264 | The Lancet Child Health | `https://thelancet.com/lanchi` | 2124 | Paediatric Medicine & Development | دورية محكّمة — مصدر أدلة |
| 265 | AJOG | `https://ajog.org/` | 2132 | American Journal of Obstetrics & Gynecology | دورية محكّمة — مصدر أدلة |
| 266 | Kidney International | `https://kidney-international.org/` | 2140 | International Society of Nephrology | دورية محكّمة — مصدر أدلة |
| 267 | JASN | `https://journals.lww.com/jasn` | 2148 | Journal of the American Society of Nephrology | دورية محكّمة — مصدر أدلة |
| 268 | Gastroenterology | `https://gastrojournal.org/` | 2156 | American Gastroenterological Association | دورية محكّمة — مصدر أدلة |
| 269 | Gut | `https://gut.bmj.com/` | 2164 | Gastroenterology and Hepatology (BMJ) | دورية محكّمة — مصدر أدلة |
| 270 | Hepatology | `https://journals.lww.com/hep` | 2172 | American Association for Study of Liver | دورية محكّمة — مصدر أدلة |
| 271 | Journal of Hepatology | `https://journal-of-hepatology.eu/` | 2180 | European Association for Study of Liver | دورية محكّمة — مصدر أدلة |
| 272 | Diabetes Care | `https://diabetesjournals.org/care` | 2188 | American Diabetes Association Journal | إرشادات وبروتوكولات سريرية |
| 273 | JCEM | `https://academic.oup.com/jcem` | 2196 | Clinical Endocrinology & Metabolism | دورية محكّمة — مصدر أدلة |
| 274 | Clinical Infectious Diseases | `https://academic.oup.com/cid` | 2204 | Clinical Infectious Diseases (IDSA) | دورية محكّمة — مصدر أدلة |
| 275 | The Lancet Infectious | `https://thelancet.com/laninf` | 2212 | Infectious Diseases Research | دورية محكّمة — مصدر أدلة |
| 276 | Blood | `https://ashpublications.org/blood` | 2220 | Journal of the American Society of Hematology | دورية محكّمة — مصدر أدلة |
| 277 | Journal of Clinical Oncology | `https://ascopubs.org/journal/jco` | 2228 | Journal of Clinical Oncology (ASCO) | دورية محكّمة — مصدر أدلة |
| 278 | Annals of Oncology | `https://annalsofoncology.org/` | 2236 | European Society for Medical Oncology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 279 | The Lancet Oncology | `https://thelancet.com/lanonc` | 2244 | Clinical Oncology Interventions | دورية محكّمة — مصدر أدلة |
| 280 | ARD | `https://ard.bmj.com/` | 2252 | Annals of the Rheumatic Diseases (EULAR) | دورية محكّمة — مصدر أدلة |
| 281 | BJD | `https://academic.oup.com/bjd` | 2260 | British Journal of Dermatology | دورية محكّمة — مصدر أدلة |
| 282 | AJP | `https://ajp.psychiatryonline.org/` | 2268 | American Journal of Psychiatry | إرشادات وبروتوكولات سريرية |
| 283 | Ophthalmology | `https://aaojournal.org/` | 2276 | American Academy of Ophthalmology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 284 | The Laryngoscope | `https://onlinelibrary.wiley.com/journal/15314995` | 2284 | Otolaryngology & Head/Neck | دورية محكّمة — مصدر أدلة |
| 285 | European Urology | `https://europeanurology.com/` | 2292 | Urology Surgery & Oncology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 286 | Radiology | `https://pubs.rsna.org/journal/radiology` | 2300 | Radiological Society of North America | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 287 | AJR | `https://ajronline.org/` | 2308 | American Journal of Roentgenology | دورية محكّمة — مصدر أدلة |
| 288 | Modern Pathology | `https://modernpathology.org/` | 2316 | Molecular Diagnostics & Pathology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 289 | AJCP | `https://academic.oup.com/ajcp` | 2324 | American Journal of Clinical Pathology | دورية محكّمة — مصدر أدلة |
| 290 | Clinical Chemistry | `https://academic.oup.com/clinchem` | 2332 | Diagnostics and Laboratory Medicine | دورية محكّمة — مصدر أدلة |
| 291 | IJNS | `https://sciencedirect.com/journal/international-journal-of-nursing-studies` | 2340 | International Journal of Nursing Studies | دورية محكّمة — مصدر أدلة |
| 292 | Nursing Outlook | `https://nursingoutlook.org/` | 2348 | Nursing Leadership & Health Policy | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 293 | Annals of Family Med | `https://annfammed.org/` | 2356 | Primary Care Clinical Research | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 294 | BJGP | `https://bjgp.org/` | 2364 | British Journal of General Practice | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 295 | AJPH | `https://ajph.aphapublications.org/` | 2372 | American Journal of Public Health | دورية محكّمة — مصدر أدلة |
| 296 | The Lancet Public Health | `https://thelancet.com/lanpub` | 2380 | Public Health Interventions | دورية محكّمة — مصدر أدلة |
| 297 | JAGS | `https://agsjournals.onlinelibrary.wiley.com/journal/15325415` | 2388 | Journal of the American Geriatrics Society | دورية محكّمة — مصدر أدلة |
| 298 | Age and Ageing | `https://academic.oup.com/ageing` | 2396 | British Geriatrics Society Journal | دورية محكّمة — مصدر أدلة |
| 299 | Palliative Medicine | `https://journals.sagepub.com/home/pmj` | 2404 | Palliative Care Research | دورية محكّمة — مصدر أدلة |
| 300 | JPSM | `https://jpsmjournal.com/` | 2412 | Journal of Pain and Symptom Management | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 301 | JDR | `https://journals.sagepub.com/home/jdr` | 2420 | Journal of Dental Research | دورية محكّمة — مصدر أدلة |
| 302 | JADA | `https://jada.ada.org/` | 2428 | Journal of the American Dental Association | إرشادات وبروتوكولات سريرية |
| 303 | Genetics in Medicine | `https://gimjournal.org/` | 2436 | Official Journal of the ACMG | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 304 | AJHG | `https://cell.com/ajhg/home` | 2444 | American Journal of Human Genetics | دورية محكّمة — مصدر أدلة |
| 305 | JACI | `https://jacionline.org/` | 2452 | Allergy and Clinical Immunology | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 306 | Allergy | `https://onlinelibrary.wiley.com/journal/13989995` | 2460 | European Academy of Allergy & Immunology | دورية محكّمة — مصدر أدلة |
| 307 | Transfusion | `https://onlinelibrary.wiley.com/journal/15372995` | 2468 | American Association of Blood Banks | دورية محكّمة — مصدر أدلة |
| 308 | Vox Sanguinis | `https://onlinelibrary.wiley.com/journal/14230410` | 2476 | International Blood Transfusion Journal | دورية محكّمة — مصدر أدلة |
| 309 | BJSM | `https://bjsm.bmj.com/` | 2484 | British Journal of Sports Medicine | دورية محكّمة — مصدر أدلة |
| 310 | Clinical Nutrition | `https://clinicalnutritionjournal.com/` | 2492 | European Society for Clinical Nutrition | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 311 | PubMed | `https://pubmed.ncbi.nlm.nih.gov` | 2500 | Biomedical Literature Search Engine | بحث ببليوغرافي وأدلة |
| 312 | PubMed Central (PMC) | `https://pmc.ncbi.nlm.nih.gov` | 2508 | Free Full-Text Biomedical Archive | بحث ببليوغرافي وأدلة |
| 313 | Europe PMC | `https://europepmc.org` | 2516 | European Open Access Research | بحث ببليوغرافي وأدلة |
| 314 | Cochrane Library | `https://cochranelibrary.com` | 2524 | Systematic Reviews Database | بحث ببليوغرافي وأدلة |
| 315 | ClinicalTrials.gov | `https://clinicaltrials.gov` | 2532 | Global Clinical Trials Database | بحث ببليوغرافي وأدلة |
| 316 | WHO ICTRP | `https://who.int/ictrp` | 2540 | International Clinical Trials Registry | إرشادات وبروتوكولات سريرية |
| 317 | EU CTIS | `https://euclinicaltrials.eu/` | 2548 | European Clinical Trials Information System | بحث ببليوغرافي وأدلة |
| 318 | ISRCTN | `https://isrctn.com/` | 2556 | International Standard Randomised Trials | بحث ببليوغرافي وأدلة |
| 319 | ANZCTR | `https://anzctr.org.au/` | 2564 | Australian New Zealand Clinical Trials | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 320 | CTRI | `https://ctri.nic.in/` | 2572 | Clinical Trials Registry - India | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 321 | DRKS | `https://drks.de/` | 2580 | German Clinical Trials Register | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 322 | DOAJ | `https://doaj.org` | 2588 | Directory of Open Access Journals | بحث ببليوغرافي وأدلة |
| 323 | Crossref | `https://crossref.org` | 2596 | Digital Object Identifier (DOI) Infrastructure | بحث ببليوغرافي وأدلة |
| 324 | OpenAlex | `https://openalex.org` | 2604 | Open Bibliographic Knowledge Graph | بحث ببليوغرافي وأدلة |
| 325 | Semantic Scholar | `https://semanticscholar.org` | 2612 | AI-Powered Scientific Research | بحث ببليوغرافي وأدلة |
| 326 | Embase | `https://embase.com` | 2620 | Biomedical and Pharmacological Database | بحث ببليوغرافي وأدلة |
| 327 | Scopus | `https://scopus.com` | 2628 | Abstract and Citation Database | بحث ببليوغرافي وأدلة |
| 328 | Web of Science | `https://webofscience.com` | 2636 | Multidisciplinary Citation Index | بحث ببليوغرافي وأدلة |
| 329 | CINAHL | `https://ebsco.com/cinahl` | 2644 | Nursing & Allied Health Literature | بحث ببليوغرافي وأدلة |
| 330 | PsycINFO | `https://apa.org/psycinfo` | 2652 | Psychological Sciences Database | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 331 | PEDro | `https://pedro.org.au/` | 2660 | Physiotherapy Evidence Database | بحث ببليوغرافي وأدلة |
| 332 | LILACS | `https://lilacs.bvsalud.org/en/` | 2668 | Latin American Health Literature | بحث ببليوغرافي وأدلة |
| 333 | Global Index Medicus | `https://globalindexmedicus.net/` | 2676 | Developing Countries Research (WHO) | بحث ببليوغرافي وأدلة |
| 334 | Epistemonikos | `https://epistemonikos.org` | 2684 | Comprehensive Health Evidence Database | بحث ببليوغرافي وأدلة |
| 335 | TRIP Database | `https://tripdatabase.com` | 2692 | Turning Research Into Practice | بحث ببليوغرافي وأدلة |
| 336 | PROSPERO | `https://crd.york.ac.uk/prospero` | 2700 | Register of Systematic Reviews | بحث ببليوغرافي وأدلة |
| 337 | medRxiv | `https://medrxiv.org/` | 2708 | Preprint Server for Health Sciences | بحث ببليوغرافي وأدلة |
| 338 | OSF | `https://osf.io/` | 2716 | Open Science Framework Repository | بحث ببليوغرافي وأدلة |
| 339 | Zenodo | `https://zenodo.org/` | 2724 | Open Access Research Repository (CERN) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 340 | CORE | `https://core.ac.uk/` | 2732 | Open Access Research Papers Aggregator | بحث ببليوغرافي وأدلة |
| 341 | OpenAIRE | `https://explore.openaire.eu/` | 2740 | Open Science Infrastructure (Europe) | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 342 | Unpaywall | `https://unpaywall.org/` | 2748 | Open Access Academic Search Database | بحث ببليوغرافي وأدلة |
| 343 | Surviving Sepsis Campaign | `https://sccm.org/survivingsepsiscampaign` | 2756 | Sepsis Clinical Guidelines Portal | إرشادات وبروتوكولات سريرية |
| 344 | ACC Guidelines Portal | `https://acc.org/guidelines` | 2764 | Cardiology Practice Guidelines | إرشادات وبروتوكولات سريرية |
| 345 | ESC Guidelines | `https://escardio.org/Guidelines` | 2772 | European Society of Cardiology Guidelines | إرشادات وبروتوكولات سريرية |
| 346 | AHA Statements | `https://professional.heart.org/guidelines` | 2780 | Heart & Stroke Practice Standards | إرشادات وبروتوكولات سريرية |
| 347 | IDSA Guidelines | `https://idsociety.org/practice-guideline` | 2788 | Infectious Diseases Treatment Guidelines | إرشادات وبروتوكولات سريرية |
| 348 | ASH Guidelines | `https://hematology.org/guidelines` | 2796 | Hematology Clinical Practice Guidelines | إرشادات وبروتوكولات سريرية |
| 349 | ASCO Guidelines | `https://asco.org/guidelines` | 2804 | Clinical Oncology Guidelines | إرشادات وبروتوكولات سريرية |
| 350 | NCCN Guidelines | `https://nccn.org/guidelines` | 2812 | Cancer Detection & Treatment Pathways | إرشادات وبروتوكولات سريرية |
| 351 | EAU Guidelines | `https://uroweb.org/guidelines` | 2820 | European Urology Practice Guidelines | إرشادات وبروتوكولات سريرية |
| 352 | KDIGO | `https://kdigo.org/guidelines/` | 2828 | Kidney Disease Global Guidelines | إرشادات وبروتوكولات سريرية |
| 353 | ACR Guidelines (Rheum) | `https://rheumatology.org/guidelines` | 2836 | Rheumatology Clinical Practice | إرشادات وبروتوكولات سريرية |
| 354 | AASM Guidelines | `https://aasm.org/practice-guidelines` | 2844 | Sleep Medicine Clinical Standards | إرشادات وبروتوكولات سريرية |
| 355 | BTS Guidelines | `https://brit-thoracic.org.uk/guidelines` | 2852 | British Thoracic Clinical Guidelines | إرشادات وبروتوكولات سريرية |
| 356 | RNAO BPG | `https://rnao.ca/bpg` | 2860 | Nursing Best Practice Guidelines | إرشادات وبروتوكولات سريرية |
| 357 | G-I-N | `https://g-i-n.net` | 2868 | Guidelines International Network | إرشادات وبروتوكولات سريرية |
| 358 | ECRI Guidelines Trust | `https://guidelines.ecri.org/` | 2876 | Clinical Practice Assessment Repository | إرشادات وبروتوكولات سريرية |
| 359 | MAGICapp | `https://app.magicapp.org/` | 2884 | Living Clinical Guidelines Platform | بحث ببليوغرافي وأدلة |
| 360 | GRADE Working Group | `https://gradeworkinggroup.org/` | 2892 | Grading of Evidence Recommendations | بحث ببليوغرافي وأدلة |
| 361 | AGREE Trust | `https://agreetrust.org` | 2900 | Guideline Methodological Quality Tool | بحث ببليوغرافي وأدلة |
| 362 | EQUATOR Network | `https://equator-network.org/` | 2908 | Enhancing the Quality of Research | بحث ببليوغرافي وأدلة |
| 363 | RIGHT Statement | `https://right-statement.org/` | 2916 | Practice Guidelines Checklist | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 364 | NCBI E-utilities API | `https://eutils.ncbi.nlm.nih.gov` | 2924 | Automated PubMed Literature Search | بحث ببليوغرافي وأدلة |
| 365 | Europe PMC REST API | `https://europepmc.org/RestfulWebService` | 2932 | Full Text & Citations Automated API | بحث ببليوغرافي وأدلة |
| 366 | ClinicalTrials.gov API | `https://clinicaltrials.gov/api/v2/` | 2940 | Clinical Trials Data REST API | بحث ببليوغرافي وأدلة |
| 367 | Crossref REST API | `https://api.crossref.org` | 2948 | DOI and Citation Metadata API | بحث ببليوغرافي وأدلة |
| 368 | OpenAlex API | `https://docs.openalex.org/` | 2956 | Open Scientific Graph REST API | بحث ببليوغرافي وأدلة |
| 369 | DOAJ API | `https://doaj.org/api/v2/docs` | 2964 | Open Access Verification API | بحث ببليوغرافي وأدلة |
| 370 | Semantic Scholar API | `https://api.semanticscholar.org` | 2972 | AI Scientific Literature API | بحث ببليوغرافي وأدلة |
| 371 | FDA RSS Feeds | `https://fda.gov/rss-feeds` | 2980 | Live Drug & Device Safety Alerts | معلومات دوائية وسلامة دواء |
| 372 | NLM Catalog | `https://ncbi.nlm.nih.gov/nlmcatalog` | 2988 | MEDLINE Journal Integrity Check | بحث ببليوغرافي وأدلة |
| 373 | COPE | `https://publicationethics.org` | 2996 | Committee on Publication Ethics | بحث ببليوغرافي وأدلة |
| 374 | Retraction Watch DB | `https://retractiondatabase.org` | 3004 | Retracted & Fraudulent Studies Tracking | هيئة/جمعية سريرية (كتالوج مرجعي) |
| 375 | Think. Check. Submit. | `https://thinkchecksubmit.org` | 3012 | Predatory Journal Prevention Initiative | هيئة/جمعية سريرية (كتالوج مرجعي) |

### ٣.٣ `bedside_nursing_scales_index.json` — 59 مقياساً سريرياً/تمريضياً

مرجع خارجي فقط: الحساب الفعلي تنفّذه `BedsideNursingCalculators.kt` (Braden، Morse، Downton، Parkland، Aldrete، MEWS، SBAR، GCS).

| # | المقياس (عنوان عربي) | الرابط | السطر | الغرض |
|---|---|---|---|---|
| 1 | مقياس ألدريت وكروليك | `https://www.calculadorasdeenfermagem.com.br/ar/aldrete.html` | 45 | حاسبة/مقياس سريري (مرجع خارجي) |
| 2 | مقياس APACHE II | `https://www.calculadorasdeenfermagem.com.br/ar/apache.html` | 50 | حاسبة/مقياس سريري (مرجع خارجي) |
| 3 | مؤشر أبغار | `https://www.calculadorasdeenfermagem.com.br/ar/apgar.html` | 55 | حاسبة/مقياس سريري (مرجع خارجي) |
| 4 | تصنيف الحالة البدنية (ASA) | `https://www.calculadorasdeenfermagem.com.br/ar/asa.html` | 60 | حاسبة/مقياس سريري (مرجع خارجي) |
| 5 | مقياس بالارد | `https://www.calculadorasdeenfermagem.com.br/ar/ballard.html` | 65 | حاسبة/مقياس سريري (مرجع خارجي) |
| 6 | مقياس بارثل | `https://www.calculadorasdeenfermagem.com.br/ar/barthel.html` | 70 | حاسبة/مقياس سريري (مرجع خارجي) |
| 7 | مقياس توازن بيرغ (BBS) | `https://www.calculadorasdeenfermagem.com.br/ar/berg.html` | 75 | حاسبة/مقياس سريري (مرجع خارجي) |
| 8 | مقياس بيشوب | `https://www.calculadorasdeenfermagem.com.br/ar/bishop.html` | 80 | حاسبة/مقياس سريري (مرجع خارجي) |
| 9 | مقياس BPS (مقياس الألم السلوكي) | `https://www.calculadorasdeenfermagem.com.br/ar/bps.html` | 85 | حاسبة/مقياس سريري (مرجع خارجي) |
| 10 | braden | `https://www.calculadorasdeenfermagem.com.br/ar/braden.html` | 90 | حاسبة/مقياس سريري (مرجع خارجي) |
| 11 | مقياس CAM-ICU | `https://www.calculadorasdeenfermagem.com.br/ar/cam.html` | 95 | حاسبة/مقياس سريري (مرجع خارجي) |
| 12 | طريقة كابورو | `https://www.calculadorasdeenfermagem.com.br/ar/capurro.html` | 100 | حاسبة/مقياس سريري (مرجع خارجي) |
| 13 | مقياس سينسيناتي | `https://www.calculadorasdeenfermagem.com.br/ar/cincinnati.html` | 105 | حاسبة/مقياس سريري (مرجع خارجي) |
| 14 | مقياس كورنيل (ECDD) | `https://www.calculadorasdeenfermagem.com.br/ar/cornell.html` | 110 | حاسبة/مقياس سريري (مرجع خارجي) |
| 15 | مقياس CRIES | `https://www.calculadorasdeenfermagem.com.br/ar/cries.html` | 115 | حاسبة/مقياس سريري (مرجع خارجي) |
| 16 | نقاط CURB-65 | `https://www.calculadorasdeenfermagem.com.br/ar/curb-65.html` | 120 | حاسبة/مقياس سريري (مرجع خارجي) |
| 17 | مقياس وود-داونز | `https://www.calculadorasdeenfermagem.com.br/ar/downes.html` | 125 | حاسبة/مقياس سريري (مرجع خارجي) |
| 18 | مقياس داونتن | `https://www.calculadorasdeenfermagem.com.br/ar/downton.html` | 130 | حاسبة/مقياس سريري (مرجع خارجي) |
| 19 | مقياس الألم العددي | `https://www.calculadorasdeenfermagem.com.br/ar/escalanumerica.html` | 135 | حاسبة/مقياس سريري (مرجع خارجي) |
| 20 | مقياسFAST | `https://www.calculadorasdeenfermagem.com.br/ar/fast.html` | 140 | حاسبة/مقياس سريري (مرجع خارجي) |
| 21 | مقياس FLACC | `https://www.calculadorasdeenfermagem.com.br/ar/flacc.html` | 145 | حاسبة/مقياس سريري (مرجع خارجي) |
| 22 | مقياس FOUR | `https://www.calculadorasdeenfermagem.com.br/ar/four.html` | 150 | حاسبة/مقياس سريري (مرجع خارجي) |
| 23 | مقياس الاكتئاب لدى المسنين (GDS) | `https://www.calculadorasdeenfermagem.com.br/ar/gds.html` | 155 | حاسبة/مقياس سريري (مرجع خارجي) |
| 24 | glasgow | `https://www.calculadorasdeenfermagem.com.br/ar/glasgow.html` | 160 | حاسبة/مقياس سريري (مرجع خارجي) |
| 25 | مقياس جوسنيل | `https://www.calculadorasdeenfermagem.com.br/ar/gosnell.html` | 165 | حاسبة/مقياس سريري (مرجع خارجي) |
| 26 | مقياس هاملتون (HAM-A) | `https://www.calculadorasdeenfermagem.com.br/ar/hamilton.html` | 170 | حاسبة/مقياس سريري (مرجع خارجي) |
| 27 | مقياس هندريتش II | `https://www.calculadorasdeenfermagem.com.br/ar/hendrich.html` | 175 | حاسبة/مقياس سريري (مرجع خارجي) |
| 28 | مقياس هامبتي دمبتي | `https://www.calculadorasdeenfermagem.com.br/ar/humpty.html` | 180 | حاسبة/مقياس سريري (مرجع خارجي) |
| 29 | مقياس جونز هوبكنز | `https://www.calculadorasdeenfermagem.com.br/ar/johns.html` | 185 | حاسبة/مقياس سريري (مرجع خارجي) |
| 30 | مقياس جوفيه | `https://www.calculadorasdeenfermagem.com.br/ar/jouvet.html` | 190 | حاسبة/مقياس سريري (مرجع خارجي) |
| 31 | مقياس كاتز | `https://www.calculadorasdeenfermagem.com.br/ar/katz.html` | 195 | حاسبة/مقياس سريري (مرجع خارجي) |
| 32 | مقياس لاخس | `https://www.calculadorasdeenfermagem.com.br/ar/lachs.html` | 200 | حاسبة/مقياس سريري (مرجع خارجي) |
| 33 | مقياس LANSS | `https://www.calculadorasdeenfermagem.com.br/ar/lanss.html` | 205 | حاسبة/مقياس سريري (مرجع خارجي) |
| 34 | مقياس لوتون | `https://www.calculadorasdeenfermagem.com.br/ar/lawton.html` | 210 | حاسبة/مقياس سريري (مرجع خارجي) |
| 35 | بروتوكول مانشستر | `https://www.calculadorasdeenfermagem.com.br/ar/manchester.html` | 215 | حاسبة/مقياس سريري (مرجع خارجي) |
| 36 | meem | `https://www.calculadorasdeenfermagem.com.br/ar/meem.html` | 220 | حاسبة/مقياس سريري (مرجع خارجي) |
| 37 | بروتوكول MEOWS | `https://www.calculadorasdeenfermagem.com.br/ar/meows.html` | 225 | حاسبة/مقياس سريري (مرجع خارجي) |
| 38 | moca | `https://www.calculadorasdeenfermagem.com.br/ar/moca.html` | 230 | حاسبة/مقياس سريري (مرجع خارجي) |
| 39 | morse | `https://www.calculadorasdeenfermagem.com.br/ar/morse.html` | 235 | حاسبة/مقياس سريري (مرجع خارجي) |
| 40 | بروتوكول NEWS (National Early Warning Score) | `https://www.calculadorasdeenfermagem.com.br/ar/news.html` | 240 | حاسبة/مقياس سريري (مرجع خارجي) |
| 41 | مقياس NIHSS | `https://www.calculadorasdeenfermagem.com.br/ar/nihss.html` | 245 | حاسبة/مقياس سريري (مرجع خارجي) |
| 42 | مقياس NIPS | `https://www.calculadorasdeenfermagem.com.br/ar/nips.html` | 250 | حاسبة/مقياس سريري (مرجع خارجي) |
| 43 | مقياس نورتون | `https://www.calculadorasdeenfermagem.com.br/ar/norton.html` | 255 | حاسبة/مقياس سريري (مرجع خارجي) |
| 44 | مقياس OFRAS | `https://www.calculadorasdeenfermagem.com.br/ar/ofras.html` | 260 | حاسبة/مقياس سريري (مرجع خارجي) |
| 45 | مقياس PAINAD | `https://www.calculadorasdeenfermagem.com.br/ar/painad.html` | 265 | حاسبة/مقياس سريري (مرجع خارجي) |
| 46 | مقياس PELOD | `https://www.calculadorasdeenfermagem.com.br/ar/pelod.html` | 270 | حاسبة/مقياس سريري (مرجع خارجي) |
| 47 | مقياس PEWS | `https://www.calculadorasdeenfermagem.com.br/ar/pews.html` | 275 | حاسبة/مقياس سريري (مرجع خارجي) |
| 48 | مقياس PRISM | `https://www.calculadorasdeenfermagem.com.br/ar/prism.html` | 280 | حاسبة/مقياس سريري (مرجع خارجي) |
| 49 | مقياس qSOFA | `https://www.calculadorasdeenfermagem.com.br/ar/qsofa.html` | 285 | حاسبة/مقياس سريري (مرجع خارجي) |
| 50 | مقياس رامزي | `https://www.calculadorasdeenfermagem.com.br/ar/ramsay.html` | 290 | حاسبة/مقياس سريري (مرجع خارجي) |
| 51 | مقياس رانشو لوس أميغوس | `https://www.calculadorasdeenfermagem.com.br/ar/rancholosamigos.html` | 295 | حاسبة/مقياس سريري (مرجع خارجي) |
| 52 | مقياس ريتشموند (RASS) | `https://www.calculadorasdeenfermagem.com.br/ar/richmond.html` | 300 | حاسبة/مقياس سريري (مرجع خارجي) |
| 53 | مقياس SAPS III (مقياس الفسيولوجيا الحادة المبسط 3) | `https://www.calculadorasdeenfermagem.com.br/ar/saps.html` | 305 | حاسبة/مقياس سريري (مرجع خارجي) |
| 54 | SBAR في التمريض: تسليم المناوبة والتواصل الآمن | `https://www.calculadorasdeenfermagem.com.br/ar/sbar.html` | 310 | حاسبة/مقياس سريري (مرجع خارجي) |
| 55 | مقياس سيلفرمان-أندرسون | `https://www.calculadorasdeenfermagem.com.br/ar/silverman.html` | 315 | حاسبة/مقياس سريري (مرجع خارجي) |
| 56 | درجة SOFA | `https://www.calculadorasdeenfermagem.com.br/ar/sofa.html` | 320 | حاسبة/مقياس سريري (مرجع خارجي) |
| 57 | مقياس تينيتي (POMA) | `https://www.calculadorasdeenfermagem.com.br/ar/tinetti.html` | 325 | حاسبة/مقياس سريري (مرجع خارجي) |
| 58 | مقياس ووترلو | `https://www.calculadorasdeenfermagem.com.br/ar/waterlow.html` | 330 | حاسبة/مقياس سريري (مرجع خارجي) |
| 59 | zarit | `https://www.calculadorasdeenfermagem.com.br/ar/zarit.html` | 335 | حاسبة/مقياس سريري (مرجع خارجي) |

### ٣.٤ `respiratory_master_database.json` — روابط داخل نصوص كتب مُستخرجة

هذه **ليست روابط تنقّل**: وُجدت داخل ملخصات نصوص PDF (COVID-19 Treatment Guidelines، Mosby، Rau's…). تُذكر للاكتمال فقط، ومصدرها الأصلي هو نص الكتاب لا قرار التطبيق.

| # | الرابط | السطر | ملاحظة |
|---|---|---|---|
| 1 | `http://healthcare.philips.com/` | 626 | مستخرج من نص PDF |
| 2 | `http://evolve.elsevier.com/Gardenhire/Rau/respiratory/` | 1449 | مستخرج من نص PDF |
| 3 | `http://www.BreathSounds.org` | 2080 | مستخرج من نص PDF |
| 4 | `http://ccforum.com/series/` | 2238 | مستخرج من نص PDF |
| 5 | `http://www.springer.com/` | 2238 | مستخرج من نص PDF |
| 6 | `http://evolve.elsevier.com/Cairo/` | 2487 | مستخرج من نص PDF |
| 7 | `http://www.ontvep.ca` | 3228 | مستخرج من نص PDF |
| 8 | `https://www.cdc.gov/coronavirus/2019-ncov/hcp/` | 3577 | مستخرج من نص PDF |
| 9 | `https://www.ncbi.nlm.nih.gov/pubmed/31986264` | 3577 | مستخرج من نص PDF |
| 10 | `https://www.ncbi.nlm.nih.gov/pubmed/32109013` | 3577 | مستخرج من نص PDF |
| 11 | `https://www.ncbi.nlm.nih.gov/pubmed/32179910` | 3577 | مستخرج من نص PDF |
| 12 | `https://doi.org/10.1007/978-3-030-55621-1_16` | 3656 | مستخرج من نص PDF |
| 13 | `https://doi.org/10.1007/s00134-019-05821-9` | 4447 | مستخرج من نص PDF |
| 14 | `http://www.ballardscore.com/Pages/videos.aspx` | 5509 | مستخرج من نص PDF |
| 15 | `http://www.ballardscore.com/Pages/mono_phys_female.aspx` | 5518 | مستخرج من نص PDF |
| 16 | `http://www.ballardscore.com/Pages/mono_phys_male.aspx` | 5518 | مستخرج من نص PDF |
| 17 | `http://www.ballardscore.com/mono_neuro_posture.htm` | 5518 | مستخرج من نص PDF |
| 18 | `http://www.ballardscore.com/mono_neuro_squarewindow.htm` | 5518 | مستخرج من نص PDF |
| 19 | `http://lh4.ggpht.com/-u5SwxozUhSk/SR8VWtH-RBI/AAAAAAAAD4I/E6eD7RW7vpQ/DSC00229.JPG` | 5518 | مستخرج من نص PDF |
| 20 | `http://www.sfar.org/scores2/crib22.html` | 5527 | مستخرج من نص PDF |
| 21 | `http://www.sfar.org/scores2/snap22.html` | 5527 | مستخرج من نص PDF |
| 22 | `http://www.ismp.org/Tools/highalertmedications.pdf` | 5665 | مستخرج من نص PDF |
| 23 | `http://www.medscape.com/viewarticle/417584` | 8035 | مستخرج من نص PDF |
| 24 | `http://www.delmar.com` | 9292 | مستخرج من نص PDF |

## ٤. فهرس النطاقات (أكثر من مدخل واحد)

| النطاق | عدد الروابط |
|---|---|
| `www.calculadorasdeenfermagem.com.br` | 59 |
| `doi.org` | 21 |
| `pubmed.ncbi.nlm.nih.gov` | 17 |
| `www.who.int` | 15 |
| `academic.oup.com` | 9 |
| `journals.lww.com` | 9 |
| `www.ncbi.nlm.nih.gov` | 8 |
| `europepmc.org` | 7 |
| `www.sccm.org` | 6 |
| `thelancet.com` | 6 |
| `www.cdc.gov` | 5 |
| `eutils.ncbi.nlm.nih.gov` | 5 |
| `www.ballardscore.com` | 5 |
| `ginasthma.org` | 4 |
| `goldcopd.org` | 4 |
| `kdigo.org` | 4 |
| `doaj.org` | 4 |
| `onlinelibrary.wiley.com` | 4 |
| `jamanetwork.com` | 4 |
| `ai.alanharhospital.com` | 4 |
| `www.aans.org` | 3 |
| `www.aarc.org` | 3 |
| `aasm.org` | 3 |
| `www.thoracic.org` | 3 |
| `www.chestnet.org` | 3 |
| `www.ersnet.org` | 3 |
| `www.esicm.org` | 3 |
| `www.gov.uk` | 3 |
| `www.nice.org.uk` | 3 |
| `www.ebi.ac.uk` | 3 |
| `clinicaltrials.gov` | 3 |
| `scholar.google.com` | 3 |
| `link.springer.com` | 3 |
| `www.ema.europa.eu` | 3 |
| `www.fda.gov` | 3 |
| `www.ismp.org` | 3 |
| `www.aan.com` | 2 |
| `www.aao.org` | 2 |
| `www.aaos.org` | 2 |
| `www.aap.org` | 2 |
| `www.aasld.org` | 2 |
| `www.acc.org` | 2 |
| `www.acep.org` | 2 |
| `gi.org` | 2 |
| `www.acog.org` | 2 |
| `www.acponline.org` | 2 |
| `rheumatology.org` | 2 |
| `www.facs.org` | 2 |
| `gastro.org` | 2 |
| `professional.heart.org` | 2 |
| `www.psychiatry.org` | 2 |
| `www.asahq.org` | 2 |
| `www.asco.org` | 2 |
| `www.hematology.org` | 2 |
| `www.ashp.org` | 2 |
| `www.awmf.org` | 2 |
| `www.brit-thoracic.org.uk` | 2 |
| `cps.ca` | 2 |
| `canadiantaskforce.ca` | 2 |
| `www.cap.org` | 2 |
| `clsi.org` | 2 |
| `www.cns.org` | 2 |
| `www.gov.br` | 2 |
| `clinicalinfo.hiv.gov` | 2 |
| `diabetesjournals.org` | 2 |
| `uroweb.org` | 2 |
| `www.ecdc.europa.eu` | 2 |
| `www.endocrine.org` | 2 |
| `erassociety.org` | 2 |
| `www.erc.edu` | 2 |
| `www.escardio.org` | 2 |
| `www.escmid.org` | 2 |
| `www.eular.org` | 2 |
| `evolve.elsevier.com` | 2 |
| `g-i-n.net` | 2 |
| `www.has-sante.fr` | 2 |
| `www.canada.ca` | 2 |
| `www.idsociety.org` | 2 |
| `www.medscape.com` | 2 |
| `www.nccn.org` | 2 |
| `www.neurocriticalcare.org` | 2 |
| `www.nhmrc.gov.au` | 2 |
| `www.nih.gov` | 2 |
| `www.paho.org` | 2 |
| `www.pmda.go.jp` | 2 |
| `www.rcog.org.uk` | 2 |
| `rnao.ca` | 2 |
| `www.sages.org` | 2 |
| `www.sign.ac.uk` | 2 |
| `www.uspreventiveservicestaskforce.org` | 2 |
| `www.healthquality.va.gov` | 2 |
| `www.wses.org.uk` | 2 |
| `www.sfar.org` | 2 |
| `api.crossref.org` | 2 |
| `api.semanticscholar.org` | 2 |
| `cochranelibrary.com` | 2 |
| `publicationethics.org` | 2 |
| `jbi.global` | 2 |
| `www.nlm.nih.gov` | 2 |
| `openalex.org` | 2 |
| `pmc.ncbi.nlm.nih.gov` | 2 |
| `annalsofintensivecare.springeropen.com` | 2 |
| `www.bmj.com` | 2 |
| `journal.chestnet.org` | 2 |
| `ccforum.biomedcentral.com` | 2 |
| `erj.ersjournals.com` | 2 |
| `journals.sagepub.com` | 2 |
| `journal-of-hepatology.eu` | 2 |
| `www.nejm.org` | 2 |
| `journals.plos.org` | 2 |
| `rc.rcjournal.com` | 2 |
| `www.thelancet.com` | 2 |
| `cpicpgx.org` | 2 |
| `dailymed.nlm.nih.gov` | 2 |

## ٥. ملاحظات ومخاطر (نتائج الفحص)

1. **السجل المرجعي غير مُتحقَّق بالكامل:** كل مدخلات `source_registry.json` (228) تحمل `verification_status = UNVERIFIED` و`use_policy = LINK_ONLY` و`last_verified = null`. لم يدّعِ التطبيق التحقق، لكن لا يوجد تاريخ تحقق واحد لسجل بهذا الحجم.
2. **تكرار كتالوجين بنسختين مختلفتين:** `global_376_medical_registry.json` في الجذر (376 مصدراً، 60,986 بايت) وفي `clinical_vaults/` (375 مصدراً، 81,487 بايت، مع `access = OFFLINE_SAFE_EXTERNAL_INTENT`)، ويقرأ كل واحد منهما مُحمِّل مختلف (`GlobalMedicalRegistryLoader` مقابل `ExtendedVaultLoader`). اختلاف العدّ والحجم يعني أن القائمتين ستتباعدان عند أول تحديث يدوي.
3. **19 رابطاً بلا TLS:** 18 منها داخل نصوص PDF مُستخرجة (Ballard، SFAR/CRIB-SNAP، ISMP، Medscape article قديم)، وواحد فقط في الشيفرة (`http://doi.org/` كقالب في `ClinicalDeepLinks.kt:104`). الحاسبة المقابلة في `bedside_nursing_scales_index.json` تستخدم `https`.
4. **14 رابطاً مدفوعاً داخل الكتالوج:** UpToDate، ClinicalKey، AccessMedicine، Lexicomp، Micromedex، DynaMed، Embase، Scopus، Web of Science، CINAHL. لا ضرر سريري ولا انتهاك، لكن الضغط عليها ينتهي بجدار اشتراك.
5. **حدود PR-012 محفوظة:** لا يُقتبس من Medscape/UpToDate/ClinicalKey/LITFL/EMCrit/REBEL EM/OpenEvidence في البرومبت؛ هي روابط تصفّح وتغذيات تحديث فقط. البرومبت الجامع (`CORE_SYSTEM_PROMPT` + `master-clinical.js`) لا يذكر إلا Harrison/Davidson/Mandell/Nelson/Tintinalli/Rosen/Oxford وWHO/IDSA/KDIGO/NICE/GINA/GOLD — وطبقات منع المصادر غير الرسمية ما زالت في موضعها.
6. **24 رابطاً دخلت مع نصوص كتب مستخرجة** في `respiratory_master_database.json` (منها `weinmann.de`، `BreathSounds.org`، `ggpht.com`). ليست وجهات تنقّل، لكن أي فاحص روابط آلي سيعاملها كأنها كذلك.
7. **70 رابطاً مكرراً شكلياً** (فروق `http/https` أو `www.` أو الشرطة المائلة الأخيرة) — مثل `aans.org` و`www.aans.org/`.
8. **26 رابطاً في ملفات اختبار فقط** (PMIDs وهمية مثل `39001001`، و`example.org`، و`x.dev`) — لا تصل الإنتاج، ووجودها مقصود لاختبار المحللات.
9. **ستة روابط داخلية فقط:** `ai.alanharhospital.com` (+ `/v1/chat/completions`, `/health`, `/v1/app-version`)، و`cdn.ai.alanharhospital.com` (في فحص فقط)، و`alanhar-hospital.org` (ترويسة `HTTP-Referer` لمزوّد OpenRouter، ليست رابطاً سريرياً). لا وجود لـ`*.workers.dev` في شيفرة التطبيق.
10. **روابط تنظيمية غير تابعة لقانون PR-012:** `sfda.gov.sa` (السعودية)، `pmda.go.jp` (اليابان)، `nmpa.gov.cn` (الصين)، `cdsco.gov.in` (الهند)، `tga.gov.au` — مفيدة كتنبيهات سلامة دواء، ولا تُستخدم للاستشهاد السريري.

## ٦. إعادة تشغيل الفحص

```bash
# كل الروابط الطبية في الشيفرة
grep -REho "https?://[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%-]+" \
  app/src/main/java app/src/main/res app/src/main/assets \
  cloudflare-worker/src scripts .github/workflows \
  | grep -Ei "who|cdc|nih|pubmed|ncbi|nice|bmj|lancet|nejm|idsa|kdigo|gina|gold|sccm|alanhar" | sort -u

# بصمات البوابة (يجب أن تبقى 14/14)
python3 - <<'PY'
import hashlib
for line in open('docs/gate_hashes.txt', encoding='utf-8'):
    line = line.strip()
    if not line or line.startswith('#') or '  ' not in line: continue
    h, p = line.split('  ', 1)
    print('OK ' if hashlib.sha256(open(p,'rb').read()).hexdigest() == h else 'DRIFT', p)
PY
```
