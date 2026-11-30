# 🧪 Documentación de Pruebas — diario-financiero

> Este documento cubre **exclusivamente** el flujo de pruebas del proyecto.  

---

## Índice

1. [Propósito](#1-propósito)
2. [Stack de pruebas](#2-stack-de-pruebas)
3. [Dependencias de prueba en pom.xml](#3-dependencias-de-prueba-en-pomxml)
4. [Estructura de directorios](#4-estructura-de-directorios)
5. [Tipos de prueba usados](#5-tipos-de-prueba-usados)
6. [Cómo ejecutar las pruebas](#6-cómo-ejecutar-las-pruebas)
7. [Resultado actual](#7-resultado-actual)
8. [Detalle por paquete](#8-detalle-por-paquete)
9. [Patrones de prueba destacados](#9-patrones-de-prueba-destacados)
10. [Próximos pasos](#10-próximos-pasos)

---

## 1. Propósito

Este proyecto se construyó como ejercicio de testing.
El objetivo es cubrir con pruebas automatizadas cada capa de la arquitectura (dominio, repositorios, servicios y controladores web) antes de integrar cobertura de código con JaCoCo.

---

## 2. Stack de pruebas

| Herramienta | Versión | Rol |
|---|---|---|
| JUnit 5 (JUnit Jupiter) | 5.11.4 | Framework base de pruebas |
| Mockito | (transitivo vía `spring-boot-starter-test`) | Mocks e inyección de dependencias |
| Spring Test / MockMvc | Spring Boot 4.2.0 | MockMvc en modo _standalone_ |
| `@DataJpaTest` | Spring Boot 4.2.0 (nuevo paquete) | Contexto JPA mínimo para repositorios |
| H2 Database | (transitivo) | Base de datos en memoria para `@DataJpaTest` |
| Flyway Test Support | (transitivo) | Migraciones V1–V5 en H2 durante tests de repositorio |
| Bean Validation API | (transitivo) | Validación de formularios sin levantar contexto Spring |

> [!NOTE]
> En Spring Boot 4.2.0 la anotación `@DataJpaTest` fue movida al paquete
> `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest`
> (antes en `org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest`).

---

## 3. Dependencias de prueba en `pom.xml`

Se agregaron tres dependencias explícitas bajo `<scope>test</scope>`:

```xml
<!-- JUnit 5 completo: JUnit Jupiter API + Engine -->
<dependency>
    <groupId>org.junit.jupiter</groupId>
    <artifactId>junit-jupiter</artifactId>
    <version>5.11.4</version>
    <scope>test</scope>
</dependency>

<!-- Habilita @DataJpaTest con contexto JPA mínimo en H2 -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-jpa-test</artifactId>
    <scope>test</scope>
</dependency>

<!-- Ejecuta migraciones Flyway V1–V5 en H2 durante @DataJpaTest -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-flyway-test</artifactId>
    <scope>test</scope>
</dependency>
```

### ¿Por qué cada una?

| Dependencia | Razón |
|---|---|
| `junit-jupiter` | Garantiza la versión 5.11.4 y trae el motor de ejecución necesario para `mvn test` |
| `spring-boot-starter-data-jpa-test` | Permite usar `@DataJpaTest`, que levanta **solo** el contexto JPA (Hibernate + H2) sin el contexto web completo, haciendo los tests de repositorio mucho más rápidos |
| `spring-boot-starter-flyway-test` | El proyecto usa `spring.jpa.hibernate.ddl-auto: validate`; Hibernate no crea tablas, las valida. Flyway debe ejecutar las migraciones primero para que el esquema exista en H2. Sin esta dependencia, `@DataJpaTest` falla porque las tablas no existen |

---

## 4. Estructura de directorios

```
src/test/java/com/diariofinanciero/
├── domain/                         # 18 clases — JUnit 5 puro
│   ├── CategoriaTest.java
│   ├── CicloFacturacionTest.java
│   ├── CompraMSITest.java
│   ├── CuentaTest.java
│   ├── DineroTest.java
│   ├── EntradaDiarioTest.java
│   ├── EstadoPresupuestoTest.java
│   ├── HashImportacionTest.java
│   ├── MensualidadMSITest.java
│   ├── MovimientoTest.java
│   ├── OrigenMovimientoTest.java
│   ├── PeriodicidadTest.java
│   ├── PeriodoTest.java
│   ├── RecurrenteTest.java
│   ├── ReglaCategoriaTest.java
│   ├── TipoCuentaTest.java
│   ├── TipoMovimientoTest.java
│   └── TipoPeriodoTest.java
│
├── repository/                     # 7 clases — @DataJpaTest + Flyway + H2
│   ├── CategoriaRepositoryTest.java
│   ├── CompraMSIRepositoryTest.java
│   ├── CuentaRepositoryTest.java
│   ├── EntradaDiarioRepositoryTest.java
│   ├── MovimientoRepositoryTest.java      ← incluye proyecciones JPA
│   ├── RecurrenteRepositoryTest.java
│   └── ReglaCategoriaRepositoryTest.java
│
├── service/                        # 29 clases — Mockito (@ExtendWith(MockitoExtension.class))
│   ├── AlertaPagoTarjetaTest.java
│   ├── ArchivoRespaldoTest.java
│   ├── BalancePeriodoTest.java
│   ├── CategoriaServiceTest.java
│   ├── CompraMSIServiceTest.java
│   ├── ConfiguracionCsvTest.java
│   ├── CuentaServiceTest.java
│   ├── DatosGraficasMesTest.java
│   ├── DiaDiarioTest.java
│   ├── DiarioServiceTest.java
│   ├── ExportacionCsvServiceTest.java
│   ├── FilaImportacionPreviewTest.java
│   ├── FiltroMovimientoTest.java
│   ├── GraficaServiceTest.java
│   ├── ImportacionCsvServiceTest.java
│   ├── MovimientoServiceTest.java
│   ├── PresupuestoServiceTest.java
│   ├── RecurrenteServiceTest.java
│   ├── RecursoNoEncontradoExceptionTest.java
│   ├── ReglaCategoriaServiceTest.java
│   ├── RespaldoServiceTest.java           ← usa @TempDir
│   ├── ResultadoConfirmacionImportacionTest.java
│   ├── ResumenCategoriaPresupuestoTest.java
│   ├── ResumenCicloTarjetaTest.java
│   ├── ResumenPresupuestosMesTest.java
│   ├── ResumenSemanalDiarioTest.java
│   ├── ResumenTarjetaTest.java
│   ├── TarjetaServiceTest.java
│   └── VistaPreviaImportacionTest.java
│
└── web/                            # 17 clases — MockMvc standalone + Bean Validation
    ├── CategoriaFormTest.java
    ├── CompraMSIFormTest.java
    ├── DiarioControllerTest.java
    ├── EntradaDiarioFormTest.java
    ├── GraficaControllerTest.java
    ├── ImportacionControllerTest.java
    ├── ImportacionFormTest.java
    ├── InicioControllerTest.java
    ├── MovimientoControllerTest.java
    ├── MovimientoFormTest.java
    ├── NavegacionAdviceTest.java
    ├── PresupuestoControllerTest.java
    ├── RecurrenteFormTest.java
    ├── RecurrentesYMsiControllerTest.java
    ├── RespaldoYExportacionControllerTest.java
    ├── TarjetaControllerTest.java
    └── TarjetaFormTest.java
```

**Total: 71 clases de prueba.**

---

## 5. Tipos de prueba usados

| Tipo | Anotación / Setup clave | Contexto levantado | Casos de uso en el proyecto |
|---|---|---|---|
| **Unitaria pura** | `@Test` (JUnit 5) | Ninguno | Clases de dominio: records, enums, lógica de negocio |
| **Unitaria con mocks** | `@ExtendWith(MockitoExtension.class)` | Ninguno (Mockito gestiona mocks) | Todos los servicios de la capa `service/` |
| **Repositorio** | `@DataJpaTest` | Solo JPA + H2 + Flyway | Consultas JPA, proyecciones, métodos de repositorio |
| **Controlador** | `MockMvcBuilders.standaloneSetup(...)` | Ninguno (MockMvc standalone) | Endpoints HTTP, rutas, redirecciones, atributos de modelo |
| **Formulario / validación** | `Validation.buildDefaultValidatorFactory()` | Ninguno | Bean Validation en forms (`@NotBlank`, `@NotNull`, etc.) |

> [!TIP]
> Se eligió MockMvc **standalone** (en lugar de `@WebMvcTest`) para evitar levantar
> el contexto Spring completo y mantener los tests de controlador rápidos y aislados.

---

## 6. Cómo ejecutar las pruebas

### Ejecutar todas las pruebas

```powershell
# Con Maven Wrapper (recomendado)
.\mvnw.cmd test

# O con Maven instalado globalmente
mvn test
```

### Ejecutar solo un paquete

```powershell
mvn test -Dtest="com.diariofinanciero.domain.*"
mvn test -Dtest="com.diariofinanciero.repository.*"
mvn test -Dtest="com.diariofinanciero.service.*"
mvn test -Dtest="com.diariofinanciero.web.*"
```

### Ejecutar una sola clase

```powershell
mvn test -Dtest=DineroTest
mvn test -Dtest=MovimientoRepositoryTest
mvn test -Dtest=TarjetaServiceTest
```

### Ejecutar un método específico

```powershell
mvn test -Dtest="DineroTest#sumaDosDineros"
```

### Ver salida detallada (verbose)

```powershell
mvn test -Dsurefire.useFile=false
```

---

## 7. Resultado actual

Ejecutado el: **noviembre 2026**  
Rama: `main` — Commit: `21bb29c`

```
[INFO] Results:
[INFO]
[INFO] Tests run: 207, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO] BUILD SUCCESS
```

### Desglose por paquete

| Paquete | Clases | Tests |
|---|---|---|
| `domain` | 18 | 90 |
| `repository` | 7 | 19 |
| `service` | 29 | ~80 |
| `web` | 17 | ~18 |
| **Total** | **71** | **207** |

---

## 8. Detalle por paquete

### 8.1 `domain` — Pruebas unitarias puras

**Qué cubren:** lógica de negocio interna de records, clases de dominio y enums. No dependen de Spring ni de ningún framework externo.

**Anotaciones usadas:**
- `@Test` — cada caso de prueba
- `@DisplayName` — descripción legible en reportes
- `@ParameterizedTest` + `@MethodSource` / `@CsvSource` — pruebas con múltiples entradas

| Clase | Tests | Qué cubre |
|---|---|---|
| `CategoriaTest` | 7 | Creación, campos, comparación de categorías |
| `CicloFacturacionTest` | 9 | Cálculo de fechas de corte y pago, días restantes |
| `CompraMSITest` | 8 | Meses sin intereses, balance de mensualidades |
| `CuentaTest` | 7 | Tipos de cuenta, saldo, nombre |
| `DineroTest` | 14 | Suma, resta, comparación, formato de `BigDecimal` |
| `EntradaDiarioTest` | 5 | Creación de entradas, relación con movimientos |
| `EstadoPresupuestoTest` | 4 | Enum de estado: ACTIVO, EXCEDIDO, etc. |
| `HashImportacionTest` | 4 | Generación y comparación de hashes para deduplicación |
| `MensualidadMSITest` | 1 | Cálculo de mensualidad individual |
| `MovimientoTest` | 4 | Campos, tipos, fecha |
| `OrigenMovimientoTest` | 1 | Enum de origen (MANUAL, CSV, etc.) |
| `PeriodicidadTest` | 6 | Enum + intervalos de periodicidad |
| `PeriodoTest` | 5 | Rango de fechas, inicio/fin de periodo |
| `RecurrenteTest` | 3 | Cargo recurrente, próxima ocurrencia |
| `ReglaCategoriaTest` | 3 | Regla de categorización automática |
| `TipoCuentaTest` | 1 | Enum de tipo de cuenta |
| `TipoMovimientoTest` | 1 | Enum de tipo de movimiento |
| `TipoPeriodoTest` | 3 | Enum de tipo de periodo (mensual, semanal, etc.) |

---

### 8.2 `repository` — Pruebas de repositorio JPA

**Qué cubren:** consultas Spring Data JPA, métodos derivados, queries nativas, y proyecciones de resumen.

**Anotaciones y herramientas:**
- `@DataJpaTest` — levanta solo el contexto JPA (Hibernate + H2 en memoria)
- `@Autowired TestEntityManager` — para insertar datos de prueba sin pasar por el repositorio
- `@Transactional` — cada prueba se revierte automáticamente al terminar
- `deleteAllInBatch()` + `entityManager.flush()` — para limpiar estado entre pruebas cuando se requiere

**Por qué H2 + Flyway:**
El proyecto usa `ddl-auto: validate` en producción (Hibernate no crea tablas, las valida contra el esquema existente). Flyway ejecuta las migraciones V1–V5 en H2 antes de que Hibernate intente validar, garantizando que el esquema exista.

| Clase | Tests | Qué cubre |
|---|---|---|
| `CategoriaRepositoryTest` | ~3 | CRUD básico de categorías |
| `CompraMSIRepositoryTest` | ~2 | Búsqueda de compras por cuenta y estado |
| `CuentaRepositoryTest` | ~3 | Búsqueda por tipo de cuenta |
| `EntradaDiarioRepositoryTest` | ~3 | Consulta de entradas por periodo |
| `MovimientoRepositoryTest` | ~5 | Proyecciones: `GastoPorCategoriaProjection`, `ResumenMensualProjection`, `GastoDiarioProjection` |
| `RecurrenteRepositoryTest` | ~2 | Búsqueda de recurrentes activos |
| `ReglaCategoriaRepositoryTest` | ~1 | Reglas ordenadas por prioridad |

---

### 8.3 `service` — Pruebas de servicios con Mockito

**Qué cubren:** lógica de aplicación de cada servicio, aislada de la base de datos y del contexto web.

**Anotaciones y herramientas:**
- `@ExtendWith(MockitoExtension.class)` — inyecta el motor de Mockito
- `@Mock` — crea dobles de test (repositorios, otros servicios)
- `@InjectMocks` — inyecta los mocks en el sujeto bajo prueba
- `@TempDir` (JUnit 5) — directorio temporal para `RespaldoService` (escribe/lee archivos ZIP)
- `ReflectionTestUtils.setField` — inyecta IDs generados por BD en entidades de prueba

**Servicios probados:**

| Clase | Qué cubre |
|---|---|
| `CategoriaServiceTest` | Crear/editar categoría, validación de duplicados |
| `CompraMSIServiceTest` | Registrar compra, calcular mensualidades |
| `CuentaServiceTest` | CRUD de cuentas, saldo |
| `DiarioServiceTest` | Generación de resumen diario/semanal |
| `ExportacionCsvServiceTest` | Exportación a CSV, formato de columnas |
| `GraficaServiceTest` | Datos para gráficas por mes/categoría |
| `ImportacionCsvServiceTest` | Vista previa y confirmación de importación CSV |
| `MovimientoServiceTest` | Crear movimiento, aplicar regla de categoría |
| `PresupuestoServiceTest` | Presupuesto mensual, estado (ACTIVO/EXCEDIDO) |
| `RecurrenteServiceTest` | Generación de movimientos recurrentes |
| `ReglaCategoriaServiceTest` | Matching de reglas por descripción |
| `RespaldoServiceTest` | Crear/restaurar respaldo ZIP (`@TempDir`) |
| `TarjetaServiceTest` | Resumen de ciclo, alerta de pago próximo |
| `AlertaPagoTarjetaTest` | Lógica de alerta: días para pago ≤ umbral |
| `RecursoNoEncontradoExceptionTest` | Exception de recurso no encontrado |

**Records/DTOs probados:**

`ArchivoRespaldoTest`, `BalancePeriodoTest`, `ConfiguracionCsvTest`, `DatosGraficasMesTest`, `DiaDiarioTest`, `FilaImportacionPreviewTest`, `FiltroMovimientoTest`, `ResultadoConfirmacionImportacionTest`, `ResumenCategoriaPresupuestoTest`, `ResumenCicloTarjetaTest`, `ResumenPresupuestosMesTest`, `ResumenSemanalDiarioTest`, `ResumenTarjetaTest`, `VistaPreviaImportacionTest`

---

### 8.4 `web` — Pruebas de controladores y formularios

**Qué cubren:** endpoints HTTP (rutas, redirecciones, atributos de modelo) y validaciones de formularios Bean Validation.

**Anotaciones y herramientas:**
- `MockMvcBuilders.standaloneSetup(controlador)` — MockMvc sin contexto Spring
- `@Mock` / `@InjectMocks` (Mockito) — para aislar el controlador de sus dependencias
- `Validation.buildDefaultValidatorFactory().getValidator()` — para validar forms sin Spring
- `perform(get(...))` / `perform(post(...))` — simulación de peticiones HTTP
- `andExpect(status().isOk())` / `andExpect(view().name(...))` — verificación de respuestas

**Controladores probados:**

| Clase | Qué cubre |
|---|---|
| `InicioControllerTest` | Dashboard principal, carga de datos de inicio |
| `DiarioControllerTest` | Vistas del diario, navegación por semana/mes |
| `GraficaControllerTest` | Endpoints de datos JSON para gráficas |
| `ImportacionControllerTest` | Vista previa y confirmación de importación |
| `MovimientoControllerTest` | CRUD de movimientos |
| `NavegacionAdviceTest` | `@ControllerAdvice` para datos globales de la navegación |
| `PresupuestoControllerTest` | CRUD de presupuestos |
| `RecurrentesYMsiControllerTest` | Recurrentes y compras MSI |
| `RespaldoYExportacionControllerTest` | Descargas de respaldo/CSV |
| `TarjetaControllerTest` | Resumen de tarjetas de crédito |

**Formularios probados:**

| Clase | Qué cubre |
|---|---|
| `CategoriaFormTest` | `@NotBlank` en nombre de categoría |
| `CompraMSIFormTest` | Validaciones de monto, meses, fecha |
| `EntradaDiarioFormTest` | Texto de entrada del diario |
| `ImportacionFormTest` | Archivo requerido para importación |
| `MovimientoFormTest` | Monto, descripción, fecha, categoría |
| `RecurrenteFormTest` | Periodicidad, día, monto |
| `TarjetaFormTest` | Días de corte/pago, límite de crédito |

---

## 9. Patrones de prueba destacados

### 9.1 `ReflectionTestUtils.setField` — inyectar IDs generados por BD

Cuando una entidad requiere un `id` para las aserciones y este normalmente lo genera la BD:

```java
CompraMSI compra = new CompraMSI(...);
ReflectionTestUtils.setField(compra, "id", 1L);
assertThat(compra.getId()).isEqualTo(1L);
```

### 9.2 `@TempDir` — directorio temporal para pruebas de archivos

Usado en `RespaldoServiceTest` para crear/restaurar archivos ZIP sin tocar el sistema de archivos real:

```java
@Test
void crearYRestaurarRespaldo(@TempDir Path dirTemporal) throws Exception {
    Path archivo = respaldoService.crearRespaldo(dirTemporal);
    assertThat(archivo).exists();
    respaldoService.restaurarRespaldo(archivo, dirTemporal);
}
```

### 9.3 Mocks de proyecciones JPA

Las proyecciones JPA son interfaces; se crean con `Mockito.mock()`:

```java
GastoPorCategoriaProjection proyeccion = mock(GastoPorCategoriaProjection.class);
when(proyeccion.getCategoria()).thenReturn("Comida");
when(proyeccion.getTotal()).thenReturn(new BigDecimal("1500.00"));
when(movimientoRepository.gastosPorCategoria(any(), any()))
    .thenReturn(List.of(proyeccion));
```

### 9.4 MockMvc standalone — controladores sin contexto Spring

```java
@BeforeEach
void setUp() {
    MovimientoController controlador = new MovimientoController(movimientoService, ...);
    mockMvc = MockMvcBuilders.standaloneSetup(controlador).build();
}

@Test
void listarMovimientos_retornaVistaConMovimientos() throws Exception {
    when(movimientoService.listar()).thenReturn(List.of(...));
    mockMvc.perform(get("/movimientos"))
           .andExpect(status().isOk())
           .andExpect(view().name("movimientos/lista"))
           .andExpect(model().attributeExists("movimientos"));
}
```

### 9.5 `deleteAllInBatch` + `flush` en `@DataJpaTest`

Para limpiar estado compartido entre tests de repositorio que necesitan orden específico:

```java
@AfterEach
void tearDown() {
    movimientoRepository.deleteAllInBatch();
    entityManager.flush();
}
```

### 9.6 `@DataJpaTest` con Flyway — esquema real en H2

```java
@DataJpaTest
class MovimientoRepositoryTest {

    @Autowired
    private MovimientoRepository movimientoRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void gastosPorCategoria_retornaProyeccionAgrupada() {
        // Flyway ya ejecutó V1–V5; el esquema existe en H2
        Categoria cat = entityManager.persist(new Categoria("Comida"));
        entityManager.flush();
        // ...
    }
}
```

---

## 10. Próximos pasos

### 10.1 Integrar JaCoCo para cobertura de código

Agregar el plugin en `pom.xml` dentro de `<build><plugins>`:

```xml
<plugin>
    <groupId>org.jacoco</groupId>
    <artifactId>jacoco-maven-plugin</artifactId>
    <version>0.8.12</version>
    <executions>
        <execution>
            <goals><goal>prepare-agent</goal></goals>
        </execution>
        <execution>
            <id>report</id>
            <phase>test</phase>
            <goals><goal>report</goal></goals>
        </execution>
    </executions>
</plugin>
```

Luego ejecutar:

```powershell
mvn test
# El reporte HTML estará en:
# target/site/jacoco/index.html
```

### 10.2 Pruebas de integración con `@SpringBootTest`

Para probar la aplicación con contexto completo (ideal para flujos end-to-end):

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IntegracionTest {
    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void inicio_cargaCorrectamente() {
        ResponseEntity<String> respuesta = restTemplate.getForEntity("/", String.class);
        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
```

> [!WARNING]
> `@SpringBootTest` levanta el contexto completo de Spring (incluyendo BD real o en
> memoria según configuración). Es más lento que las pruebas unitarias; úsalo para
> flujos críticos y no como reemplazo de las pruebas unitarias existentes.

### 10.3 Métricas objetivo de cobertura

| Capa | Tests actuales | Objetivo cobertura |
|---|---|---|
| `domain` | 90 tests | ≥ 90% |
| `repository` | 19 tests | ≥ 80% |
| `service` | ~80 tests | ≥ 85% |
| `web` | ~18 tests | ≥ 75% |

---

*Generado con `mvn test` — Spring Boot 4.2.0, Java 21, JUnit 5.11.4*
