package com.example.ui.guidelines

data class GuidelinesCopy(
    val isArabic: Boolean,
    val navTabLabel: String,
    val navTabContentDesc: String,
    val screenTitle: String,
    val screenSubtitle: String,
    val searchLabel: String,
    val clearSearchDesc: String,
    val filterAll: String,
    val filterFollowed: String,
    val filterOpenAccess: String,
    val filterMixed: String,
    val filterSubscription: String,
    val filterReported2026: String,
    val unverifiedBadge: String,
    val unknownAccessBadge: String,
    val noContentUseNotice: String,
    val reportedCandidateNotice: String,
    val openSourceButton: String,
    val urlPendingLabel: String,
    val disclaimerText: String,
    val emptyTitle: String,
    val emptyBody: String,
    val resetFiltersButton: String,
    val loadingLabel: String,
    // Inner mode selector
    val modeTopicsLive: String,
    val modeProtocolsLibrary: String,
    // Follow actions
    val followSourceDesc: String,
    val unfollowSourceDesc: String,
    val followTopicDesc: String,
    val unfollowTopicDesc: String,
    val followedBadgeLabel: String,
    // Topics & Live Guidelines (GL-3)
    val topicsSectionTitle: String,
    val topicsSectionSubtitle: String,
    val customTopicLabel: String,
    val followTopicButton: String,
    val searchLiveButton: String,
    val myFollowedTopicsTitle: String,
    val curatedTopicsTitle: String,
    val unlimitedBadge: String,
    val noFollowedTopicsHint: String,
    val matchingOrgsTitle: String,
    val noMatchingOrgsHint: String,
    val liveLiteratureTitle: String,
    val liveLiteratureBadge: String,
    val liveSearchPromptHint: String,
    val liveSearchLoading: String,
    val liveSearchEmpty: String,
    val retryLiveSearch: String,
    val pmidLabel: String,
    val doiLabel: String,
    // Protocols Library (GL-4)
    val protocolsSectionTitle: String,
    val protocolsSectionSubtitle: String,
    val protocolsSearchLabel: String,
    val allSpecialtiesChip: String,
    val addProtocolButton: String,
    val deleteProtocolDesc: String,
    val userAddedBadge: String,
    val protocolsEmptyTitle: String,
    val protocolsEmptyBody: String,
    val protocolDialogTitle: String,
    val protocolTitleEnLabel: String,
    val protocolTitleArLabel: String,
    val protocolSpecialtyLabel: String,
    val protocolOrganizationLabel: String,
    val protocolUrlLabel: String,
    val protocolYearLabel: String,
    val protocolSummaryLabel: String,
    val protocolSafetyNote: String,
    val saveProtocolButton: String,
    val cancelButton: String,
    val protocolDisclaimerText: String
) {
    fun showingCountText(shown: Int, total: Int): String {
        return if (isArabic) {
            "عرض $shown من أصل $total مصدراً"
        } else {
            "Showing $shown of $total sources"
        }
    }

    fun modeSourceRegistryLabel(totalCount: Int): String {
        val count = if (totalCount > 0) totalCount else 228
        return if (isArabic) {
            "سجل المصادر ($count)"
        } else {
            "Source Registry ($count)"
        }
    }

    fun followedStatsText(sourcesCount: Int, topicsCount: Int): String {
        return if (isArabic) {
            "المتابعة: $sourcesCount مصدر • $topicsCount موضوع"
        } else {
            "Following: $sourcesCount sources • $topicsCount topics"
        }
    }

    fun showingProtocolsCountText(shown: Int, total: Int): String {
        return if (isArabic) {
            "عرض $shown من أصل $total بروتوكول"
        } else {
            "Showing $shown of $total protocols"
        }
    }
}

fun guidelinesCopy(isArabic: Boolean): GuidelinesCopy {
    return if (isArabic) {
        GuidelinesCopy(
            isArabic = true,
            navTabLabel = "الإرشادات",
            navTabContentDesc = "الإرشادات والبروتوكولات",
            screenTitle = "الإرشادات والبروتوكولات",
            screenSubtitle = "سجل المصادر الرسمية والبحث الحي ومكتبة البروتوكولات",
            searchLabel = "ابحث بالمعرف (ANH-0001) أو الاختصار أو الاسم أو النطاق",
            clearSearchDesc = "مسح البحث",
            filterAll = "الكل",
            filterFollowed = "المتابَعة",
            filterOpenAccess = "وصول مفتوح (OA/FT)",
            filterMixed = "مختلط (MIX)",
            filterSubscription = "اشتراك / مدفوع (SUB)",
            filterReported2026 = "مرشح 2026",
            unverifiedBadge = "غير موثق",
            unknownAccessBadge = "غير محدد",
            noContentUseNotice = "رابط مرجعي فقط",
            reportedCandidateNotice = "تحديث مُبلّغ عنه / بانتظار التحقق",
            openSourceButton = "فتح المصدر",
            urlPendingLabel = "الرابط بانتظار التحقق",
            disclaimerText = "تفتح الروابط الخارجية المواقع الرسمية للمنظمات عبر متصفح Chrome Custom Tabs. جميع الإدخالات مراجع روابط خارجية غير موثقة حالياً.",
            emptyTitle = "لا توجد مصادر مطابقة",
            emptyBody = "جرّب تعديل كلمة البحث أو اختيار تصفية أخرى لعرض المزيد من المصادر.",
            resetFiltersButton = "إعادة ضبط التصفية",
            loadingLabel = "جاري تحميل سجل المصادر...",
            modeTopicsLive = "المواضيع والبحث الحي",
            modeProtocolsLibrary = "مكتبة البروتوكولات",
            followSourceDesc = "متابعة المصدر",
            unfollowSourceDesc = "إلغاء متابعة المصدر",
            followTopicDesc = "متابعة الموضوع",
            unfollowTopicDesc = "إلغاء متابعة الموضوع",
            followedBadgeLabel = "متابَع",
            topicsSectionTitle = "المواضيع السريرية والبحث الحي عن الإرشادات",
            topicsSectionSubtitle = "تابع عدداً غير محدود من المواضيع وابحث مباشرة في سجل المصادر و PubMed / Europe PMC",
            customTopicLabel = "أدخل موضوعاً سريرياً مخصصاً (مثل: ARDS, Sepsis, DKA)",
            followTopicButton = "متابعة الموضوع",
            searchLiveButton = "بحث حي",
            myFollowedTopicsTitle = "المواضيع المتابَعة",
            curatedTopicsTitle = "التخصصات والمواضيع السريعة",
            unlimitedBadge = "بلا حد أقصى",
            noFollowedTopicsHint = "لم تتابع أي موضوع بعد. اضغط على أيقونة النجمة أو أضف موضوعاً مخصصاً أعلاه.",
            matchingOrgsTitle = "المنظمات المطابقة في سجل المصادر",
            noMatchingOrgsHint = "لا توجد منظمات مطابقة مباشرة لهذا الموضوع في السجل.",
            liveLiteratureTitle = "نتائج الإرشادات الحية",
            liveLiteratureBadge = "غير موثق - أدبيات حية (PubMed / Europe PMC)",
            liveSearchPromptHint = "اختر موضوعاً أو ابحث عن موضوع سريري لعرض المنظمات المطابقة ونتائج الإرشادات الحية.",
            liveSearchLoading = "جاري البحث الحي في PubMed و Europe PMC...",
            liveSearchEmpty = "لم يتم العثور على إرشادات حية مطابقة لهذا الموضوع.",
            retryLiveSearch = "إعادة البحث",
            pmidLabel = "PMID",
            doiLabel = "DOI",
            protocolsSectionTitle = "مكتبة البروتوكولات السريرية",
            protocolsSectionSubtitle = "مراجع بروتوكولات منظمة بروابط HTTPS رسمية فقط (دون جرعات أو أوامر علاجية)",
            protocolsSearchLabel = "ابحث في البروتوكولات بالعنوان أو التخصص أو الجهة",
            allSpecialtiesChip = "كل التخصصات",
            addProtocolButton = "إضافة مرجع بروتوكول",
            deleteProtocolDesc = "حذف البروتوكول المضاف",
            userAddedBadge = "مضاف محلياً",
            protocolsEmptyTitle = "لا توجد بروتوكولات مضافة بعد",
            protocolsEmptyBody = "أضف مرجع بروتوكول رسمي برابط HTTPS موثوق لتسهيل الوصول إليه وتنظيمه حسب التخصص.",
            protocolDialogTitle = "إضافة مرجع بروتوكول رسمي",
            protocolTitleEnLabel = "العنوان بالإنجليزية *",
            protocolTitleArLabel = "العنوان بالعربية (اختياري)",
            protocolSpecialtyLabel = "التخصص *",
            protocolOrganizationLabel = "الجهة / الجمعية *",
            protocolUrlLabel = "رابط HTTPS الرسمي *",
            protocolYearLabel = "سنة التحديث (اختياري)",
            protocolSummaryLabel = "ملاحظة مرجعية / قائمة تحقق (اختياري)",
            protocolSafetyNote = "مراجع روابط خارجية فقط. لا تُدخل جرعات دوائية أو أوامر علاجية؛ جميع الإدخالات تُوسَم بحالة غير موثق.",
            saveProtocolButton = "حفظ المرجع",
            cancelButton = "إلغاء",
            protocolDisclaimerText = "جميع بطاقات البروتوكولات هي مراجع روابط خارجية بحالة غير موثق (UNVERIFIED) وتفتح الموقع الرسمي عبر Chrome Custom Tabs."
        )
    } else {
        GuidelinesCopy(
            isArabic = false,
            navTabLabel = "Guidelines",
            navTabContentDesc = "Guidelines & Protocols",
            screenTitle = "Guidelines & Protocols",
            screenSubtitle = "Official Source Registry, Live Topic Search & Protocols Library",
            searchLabel = "Search ID (ANH-0001), acronym, name, or host",
            clearSearchDesc = "Clear search",
            filterAll = "All",
            filterFollowed = "Followed",
            filterOpenAccess = "Open Access (OA/FT)",
            filterMixed = "Mixed (MIX)",
            filterSubscription = "Subscription/Paid (SUB)",
            filterReported2026 = "Reported 2026",
            unverifiedBadge = "UNVERIFIED",
            unknownAccessBadge = "UNKNOWN",
            noContentUseNotice = "Link only / Reference",
            reportedCandidateNotice = "Reported update / Verification pending",
            openSourceButton = "Open Source",
            urlPendingLabel = "URL pending check",
            disclaimerText = "Links open external official organization websites via Chrome Custom Tabs. All registry entries are unverified external references.",
            emptyTitle = "No matching sources",
            emptyBody = "Try adjusting your search query or clearing the active filter chip.",
            resetFiltersButton = "Reset Filters",
            loadingLabel = "Loading source registry...",
            modeTopicsLive = "Topics & Live Guidelines",
            modeProtocolsLibrary = "Protocols Library",
            followSourceDesc = "Follow source",
            unfollowSourceDesc = "Unfollow source",
            followTopicDesc = "Follow topic",
            unfollowTopicDesc = "Unfollow topic",
            followedBadgeLabel = "Followed",
            topicsSectionTitle = "Clinical Topics & Live Guideline Search",
            topicsSectionSubtitle = "Follow unlimited clinical topics and run on-demand PubMed / Europe PMC guideline queries",
            customTopicLabel = "Type any custom clinical topic (e.g., ARDS, Sepsis, DKA)",
            followTopicButton = "Follow Topic",
            searchLiveButton = "Search Live",
            myFollowedTopicsTitle = "Followed Clinical Topics",
            curatedTopicsTitle = "Curated Specialty Quick Topics",
            unlimitedBadge = "Unlimited",
            noFollowedTopicsHint = "No followed topics yet. Tap any star icon or add a custom topic above.",
            matchingOrgsTitle = "Matching Organizations from Source Registry",
            noMatchingOrgsHint = "No direct registry organization match found for this topic.",
            liveLiteratureTitle = "On-Demand Live Guidelines",
            liveLiteratureBadge = "UNVERIFIED - Live Literature (PubMed / Europe PMC)",
            liveSearchPromptHint = "Select a specialty chip or search a clinical topic to view matching organizations and live guidelines.",
            liveSearchLoading = "Searching PubMed and Europe PMC for guidelines...",
            liveSearchEmpty = "No live guidelines found for this topic.",
            retryLiveSearch = "Retry Search",
            pmidLabel = "PMID",
            doiLabel = "DOI",
            protocolsSectionTitle = "Clinical Protocols Library",
            protocolsSectionSubtitle = "Structured official HTTPS protocol references (no dosing or clinical orders)",
            protocolsSearchLabel = "Search protocols by title, specialty, or organization",
            allSpecialtiesChip = "All Specialties",
            addProtocolButton = "Add Protocol Reference",
            deleteProtocolDesc = "Delete user-added protocol",
            userAddedBadge = "Local Reference",
            protocolsEmptyTitle = "No protocols in library yet",
            protocolsEmptyBody = "Add an official HTTPS protocol reference card to organize guidelines by specialty.",
            protocolDialogTitle = "Add Official Protocol Reference",
            protocolTitleEnLabel = "Title (English) *",
            protocolTitleArLabel = "Title (Arabic, optional)",
            protocolSpecialtyLabel = "Specialty *",
            protocolOrganizationLabel = "Organization *",
            protocolUrlLabel = "Official HTTPS URL *",
            protocolYearLabel = "Updated Year (optional)",
            protocolSummaryLabel = "Summary / Checklist Reference Note (optional)",
            protocolSafetyNote = "Reference links only. Do not enter autonomous dosing or treatment orders; entries are labeled UNVERIFIED.",
            saveProtocolButton = "Save Reference",
            cancelButton = "Cancel",
            protocolDisclaimerText = "All protocol cards are labeled UNVERIFIED external references and open their official HTTPS URL via Chrome Custom Tabs."
        )
    }
}
