# Sala 7

Cineclub con cartelera, fichas de reparto, galerías y críticas de una a cinco estrellas. Busca por película, dirección o reparto y filtra por género. Las seis películas de [la muestra](src/main/resources/cartelera.json), desde *Salitre* hasta *Marea viva*, y sus personajes son ficticios.

| Modalidad | Cómo abrirla | Qué se conserva |
| --- | --- | --- |
| Demo local con H2 | Arranca Spring y abre [Sala 7](http://127.0.0.1:8084/) | El servidor recupera la muestra original al reiniciar. |
| Perfil `mysql` | Prepara una base nueva y arranca con el perfil activo | MySQL conserva las cuentas, el catálogo, las críticas y las imágenes subidas. |
| Portfolio | Genera y abre `dist/index.html` | La lista y las críticas de prueba se pierden al recargar la página. |

## Probar la aplicación en local

Instala un **JDK 21**. El repositorio incluye el wrapper de Gradle. La primera compilación necesita conexión para descargar Gradle y las dependencias. Abre PowerShell en la raíz y ejecuta estos comandos.

```powershell
java -version
.\gradlew.bat bootRun
```

En Linux o macOS usa `sh ./gradlew bootRun`. Abre [http://127.0.0.1:8084/](http://127.0.0.1:8084/) y detén el proceso con `Ctrl+C`.

Mientras el perfil `mysql` esté inactivo, Spring crea una base H2 en memoria con el [esquema de Sala 7](src/main/resources/sala.sql) y carga la muestra. Puedes explorar la cartelera sin identificarte. En [el acceso](http://127.0.0.1:8084/login) tienes dos cuentas de prueba.

- **Entrar como espectador** abre la cuenta `luna` (`USER`) para publicar, editar o retirar una crítica propia.
- **Entrar como administrador** abre la cuenta `proyeccion` (`ADMIN`) para gestionar películas, actores, galerías y usuarios desde **Administrar**.

Para probar la edición del perfil, selecciona **Crear cuenta** y usa datos ficticios. La interfaz reserva esta opción a las cuentas personales. **Mi lista** se guarda en memoria en el navegador y se vacía al recargar o al cambiar de usuario, incluso con MySQL.

Las claves se generan de nuevo en cada arranque. Los accesos de demostración permiten entrar sin conocerlas. **Mantén esta modalidad en el equipo local**, con la dirección predeterminada `127.0.0.1`. Cualquiera que alcance la demo puede entrar como administrador.

## Usar una base MySQL nueva

**Si ya tienes datos de la versión anterior**, haz una copia de seguridad y ensaya la migración en una base aparte antes de cambiar la conexión. El archivo `sala.sql` crea tablas y carece de pasos de actualización. Revisa las relaciones, los roles, los formatos de contraseña y las imágenes antiguas. Prevé el restablecimiento de las claves incompatibles y vuelve a importar los archivos mediante la aplicación. Rota las credenciales que hayan estado en el código o en su historial y revoca las anteriores.

### 1. Crear las tablas

Desde la raíz del proyecto abre el cliente MySQL con una cuenta autorizada para crear el esquema. Ejecuta las siguientes instrucciones en ese cliente sobre una instalación nueva.

```sql
CREATE DATABASE sala7 CHARACTER SET utf8mb4;
USE sala7;
SOURCE src/main/resources/sala.sql
```

Prepara una cuenta de conexión exclusiva de la aplicación con permisos `SELECT`, `INSERT`, `UPDATE` y `DELETE` sobre `sala7.*`. Reserva la cuenta de mantenimiento para las tareas de administración de la base.

### 2. Activar el perfil

El perfil [mysql](src/main/resources/application-mysql.properties) requiere `DB_URL`, `DB_USER` y `DB_PASSWORD`. El siguiente ejemplo usa MySQL local en el puerto 3306. Abre una sesión nueva de PowerShell y proporciona la contraseña cuando la pida la consola.

```powershell
.\gradlew.bat bootJar
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/sala7'
$env:DB_USER = Read-Host 'Usuario de conexión a MySQL'
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Contraseña de MySQL' -AsSecureString)).Password
try {
    java -jar build/libs/sala-7-1.0.0.jar --spring.profiles.active=mysql
} finally {
    Remove-Item Env:\DB_PASSWORD, Env:\DB_USER, Env:\DB_URL
}
```

Con este perfil el servidor conserva la dirección local y arranca sin cargar datos, crear tablas ni habilitar los accesos de ejemplo. Una base recién creada tendrá la cartelera vacía.

### 3. Dar de alta al primer administrador

1. Mantén el servicio accesible solo desde tu equipo. [Registra tu cuenta](http://127.0.0.1:8084/registro), comprueba que puedes iniciar sesión con ella y cierra la sesión. El registro asigna siempre el rol `USER`.
2. En una conexión de mantenimiento a MySQL, sustituye `mi_usuario` por tu nombre de usuario en minúsculas. Verifica el identificador, el correo, el rol y que la cuenta esté activa.

```sql
USE sala7;
START TRANSACTION;
SELECT id, username, email, rol, enabled FROM `user`
WHERE username = 'mi_usuario' FOR UPDATE;
```

3. Solo si la fila corresponde a tu cuenta, sustituye `ID_VERIFICADO` y `mi_usuario` en la misma sesión de MySQL.

```sql
UPDATE `user` SET rol = 'ADMIN'
WHERE id = ID_VERIFICADO AND username = 'mi_usuario'
  AND enabled = TRUE AND rol = 'USER';
SELECT ROW_COUNT() AS filas_actualizadas;
```

4. Ejecuta `COMMIT;` únicamente si se actualizó una fila y verificaste su identidad. Ante cualquier duda, ejecuta `ROLLBACK;`. Vuelve a iniciar sesión y abre **Administrar → Usuarios** para los cambios de permisos posteriores. Debe quedar al menos un administrador activo.

## Imágenes

Los carteles incluidos viven en [`static/arte`](src/main/resources/static/arte). El catálogo acepta imágenes locales existentes como `/arte/salitre.jpg` y las URL que devuelve el servidor al subir archivos.

Un administrador puede enviar el campo multipart `archivo` a `POST /api/imagenes` con su sesión y token CSRF. El servidor comprueba el contenido JPEG o PNG, limita cada lado a 4096 píxeles y la superficie a 8 millones de píxeles. El máximo es de 3 MiB por archivo, antes y después de recodificarlo. La recodificación en memoria elimina los metadatos originales.

La tabla `imagen` guarda los bytes y el tipo de contenido. El servidor asigna la URL pública `/api/imagenes/{id}` y descarta el nombre de archivo del cliente. Usa solo imágenes destinadas a la cartelera pública.

## Cambios frente al proyecto original

- La aplicación usa Java 21, Spring Boot 4, una API Spring MVC y consultas con `JdbcClient`. La interfaz usa HTML, CSS y JavaScript locales. Los enlaces antiguos de consulta redirigen a las fichas y secciones nuevas.
- Spring Security comprueba los permisos del lado del servidor. Las operaciones de escritura requieren protección CSRF. Los enlaces GET de borrado se han retirado.
- Las contraseñas se guardan mediante PBKDF2. Los cambios de rol y las bajas invalidan las sesiones anteriores. La cookie de sesión es `HttpOnly`, con `SameSite=Strict` y un tiempo de inactividad de 30 minutos.
- Los archivos subidos pasan por validación y almacenamiento en la base de datos. El proyecto ya no requiere una carpeta de subida escribible.

## Pruebas

```powershell
.\gradlew.bat test bootJar
```

Las [pruebas](src/test/java/com/clases/security/usuarios) usan JUnit y MockMvc para comprobar registro, sesiones, permisos, críticas, catálogo, imágenes y enlaces antiguos. Las pruebas del perfil MySQL sustituyen la conexión por H2. Verifica también el esquema en una instancia MySQL de prueba antes de migrar datos reales.

El informe queda en `build/reports/tests/test/index.html` y el JAR ejecutable en `build/libs/sala-7-1.0.0.jar`.

## Exportar la demo del portfolio

El [exportador](tools/exportar.cjs) requiere Node.js. Ejecútalo desde la raíz del proyecto.

```sh
node tools/exportar.cjs
```

Abre `dist/index.html` directamente o publica el contenido completo de `dist/` en un alojamiento estático. La copia usa los datos ficticios de `cartelera.json` y los recursos locales. Funciona sin Java, cuentas ni administración. El exportador sustituye `gestion.js` por `datos.js` y bloquea las conexiones de red con la directiva `connect-src 'none'`. **Mi lista** y las críticas se pueden probar en memoria hasta recargar la página.
