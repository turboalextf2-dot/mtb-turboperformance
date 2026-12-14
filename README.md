# MTB · TurboPerformance

Aplicación web móvil (PWA) para registrar, buscar, actualizar y eliminar activos de la empresa por etiqueta o número de serie. Está pensada para instalarse desde Chrome en Android y funciona con una API REST Flask.

## Aplicación Android nativa

También se incluye el proyecto Android Kotlin en [android/README.md](android/README.md). La app nativa implementa CRUD, búsqueda, escaneo con Google Code Scanner y configuración de la URL de la API. Se compila como APK de depuración desde Android Studio; revisa esa guía para conectar el teléfono al servidor y transferir el APK.

## Ejecutarla en la computadora

1. Instala Python 3.10 o superior.
2. Desde esta carpeta, instala las dependencias con `pip install -r requirements.txt`.
3. Inicia el servicio con `python app.py`.
4. Abre `http://localhost:5000`. La base SQLite se crea en `datos/mtb.db` y se cargan tres activos de demostración la primera vez.

## Abrirla en Android

Conecta el teléfono y la computadora a la misma red Wi-Fi. Inicia la app y abre `http://IP-DE-TU-PC:5000` en Chrome Android. Para obtener la IP local de Windows, ejecuta `ipconfig` y busca la dirección IPv4. Este modo sirve para probar la interfaz y las operaciones CRUD.

Para **instalarla como PWA** o **usar la cámara**, publícala en Azure App Service con HTTPS y abre esa dirección en Chrome Android; esas funciones requieren un origen seguro. En Chrome usa el menú ⋮ → **Instalar aplicación**. Mientras se prepara el despliegue, la búsqueda manual por número de serie o etiqueta funciona en la red local.

## Operaciones REST

| Método | Endpoint | Acción |
|---|---|---|
| GET | `/api/activos?q=texto` | Listar / buscar por etiqueta, serie o nombre |
| GET | `/api/activos/<id>` | Consultar un activo |
| POST | `/api/activos` | Crear activo |
| PUT | `/api/activos/<id>` | Actualizar activo |
| DELETE | `/api/activos/<id>` | Eliminar activo |

Campos obligatorios: `etiqueta`, `numero_serie`, `nombre` y `tipo`. También admite `ubicacion`, `estado` y `notas`. Etiquetas y números de serie son únicos.

## Nube: Azure DevOps + Azure SQL

**Azure DevOps no es una base de datos**: sirve para alojar el repositorio y automatizar CI/CD. Para datos en la nube, crea una base **Azure SQL Database**, configura su regla de firewall para la aplicación y define `DATABASE_URL` como variable secreta de entorno en App Service:

`mssql+pyodbc://USUARIO:CONTRASEÑA@SERVIDOR.database.windows.net:1433/BASE?driver=ODBC+Driver+18+for+SQL+Server&Encrypt=yes&TrustServerCertificate=no&Connection+Timeout=30`

La aplicación usa el mismo esquema automáticamente. En Azure App Service selecciona Python, configura el inicio como `python app.py` y enlaza el despliegue con el repositorio de Azure DevOps. Instala ODBC Driver 18 para SQL Server en el entorno de ejecución. No guardes contraseñas en el repositorio; usa la configuración de aplicación / Key Vault.

Localmente la app usa SQLite por defecto; no requiere configurar una cuenta Azure para la demostración. El escáner usa `BarcodeDetector` del navegador (QR y códigos de barras compatibles); si el navegador no ofrece la API, el campo de búsqueda manual sigue disponible.
