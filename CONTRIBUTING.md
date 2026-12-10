# Contributing / Contribuir

Thanks for taking a look! Ideas, bug reports and pull requests are welcome.
Gracias por pasar. Se aceptan ideas, reportes de errores y pull requests.

## Contact / Contacto
Use the repository [Issues](https://github.com/GabrielLimardo/nightfall-rain/issues). There is no public email.
Usá los [Issues](https://github.com/GabrielLimardo/nightfall-rain/issues) del repositorio; no hay correo público.

## Build
You need JDK 17 or newer and the Android SDK (API 36).

```
./gradlew clean testDebugUnitTest assembleDebug
```

The debug APK ends up in `app/build/outputs/apk/debug/`. A release build reads its signing key from a
`keystore.properties` file that you create yourself (it is git-ignored; never commit it or any `*.jks`).
See [docs/PLAY_STORE.md](docs/PLAY_STORE.md).

## Guidelines
- No ads, no accounts, no internet permission and no analytics: the app works fully offline. Changes that add any of these will not be accepted.
- Every visible text goes in `res/values*/strings.xml`, never hardcoded in Kotlin. A new key must be added to all 6 files (`en` default, `es`, `de`, `it`, `fr`, `pt`).
- Keep the package name `com.lluvia.nocturna`: renaming it would make users lose their local data.
- Run the unit tests before opening a pull request.
- Contributions are licensed under GPL-3.0, like the rest of the code.
