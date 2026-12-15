# إصدار Android الخفيف — ENGLISH Omega Online

أنشأنا وحدة Android مستقلة `app-online` بمعرّف حزمة `com.englishomega.online`.

- APK عبارة عن غلاف WebView خفيف يفتح نسخة PWA المنشورة على GitHub Pages.
- لا يضم محركات LLM أو Whisper أو Kokoro، ولا Room أو NDK/CMake، ولا ملفات نماذج ذكاء اصطناعي.
- تحديثات الدروس والواجهة تصل من الموقع دون إعادة تثبيت APK.
- يطلب إذن الميكروفون عند طلب الموقع استخدام التقاط الصوت فقط.
- يحتاج التطبيق إلى الإنترنت. المحادثة التوليدية تتطلب إعداد endpoint متوافق في إعدادات الموقع؛ وإلا فالمتاح هو التصحيح المحلي المحدود.
- يبنى عبر GitHub Actions، ويُحفظ الملف كـ artifact باسم `english-omega-online-apk`.

رابط الموقع بعد نجاح نشر Pages:
https://diyardirbas12-source.github.io/English-omega/
