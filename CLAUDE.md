# Reglas de trabajo (ModaMod)

- Hablar en español rioplatense.
- Hablar antes de implementar: contar el plan y esperar el OK.
- No dibujar assets (texturas, íconos): dejar un provisorio copiado y el prompt en `docs/prompts_iconos.md`.
- Con cada cambio, actualizar este archivo y `docs/manual/MANUAL.md` (y el `CHANGELOG.md`).
- Compilar en la nube: `java -Xmx64m -Xms64m -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain build -x test` (`./gradlew` no anda en el contenedor). No compilar ni empujar sin que se pida.
- Después de agregar o cambiar recetas: `python scripts/generar_logros_recetas.py` (y no commitear logros ajenos que cambie).

## Notas de arquitectura
- `Variante.Cuello` viaja por red y se guarda por ordinal: los valores nuevos van AL FINAL.
- Los cuellos cuadrado, corazón, camisa, redondo, caídos y tiradores no tienen texturas propias: se recortan en runtime de la
  textura del redondo (`sublimadora/CuelloRecorte`); por eso `EstampaTextures.cuerpoEstampado` no puede tomar el atajo de
  "remera blanca lisa = textura de fábrica" con esos cuellos (2026-11-29). Un cuello recortado nuevo toca `CuelloRecorte`, `Variante.claveBase()`,
  `IconoPrenda.plantillaDe`, `ModItems` (molde), `Modamod` (pestaña creativa), lang es_ar/en_us, modelo, receta y logro.
- **Tiradores** (2026-11-25): `CuelloRecorte.recortarTiradores`; peto con la curva de `DelantalForma.PETO`, tiras de 2
  texeles, escote de 3 filas adelante y 6 atrás, sisa de 5 filas en los costados. Ícono provisorio (copia del cuadrado).
- **Medición de memoria** (2026-11-29): `client/MemoriaMod` escribe cada 30 s `<juego>/modamod_debug/memoria.csv` (memoria
  comprometida del proceso, buffers directos, heap, imágenes nativas vivas, cachés del mod, FPS); se apaga con
  `-Dmodamod.memoria=false`. `render/ContadorImagenes` + `mixin/NativeImageMemoriaMixin` cuentan TODAS las `NativeImage`
  vivas (fuera del heap, no las ve la JVM). Comandos: `/modamoddebug memoria`, `... memoria sitios`, `... memoria rastrear`, `... memoria lwjgl`
  (rastrear guarda el lugar del código que creó cada imagen; arranca apagado porque recorre la pila). `PerfHud` muestra las
  mismas cifras. El mixin tiene `require = 0`: si cambian las firmas de `NativeImage` no cuenta pero el juego arranca.
- **Contador de imágenes** (2026-11-29, fase 2): `NativeImage` tiene DOS constructores que reservan (el privado con
  puntero, para PNG leídos, y el público `(Format,int,int,boolean)`); el mixin engancha los dos. Antes solo el privado y
  `imagenes_mb` daba negativo.
- **Control remoto para pruebas** (2026-11-29): con `-Dmodamod.control=true`, `MemoriaMod` ejecuta cada segundo las líneas
  de `<juego>/modamod_debug/comandos.txt` como comandos de chat (cliente y mundo) y borra el archivo; las respuestas
  quedan en `latest.log`. Así Claude prueba en el juego sin mouse (`/setblock` de maniquíes, `/tp`, `/modamoddebug ...`).
  Con el juego en segundo plano hace falta F3+P (no pausar al perder el foco).
- Memoria nativa: los buffers de render (LWJGL, `jemalloc.dll`) no los cuenta NMT. Para separar fuga de retención de jemalloc:
  correr una vez con `-Dorg.lwjgl.system.allocator=system` y comparar la curva de `comprometida_mb`.
- **Fuga de memoria del cuerpo base** (2026-11-29, ~3 GB/min con shaders, cerraba el juego a ~37 GiB): la recarga de
  recursos cerraba las imágenes base y `CuerpoBaseTextures.MASCARAS` las seguía devolviendo cerradas; `componer` fallaba
  después de reservar la imagen, el `catch` de `deTono` la perdía sin cerrarla y se reintentaba en cada cuadro. Arreglo:
  `CuerpoBaseTextures.limpiar()` desde `ClothingTextureCache.limpiarCache()`, `componer` cierra la imagen si falla y el
  error se loguea una vez. Regla: toda caché estática que guarde una `NativeImage` de `imagenBase` se vacía en
  `limpiarCache()`, y ningún `catch` traga un error con una `NativeImage` reservada sin cerrarla. Nunca guardar en una
  caché la `NativeImage` de una textura ajena (copiarla). Fase 1 de fugas (2026-11-29): `SkinTextureAccess`,
  `ComposedSkin`, `PatronGenerador` (tope 96, protege lo usado hace <20 s) y `EstampaTextures` se vacían en `limpiarCache()`. Se encontró con WPR
  (jemalloc pedido desde Java) y luego el DebugAllocator de LWJGL. `/modamoddebug memoria lwjgl` (con
  `-Dorg.lwjgl.util.DebugAllocator=true`) escribe `modamod_debug/lwjgl_por_pila.txt` con lo que sigue sin liberar, por pila.
