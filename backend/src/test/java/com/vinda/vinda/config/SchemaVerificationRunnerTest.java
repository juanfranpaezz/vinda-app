package com.vinda.vinda.config;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests para {@link SchemaVerificationRunner}.
 *
 * <p>Verifica la lógica de detección de drift sin levantar Spring context: mockea
 * {@link DatabaseMetaData} con {@link ResultSet} controlados, y usa entities ficticias
 * declaradas como inner classes para ejercitar la reflection.
 *
 * <p>Cobertura:
 * <ul>
 *   <li>{@code toSnakeCase} (helper estático)</li>
 *   <li>{@code inferTableName} con y sin @Table</li>
 *   <li>{@code collectExpectedColumns} con @Column / @JoinColumn / @ManyToOne / @OneToMany / @Transient</li>
 *   <li>{@code compareEntityVsTable}: clean / missing column / nullable mismatch / missing table</li>
 * </ul>
 *
 * @since CAT-15 / WAVE-A2 (2026-04-25)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SchemaVerificationRunner")
class SchemaVerificationRunnerTest {

    @Mock
    private DataSource dataSource;

    private SchemaVerificationRunner runner;

    @BeforeEach
    void setUp() {
        runner = new SchemaVerificationRunner(dataSource);
    }

    // ----- toSnakeCase -----

    @Test
    @DisplayName("toSnakeCase: convierte CamelCase a snake_case")
    void toSnakeCase_camelToSnake() {
        assertThat(SchemaVerificationRunner.toSnakeCase("createdAt")).isEqualTo("created_at");
        assertThat(SchemaVerificationRunner.toSnakeCase("ConsentRecord")).isEqualTo("consent_record");
        assertThat(SchemaVerificationRunner.toSnakeCase("name")).isEqualTo("name");
    }

    @Test
    @DisplayName("toSnakeCase: maneja siglas consecutivas (HTMLParser → htmlparser, no h_t_m_l)")
    void toSnakeCase_consecutiveCapitals() {
        // Convención: solo separamos cuando el char anterior NO era mayúscula. Esto da
        // "htmlparser" para HTMLParser (acepable: Hibernate hace lo mismo por defecto).
        assertThat(SchemaVerificationRunner.toSnakeCase("HTMLParser")).isEqualTo("htmlparser");
    }

    // ----- inferTableName -----

    @Test
    @DisplayName("inferTableName: usa @Table.name() cuando está presente")
    void inferTableName_withAnnotation() {
        assertThat(runner.inferTableName(EntityWithTableName.class)).isEqualTo("custom_table");
    }

    @Test
    @DisplayName("inferTableName: fallback a snake_case del simple class name")
    void inferTableName_fallbackSnakeCase() {
        assertThat(runner.inferTableName(EntityWithoutTableName.class)).isEqualTo("entity_without_table_name");
    }

    // ----- collectExpectedColumns -----

    @Test
    @DisplayName("collectExpectedColumns: lee @Column con name y nullable")
    void collectExpectedColumns_columnAnnotation() {
        List<SchemaVerificationRunner.ExpectedColumn> cols =
                runner.collectExpectedColumns(EntityWithTableName.class);

        assertThat(cols).extracting(c -> c.name).contains("id", "custom_name");
        SchemaVerificationRunner.ExpectedColumn nameCol = cols.stream()
                .filter(c -> c.name.equals("custom_name"))
                .findFirst().orElseThrow();
        assertThat(nameCol.nullable).isFalse();
    }

    @Test
    @DisplayName("collectExpectedColumns: lee @JoinColumn para FK")
    void collectExpectedColumns_joinColumnAnnotation() {
        List<SchemaVerificationRunner.ExpectedColumn> cols =
                runner.collectExpectedColumns(EntityWithFK.class);

        assertThat(cols).extracting(c -> c.name).contains("parent_id");
        SchemaVerificationRunner.ExpectedColumn fkCol = cols.stream()
                .filter(c -> c.name.equals("parent_id"))
                .findFirst().orElseThrow();
        assertThat(fkCol.nullable).isFalse();
    }

    @Test
    @DisplayName("collectExpectedColumns: ignora @Transient, @OneToMany, campos estáticos")
    void collectExpectedColumns_ignoresExcluded() {
        List<SchemaVerificationRunner.ExpectedColumn> cols =
                runner.collectExpectedColumns(EntityWithTransient.class);

        assertThat(cols).extracting(c -> c.name)
                .doesNotContain("transient_field", "children", "static_field");
    }

    // ----- compareEntityVsTable -----

    @Test
    @DisplayName("compareEntityVsTable: schema clean → 0 drifts")
    void compareEntityVsTable_clean() throws Exception {
        DatabaseMetaData dbMeta = mock(DatabaseMetaData.class);
        ResultSet rs = stubColumns(
                col("id", "NO"),
                col("custom_name", "NO")
        );
        when(dbMeta.getColumns(any(), any(), eq("custom_table"), eq("%"))).thenReturn(rs);

        int drifts = runner.compareEntityVsTable(EntityWithTableName.class, dbMeta, null, "custom_table");

        assertThat(drifts).isZero();
    }

    @Test
    @DisplayName("compareEntityVsTable: columna faltante en DB → 1 drift")
    void compareEntityVsTable_missingColumn() throws Exception {
        DatabaseMetaData dbMeta = mock(DatabaseMetaData.class);
        ResultSet rs = stubColumns(
                col("id", "NO")
                // custom_name MISSING
        );
        when(dbMeta.getColumns(any(), any(), eq("custom_table"), eq("%"))).thenReturn(rs);

        int drifts = runner.compareEntityVsTable(EntityWithTableName.class, dbMeta, null, "custom_table");

        assertThat(drifts).isEqualTo(1);
    }

    @Test
    @DisplayName("compareEntityVsTable: nullable mismatch (entity NOT NULL, DB nullable) → 1 drift")
    void compareEntityVsTable_nullableMismatch() throws Exception {
        DatabaseMetaData dbMeta = mock(DatabaseMetaData.class);
        ResultSet rs = stubColumns(
                col("id", "NO"),
                col("custom_name", "YES") // entity dice nullable=false, DB dice YES → drift
        );
        when(dbMeta.getColumns(any(), any(), eq("custom_table"), eq("%"))).thenReturn(rs);

        int drifts = runner.compareEntityVsTable(EntityWithTableName.class, dbMeta, null, "custom_table");

        assertThat(drifts).isEqualTo(1);
    }

    @Test
    @DisplayName("compareEntityVsTable: tabla faltante → 1 drift CRÍTICO")
    void compareEntityVsTable_missingTable() throws Exception {
        DatabaseMetaData dbMeta = mock(DatabaseMetaData.class);
        ResultSet rs = stubColumns(); // no rows = tabla no existe
        when(dbMeta.getColumns(any(), any(), eq("custom_table"), eq("%"))).thenReturn(rs);

        int drifts = runner.compareEntityVsTable(EntityWithTableName.class, dbMeta, null, "custom_table");

        assertThat(drifts).isEqualTo(1);
    }

    @Test
    @DisplayName("compareEntityVsTable: múltiples drifts se suman correctamente")
    void compareEntityVsTable_multipleDrifts() throws Exception {
        DatabaseMetaData dbMeta = mock(DatabaseMetaData.class);
        ResultSet rs = stubColumns(
                col("id", "YES") // @Id implica NOT NULL pero DB dice YES → drift #1
                // custom_name MISSING → drift #2
        );
        when(dbMeta.getColumns(any(), any(), eq("custom_table"), eq("%"))).thenReturn(rs);

        int drifts = runner.compareEntityVsTable(EntityWithTableName.class, dbMeta, null, "custom_table");

        assertThat(drifts).isEqualTo(2);
    }

    @Test
    @DisplayName("compareEntityVsTable: @Id implica NOT NULL — drift si DB lo reporta nullable")
    void compareEntityVsTable_idAlwaysNotNull() throws Exception {
        DatabaseMetaData dbMeta = mock(DatabaseMetaData.class);
        ResultSet rs = stubColumns(
                col("id", "YES") // @Id sin @Column explícito, DB nullable → drift
        );
        when(dbMeta.getColumns(any(), any(), eq("entity_without_table_name"), eq("%"))).thenReturn(rs);

        int drifts = runner.compareEntityVsTable(EntityWithoutTableName.class, dbMeta, null, "entity_without_table_name");

        assertThat(drifts).isEqualTo(1);
    }

    // ----- helpers -----

    /** Stubs un ResultSet que itera por las columnas dadas. */
    private ResultSet stubColumns(ColumnRow... rows) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        AtomicInteger idx = new AtomicInteger(-1);
        // lenient para permitir tests donde no se consume todo el ResultSet sin warning
        lenient().when(rs.next()).thenAnswer(inv -> idx.incrementAndGet() < rows.length);
        lenient().when(rs.getString("COLUMN_NAME")).thenAnswer(inv -> rows[idx.get()].name);
        lenient().when(rs.getString("IS_NULLABLE")).thenAnswer(inv -> rows[idx.get()].isNullable);
        return rs;
    }

    private ColumnRow col(String name, String isNullable) {
        return new ColumnRow(name, isNullable);
    }

    private static final class ColumnRow {
        final String name;
        final String isNullable;

        ColumnRow(String name, String isNullable) {
            this.name = name;
            this.isNullable = isNullable;
        }
    }

    // ----- fixtures: entities ficticias -----
    //
    // NOTE (B5 fix 2026-04-25): these are intentionally NOT annotated @Entity.
    // The previous version used @Entity inner classes, which Hibernate scans on
    // ANY @SpringBootTest in this codebase, causing "Association mappedBy ...
    // references the wrong entity type" failures for EntityWithTransient.children.
    // SchemaVerificationRunner uses reflection on jakarta.persistence annotations
    // directly — it does NOT need Hibernate to register them as managed entities.
    // We keep the @Column / @JoinColumn / @ManyToOne / @OneToMany / @Transient
    // annotations because the runner reads those via reflection. We use @Table to
    // exercise inferTableName, but that's a class-level annotation only — not
    // sufficient on its own to make Hibernate scan the class as an entity.

    @Table(name = "custom_table")
    static class EntityWithTableName {
        @Id
        private Long id;

        @Column(name = "custom_name", nullable = false)
        private String name;
    }

    static class EntityWithoutTableName {
        @Id
        private Long id;
    }

    @Table(name = "child")
    static class EntityWithFK {
        @Id
        private Long id;

        @ManyToOne
        @JoinColumn(name = "parent_id", nullable = false)
        private EntityWithTableName parent;
    }

    @Table(name = "with_transient")
    static class EntityWithTransient {
        @Id
        private Long id;

        @Transient
        private String transientField;

        @OneToMany(mappedBy = "parent")
        private List<EntityWithFK> children;

        static String staticField = "ignored";
    }
}
