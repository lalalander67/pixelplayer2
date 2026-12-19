# PixelPlayer

Reproductor de audio, video y fotos para Android con estética pixelada tipo Windows 98 (fondo negro, marcos blancos, fuente monoespaciada VT323) y colores personalizables.

## Cómo obtener el APK

### Opción A: GitHub Actions (sin instalar nada)
1. Crea un repositorio nuevo en GitHub y sube todo el contenido de esta carpeta (incluida `.github`).
2. Ve a la pestaña **Actions**, abre **Build APK** y espera a que termine (unos 5 a 10 minutos).
3. Descarga el artefacto **PixelPlayer-APK**, descomprímelo y pasa `app-debug.apk` al teléfono.

### Opción B: Android Studio
1. Abre esta carpeta con Android Studio (versión reciente) y espera la sincronización de Gradle.
2. Menú **Build > Build APK(s)**. El archivo queda en `app/build/outputs/apk/debug/app-debug.apk`.

### Instalar
Abre el APK en el teléfono y permite "Instalar apps de origen desconocido" para ese navegador o gestor de archivos.

## Qué incluye
- Menú: AUDIO, VIDEO (incluye GIFs), FOTO, PLAYLISTS (solo audio/video) y CARPETAS (tipos mezclados). Los álbumes de fotos están dentro de FOTO.
- Un mismo archivo puede estar en varias listas sin duplicarse (se guarda una referencia).
- Info del archivo (nombre, peso, formato, fecha, dimensiones, duración; "N/A" si falta) y renombrar.
- Guarda el punto donde te quedaste (barra de color bajo la miniatura).
- Reproductor de audio estilo Spotify, en segundo plano, con notificación y pantalla bloqueada.
- Fotos con zoom, flotantes dentro de la app y sobre otras apps (pellizco para cambiar tamaño).
- Widget de fotos: foto fija, carpeta o álbum, con intervalo configurable (mínimo 15 min).
- Ajustes: color de etiquetas, texto, acento, marcos, fondo y letras del reproductor.
