#!/usr/bin/env bash
# فحص نظافة المستودع: يفشل عند أي مخالفة.
set -uo pipefail
fail=0

for f in README.md LICENSE CHANGELOG.md VERSION .gitignore; do
  [ -f "$f" ] || { echo "ملف ناقص: $f"; fail=1; }
done

v="$(tr -d '[:space:]' < VERSION 2>/dev/null || true)"
if ! [[ "$v" =~ ^[0-9]+\.[0-9]{2}$ ]]; then
  echo "صيغة VERSION غير صالحة: '$v' (المتوقع مثل 0.01)"; fail=1
fi
if ! grep -q "^## \[$v\]" CHANGELOG.md; then
  echo "CHANGELOG.md لا يحوي قسم الإصدار [$v]"; fail=1
fi

if git ls-files 2>/dev/null | grep -Ei '\.(keystore|jks)$' >/dev/null; then
  echo "ملف توقيع مرفوع إلى المستودع"; fail=1
fi

[ "$fail" -eq 0 ] && echo "hygiene: OK"
exit "$fail"
