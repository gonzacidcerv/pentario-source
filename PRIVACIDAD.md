# Privacidad de PENTARIO 1.1.7

PENTARIO no incluye publicidad, cuentas de usuario, analítica ni rastreadores en el código de la aplicación. La edición, reproducción, importación y exportación de partituras funcionan sin conexión.

**Almacenamiento:** las partituras y preferencias se guardan en el dispositivo. La aplicación no sincroniza ni envía partituras a servidores del desarrollador. Android tiene deshabilitado el respaldo automático (`android:allowBackup="false"`). La exportación manual de archivos depende de la acción del usuario.

**Internet:** el único permiso de red declarado es `android.permission.INTERNET`, utilizado para consultar opcionalmente las actualizaciones publicadas en `https://pentario.pages.dev/version.json`. Con la comprobación habilitada, se puede contactar con ese servidor y Cloudflare puede procesar la dirección IP y metadatos de conexión. No se envían archivos musicales ni el contenido de las partituras. La aplicación no instala actualizaciones sin consentimiento.

**Archivos externos:** al importar o exportar hacia proveedores ajenos, estos quedan sujetos a sus propias políticas. Es recomendable realizar una copia de seguridad manual de las partituras antes de desinstalar o cambiar de dispositivo.
