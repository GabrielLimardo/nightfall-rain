# Publicar Nightfall Rain en Google Play

Publicarla es lo que permite decir **"Ok Google, pon tormenta en Nightfall Rain"** en una sola frase
(Google solo activa esas acciones para apps publicadas en Play).

## Estado (2026-12-08, versión 2.4 / versionCode 6)

Ya hecho:
- [x] `targetSdk 36` (Android 16): Play lo exige a las apps nuevas desde el 31-08-2026.
- [x] Gesto "atrás" adaptado a Android 16 (con targetSdk 36 ya no se llama a `onBackPressed`).
- [x] Aviso con "Aceptar y continuar" antes de mandar al permiso de Acceso al uso (lo pide la política de datos de usuario).
- [x] `bundlePlayRelease` compila. Sin la llave sale **sin firmar** y Play no lo acepta. Con la llave sale firmado.
- [x] Ícono de 512 × 512 y gráfico destacado de 1024 × 500 en `docs/img/`.
- [x] Política de privacidad en `docs/privacidad.html` y `docs/privacy.html`, publicadas en el sitio.
- [x] Textos de la ficha y respuestas a los formularios, más abajo.

Te toca a vos:
- [ ] Cuenta de desarrollador verificada (paso 1).
- [ ] Llave de firma y `keystore.properties` (paso 2).
- [ ] Pegar en Play el enlace a la política de privacidad (paso 5).
- [x] Capturas del teléfono en inglés y en español (paso 7).
- [ ] Prueba cerrada: 12 testers durante 14 días seguidos (paso 8).
- [ ] Probar en el S25 la alarma y una noche real con Acceso al uso.

## 1. Cuenta de desarrollador
- Se crea en https://play.google.com/console. Cuesta un pago único de unos 25 USD y pide verificación de identidad.
- **Cuenta personal nueva:** antes de pedir acceso a producción, hay que hacer una **prueba cerrada con al menos
  12 testers que sigan inscritos 14 días seguidos** (paso 8).

## 2. Llave de firma (una sola vez; guárdala bien)
En una terminal, dentro de esta carpeta. Elegí vos la contraseña. Si perdés el archivo o la contraseña, no vas a
poder actualizar la app.

```
keytool -genkeypair -v -keystore lluvia-release.jks -alias lluvia -keyalg RSA -keysize 2048 -validity 10000
```

Crea `keystore.properties` junto a este archivo. Está en `.gitignore`, igual que `*.jks`; no lo compartas:

```
storeFile=lluvia-release.jks
storePassword=TU_CONTRASEÑA
keyAlias=lluvia
keyPassword=TU_CONTRASEÑA
```

Guarda una copia de `lluvia-release.jks` y de la contraseña fuera de la PC (por ejemplo, en un pendrive y en tu gestor de contraseñas).
Play usa "Firma de apps de Google Play": tu llave sirve para subir, y Google firma lo que llega a los teléfonos.

## 3. Generar el paquete para Play
Desde Git Bash, con el mismo entorno que el build normal (ver `traspaso-lluvia-nocturna.md`):

```
./gradlew clean bundlePlayRelease
```

Sale en `app/build/outputs/bundle/playRelease/app-play-release.aab`. Ese es el archivo que se sube a Play Console.
**Cada subida necesita un `versionCode` mayor** (`app/build.gradle.kts`).

## 4. Ficha de la tienda
Los textos están en **`docs/ficha-play.md`**, en 6 idiomas: inglés (predeterminado), español, alemán, italiano, francés y portugués.
Ese archivo también explica cómo cargarlos en Play Console.

**Categoría:** Salud y bienestar
**Etiquetas sugeridas:** sueño, relajación, ruido blanco, despertador

## 5. Política de privacidad
Está publicada en inglés en https://gabriellimardo.github.io/nightfall-rain/privacy.html y en español en
https://gabriellimardo.github.io/nightfall-rain/privacidad.html (cada una enlaza a la otra). En Play pega la de inglés.
El contacto es la página de "Issues" del repositorio, así no se publica ningún correo.
Pegá el enlace en Play Console → Contenido de la app → Política de privacidad.

## 6. Formularios de "Contenido de la app" (respuestas sugeridas)

| Formulario | Respuesta |
|---|---|
| **Anuncios** | No contiene anuncios. |
| **Acceso a la app** | Todo está disponible sin restricciones (no hay inicio de sesión). |
| **Público objetivo** | 18 años o más. Así no entra en el programa para familias y no hacen falta requisitos extra para menores. |
| **Clasificación de contenido** | Categoría "Todas las demás apps". Responder **No** a todo: violencia, sexo, lenguaje, drogas, apuestas, compras e interacción entre usuarios. Sale "Para todos" o PEGI 3. |
| **Seguridad de los datos** | **No recoge ni comparte datos.** Play considera "recogidos" solo los datos que salen del teléfono. Aquí todo se procesa y se guarda en el dispositivo, así que se marca "No". El reconocimiento de voz lo hace la app del sistema, no esta app. |
| **Apps de salud** | Marcar **Gestión del sueño / seguimiento del sueño**. No usa Health Connect ni sensores. Aclarar que no es un dispositivo médico. |
| **Apps gubernamentales / financieras / noticias** | No. |

### Permisos que piden declaración
- **Servicio en primer plano → Reproducción multimedia** (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`)
  - *Descripción:* "Reproduce sonidos de lluvia continuos para dormir con la pantalla apagada, con un temporizador que lo apaga. También reproduce el tono del despertador."
  - *Impacto si se interrumpe:* "El sonido se cortaría al bloquear el teléfono y la alarma podría no sonar."
  - *Video:* un enlace (YouTube "no listado" o Drive) de unos 30 s. Muestra:
    1. Elegir lluvia, poner 30 min y darle a reproducir.
    2. Bloquear la pantalla: el sonido sigue y aparece la notificación con +15 min y Detener.
    3. Tocar Detener.
- **Alarmas exactas** (`USE_EXACT_ALARM`)
  - *Uso:* la app es un despertador (función principal junto con los sonidos). También inicia la lluvia a una hora programada.
  - Si Play no lo aceptara, se cambia a `SCHEDULE_EXACT_ALARM` y el usuario lo permite en Ajustes (la app ya tiene el botón).
- **Pantalla completa** (`USE_FULL_SCREEN_INTENT`)
  - *Uso:* "Despertador: muestra la alarma con Apagar y Posponer sobre la pantalla de bloqueo." Elegir la función **Alarma**.
- **Acceso al uso** (`PACKAGE_USAGE_STATS`)
  - Es un permiso especial que activa la persona en Ajustes del teléfono. Antes de abrir esos Ajustes, la app muestra un aviso con "Aceptar y continuar".
  - El aviso explica que solo lee cuándo se enciende y apaga la pantalla, para qué lo usa y que nada sale del teléfono.
  - Si Play pregunta por él, se usa ese mismo texto.

### Licencias de audio
Las grabaciones CC BY y CC BY-SA aparecen con autor y licencia en Ajustes › Créditos. No hace falta declararlas en Play.

## 7. Recursos gráficos
- **Ícono 512 × 512:** `docs/img/icono-512.png`.
- **Gráfico destacado 1024 × 500:** `docs/img/grafico-destacado-1024x500.png`.
- **Capturas ya listas (5 por idioma):**
  - Inglés (ficha por defecto, en-US): `docs/img/promo-en/` (1080 × 1920, con título) o `docs/img/capturas-en/` (crudas).
  - Español: `docs/img/promo/` o `docs/img/capturas/`.
  - Alemán, italiano, francés y portugués: si no se suben capturas propias, Play muestra las de la ficha por defecto (inglés).
- **Capturas del teléfono:** mínimo 2, mejor 4 a 6, en vertical. Se sacan con encendido + bajar volumen. Sugeridas:
  1. Inicio sonando, con la cuenta atrás.
  2. Sonidos.
  3. Una mezcla en el editor.
  4. Sueño › Despertador (con "Despertar al final de un ciclo").
  5. Sueño › Anoche, con una noche real.
  6. Estadísticas de sueño con el gráfico.

  Antes de sacarlas, revisá que no se vean notificaciones privadas en la barra de estado.

## 8. Prueba cerrada (cuenta personal nueva)
1. Play Console → Pruebas → **Prueba cerrada** → crear pista → subir el `.aab` firmado.
2. Testers: una lista de correos de Gmail (12 o más; mejor 15 por si alguno se da de baja).
3. Mandales el enlace de inscripción. Tienen que **aceptar e instalar desde Play** y **quedarse inscritos 14 días seguidos**.
4. Pediles que la usen de verdad (una noche con lluvia, probar la alarma). Play mira que haya uso real.
5. A los 14 días: Panel → **Solicitar acceso a producción**. Responder las preguntas sobre la prueba.

Mensaje sugerido para los testers:
> ¡Hola! Estoy publicando una app para dormir con sonidos de lluvia y un despertador. ¿Me ayudas a probarla 14 días?
> 1) Entra en este enlace con tu cuenta de Gmail y toca "Quiero participar": ENLACE
> 2) Instálala desde Play Store.
> 3) Úsala alguna noche y no te salgas de la prueba hasta el DÍA.
> Si algo falla o no se entiende, cuéntamelo. ¡Gracias!

## 8b. Plus y propinas
Solo la versión `play` usa Google Play Billing. La `foss` (GitHub) trae todo incluido y sin compras.
1. Subir primero un AAB con Billing (`bundlePlayRelease`) a **prueba interna**: Play no deja crear productos in-app hasta que hay un AAB con la biblioteca.
2. Configurar el **perfil de pagos** de la cuenta (Play Console → Configuración → Perfil de pagos).
3. Crear en Monetizar → Productos → **Productos integrados**:
   - `plus`: no consumible, ~4,99 USD (pago único).
   - `tip_small`, `tip_medium`, `tip_large`: consumibles, 1 / 3 / 5 USD.
4. Agregar **testers de licencia** (Configuración → Pruebas de licencia) para probar compras sin cobrar.
5. **Seguridad de los datos:** las compras las procesa Google; la app no recopila ni comparte datos. Revisar si Play pide declarar "Historial de compras" y responder en consecuencia.
6. La versión `play` quita los permisos INTERNET y ACCESS_NETWORK_STATE (`app/src/play/AndroidManifest.xml`). Si las compras fallaran en la prueba cerrada, hay que volver a ponerlos y actualizar la política de privacidad y la ficha de Seguridad de los datos.


### Interruptor remoto de Plus (sin internet)
- Mientras el producto `plus` **no esté activo** en Play Console (o no exista), Plus es **gratis para todos** en la versión de Play.
- El día que se **activa** `plus` en Play Console, cada app lo detecta la próxima vez que se abre (la consulta la hace la app de Play Store, no esta app) y Plus pasa a cobrarse.
- Quien ya tenía la app instalada desde antes conserva Plus gratis **30 días** desde que la app vio el cambio, con un aviso en Ajustes › Apoyar. Las instalaciones nuevas no tienen gracia.
- Si se **desactiva** `plus` otra vez, vuelve a ser gratis para todos. Quien ya lo compró lo conserva siempre.
- Sin conexión o sin Play Store no cambia nada: la app se queda en el último estado que vio.
- La versión libre (APK de GitHub / F-Droid) no tiene pagos: Plus siempre incluido.

## 9. Después de publicar
- Las acciones de "Ok Google" (`res/xml/shortcuts.xml`) pueden tardar unos días en activarse.
- Para cada actualización: subir `versionCode` y `versionName`, `./gradlew clean bundlePlayRelease` y subir a la pista que toque.
