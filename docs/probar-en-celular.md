# Probar la app en un celular real

El emulador no sirve para escanear documentos (su cámara es virtual). En un celular real la cámara y el
lector de texto funcionan igual que en producción. Hay dos formas de conectar el celular al backend que corre
en el computador; la del **cable** es la más sencilla.

## Preparar el celular (una vez)

1. Ajustes → Acerca del teléfono → toca 7 veces «Número de compilación» para activar las opciones de desarrollador.
2. Ajustes → Opciones de desarrollador → activa **Depuración USB**.
3. Conecta el cable al computador y acepta «¿Permitir depuración USB?» en el celular. En Windows, si Android Studio
   no ve el dispositivo, instala el controlador USB de la marca (Samsung, Xiaomi, etc.).
4. En Android Studio, arriba aparece el celular en la lista de dispositivos.

## Opción A · Cable USB (recomendada, no depende de la red)

1. Con Docker activo (`docker compose up -d`), en una terminal del computador:

   ```
   adb reverse tcp:3000 tcp:3000
   ```

   (`adb` está en `C:\Users\TU_USUARIO\AppData\Local\Android\Sdk\platform-tools\`; también puedes abrirlo desde
   la terminal de Android Studio.) Con esto, `localhost:3000` en el celular llega al backend del computador.
2. En `android/local.properties` agrega:

   ```
   sigep.api.url=http://localhost:3000/
   ```

3. En Android Studio: **File → Sync Project with Gradle Files** y ejecuta en el celular.
4. Si desconectas el cable o reinicias el celular, repite el comando `adb reverse`.

## Opción B · Wi-Fi (sin cable)

1. Celular y computador en **la misma red Wi-Fi** (algunas redes de universidades o de invitados aíslan los equipos y no funcionan).
2. Averigua la IP del computador: en Windows, `ipconfig` → «Dirección IPv4» del adaptador Wi-Fi (ej. `192.168.1.25`).
3. Permite el puerto 3000 en el firewall de Windows (PowerShell como administrador):

   ```
   New-NetFirewallRule -DisplayName "SIGEP backend" -Direction Inbound -Protocol TCP -LocalPort 3000 -Action Allow
   ```

4. Comprueba desde el navegador **del celular**: `http://192.168.1.25:3000/` debe responder el mensaje del backend.
5. En `android/local.properties` agrega `sigep.api.url=http://192.168.1.25:3000/` (con tu IP), sincroniza y ejecuta.
6. En Android 17 la app pide el permiso «dispositivos en la red local»: acéptalo, o no podrá conectarse.

## Después

- Para volver al emulador, borra la línea `sigep.api.url` de `local.properties` (o déjala comentada con `#`) y sincroniza.
- `local.properties` es propio de cada computador y no se sube a GitHub.
- Para escanear: Casos → Registrar paciente → **Escanear documento**. Mejor con buena luz, el documento plano y sin reflejos.
  Prueba con tu propio documento; la imagen se lee en el teléfono y no se guarda.
