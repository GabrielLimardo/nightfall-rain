# Publicar Nightfall Rain en Google Play

Publicarla es lo que permite decir **"Ok Google, pon tormenta en Nightfall Rain"** en una sola frase
(Google solo activa esas acciones para apps publicadas en Play).

## Estado (2026-12-07, versión 2.2 / versionCode 4)

Ya hecho:
- [x] `targetSdk 36` (Android 16): Play lo exige a las apps nuevas desde el 31-08-2026.
- [x] Gesto "atrás" adaptado a Android 16 (con targetSdk 36 ya no se llama a `onBackPressed`).
- [x] Aviso con "Aceptar y continuar" antes de mandar al permiso de Acceso al uso (lo pide la política de datos de usuario).
- [x] `bundleRelease` compila. Sin la llave sale **sin firmar** y Play no lo acepta. Con la llave sale firmado.
- [x] Ícono de 512 × 512 y gráfico destacado de 1024 × 500 en `play/`.
- [x] Política de privacidad en `play/politica-privacidad.html` y publicada en el sitio de la app (ver `play/README.md`).
- [x] Textos de la ficha y respuestas a los formularios, más abajo.

Te toca a vos:
- [ ] Cuenta de desarrollador verificada (paso 1).
- [ ] Llave de firma y `keystore.properties` (paso 2).
- [ ] Pegar en Play el enlace a la política de privacidad (paso 5).
- [ ] Capturas del teléfono (paso 7).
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
./gradlew clean bundleRelease
```

Sale en `app/build/outputs/bundle/release/app-release.aab`. Ese es el archivo que se sube a Play Console.
**Cada subida necesita un `versionCode` mayor** (`app/build.gradle.kts`).

## 4. Ficha de la tienda
**Nombre:** Nightfall Rain

**Descripción corta (máx. 80 caracteres):**
Lluvia para dormir, temporizador y un despertador que respeta tus ciclos.

**Descripción completa:**
Duérmete con el sonido de la lluvia y despierta al final de un ciclo de sueño.

Más de 30 sonidos: lluvia suave, tormentas, lluvia en el techo, en la ventana o en una carpa, grabaciones reales
y ruidos para dormir (rosa, marrón, blanco, ventilador, mar, fogata y grillos).

• Temporizador que apaga el sonido poco a poco.
• Mezclas: combina capas, cada una con su volumen, y guárdalas.
• La lluvia puede empezar sola cada noche a la hora que elijas.
• Despertador con tu tono de alarma favorito: sube de volumen poco a poco, vibra, se puede posponer y suena aunque el móvil esté en silencio.
• Despertar por ciclos: pon la hora máxima y la alarma suena al final del último ciclo de sueño antes de esa hora.
• Calculadora de ciclos: a qué hora acostarte o despertarte, según tu edad.
• Estadísticas de sueño: cuánto dormiste, si te dormiste con la lluvia sonando, despertares, regularidad y deuda de sueño.
• Pantalla negra para dormir, ideal para pantallas OLED.
• Widget, botón en Ajustes rápidos y comandos de voz en español.
• Se detiene si se desconectan los auriculares.

Sin anuncios, sin cuentas y sin internet: todo se queda en tu teléfono.
Las estadísticas de sueño son una estimación según el uso de la pantalla, no un dispositivo médico.

**Categoría:** Salud y bienestar
**Etiquetas sugeridas:** sueño, relajación, ruido blanco, despertador

## 5. Política de privacidad
Está publicada en el sitio de la app (GitHub Pages; el enlace exacto está en `play/README.md`).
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
- **Ícono 512 × 512:** `play/icono-512.png`.
- **Gráfico destacado 1024 × 500:** `play/grafico-destacado-1024x500.png`.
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

## 9. Después de publicar
- Las acciones de "Ok Google" (`res/xml/shortcuts.xml`) pueden tardar unos días en activarse.
- Para cada actualización: subir `versionCode` y `versionName`, `./gradlew clean bundleRelease` y subir a la pista que toque.
