<p align="center">
  <img src="docs/icono-kairos.svg" alt="Icono de Kairós" width="112" height="112">
</p>

<h1 align="center">Kairós</h1>

<p align="center">
  Sigue el precio de tus productos y recibe un aviso cuando bajen.<br>
  Kairós guarda tus productos y el historial en el teléfono.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/C%C3%B3digo%20Android-1.17-6339DB" alt="Código Android 1.17">
  <img src="https://img.shields.io/badge/Android-13%2B-138254" alt="Android 13 o posterior">
  <img src="https://img.shields.io/badge/Idiomas-Espa%C3%B1ol%20%7C%20English-007DA5" alt="Idiomas Español e inglés">
  <img src="https://img.shields.io/badge/Dise%C3%B1ada%20para-Galaxy%20A24-1858AA" alt="Diseñada para Samsung Galaxy A24">
</p>

---

## Video

Mira la app funcionando en el celular: [▶ Ver Kairós en YouTube](https://youtube.com/shorts/d6-wbkuutEc)

---

## Descargar APK

[⬇ Descargar Kairós 1.12 para Android](https://github.com/Franciscaii/Kairos/releases/download/v1.12/Kairos.apk)

Requiere Android 13 o posterior. Si ya tienes Kairós instalado, elige **Actualizar** para conservar tus productos e historial.

Para probar la versión 1.17, sigue los pasos de [compilación](#instalación-y-compilación).

### Novedades de Kairós 1.17

| Pantalla | Cambio |
| --- | --- |
| **Seguimiento** | Toca la foto o la información del producto para abrir su ficha en la tienda dentro de Kairós. |
| **Historial** | La tarjeta **Inicial** muestra el precio registrado al guardar el producto y su fecha en formato `dd/mm/aa`. |
| **Enlace del producto** | El historial muestra la URL en una línea. Toca el icono de copiar para guardar el enlace completo en el portapapeles. |

### Novedades de la APK publicada 1.12

- **Maicao.** Guarda el precio público en línea y muestra la foto de la ficha.
- **Productos ya guardados.** Al abrir **Seguimiento**, Kairós busca las fotos pendientes de Maicao. La búsqueda de fotos es independiente de la revisión de precios.

---


## Funciones

| Pantalla | Qué puedes hacer |
| --- | --- |
| **⚙️ Ajustes** | Abrir la configuración de notificaciones de Android, cambiar el idioma y combinar cinco paletas con los modos Claro, Oscuro o Auto. |
| **Seguimiento** | Añadir productos por enlace HTTPS, filtrar por **Todos** o **Rebajas**, tocar la ficha para abrir la tienda, ver el historial o eliminar un producto con confirmación. |
| **🔍 Buscar** | Usar Google dentro de la app y guardar el producto de la ficha abierta con el botón **+**, que puedes arrastrar. |
| **Historial** | Consultar el precio inicial y el gráfico por semana, mes o año, con precio mínimo, máximo y promedio del período. También puedes copiar la URL del producto. Toca un punto del gráfico para ver esa lectura. |

## Cómo funciona

```mermaid
flowchart LR
    A[Google dentro de la app o enlace HTTPS] --> C[Lector de la ficha]
    B[JobScheduler en segundo plano] --> C
    C --> D{Precio verificable}
    D -->|Sí| E[(SQLite en el teléfono)]
    D -->|No| F[Conservar el último precio válido]
    E --> G[Lista e historial]
    E --> H{Nueva rebaja bajo el precio inicial}
    H -->|Sí| I[Notificación de Android]
```

| Regla | Comportamiento |
| --- | --- |
| **Precio inicial** | Al guardar el producto, Kairós registra el precio detectado y lo conserva como referencia. |
| **Precio de tienda** | Lee JSON-LD, metadatos y formatos específicos de algunas tiendas. Cuando puede identificarlo, prioriza el **precio Internet sin tarjeta**. Puede leer ciertas fichas que cargan el precio con JavaScript. |
| **Revisión automática** | Android programa un ciclo aproximadamente cada **6 horas**, sujeto a la conexión y a las restricciones del sistema. Kairós omite los productos que ya tienen una lectura válida del día, según `America/Santiago`. Si una consulta falla, vuelve a intentarla en otro ciclo. |
| **Aviso de rebaja** | Se genera cuando el precio baja respecto de la última lectura y queda por debajo del inicial. El porcentaje se calcula como `(precio inicial − precio actual) ÷ precio inicial × 100`. |
| **Enlaces y variantes** | Descarta parámetros publicitarios conocidos al detectar duplicados y conserva los que pueden identificar la variante. |

## Tecnologías y estructura

| Componente | Responsabilidad |
| --- | --- |
| **Java 17 y Android SDK** | Interfaz nativa en `MainActivity` y gráfico en `PriceHistoryChart`. |
| **Android WebView** | Búsqueda y navegación en la app. `BrowserPricePage` recupera datos de ciertas fichas renderizadas. |
| **HTTPS y JSON** | `PriceReader` consulta fichas públicas y `StorePages` aplica reglas específicas por tienda. |
| **Fotos de productos** | `ProductImages` descarga imágenes por HTTPS y conserva una caché en memoria. |
| **SQLite** | `PriceStore` guarda productos, precios iniciales, lecturas y rebajas en el dispositivo. |
| **JobScheduler y notificaciones de Android** | `PriceJob` programa las revisiones y emite los avisos. |
| **Gradle Kotlin DSL y Android Gradle Plugin** | Configuración del módulo Android. El script de PowerShell permite compilar y firmar en Windows. |

```text
app/
├── build.gradle.kts          Configuración del módulo Android
└── src/main/
    ├── AndroidManifest.xml   Componentes y permisos
    ├── java/cl/seguimientoprecio/
    └── res/                  Iconos y recursos
compilar-apk.ps1              Compilación y firma local
settings.gradle.kts           Configuración del proyecto Gradle
```

## Instalación y compilación

| Requisito | Versión o detalle |
| --- | --- |
| **Teléfono** | Android 13 o posterior, API 33 como mínimo. |
| **Android SDK** | Plataforma 37 para compilar. La app tiene como objetivo la API 35. |
| **Build Tools** | Versión `36.0.0` para el script de Windows. |
| **Java** | JDK de Android Studio o un JDK compatible con la compilación para Java 17. |

Abre la raíz del proyecto en **Android Studio** o ejecuta desde **PowerShell**:

```powershell
powershell -ExecutionPolicy Bypass -File .\compilar-apk.ps1
```

| Variable de entorno | Parámetro equivalente | Ruta predeterminada del script |
| --- | --- | --- |
| `ANDROID_HOME` | `-Sdk` | `%USERPROFILE%\AppData\Local\Android\Sdk` |
| `JAVA_HOME` | `-Java` | `C:\Program Files\Android\Android Studio\jbr` |

1. El script genera `Seguimiento-de-precios.apk` en la raíz. Copia el APK al teléfono y ábrelo. Android puede pedir autorización para instalar desde el gestor de archivos.
2. Si actualizas una instalación existente, firma con la misma clave y elige **Actualizar** para conservar los productos e historial.
3. Abre Kairós al menos una vez para programar la revisión y concede el permiso de notificaciones si quieres recibir alertas.

> **Firma local:** el script genera `build/seguimiento-debug.jks` si todavía no existe. Guarda esa clave en privado si vas a compilar actualizaciones de la misma instalación.

## Uso rápido

| Si tienes… | Pasos |
| --- | --- |
| **El nombre del producto** | Ve a **Buscar**, abre la ficha de la tienda y toca **+**. Al guardarse, verás la confirmación y podrás seguir navegando por la misma ficha. |
| **El enlace directo** | Pega la URL en **Seguimiento** y toca la **flecha amarilla**. Cuando se guarda el producto, el campo se vacía y aparece la confirmación. |
| **Un producto ya guardado** | Abre **Ver historial** en su tarjeta. Usa **Rebajas** para mostrar solo los productos cuyo precio está por debajo del inicial. |

## Consideraciones

- Usa la **ficha pública de la variante exacta**. La disponibilidad, la región, el inicio de sesión o las restricciones de la tienda pueden afectar la lectura.
- Si Kairós no puede verificar el precio, conserva el último valor registrado. Una consulta fallida no se convierte en una rebaja.
- Las revisiones pueden ejecutarse con la pantalla apagada. Si usas **Forzar detención** en Android, vuelve a abrir Kairós para reanudarlas.

## Créditos

Gracias a **D4Vinci y a quienes contribuyen a Scrapling**, proyecto que sirvió como referencia para la extracción de datos de fichas HTML. Kairós implementa su propio lector nativo para Android. [Ver Scrapling](https://github.com/D4Vinci/Scrapling)
