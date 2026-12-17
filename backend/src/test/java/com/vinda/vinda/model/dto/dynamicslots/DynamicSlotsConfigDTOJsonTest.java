package com.vinda.vinda.model.dto.dynamicslots;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round-trip JSON test for DynamicSlotsConfigDTO.
 *
 * Critical contract: the Boolean wrapper field `isDynamicSlots` must serialize with
 * key "isDynamicSlots" (NOT "dynamicSlots"). Without @JsonProperty the Jackson+Lombok
 * combination would emit "dynamicSlots" and the frontend would see undefined.
 *
 * Same gotcha that hit TierPreview, OnboardingChat, TeamMember in this repo previously.
 */
@DisplayName("DynamicSlotsConfigDTO — JSON contract (isDynamicSlots key)")
class DynamicSlotsConfigDTOJsonTest {

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    @DisplayName("Serializes with key 'isDynamicSlots' (NOT 'dynamicSlots') — Jackson+Lombok gotcha")
    void serializes_isDynamicSlots_keyNotDynamicSlots() throws Exception {
        DynamicSlotsConfigDTO dto = DynamicSlotsConfigDTO.builder()
                .assignmentId(1L)
                .professionalId(10L)
                .professionalName("Laura")
                .isDynamicSlots(true)
                .bufferMinutesBetweenAppointments(15)
                .build();

        String json = mapper.writeValueAsString(dto);
        JsonNode node = mapper.readTree(json);

        // The key must be exactly "isDynamicSlots" (per @JsonProperty annotation on line 28).
        assertThat(node.has("isDynamicSlots"))
                .as("JSON must contain key 'isDynamicSlots' (with @JsonProperty)")
                .isTrue();
        assertThat(node.has("dynamicSlots"))
                .as("JSON must NOT contain key 'dynamicSlots' (would mean @JsonProperty is missing/wrong)")
                .isFalse();
        assertThat(node.get("isDynamicSlots").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("Deserializes 'isDynamicSlots: false' correctly into the Boolean wrapper field")
    void deserializes_isDynamicSlotsFalse() throws Exception {
        String json = """
            {
              "assignmentId": 1,
              "professionalId": 10,
              "professionalName": "Laura",
              "isDynamicSlots": false,
              "bufferMinutesBetweenAppointments": 0
            }
            """;

        DynamicSlotsConfigDTO dto = mapper.readValue(json, DynamicSlotsConfigDTO.class);

        assertThat(dto.getIsDynamicSlots()).isFalse();
        assertThat(dto.getProfessionalId()).isEqualTo(10L);
        assertThat(dto.getBufferMinutesBetweenAppointments()).isZero();
    }

    @Test
    @DisplayName("Deserializes 'isDynamicSlots: null' (Boolean wrapper, distinct from false)")
    void deserializes_isDynamicSlotsNull() throws Exception {
        String json = """
            {
              "assignmentId": 1,
              "professionalId": 10,
              "isDynamicSlots": null
            }
            """;

        DynamicSlotsConfigDTO dto = mapper.readValue(json, DynamicSlotsConfigDTO.class);

        assertThat(dto.getIsDynamicSlots())
                .as("Boolean wrapper preserves null (different from false) — Boolean.TRUE.equals(null) safely returns false in service layer")
                .isNull();
    }

    @Test
    @DisplayName("Round-trip preserves all fields including the Boolean isDynamicSlots wrapper")
    void roundTrip_preservesIsDynamicSlots() throws Exception {
        DynamicSlotsConfigDTO original = DynamicSlotsConfigDTO.builder()
                .assignmentId(99L)
                .professionalId(15L)
                .professionalName("Laura García")
                .branchId(3L)
                .branchName("Consultorio")
                .isDynamicSlots(true)
                .bufferMinutesBetweenAppointments(10)
                .build();

        String json = mapper.writeValueAsString(original);
        DynamicSlotsConfigDTO restored = mapper.readValue(json, DynamicSlotsConfigDTO.class);

        assertThat(restored.getAssignmentId()).isEqualTo(99L);
        assertThat(restored.getProfessionalId()).isEqualTo(15L);
        assertThat(restored.getProfessionalName()).isEqualTo("Laura García");
        assertThat(restored.getBranchId()).isEqualTo(3L);
        assertThat(restored.getIsDynamicSlots()).isTrue();
        assertThat(restored.getBufferMinutesBetweenAppointments()).isEqualTo(10);
    }
}
