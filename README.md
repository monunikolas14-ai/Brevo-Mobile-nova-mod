# Brevo Mobile RP

Android launcher and game client for **Brevo Mobile RP**.

- Application ID: `com.brevo.mobile.rp`
- Server 1: `188.127.241.74:2924`
- Server 2: `188.127.241.74:3568`
- Firebase client API key: bundled in `app/src/ver_release/google-services.json` and
  `app/src/ver_test/google-services.json`

Build the release APK:

```bash
./gradlew assembleVer_releaseRelease
```

The APK is written to `app/build/outputs/apk/ver_release/release/BrevoMobileRP-release.apk`.
