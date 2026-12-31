# MiCoche

App de Android para llevar el control de tus coches: repostajes, mantenimiento, vencimientos y gastos. Los datos se
guardan solo en el móvil.

- **Repostajes** con consumo de lleno a lleno. Se pueden rellenar con fotos del surtidor o del tique y del cuadro.
- **Eléctricos e híbridos enchufables**: recargas en kWh, con su consumo y su precio aparte de los del combustible.
- **Importación de Fuelio** desde su copia CSV (km y litros).
- **Taller en 3D**: al tocar un mantenimiento, el vehículo gira y señala la parte de la que se trata. Hay moto y diez
  tipos de coche. Si el tuyo está entre los [27 con modelo propio](modelos/README.md), basta con poner marca y modelo: se
  baja de este repositorio la primera vez y se queda en el móvil. Al editar el vehículo se ve cómo queda y se puede elegir otro.
- **Mantenimiento** por km o por meses, y avisos de ITV, seguro e impuesto, también con pagos fraccionados. Neumáticos y
  pastillas, por ejes o todos a la vez.
- **Estadísticas** de consumo, precio y gasto, por año.
- **Dónde he aparcado**, con vuelta al coche en la app de mapas.
- **Gasolineras baratas** con los precios del Ministerio, y tus favoritas.
- **Lectura de facturas** de taller, en foto o PDF, para rellenar el mantenimiento.
- **Imágenes** en el historial de mantenimiento: facturas, piezas…
- **Copia de seguridad** en un archivo, con las imágenes.

## ¿No está tu coche?

[Pídelo en una issue](https://github.com/damagr/MiCoche/issues/new?template=pedir-coche.yml) con el enlace a un modelo de Sketchfab que nos sirva: descargable, con licencia CC BY o CC0,
hecho por quien lo publica y no sacado de un juego. [Aquí están los requisitos completos](modelos/README.md#pedir-un-coche).
Mientras tanto, la app usa uno genérico de su tipo.

## Compilar

Requiere JDK 21 y el SDK de Android 37. Funciona desde Android 8.0.

```bash
./gradlew testDebugUnitTest   # pruebas
./gradlew installDebug        # instala en el móvil conectado
```

## Publicar

Sube `appVersion` en `app/build.gradle.kts` y haz push a `main`: GitHub Actions pasa las pruebas, firma el APK y crea la
release, de la que se actualiza la propia app. El repositorio debe ser público y necesita dos secretos:

- `KEYSTORE_BASE64`: el almacén de claves en base64. El alias debe ser `micoche`.
- `KEYSTORE_PASSWORD`: su contraseña, la misma para la clave.

## Licencia

[MIT](LICENSE). Los vehículos en 3D (CC BY 4.0), three.js (MIT) y la letra JetBrains Mono (SIL OFL) tienen la suya: ver `licenses/`.
