#!/usr/bin/env bash
set -e

echo "=== 1. فحص ملفات ومجلدات الأصول (Assets) والمخازن الهامشية ==="
find app/src/main/assets -type f -exec ls -lh {} + 2>/dev/null || echo "No assets directory found"

echo -e "\n=== 2. البحث عن الملف الهامشي وروابط الـ APIs في الكود ==="
grep -rnw "app/src/main" -e "groq" -e "api.groq.com" -e "openai" -e "gemini" -e "huggingface" -e "github" -e "endpoint" 2>/dev/null || true

echo -e "\n=== 3. فحص ملفات المراجع الطبية المدمجة (Harrison, Mandell, Nelson, Davidson, Brunner) ==="
find app/src/main -type f \( -name "*Harrison*" -o -name "*Mandell*" -o -name "*Nelson*" -o -name "*Davidson*" -o -name "*Brunner*" \) 2>/dev/null || true

echo -e "\n=== 4. قراءة أسماء الفهارس والمخازن الموجودة داخل الكود البرمجي ==="
grep -rn "class.*Vault" app/src/main/java/ 2>/dev/null || true
grep -rn "object.*Retrieval" app/src/main/java/ 2>/dev/null || true

echo -e "\n=== 5. فحص حجم الحزمة الحالي وأثر الزيادة المسموحة (+4MB) ==="
./gradlew app:assembleDebug --dry-run 2>/dev/null && echo "Gradle Build Config: OK"
