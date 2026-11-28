# Kairós

Kairós es una app Android para guardar productos de tiendas en línea, seguir su precio y recibir avisos de rebaja. Guarda los productos y su historial en el teléfono y consulta las fichas directamente desde el dispositivo.

**Android 13 o posterior** · **Español e inglés** · **Pensada para el Samsung Galaxy A24**

## Funciones

| Pantalla | Qué puedes hacer |
| --- | --- |
| **⚙️ Ajustes** | Abrir la configuración de notificaciones de Android, cambiar el idioma y combinar cinco paletas con los modos Claro, Oscuro o Auto. |
| **Seguimiento** | Añadir productos por enlace HTTPS, filtrar por **Todos** o **Rebajas**, abrir la tienda, ver el historial o eliminar un producto con confirmación. |
| **🔍 Buscar** | Usar Google dentro de la app y guardar el producto de la ficha abierta con el botón **+**, que puedes arrastrar. |
| **Historial** | Consultar el precio inicial y el gráfico por semana, mes o año, con precio mínimo, máximo y promedio del período. Toca un punto del gráfico para ver esa lectura. |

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
| **HTTPS y JSON** | `PriceReader` consulta fichas públicas y `StorePages` aplica reglas específicas por tienda. Scrapling sirvió de referencia para el enfoque de extracción HTML y la implementación es nativa. |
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
