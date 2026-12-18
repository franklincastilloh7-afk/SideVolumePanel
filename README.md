# Panel de volumen lateral (Android)

Reemplaza el panel de volumen del sistema por un control lateral estilo Material:

- **Compacto** (al pulsar las teclas de volumen): píldora en el borde derecho con botón de timbre
  (normal / vibración / silencio), slider vertical, acceso a subtítulos y botón para expandir.
- **Expandido**: tarjeta con sliders de multimedia, llamada, tono, notificaciones y alarma,
  chip del dispositivo Bluetooth conectado, ajustes de sonido, botón de micrófono y subtítulos.

## Cómo funciona

Un `AccessibilityService` con `flagRequestFilterKeyEvents` intercepta las teclas de volumen y las
consume (el sistema ya no muestra su panel). El volumen se ajusta con `AudioManager` sin la bandera
`FLAG_SHOW_UI` y el panel se dibuja como overlay `TYPE_ACCESSIBILITY_OVERLAY`
(no necesita el permiso «Mostrar sobre otras apps»).

## Compilar

### Opción A: GitHub Actions (sin instalar nada)
1. Sube este proyecto a un repositorio de GitHub (rama `main`).
2. Ve a **Actions → Build APK**; al terminar, descarga el APK desde **Artifacts**.

### Opción B: Android Studio
Abre la carpeta del proyecto, deja que sincronice Gradle y pulsa **Run**.
(Para generar el wrapper: `gradle wrapper --gradle-version 8.9`).

## Activar

1. Instala el APK y abre la app.
2. **Abrir ajustes de accesibilidad → Panel de volumen lateral → Activar.**
3. Android 13+ con APK instalado a mano: Ajustes → Aplicaciones → la app → ⋮ →
   **Permitir ajustes restringidos**, y vuelve a intentar el paso 2.
4. Opcional: concede acceso a «No molestar» para poder usar el modo silencio total desde el botón del timbre.
5. En Realme/ColorOS conviene desactivar la optimización de batería de la app y permitir el inicio automático,
   o el sistema puede cerrar el servicio.

## Estructura

```
app/src/main/java/com/example/sidevolume/
├── MainActivity.kt                 # pantalla de estado y accesos a ajustes
├── VolumeAccessibilityService.kt   # intercepta teclas de volumen
├── VolumePanelController.kt        # overlay compacto/expandido y lógica de volumen
└── VolumeSliderView.kt             # slider vertical dibujado con Canvas
```

## Personalizar

- Colores: constantes `BLUE_*` (compacto) y `DARK_*` (expandido) al final de `VolumePanelController.kt`.
- Tamaños y radios: `VolumeSliderView.kt` y los `dp(...)` de `buildCollapsed()` / `buildExpanded()`.
- Tiempo de auto-ocultado: `scheduleHide()`.
- Posición: `Gravity.END or Gravity.CENTER_VERTICAL` en `render()` (usa `Gravity.START` para el lado izquierdo).

## Limitaciones conocidas

- No funciona con la pantalla apagada (Android no entrega teclas a los servicios de accesibilidad).
- Subtítulos: abre los ajustes de subtítulos; el interruptor directo de Live Caption no es accesible a apps de terceros.
- Poner el tono/notificaciones a 0 puede requerir acceso a «No molestar» en algunos dispositivos.
