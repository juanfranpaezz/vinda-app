# Probar VINDA Mobile — Android e iOS

## Verificación rápida (que todo funcione)

1. **Servidor Expo**
   - En `mobile/`: `npm start` (o `npx expo start`).
   - En la terminal debe aparecer el **código QR** y la URL tipo `exp://192.168.x.x:8081`. Si no ves el QR, asegurate de que la ventana de la terminal no esté minimizada y que no haya errores de Metro (red, puerto 8081 libre).
2. **Probar en celular**
   - Mismo Wi‑Fi que la PC → abrí **Expo Go** y escaneá el QR (o entrá a la URL que muestra Metro). La app debería cargar.
3. **Si la app no carga**
   - Revisá que el backend esté arriba si vas a hacer login/turnos. En dispositivo físico configurá `EXPO_PUBLIC_API_URL` en `mobile/.env` (ver más abajo).
   - Errores de red en la app: comprobá firewall/antivirus que no bloqueen 8081; que la IP que muestra Metro sea la correcta para tu red.

---

## Opción rápida (sin emulador): Expo Go en el celular

1. Instalá **Expo Go** en tu teléfono: [Android](https://play.google.com/store/apps/details?id=host.exp.exponent) o [iOS](https://apps.apple.com/app/expo-go/id982107779).
2. En la PC, desde la carpeta `mobile`:
   ```bash
   npm start
   ```
3. Escaneá el **código QR** con la cámara (iOS) o con la app Expo Go (Android).
4. El celular y la PC deben estar en la **misma red Wi‑Fi**. Si el backend corre en `localhost`, en Android usá la URL que muestra Metro (ej. `exp://192.168.x.x:8081`).

**Backend en local:** En `src/utils/constants.ts` Android usa `10.0.2.2:8080` para el emulador; para **dispositivo físico** en la misma red, conviene poner la IP de tu PC (ej. `http://192.168.1.10:8080`) o usar un túnel (ngrok) si no están en la misma red.

---

## Android — Emulador en Windows

### Requisitos

1. **Android Studio**  
   - Descarga: https://developer.android.com/studio  
   - En la instalación, marcá **Android Virtual Device (AVD)**.

2. **Variables de entorno (Windows)**  
   - `ANDROID_HOME` = carpeta del SDK, típicamente:
     ```
     C:\Users\TU_USUARIO\AppData\Local\Android\Sdk
     ```
   - En **PATH** agregar:
     - `%ANDROID_HOME%\platform-tools`
     - `%ANDROID_HOME%\emulator`

3. **Crear un AVD**  
   - En Android Studio: **More Actions** → **Virtual Device Manager** → **Create Device**.  
   - Elegí un dispositivo (ej. Pixel 6), descargá una imagen del sistema (ej. API 34) y terminá el asistente.

### Ejecutar la app en el emulador

1. Iniciá el emulador desde Android Studio (Play en el AVD) o desde consola:
   ```bash
   %ANDROID_HOME%\emulator\emulator -avd NOMBRE_AVD
   ```
2. En la carpeta `mobile`:
   ```bash
   npm start
   ```
3. En la terminal de Expo, apretá **`a`** (o **Shift+A** para elegir dispositivo).  
   La app se abre en el emulador.

**Alternativa:** `npx expo run:android` construye y ejecuta en el emulador/dispositivo conectado (requiere el SDK configurado).

---

## iOS — En Windows

El **simulador de iOS solo corre en macOS**. En Windows no podés abrir el simulador.

Opciones:

1. **iPhone físico con Expo Go** (recomendado): mismo Wi‑Fi que la PC, `npm start` en `mobile`, escaneás el QR con la cámara y se abre en Expo Go.
2. **Mac**: en la Mac, `npx expo start` y luego **`i`** en la terminal para abrir el simulador iOS.
3. **Servicios en la nube** (Mac remoto / CI) para builds o pruebas en simulador, si más adelante lo necesitás.

---

## Resumen de comandos (desde `mobile/`)

| Objetivo              | Comando              |
|-----------------------|----------------------|
| Servidor dev + QR     | `npm start`          |
| Abrir en Android     | Con emulador encendido: en la terminal de Expo, `a` |
| Abrir en iOS (Mac)   | En la terminal de Expo, `i` |
| Solo web              | `npm run web`        |

---

## Si la API no responde (login, turnos, etc.)

- Con **emulador Android**: la app usa `10.0.2.2:8080` para hablar con el backend en tu PC.
- Con **dispositivo físico**: el backend debe ser accesible por la IP de tu PC. Creá en la carpeta `mobile` un archivo **`.env`** con:
  ```
  EXPO_PUBLIC_API_URL=http://TU_IP_PC:8080
  ```
  (reemplazá `TU_IP_PC` por la IP de tu computadora en la red Wi‑Fi, ej. `192.168.1.10`). Reiniciá `npm start` después de cambiar `.env`.

---

## Checklist: configurar emulador Android (Windows)

- [ ] Instalar Android Studio desde https://developer.android.com/studio (incluir AVD).
- [ ] Definir `ANDROID_HOME` = `C:\Users\TU_USUARIO\AppData\Local\Android\Sdk`.
- [ ] Agregar al PATH: `%ANDROID_HOME%\platform-tools` y `%ANDROID_HOME%\emulator`.
- [ ] Abrir Android Studio → More Actions → Virtual Device Manager → Create Device (ej. Pixel 6, API 34).
- [ ] Iniciar el emulador (Play en el AVD).
- [ ] En `mobile/`: `npm start`; en la terminal de Expo apretar **`a`**.
