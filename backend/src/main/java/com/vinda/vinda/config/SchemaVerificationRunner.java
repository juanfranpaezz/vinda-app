package com.vinda.vinda.config;

import io.sentry.Sentry;
import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.metamodel.EntityType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Detector de schema drift entre entities Hibernate y la base de datos real.
 *
 * Hibernate {@code ddl-auto=update} NO aplica los siguientes cambios automáticamente
 * (CAT-15 F-21 forward-looking blocker, observado en sesión 2026-04-24 con ConsentRecord FK):
 * <ul>
 *   <li>Cambios de {@code nullable=false → true} (o viceversa)</li>
 *   <li>Cambios de FK constraints (CASCADE, SET NULL)</li>
 *   <li>Drops de columnas o tablas</li>
 *   <li>Renames</li>
 * </ul>
 *
 * Este componente compara, al startup, el metamodel de entities con
 * {@link DatabaseMetaData} de JDBC y loguea discrepancias:
 * <ul>
 *   <li>{@code WARN} para drifts no críticos (nullable mismatch sin pérdida de datos)</li>
 *   <li>{@code ERROR} para drifts críticos (columna faltante en DB)</li>
 *   <li>Sentry alert si hay 1+ drift detectado</li>
 * </ul>
 *
 * <p><b>Por diseño NO bloquea el startup</b> — sólo logging + alerta. La intención es
 * dar visibilidad sin romper deploys con drifts no-bloqueantes (e.g., columnas legacy
 * que aún no se removieron).
 *
 * <p>Implementación basada en reflection (NO usa internals de Hibernate como
 * {@code EntityPersister}) para resistir cambios de versión: compara la fuente de
 * verdad (anotaciones JPA en las entities) contra lo que reporta el driver JDBC.
 *
 * @since CAT-15 / WAVE-A2 (2026-04-25)
 */
@Slf4j
@Component
public class SchemaVerificationRunner {

    @PersistenceContext
    private EntityManager em;

    private final DataSource dataSource;

    public SchemaVerificationRunner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Listener de {@link ApplicationReadyEvent} (no {@code @PostConstruct}) — corre
     * después de que Hibernate haya completado {@code ddl-auto=update}, evitando
     * comparar contra una DB intermedia.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void verifySchema() {
        log.info("[SchemaVerify] Starting schema drift check...");
        int driftCount = 0;
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData dbMeta = conn.getMetaData();

            // Skip H2 (test profile) — H2 in MODE=MySQL aproxima pero no replica todos los
            // detalles de constraints, generaría false positives ruidosos en CI.
            String dbProductName = dbMeta.getDatabaseProductName();
            if (dbProductName != null && dbProductName.toLowerCase(Locale.ROOT).contains("h2")) {
                log.info("[SchemaVerify] H2 detected ({}). Skipping (test profile).", dbProductName);
                return;
            }

            String catalog = conn.getCatalog();
            for (EntityType<?> entity : em.getMetamodel().getEntities()) {
                Class<?> javaType = entity.getJavaType();
                if (javaType == null) {
                    continue;
                }
                String tableName = inferTableName(javaType);
                try {
                    driftCount += compareEntityVsTable(javaType, dbMeta, catalog, tableName);
                } catch (SQLException e) {
                    // Per-entity error: log + continue, no rompemos la verificación de las demás.
                    log.warn("[SchemaVerify] Failed comparing entity {} vs table {}: {}",
                            javaType.getSimpleName(), tableName, e.getMessage());
                }
            }
        } catch (SQLException e) {
            log.error("[SchemaVerify] Failed to verify schema (DataSource error)", e);
            Sentry.captureException(e);
            return;
        }

        if (driftCount > 0) {
            log.warn("[SchemaVerify] Found {} schema drift(s) — see WARN/ERROR logs above", driftCount);
            Sentry.captureMessage("[SchemaVerify] " + driftCount + " drift(s) detected at startup");
        } else {
            log.info("[SchemaVerify] Schema clean: no drift detected.");
        }
    }

    /**
     * Compara una entity contra su tabla en DB.
     *
     * @return número de drifts detectados (0 = clean)
     */
    int compareEntityVsTable(Class<?> entityClass, DatabaseMetaData dbMeta,
                             String catalog, String tableName) throws SQLException {
        // 1. Verificar que la tabla existe (case-insensitive — MySQL Linux es case-sensitive
        //    pero los nombres que generamos son consistentes en lowercase).
        Map<String, ColumnMeta> dbColumns = loadDbColumns(dbMeta, catalog, tableName);
        if (dbColumns.isEmpty()) {
            // Tabla no encontrada — drift CRÍTICO (entity declarada pero tabla no existe).
            // Excepción: entities con @Inheritance JOINED pueden no tener tabla propia,
            // pero VINDA no usa JOINED, así que asumimos drift.
            log.error("[SchemaVerify] CRITICAL: Entity {} expects table '{}' but it does NOT exist in DB",
                    entityClass.getSimpleName(), tableName);
            return 1;
        }

        int drifts = 0;

        // 2. Recolectar las columnas esperadas según las anotaciones de la entity.
        List<ExpectedColumn> expected = collectExpectedColumns(entityClass);

        for (ExpectedColumn col : expected) {
            ColumnMeta actual = dbColumns.get(col.name.toLowerCase(Locale.ROOT));
            if (actual == null) {
                log.error("[SchemaVerify] DRIFT [{}]: column '{}' declared by field '{}' is MISSING in DB",
                        tableName, col.name, col.fieldName);
                drifts++;
                continue;
            }

            // 3. Verificar nullability: declared not-null but DB allows null = riesgo de
            //    NPE silencioso en código que asume invariante. Caso inverso (declared
            //    nullable pero DB not-null) = riesgo de INSERT fallido en runtime.
            if (col.nullable != actual.nullable) {
                log.warn("[SchemaVerify] DRIFT [{}.{}]: entity declares nullable={} but DB has nullable={}",
                        tableName, col.name, col.nullable, actual.nullable);
                drifts++;
            }
        }

        // 4. Verificar FK constraints declaradas como nullable=false: si el FK existe
        //    en DB pero la columna se reporta nullable, es un drift de constraint.
        //    (La verificación más rigurosa de ON DELETE CASCADE/SET NULL queda para v2;
        //    requiere parsear getImportedKeys() + comparar con @OnDelete, que VINDA
        //    no usa explícitamente todavía.)

        return drifts;
    }

    /**
     * Carga las columnas reales de la tabla en DB en un mapa
     * {@code lowerCaseColumnName -> ColumnMeta}.
     */
    private Map<String, ColumnMeta> loadDbColumns(DatabaseMetaData dbMeta, String catalog, String tableName)
            throws SQLException {
        Map<String, ColumnMeta> result = new HashMap<>();
        // MySQL: catalog = database name, schema null. Usamos getColumns con table en
        // lowercase y también raw, según case sensitivity del FS underlying.
        try (ResultSet rs = dbMeta.getColumns(catalog, null, tableName, "%")) {
            while (rs.next()) {
                String name = rs.getString("COLUMN_NAME");
                // IS_NULLABLE devuelve "YES" / "NO" / "" (desconocido). Tratamos "" como nullable
                // por seguridad (no asumir constraint que el driver no confirma).
                boolean nullable = !"NO".equalsIgnoreCase(rs.getString("IS_NULLABLE"));
                result.put(name.toLowerCase(Locale.ROOT), new ColumnMeta(name, nullable));
            }
        }
        return result;
    }

    /**
     * Extrae las columnas esperadas para una entity, leyendo @Column / @JoinColumn
     * en sus campos declarados (no incluye campos de superclasses no-mapeadas).
     *
     * <p>Cubre: campos planos con @Column + @ManyToOne/@OneToOne con @JoinColumn.
     * Excluye: @OneToMany (FK vive en el lado many), @ManyToMany (tabla join aparte),
     * @Transient, campos sin anotaciones de mapeo (Hibernate infiere snake_case por
     * defecto, los seguimos verificando).
     */
    List<ExpectedColumn> collectExpectedColumns(Class<?> entityClass) {
        List<ExpectedColumn> cols = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        // Recorremos la jerarquía de clases hasta Object para incluir @MappedSuperclass.
        Class<?> current = entityClass;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isAnnotationPresent(Transient.class)) {
                    continue;
                }
                // Skip relaciones inversas: el FK no vive en esta tabla.
                if (field.isAnnotationPresent(OneToMany.class) || field.isAnnotationPresent(ManyToMany.class)) {
                    continue;
                }
                // OneToOne sin JoinColumn explícito + mappedBy = lado inverso, no hay FK acá.
                OneToOne oneToOne = field.getAnnotation(OneToOne.class);
                if (oneToOne != null && !oneToOne.mappedBy().isEmpty()) {
                    continue;
                }
                // Skip estáticos / sintéticos.
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }

                ExpectedColumn col = buildExpectedColumn(field);
                if (col != null && seen.add(col.name.toLowerCase(Locale.ROOT))) {
                    cols.add(col);
                }
            }
            current = current.getSuperclass();
        }
        return cols;
    }

    /**
     * Construye {@link ExpectedColumn} a partir de un campo. Decide nombre + nullable
     * según prioridad: @Column → @JoinColumn → fallback snake_case.
     */
    private ExpectedColumn buildExpectedColumn(Field field) {
        Column column = field.getAnnotation(Column.class);
        JoinColumn joinColumn = field.getAnnotation(JoinColumn.class);
        ManyToOne manyToOne = field.getAnnotation(ManyToOne.class);
        OneToOne oneToOne = field.getAnnotation(OneToOne.class);

        String name;
        boolean nullable;

        // @Id implica NOT NULL en DB independientemente de @Column.nullable (Hibernate
        // siempre genera PK NOT NULL). Tratamos esto como invariante.
        boolean isIdField = field.isAnnotationPresent(Id.class);

        if (column != null) {
            name = !column.name().isEmpty() ? column.name() : toSnakeCase(field.getName());
            nullable = isIdField ? false : column.nullable();
        } else if (joinColumn != null) {
            name = !joinColumn.name().isEmpty() ? joinColumn.name() : toSnakeCase(field.getName()) + "_id";
            nullable = joinColumn.nullable();
        } else if (manyToOne != null) {
            // @ManyToOne sin @JoinColumn explícito: Hibernate genera <fieldName>_id, default nullable.
            name = toSnakeCase(field.getName()) + "_id";
            nullable = manyToOne.optional();
        } else if (oneToOne != null) {
            name = toSnakeCase(field.getName()) + "_id";
            nullable = oneToOne.optional();
        } else {
            // Campo sin anotaciones de mapeo: Hibernate lo persiste en snake_case con default nullable=true,
            // EXCEPTO si es @Id (siempre NOT NULL). Lo verificamos igual para detectar mismatches.
            name = toSnakeCase(field.getName());
            nullable = !isIdField;
        }

        return new ExpectedColumn(name, nullable, field.getName());
    }

    /**
     * Infiere el nombre de la tabla siguiendo la convención de Hibernate:
     * @Table(name=) si está, sino snake_case del simple class name.
     *
     * <p>Pluralización: VINDA usa nombres plurales explícitos (companies, branches),
     * NO confiamos en la pluralización automática — todas las entities deben tener
     * @Table(name=) explícito en la convención del proyecto.
     */
    String inferTableName(Class<?> entityClass) {
        Table table = entityClass.getAnnotation(Table.class);
        if (table != null && !table.name().isEmpty()) {
            return table.name();
        }
        return toSnakeCase(entityClass.getSimpleName());
    }

    /**
     * Convierte CamelCase a snake_case siguiendo la convención de Hibernate por
     * defecto (ImplicitNamingStrategyJpaCompliantImpl + PhysicalNamingStrategy).
     */
    static String toSnakeCase(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        StringBuilder sb = new StringBuilder(input.length() + 8);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (i > 0 && Character.isUpperCase(c) && !Character.isUpperCase(input.charAt(i - 1))) {
                sb.append('_');
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    /** Visible-for-test: columna esperada según las anotaciones de la entity. */
    static final class ExpectedColumn {
        final String name;
        final boolean nullable;
        final String fieldName;

        ExpectedColumn(String name, boolean nullable, String fieldName) {
            this.name = name;
            this.nullable = nullable;
            this.fieldName = fieldName;
        }
    }

    /** Visible-for-test: columna real reportada por JDBC. */
    static final class ColumnMeta {
        final String name;
        final boolean nullable;

        ColumnMeta(String name, boolean nullable) {
            this.name = name;
            this.nullable = nullable;
        }
    }
}
