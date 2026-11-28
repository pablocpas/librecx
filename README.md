# LibreCX

**LibreCX** es un explorador de archivos moderno y de código abierto para Android (Apache 2.0) diseñado con **paridad técnica y de flujo de trabajo respecto a Cx File Explorer 2.8.3**, completamente reescrito con **Kotlin 2.4**, **Jetpack Compose**, **Material 3**, **Media3 ExoPlayer**, **SMBJ**, **JSch**, **Zip4j**, **Apache Commons Compress** y las recomendaciones actuales de Google para Android (API 37).

Sin anuncios, sin rastreadores y sin telemetría.

## Arquitectura UI/UX inspirada en CX Explorer (Material 3)

- **Inicio fiel a CX (`HomeScreen`)**:
  - **Carrusel superior deslizable** con indicador de puntos: anillo donut circular (`PieProgressRing`) con desglose de Imágenes/Audio/Vídeos + botón *Analizar*, tarjetas de *Visitados recientemente* y estado activo (FTP / permisos).
  - **Barra superior de 3 pestañas (`Local` · `Biblioteca` · `Red`)** sincronizada con `HorizontalPager` deslizable y *Pull-to-Refresh*.
  - Cuadrículas limpias de 3 columnas con superficies tonales Material 3, modo claro/oscuro/sistema y **Material You (Color dinámico)**.
- **Explorador de archivos profesional (`FileBrowserScreen`)**:
  - **PathBar completa**: botón subir nivel (`↑`), *breadcrumbs* clicables, espacio libre y mini indicador circular.
  - **Casillas de selección a la derecha** en cada fila para selección instantánea con una mano, + **Seleccionar todo** y **Seleccionar rango**.
  - **Panel de Vista y Ordenación** en `ModalBottomSheet` (Lista detallada, Lista compacta, Cuadrícula 2/3/4 columnas, ocultar nombres en cuadrícula, miniaturas de fotos y vídeos, ocultos, carpetas primero).
  - **Barra inferior contextual de 5 acciones**: `Copiar` · `Mover` · `Renombrar` (individual o **Renombrado en lote** con vista previa, `[Nombre]`, `[Número]`, `[Número fijo]`, dígitos, buscar y reemplazar) · `Eliminar` (Papelera o definitivo) · `Más` (Compartir, **Comprimir y compartir**, Comprimir con contraseña AES-256, Extraer, Ocultar/Mostrar, Abrir con, Abrir como, Abrir ubicación, Favoritos, Copiar ruta, Propiedades con **MD5 / SHA-1 / SHA-256 / EXIF**).
  - **Barra inferior de Pegar** (`Cancelar` · `Carpeta` · `Pegar (N)`) con **diálogo de resolución de conflictos** (*Sobrescribir*, *Si es más reciente*, *Renombrar*, *Omitir* + *Aplicar a todos*) y diálogo de progreso en vivo.
  - **Búsqueda avanzada** con *Todas las subcarpetas* y **filtros por Tipo, Fecha y Tamaño**.

## Paridad técnica y librerías modernas

| Área | Implementación en LibreCX |
|---|---|
| **Red local y servidores** | **SMB2/SMB3** (`com.hierynomus:smbj`), **SFTP** (`com.github.mwiede:jsch` con contraseña o clave privada + passphrase), **FTP y FTPS (AUTH TLS)**, **WebDAV** (`OkHttp 5` con soporte HTTPS y certificados autofirmados), **Nube vía Android SAF** y escáner de red Wi-Fi (LAN) |
| **Acceso desde PC** | Servidor FTP RFC-959 integrado (`EmbeddedFtpServer` + `FtpServerService`) con pantalla dedicada, URL copiable, puerto configurable, anónimo o contraseña aleatoria y modo solo lectura |
| **Compresión y archivos** | **ZIP** con cifrado **AES-256** (`zip4j`), **7Z (LZMA2)**, **TAR**, **TAR.GZ/TGZ**, **TAR.BZ2**, **TAR.XZ**, **GZ**, **BZ2**, **XZ** (`commons-compress` + `tukaani:xz`) con protección *Zip Slip* |
| **Apps integradas** | **Reproductor de vídeo y música** con **Google Media3 ExoPlayer** (velocidad 0.5x–2x, doble toque ±10s, lista de pistas, aleatorio/repetir), **Visor de imágenes** (zoom, rotar, presentación y **EXIF** con `androidx.exifinterface`), **Editor de texto/código** (buscar con contador, word wrap, fuente, UTF-8/ISO-8859-1/UTF-16) |
| **Gestor de Apps** | 3 pestañas (*Instaladas*, *Todas*, *APKs*), iconos reales con `PackageManager`, respaldo de APKs individual o en lote, seleccionar rango, abrir, info y desinstalar |
| **Analizador y Papelera** | Gráficas de uso, carpetas más grandes con barras proporcionales, archivos grandes, duplicados exactos por **SHA-256**, temporales y carpetas vacías; Papelera real con restauración segura |

## Compilación y pruebas

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```
