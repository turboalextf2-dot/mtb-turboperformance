# MTB Android nativa

Proyecto Android en Kotlin, con interfaz y formularios nativos (sin WebView). Requiere Android Studio con Android SDK 35 y JDK 17.

## Abrir y compilar

1. Abre esta carpeta `android/` con Android Studio y espera la sincronización de Gradle.
2. Acepta la instalación de Android SDK Platform 35 y Build Tools que solicite el IDE.
3. Usa **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. APK de depuración: `app/build/outputs/apk/debug/app-debug.apk`.

## Conectar con el backend Flask

Enciende Flask en la computadora con `python app.py`. Conecta el teléfono y la computadora a la misma Wi-Fi. En la app, pulsa **API** e introduce la IP local de la computadora, por ejemplo `http://192.168.1.25:5000` (encuentra la IP con `ipconfig` en Windows). No uses `localhost` en el teléfono: localhost apuntaría al propio teléfono. También puedes usar la URL HTTPS de un despliegue en la nube.

La aplicación nativa ofrece consulta/búsqueda, alta, edición, borrado y escaneo QR/código de barras mediante Google Code Scanner (Google Play Services). El escáner puede requerir que Google Play Services descargue su módulo la primera vez.

Para instalar el APK de depuración en el teléfono, transfiere el archivo `app-debug.apk`, ábrelo y permite **Instalar apps desconocidas** para la app desde la que lo abriste. Este APK es para pruebas y no está firmado para distribución pública.

## Permisos / red

Sólo solicita Internet. Para probar con el servidor local se habilitó HTTP sin cifrar en la app; úsalo únicamente en una red privada de confianza. Para producción, usa HTTPS y guarda secretos sólo en la configuración del servidor.
