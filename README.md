# Sofá TV

Reproductor IPTV propio para **Nvidia Shield** y **Xiaomi** (Android TV 8+), pensado
para manejarse con el mando y con lo mínimo de configuración.

## Qué hace

- **Secciones:** TV en directo, Deportes, Películas, Series, Favoritos, Buscar y Adultos.
- **Tus listas:** la app no trae canales. Los servidores vienen fijados (editables en «avanzado» desde la web) y tú solo pones **usuario y contraseña**, los mismos para la lista con VPN y sin VPN.
- **Actualización por web:** las listas se descargan del servidor y se refrescan solas cada 6 h, más un botón para actualizar al momento.
- **Dos listas según la VPN:** una «principal» y una «con VPN». En automático, al activar la VPN se carga la lista con VPN y, al apagarla, la principal. La lista con VPN nunca se reproduce sin VPN.
- **VPN de dos maneras** (elige en Ajustes):
  - *VPN interna:* Surfshark va dentro de la app con sus archivos WireGuard, solo para esta app.
  - *Abrir la app de Surfshark:* el botón abre Surfshark (donde usas tu código de activación); conectas allí y Sofá TV detecta la VPN y cambia de lista.
- **Favoritos** en carpetas, comunes a las dos listas (pulsación larga de OK sobre un contenido).
- **Adultos** oculto tras un PIN que puedes crear y cambiar; su contenido **nunca** aparece en el buscador del resto de secciones.
- **Ficha de películas y series:** carátula, sinopsis, reparto y valoración (vía la API de Xtream de tu proveedor).
- **Audio y subtítulos:** elige pista con el botón MENÚ del mando durante la reproducción.
- **Configuración en el propio aparato:** en Ajustes puedes escribir usuario y contraseña a mano e importar el archivo .conf de la VPN, sin QR (ideal si instalas la app en el móvil).
- **Configuración desde el móvil (para la tele):** Ajustes muestra un QR; abres esa web en el móvil y rellenas las listas y subes los archivos .conf sin teclear con el mando.

## Compilar el APK

No necesitas instalar nada: el proyecto trae el *wrapper* de Gradle.

```bash
./gradlew :app:assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

O, sin ordenador: sube el proyecto a GitHub y la Action incluida
(`.github/workflows/build.yml`) lo compila y te deja el APK descargable.

## Instalar en la Shield o la Xiaomi

1. Copia el APK al televisor (Downloader, una memoria USB o `adb install app-debug.apk`).
2. Permite instalar apps de orígenes desconocidos cuando lo pida.
3. Abre Sofá TV → Ajustes → *Configurar desde el móvil* y escanea el QR.

## La VPN de Surfshark como dispositivo

La *VPN interna* usa la vía oficial de Surfshark para **añadir un dispositivo**:
en surfshark.com → VPN → Manual setup → WireGuard generas una clave (así queda
registrado como una conexión/dispositivo de tu cuenta) y descargas un archivo .conf
por país. Esos archivos se suben desde el móvil (QR) y se guardan **cifrados** en el televisor.

El *código de activación* de 8 dígitos pertenece a la app nativa de Surfshark y es
un sistema cerrado suyo; por eso, si prefieres esa vía, usa el modo **«Abrir la app
de Surfshark»**: conectas con tu código en su app y Sofá TV cambia de lista al detectar la VPN.

## Núcleo probado

La lógica (listas M3U/Xtream, orden por contenido, deportes, favoritos, PIN, elección
de lista según VPN, archivos WireGuard) está cubierta por pruebas:

```bash
./gradlew :app:testDebugUnitTest
```
