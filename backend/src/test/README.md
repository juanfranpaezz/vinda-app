# Tests Unitarios - VINDA Backend

Este directorio contiene los tests unitarios para el backend de VINDA.

## Prerequisitos rápidos
- **Java 17 (recomendado)**. Fija JAVA_HOME a un JDK 17 para este proyecto.
- **Maven 3.9+** en el PATH.

PowerShell (sesión actual):
```powershell
$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.12.7-hotspot" # ajusta tu ruta
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$env:Path="C:\Program Files\Apache\maven\bin;$env:Path"
java -version
mvn -v
```

## Estructura

Los tests están organizados siguiendo la misma estructura de paquetes que el código fuente:

```
src/test/java/com/vinda/vinda/
├── service/
│   ├── JwtServiceTest.java
│   ├── RefreshTokenServiceTest.java
│   └── TokenBlacklistServiceTest.java
└── service/validator/
    └── AppointmentValidatorTest.java
```

## Ejecutar Tests

### Ejecutar todos los tests

```bash
mvn test
```

### Ejecutar tests de una clase específica

```bash
mvn test -Dtest=JwtServiceTest
```

### Ejecutar tests con cobertura

```bash
mvn clean test jacoco:report
```

El reporte de cobertura se generará en: `target/site/jacoco/index.html`

### Verificar cobertura mínima (80%)

```bash
mvn clean test jacoco:check
```

## Cobertura de Código

El proyecto está configurado para requerir al menos **80% de cobertura** en código crítico (servicios, validadores, etc.).

Los siguientes paquetes están excluidos del cálculo de cobertura:
- `com.vinda.vinda.model.**` (entidades JPA)
- `com.vinda.vinda.dto.**` (DTOs)
- `com.vinda.vinda.config.**` (configuraciones)

## Tests Implementados

### ✅ JwtServiceTest
- Validación de secret key
- Generación de tokens (access y refresh)
- Extracción de claims
- Validación de tokens
- Manejo de tokens expirados
- Manejo de tokens con firma inválida

### ✅ RefreshTokenServiceTest
- Creación de refresh tokens
- Revocación de tokens existentes
- Verificación de tokens
- Manejo de tokens expirados/revocados
- Eliminación de tokens expirados

### ✅ TokenBlacklistServiceTest
- Blacklisting de tokens
- Verificación de tokens blacklisted
- Manejo de tokens largos/cortos

### ✅ AppointmentValidatorTest
- Validación de creación de turnos
- Detección de solapamientos
- Validación de tiempo mínimo de aviso
- Validación de transiciones de estado
- Manejo de turnos cancelados/completados

## Próximos Tests a Implementar

- [ ] AppointmentServiceTest
- [ ] UserAccountServiceTest
- [ ] ProfessionalProfileServiceTest
- [ ] ScheduleValidatorTest
- [ ] CompanyConfigurationValidatorTest
- [ ] UserRoleAssignmentValidatorTest

## Convenciones

1. **Naming**: Los tests deben seguir el patrón `*Test.java`
2. **Display Names**: Usar `@DisplayName` para nombres descriptivos
3. **Given-When-Then**: Estructurar tests con comentarios claros
4. **Mocking**: Usar Mockito para dependencias externas
5. **Assertions**: Usar AssertJ o JUnit 5 assertions

## Dependencias de Testing

- **JUnit 5**: Framework de testing
- **Mockito**: Mocking framework
- **AssertJ**: Assertions fluidas (incluido en spring-boot-starter-test)
- **JaCoCo**: Cobertura de código

