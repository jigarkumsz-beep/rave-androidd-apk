# Rave — Watch Party (Native Android WebView APK)

Bu loyiha **Chrome manzil satri umuman ko‘rinmaydigan** haqiqiy to‘liq ekranli Android APK ilovasini yig‘ish uchun tayyorlangan.

## GitHub Actions orqali 2 daqiqada tayyor `.apk` olish (Tavsiya etiladi)

1. Loyihani GitHub repository’ga yuklang (`.github/workflows/build-android-apk.yml` va `android-app/` papkasi birga bo‘lishi kerak).
2. GitHub’da **Actions** bo‘limiga kiring → chapdan **Build Rave Android APK** ni tanlang.
3. O‘ng tarafdagi **Run workflow** tugmasini bosing (istagan bo‘lsangiz `server_url` yoki `apk_version` ni o‘zgartiring) → **Run workflow** ni tasdiqlang.
4. ~2 daqiqadan so‘ng yakunlangan jarayon sahifasining pastki qismidagi **Artifacts** bo‘limidan `Rave-WatchParty-APK-v1.0.0` arxivini yuklab oling — ichida telefonga darhol o‘rnatiladigan `.apk` fayl bo‘ladi!
5. Tayyor `.apk` faylni Telegram kanalingizga (`@raveuzb`) yuklab tarqating.

## Ixtiyoriy: GitHub Secrets (Keyingi yangilanishlar va Telegram’ga avtomatik yuborish)

Agar keyinchalik yangi versiyalarni eski ilova ustidan o‘chirmasdan yangilashni istasangiz, GitHub → **Settings → Secrets and variables → Actions** bo‘limida quyidagilarni saqlashingiz mumkin:

- `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` — doimiy imzo kaliti.
- `TELEGRAM_BOT_TOKEN` va `TELEGRAM_CHANNEL_ID` (masalan `@raveuzb`) — tayyor APK’ni to‘g‘ridan-to‘g‘ri Telegram kanalga avtomatik yuborish uchun.
