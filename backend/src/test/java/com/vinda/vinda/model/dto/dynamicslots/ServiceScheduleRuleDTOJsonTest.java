package com.vinda.vinda.model.dto.dynamicslots;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.enums.Weekday;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round-trip JSON tests for ServiceScheduleRuleDTO (Wave SD-2 / Wave SD-BE).
 *
 * Verifies the CONTRACT between frontend payload and backend DTO:
 *  - The boolean isXxx field serializes as "isActive" (NOT "active") — this is the Jackson+Lombok
 *    gotcha that has bitten this repo 3 times (TierPreview, OnboardingChat, TeamMember).
 *  - slotDurationOverrideMinutes round-trips correctly: null preserved (backward compat fallback),
 *    integer preserved (Q5=A override).
 *  - @Positive validation rejects ≤ 0 but accepts null (defense in depth; service layer also validates).
 *  - LocalTime serializes as "HH:mm:ss" (JSR-310 module — findAndRegisterModules).
 *
 * If any test fails, the frontend payload arriving as
 *   { "isActive": true, "slotDurationOverrideMinutes": 60, ... }
 * would deserialize partially/null and persistence would silently lose the value.
 */
@DisplayName("ServiceScheduleRuleDTO — JSON round-trip + validation contract")
class ServiceScheduleRuleDTOJsonTest {

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    // ── 1. Serialization key (isActive, NOT active) ───────────────────────────

    @Test
    @DisplayName("Serializes the boolean field with key 'isActive' (NOT 'active') — Jackson+Lombok gotcha")
    void serializes_isActive_keyNotActive() throws Exception {
        ServiceScheduleRuleDTO dto = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY)
                .isActive(true)
                .build();

        String json = mapper.writeValueAsString(dto);
        JsonNode node = mapper.readTree(json);

        // The key must be exactly "isActive" (per @JsonProperty annotation).
        // Without @JsonProperty Lombok+Jackson would emit "active" (the field name with "is" stripped),
        // breaking the contract with the frontend which sends/expects "isActive".
        assertThat(node.has("isActive"))
                .as("JSON must contain key 'isActive' (with @JsonProperty)")
                .isTrue();
        assertThat(node.has("active"))
                .as("JSON must NOT contain key 'active' (would mean @JsonProperty is missing)")
                .isFalse();
        assertThat(node.get("isActive").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("Serializes isActive=false correctly (not stripped by Builder.Default)")
    void serializes_isActiveFalse_explicit() throws Exception {
        // Build via no-args + setter to bypass Builder.Default sticky-true behavior.
        // With Boolean wrapper: Lombok @Data generates getIsActive/setIsActive (NOT isActive/setActive).
        ServiceScheduleRuleDTO dto = new ServiceScheduleRuleDTO();
        dto.setWeekday(Weekday.TUESDAY);
        dto.setIsActive(Boolean.FALSE);

        String json = mapper.writeValueAsString(dto);
        JsonNode node = mapper.readTree(json);

        assertThat(node.get("isActive").asBoolean()).isFalse();
    }

    // ── 2. Deserialization (frontend payload → DTO) ───────────────────────────

    @Test
    @DisplayName("Deserializes frontend payload with 'isActive: true' into the boolean field correctly")
    void deserializes_frontendPayload_isActiveTrue() throws Exception {
        // This is exactly the shape ServiceScheduleMatrix.jsx:189-194 sends.
        String json = """
            {
              "id": null,
              "weekday": "MONDAY",
              "startTime": "09:00:00",
              "endTime": "18:00:00",
              "isActive": true
            }
            """;

        ServiceScheduleRuleDTO dto = mapper.readValue(json, ServiceScheduleRuleDTO.class);

        assertThat(dto.getWeekday()).isEqualTo(Weekday.MONDAY);
        assertThat(dto.getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(dto.getEndTime()).isEqualTo(LocalTime.of(18, 0));
        // Wrapper Boolean → Lombok genera getIsActive() (no isActive()) — esto evita el dual-key bug.
        assertThat(dto.getIsActive()).isTrue();
        assertThat(dto.getSlotDurationOverrideMinutes())
                .as("frontend that omits slotDurationOverrideMinutes → null in DTO → backward compat fallback")
                .isNull();
    }

    @Test
    @DisplayName("Deserializes 'isActive: false' correctly (Boolean wrapper preserves explicit false)")
    void deserializes_isActiveFalse() throws Exception {
        String json = """
            {
              "weekday": "FRIDAY",
              "isActive": false
            }
            """;

        ServiceScheduleRuleDTO dto = mapper.readValue(json, ServiceScheduleRuleDTO.class);

        assertThat(dto.getIsActive()).isFalse();
    }

    @Test
    @DisplayName("Deserializes slotDurationOverrideMinutes: 60 (Q5=A per-rule override)")
    void deserializes_slotDurationOverride_present() throws Exception {
        String json = """
            {
              "weekday": "MONDAY",
              "startTime": "10:00:00",
              "endTime": "13:00:00",
              "isActive": true,
              "slotDurationOverrideMinutes": 60
            }
            """;

        ServiceScheduleRuleDTO dto = mapper.readValue(json, ServiceScheduleRuleDTO.class);

        assertThat(dto.getSlotDurationOverrideMinutes()).isEqualTo(60);
    }

    @Test
    @DisplayName("Deserializes slotDurationOverrideMinutes: null (backward compat fallback to Service.durationMinutes)")
    void deserializes_slotDurationOverride_null() throws Exception {
        String json = """
            {
              "weekday": "MONDAY",
              "isActive": true,
              "slotDurationOverrideMinutes": null
            }
            """;

        ServiceScheduleRuleDTO dto = mapper.readValue(json, ServiceScheduleRuleDTO.class);

        assertThat(dto.getSlotDurationOverrideMinutes()).isNull();
    }

    // ── 3. Round-trip (DTO → JSON → DTO) preserves all fields ─────────────────

    @Test
    @DisplayName("Round-trip preserves all fields including slotDurationOverrideMinutes")
    void roundTrip_preservesAllFields() throws Exception {
        ServiceScheduleRuleDTO original = ServiceScheduleRuleDTO.builder()
                .id(42L)
                .weekday(Weekday.WEDNESDAY)
                .startTime(LocalTime.of(8, 30))
                .endTime(LocalTime.of(14, 15))
                .isActive(true)
                .slotDurationOverrideMinutes(45)
                .build();

        String json = mapper.writeValueAsString(original);
        ServiceScheduleRuleDTO restored = mapper.readValue(json, ServiceScheduleRuleDTO.class);

        assertThat(restored.getId()).isEqualTo(42L);
        assertThat(restored.getWeekday()).isEqualTo(Weekday.WEDNESDAY);
        assertThat(restored.getStartTime()).isEqualTo(LocalTime.of(8, 30));
        assertThat(restored.getEndTime()).isEqualTo(LocalTime.of(14, 15));
        assertThat(restored.getIsActive()).isTrue();
        assertThat(restored.getSlotDurationOverrideMinutes()).isEqualTo(45);
    }

    // ── 4. Bean Validation contract ────────────────────────────────────────────

    @Test
    @DisplayName("@Positive rejects slotDurationOverrideMinutes <= 0 (defense in depth)")
    void validation_rejectsNonPositiveSlotDuration() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();

            ServiceScheduleRuleDTO dto = ServiceScheduleRuleDTO.builder()
                    .weekday(Weekday.MONDAY)
                    .slotDurationOverrideMinutes(0)
                    .build();

            Set<ConstraintViolation<ServiceScheduleRuleDTO>> violations = validator.validate(dto);

            assertThat(violations)
                    .as("slotDurationOverrideMinutes=0 must fail @Positive")
                    .isNotEmpty();
            assertThat(violations)
                    .anyMatch(v -> v.getPropertyPath().toString().equals("slotDurationOverrideMinutes"));
        }
    }

    @Test
    @DisplayName("@Positive accepts null (backward compat — null means fallback to Service.durationMinutes)")
    void validation_acceptsNullSlotDuration() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();

            ServiceScheduleRuleDTO dto = ServiceScheduleRuleDTO.builder()
                    .weekday(Weekday.MONDAY)
                    .slotDurationOverrideMinutes(null)
                    .build();

            Set<ConstraintViolation<ServiceScheduleRuleDTO>> violations = validator.validate(dto);

            // No violation for slotDurationOverrideMinutes — null is intentionally valid.
            assertThat(violations)
                    .noneMatch(v -> v.getPropertyPath().toString().equals("slotDurationOverrideMinutes"));
        }
    }

    @Test
    @DisplayName("@Positive accepts positive integer (60min override per Q5=A)")
    void validation_acceptsPositiveSlotDuration() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();

            ServiceScheduleRuleDTO dto = ServiceScheduleRuleDTO.builder()
                    .weekday(Weekday.MONDAY)
                    .slotDurationOverrideMinutes(60)
                    .build();

            Set<ConstraintViolation<ServiceScheduleRuleDTO>> violations = validator.validate(dto);

            assertThat(violations)
                    .noneMatch(v -> v.getPropertyPath().toString().equals("slotDurationOverrideMinutes"));
        }
    }

    @Test
    @DisplayName("@NotNull on weekday rejects missing weekday")
    void validation_rejectsNullWeekday() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();

            ServiceScheduleRuleDTO dto = ServiceScheduleRuleDTO.builder()
                    .weekday(null)
                    .build();

            Set<ConstraintViolation<ServiceScheduleRuleDTO>> violations = validator.validate(dto);

            assertThat(violations)
                    .as("weekday=null must fail @NotNull")
                    .anyMatch(v -> v.getPropertyPath().toString().equals("weekday"));
        }
    }
}
