# نزّلها (Nazzilha)

تطبيق أندرويد شخصي لتحميل الفيديو والصوت من يوتيوب وفيسبوك وغيرها: لصق لينك أو مشاركة مباشرة من التطبيق، اختيار الجودة، تحميل صوت فقط (MP3/M4A)، تحميل في الخلفية، وتحديث yt-dlp من داخل التطبيق.

مبني على تطبيق [Seal](https://github.com/JunkFood02/Seal) المفتوح المصدر.

## التحميل

حمّل أحدث نسخة APK من صفحة [Releases](https://github.com/abdelrahman-ibrahim-eg/nazzilha/releases).

النسخة الحالية لمعالجات arm64 فقط (مثل ريدمي 10). عند أول تشغيل يحمّل التطبيق مكونات yt-dlp (يحتاج إنترنت مرة واحدة).

## الاستخدام الشخصي

هذا التطبيق للاستخدام الشخصي فقط. احترم حقوق النشر وشروط استخدام المنصات (يوتيوب، فيسبوك، غيرها): لا تُعيد نشر أو بيع المحتوى المحمّل.

## المصادر والتراخيص (SOURCES)

| المكوّن | الترخيص |
|---|---|
| هذا التطبيق (فورك من [Seal](https://github.com/JunkFood02/Seal)) | GPL-3.0 |
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | Unlicense (ملك عام) |
| [youtubedl-android](https://github.com/yausername/youtubedl-android) | GPL-3.0 |
| [FFmpeg](https://ffmpeg.org) | LGPL |
| [QuickJS](https://bellard.org/quickjs/) | MIT |

النص الكامل لترخيص GPL-3.0 في ملف [LICENSE](LICENSE).

## البناء

```bash
./gradlew :app:assembleGenericRelease -PnoSplits
```

يحتاج JDK 21 وAndroid SDK 35. التوقيع عبر `keystore.properties` (غير مرفوع هنا).
