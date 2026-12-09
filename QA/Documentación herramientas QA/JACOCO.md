# 📊 Guía de Cobertura con JaCoCo — diario-financiero

> Este documento explica **exclusivamente** cómo está configurado y cómo usar **JaCoCo** en el proyecto.  
> Para la documentación general de pruebas, consulta [`TESTING.md`](./TESTING.md).

---

## Índice

1. [¿Qué es JaCoCo y cómo funciona aquí?](#1-qué-es-jacoco-y-cómo-funciona-aquí)
2. [Configuración en pom.xml](#2-configuración-en-pomxml)
3. [Comandos útiles](#3-comandos-útiles)
4. [Archivos generados](#4-archivos-generados)
5. [Cómo abrir y leer el reporte](#5-cómo-abrir-y-leer-el-reporte)
6. [Solución de problemas frecuentes](#6-solución-de-problemas-frecuentes)

---

## 1. ¿Qué es JaCoCo y cómo funciona aquí?

**JaCoCo** (*Java Code Coverage*) mide qué partes del código de `src/main/java` se ejecutan cuando corren las pruebas en `src/test/java`.

En este proyecto funciona en dos pasos dentro de `mvn test`:
1. **`prepare-agent`**: antes de ejecutar las pruebas, configura el agente de JaCoCo para registrar la cobertura en `target\jacoco.exec`.
2. **`report`**: al terminar la fase `test`, lee `target\jacoco.exec` y genera el reporte HTML navegable en `target\site\jacoco\index.html`.

---

## 2. Configuración en `pom.xml`

El plugin está declarado dentro de `<build><plugins>` en [`pom.xml`](./pom.xml):

```xml
<!-- JaCoCo plugin -->
<plugin>
    <groupId>org.jacoco</groupId>
    <artifactId>jacoco-maven-plugin</artifactId>
    <version>0.8.12</version>
    <executions>
        <execution>
            <goals>
                <goal>prepare-agent</goal>
            </goals>
        </execution>
        <execution>
            <id>report</id>
            <phase>test</phase>
            <goals>
                <goal>report</goal>
            </goals>
        </execution>
    </executions>
</plugin>
```

### Detalles clave de esta configuración

| Elemento | Valor | Por qué |
|---|---|---|
| `version` | `0.8.12` | El proyecto usa **Java 21** (bytecode versión 65). Versiones antiguas como `0.8.8` fallan al analizar clases compiladas con Java 21. |
| `goal` `prepare-agent` | (fase por defecto `initialize`) | Inyecta `-javaagent` en Surefire para grabar la ejecución en `target\jacoco.exec`. |
| `goal` `report` | `<phase>test</phase>` | Genera el reporte automáticamente al correr `mvn test`, sin necesidad de llegar hasta `mvn verify`. |

---

## 3. Comandos útiles

### Ejecutar pruebas y generar el reporte (uso diario)

```powershell
# Con Maven instalado globalmente
mvn test

# Con Maven Wrapper
.\mvnw.cmd test
```

### Limpiar compilación anterior, probar y regenerar reporte desde cero

Úsalo si eliminaste o renombraste clases/tests y quieres asegurarte de que no queden datos viejos en `target\jacoco.exec`:

```powershell
mvn clean test
```

### Regenerar solo el reporte HTML sin volver a correr los tests

Solo funciona si ya existe `target\jacoco.exec` de una ejecución previa:

```powershell
mvn jacoco:report
```

---

## 4. Archivos generados

Después de correr `mvn test`, JaCoCo genera los siguientes archivos dentro de `target\`:

| Ruta | Descripción |
|---|---|
| `target\jacoco.exec` | Archivo binario con los datos crudos de ejecución registrados por el agente. |
| `target\site\jacoco\index.html` | **Reporte principal en HTML** (resumen por paquete y navegación hasta cada clase y línea). |
| `target\site\jacoco\jacoco.csv` | Métricas de cobertura en formato CSV. |
| `target\site\jacoco\jacoco.xml` | Métricas de cobertura en formato XML (útil para CI o plugins externos). |
| `target\site\jacoco\jacoco-sessions.html` | Detalle de las clases cargadas durante la sesión de pruebas. |
| `target\site\jacoco\com.diariofinanciero.*\ ` | Páginas HTML individuales por cada paquete y clase del proyecto. |

> [!NOTE]
> La carpeta `target\` no se sube a Git (está ignorada en `.gitignore`), así que cada desarrollador genera su propio reporte localmente.

---

## 5. Cómo abrir y leer el reporte

### Abrir en el navegador (Windows PowerShell)

```powershell
start target\site\jacoco\index.html
```

O de forma equivalente:

```powershell
Invoke-Item target\site\jacoco\index.html
```

También puedes abrir directamente el archivo `target\site\jacoco\index.html` desde el Explorador de archivos haciendo doble clic.

### Qué significa cada columna en la tabla del reporte

| Columna | Qué mide |
|---|---|
| **Element** | Paquete, clase o método analizado. Haz clic para entrar al detalle. |
| **Missed Instructions** / **Cov.** | Porcentaje de instrucciones de bytecode ejecutadas. |
| **Missed Branches** / **Cov.** | Porcentaje de ramas cubiertas (`if`/`else`, `switch`, operadores ternarios). |
| **Cxty** | Complejidad ciclomática (cubierta vs. total de caminos posibles). |
| **Lines** | Líneas de código fuente ejecutadas vs. no ejecutadas. |
| **Methods** | Métodos invocados al menos una vez. |
| **Classes** | Clases cargadas y ejercitadas por las pruebas. |

### Colores al inspeccionar el código fuente de una clase

Cuando haces clic en una clase y luego en un método, JaCoCo muestra el código fuente resaltado por línea:

- **Verde**: línea completamente cubierta durante las pruebas.
- **Amarillo**: línea con ramas (`if`, `?:`, `&&`, `||`) donde solo se probó parte de las condiciones posibles.
- **Rojo**: línea que nunca se ejecutó durante las pruebas.

---

## 6. Solución de problemas frecuentes

### `start target\site\jacoco\index.html` dice que el archivo no existe

- Verifica que hayas corrido `mvn test` después del último `mvn clean`.
- Confirma en [`pom.xml`](./pom.xml) que la ejecución `report` tenga `<phase>test</phase>` (si estuviera en `verify`, `mvn test` no genera la carpeta `target\site\jacoco`).

### Error `Unsupported class file major version 65`

- Ocurre cuando `jacoco-maven-plugin` usa una versión anterior a Java 21 (por ejemplo `0.8.8`).
- Asegúrate de mantener `<version>0.8.12</version>` (o superior) en [`pom.xml`](./pom.xml).

### Las métricas parecen desactualizadas

- `target\jacoco.exec` acumula datos si no se limpia `target\`. Ejecuta `mvn clean test` para recalcular todo desde cero.
