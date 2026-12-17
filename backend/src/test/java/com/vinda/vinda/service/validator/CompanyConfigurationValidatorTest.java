package com.vinda.vinda.service.validator;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.company.CompanyConfigurationDTO;
import com.vinda.vinda.model.enums.BranchType;
import com.vinda.vinda.model.enums.ClientsPerAppointment;
import com.vinda.vinda.model.enums.OwnerType;
import com.vinda.vinda.model.enums.ProfessionalsPerAppointment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests exhaustivos para CompanyConfigurationValidator.
 *
 * Cubre todas las reglas de validación del wizard de creación de empresa:
 * R1-R4:  Campos obligatorios
 * R5-R6:  Constraints branchType ↔ hasMultipleRooms
 * R7:     Constraint ownerType ↔ hasEmployees
 * R8-R12: Rangos de valores numéricos
 */
@DisplayName("CompanyConfigurationValidator")
class CompanyConfigurationValidatorTest {

    private CompanyConfigurationValidator validator;

    @BeforeEach
    void setUp() {
        validator = new CompanyConfigurationValidator();
    }

    private CompanyConfigurationDTO.CompanyConfigurationDTOBuilder validBase() {
        return CompanyConfigurationDTO.builder()
                .ownerType(OwnerType.COMPANY_OWNER)
                .ownerIsProfessional(false)
                .hasEmployees(true)
                .branchType(BranchType.SINGLE)
                .hasMultipleRooms(false)
                .professionalsPerAppointment(ProfessionalsPerAppointment.ONE)
                .clientsPerAppointment(ClientsPerAppointment.ONE)
                .defaultSlotMinutes(45)
                .minHoursBeforeBooking(24)
                .maxDaysBeforeBooking(30)
                .minHoursBeforeCancel(24)
                .maxStrikes(3)
                .allowEmergencyBooking(false)
                .autoApproveBookings(true);
    }

    // ═══════════════════════════════════════════════════════════════════
    //  HAPPY PATH
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Happy Path — configuraciones válidas completas")
    class HappyPath {

        @Test
        @DisplayName("TC-01: Profesional independiente mínimo")
        void tc01_independentProfessional() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.INDEPENDENT_ACTOR)
                    .ownerIsProfessional(true)
                    .hasEmployees(false)
                    .branchType(BranchType.SINGLE)
                    .hasMultipleRooms(false)
                    .professionalsPerAppointment(ProfessionalsPerAppointment.ONE_OR_MORE)
                    .clientsPerAppointment(ClientsPerAppointment.ONE)
                    .defaultSlotMinutes(45)
                    .minHoursBeforeBooking(24)
                    .maxDaysBeforeBooking(null)
                    .minHoursBeforeCancel(24)
                    .maxStrikes(3)
                    .allowEmergencyBooking(false)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("TC-02: Empresa con empleados + múltiples sedes")
        void tc02_companyWithEmployeesMultipleBranches() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.COMPANY_OWNER)
                    .ownerIsProfessional(false)
                    .hasEmployees(true)
                    .branchType(BranchType.MULTIPLE)
                    .hasMultipleRooms(true)
                    .professionalsPerAppointment(ProfessionalsPerAppointment.ONE)
                    .clientsPerAppointment(ClientsPerAppointment.MULTIPLE)
                    .defaultSlotMinutes(30)
                    .minHoursBeforeBooking(3)
                    .maxDaysBeforeBooking(30)
                    .minHoursBeforeCancel(3)
                    .maxStrikes(5)
                    .allowEmergencyBooking(true)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("TC-03: Alquiler de espacios (sin profesionales)")
        void tc03_spaceRentalMode() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.COMPANY_OWNER)
                    .ownerIsProfessional(false)
                    .hasEmployees(false)
                    .branchType(BranchType.SINGLE)
                    .hasMultipleRooms(true)
                    .professionalsPerAppointment(ProfessionalsPerAppointment.NONE)
                    .clientsPerAppointment(ClientsPerAppointment.NONE)
                    .minHoursBeforeBooking(0)
                    .maxDaysBeforeBooking(90)
                    .minHoursBeforeCancel(0)
                    .maxStrikes(null)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("TC-04: Virtual only")
        void tc04_virtualOnly() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.INDEPENDENT_ACTOR)
                    .ownerIsProfessional(true)
                    .hasEmployees(false)
                    .branchType(BranchType.VIRTUAL_ONLY)
                    .hasMultipleRooms(null)
                    .professionalsPerAppointment(ProfessionalsPerAppointment.ONE)
                    .clientsPerAppointment(ClientsPerAppointment.ONE)
                    .defaultSlotMinutes(50)
                    .minHoursBeforeBooking(1)
                    .maxDaysBeforeBooking(null)
                    .minHoursBeforeCancel(1)
                    .maxStrikes(1)
                    .allowEmergencyBooking(true)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("TC-05: Mix presencial/virtual + clientes grupales")
        void tc05_mixWithGroupClients() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.COMPANY_OWNER)
                    .ownerIsProfessional(true)
                    .hasEmployees(true)
                    .branchType(BranchType.MIX)
                    .hasMultipleRooms(false)
                    .professionalsPerAppointment(ProfessionalsPerAppointment.MULTIPLE)
                    .clientsPerAppointment(ClientsPerAppointment.BOTH)
                    .defaultSlotMinutes(120)
                    .minHoursBeforeBooking(48)
                    .maxDaysBeforeBooking(60)
                    .minHoursBeforeCancel(48)
                    .maxStrikes(3)
                    .allowEmergencyBooking(true)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("TC-06: maxStrikes=null (sin límite de ausencias)")
        void tc06_unlimitedStrikes() {
            CompanyConfigurationDTO dto = validBase()
                    .maxStrikes(null)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("TC-07: minHoursBeforeBooking=0 (sin restricción)")
        void tc07_noMinBookingHours() {
            CompanyConfigurationDTO dto = validBase()
                    .minHoursBeforeBooking(0)
                    .maxDaysBeforeBooking(7)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("TC-08: Borderline maxDays=7 + minHours=168 (7 days)")
        void tc08_borderlineBookingWindow() {
            CompanyConfigurationDTO dto = validBase()
                    .minHoursBeforeBooking(168)
                    .maxDaysBeforeBooking(7)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("TC-16: Company owner que también es profesional")
        void tc16_ownerAlsoProfessional() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.COMPANY_OWNER)
                    .ownerIsProfessional(true)
                    .hasEmployees(true)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("Null optionals son aceptados")
        void nullOptionalsAccepted() {
            CompanyConfigurationDTO dto = validBase()
                    .defaultSlotMinutes(null)
                    .minHoursBeforeBooking(null)
                    .maxDaysBeforeBooking(null)
                    .minHoursBeforeCancel(null)
                    .maxStrikes(null)
                    .allowEmergencyBooking(null)
                    .autoApproveBookings(null)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  REQUIRED FIELDS (R1-R4)
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("R1-R4: Campos obligatorios")
    class RequiredFields {

        @Test
        @DisplayName("R1: ownerType null → excepción")
        void r1_nullOwnerType() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(null)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("ownerType"));
        }

        @Test
        @DisplayName("R2: branchType null → excepción")
        void r2_nullBranchType() {
            CompanyConfigurationDTO dto = validBase()
                    .branchType(null)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("branchType"));
        }

        @Test
        @DisplayName("R3: clientsPerAppointment null → excepción")
        void r3_nullClientsPerAppointment() {
            CompanyConfigurationDTO dto = validBase()
                    .clientsPerAppointment(null)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("clientsPerAppointment"));
        }

        @Test
        @DisplayName("R4: professionalsPerAppointment null → excepción")
        void r4_nullProfessionalsPerAppointment() {
            CompanyConfigurationDTO dto = validBase()
                    .professionalsPerAppointment(null)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("professionalsPerAppointment"));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  BRANCH TYPE CONSTRAINTS (R5-R6)
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("R5-R6: branchType ↔ hasMultipleRooms")
    class BranchTypeConstraints {

        @Test
        @DisplayName("R5/TC-10: VIRTUAL_ONLY + hasMultipleRooms=true → excepción")
        void r5_virtualOnlyWithRoomsTrue() {
            CompanyConfigurationDTO dto = validBase()
                    .branchType(BranchType.VIRTUAL_ONLY)
                    .hasMultipleRooms(true)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("hasMultipleRooms"));
            assertTrue(ex.getMessage().contains("VIRTUAL_ONLY"));
        }

        @Test
        @DisplayName("R5: VIRTUAL_ONLY + hasMultipleRooms=false → excepción")
        void r5_virtualOnlyWithRoomsFalse() {
            CompanyConfigurationDTO dto = validBase()
                    .branchType(BranchType.VIRTUAL_ONLY)
                    .hasMultipleRooms(false)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("VIRTUAL_ONLY"));
        }

        @Test
        @DisplayName("R5: VIRTUAL_ONLY + hasMultipleRooms=null → OK")
        void r5_virtualOnlyWithRoomsNull() {
            CompanyConfigurationDTO dto = validBase()
                    .branchType(BranchType.VIRTUAL_ONLY)
                    .hasMultipleRooms(null)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @ParameterizedTest
        @EnumSource(value = BranchType.class, names = {"SINGLE", "MULTIPLE", "MIX"})
        @DisplayName("R6/TC-11: Tipos físicos + hasMultipleRooms=null → excepción")
        void r6_physicalTypeWithRoomsNull(BranchType type) {
            CompanyConfigurationDTO dto = validBase()
                    .branchType(type)
                    .hasMultipleRooms(null)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("hasMultipleRooms"));
        }

        @ParameterizedTest
        @EnumSource(value = BranchType.class, names = {"SINGLE", "MULTIPLE", "MIX"})
        @DisplayName("R6: Tipos físicos + hasMultipleRooms=true → OK")
        void r6_physicalTypeWithRoomsTrue(BranchType type) {
            CompanyConfigurationDTO dto = validBase()
                    .branchType(type)
                    .hasMultipleRooms(true)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @ParameterizedTest
        @EnumSource(value = BranchType.class, names = {"SINGLE", "MULTIPLE", "MIX"})
        @DisplayName("R6: Tipos físicos + hasMultipleRooms=false → OK")
        void r6_physicalTypeWithRoomsFalse(BranchType type) {
            CompanyConfigurationDTO dto = validBase()
                    .branchType(type)
                    .hasMultipleRooms(false)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  OWNER TYPE CONSTRAINTS (R7)
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("R7: ownerType ↔ hasEmployees")
    class OwnerTypeConstraints {

        @Test
        @DisplayName("R7/TC-09: INDEPENDENT_ACTOR + hasEmployees=true → excepción")
        void r7_independentWithEmployees() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.INDEPENDENT_ACTOR)
                    .hasEmployees(true)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("independiente"));
        }

        @Test
        @DisplayName("R7: INDEPENDENT_ACTOR + hasEmployees=false → OK")
        void r7_independentWithoutEmployees() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.INDEPENDENT_ACTOR)
                    .hasEmployees(false)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("R7: COMPANY_OWNER + hasEmployees=true → OK")
        void r7_companyWithEmployees() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.COMPANY_OWNER)
                    .hasEmployees(true)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("R7: COMPANY_OWNER + hasEmployees=false → OK (trabaja solo)")
        void r7_companyWithoutEmployees() {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(OwnerType.COMPANY_OWNER)
                    .hasEmployees(false)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  PREFERENCE VALUE RANGES (R8-R12)
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("R8-R12: Rangos de valores numéricos")
    class PreferenceRanges {

        @Test
        @DisplayName("R8/TC-12: minHoursBeforeBooking=-1 → excepción")
        void r8_negativeMinHoursBooking() {
            CompanyConfigurationDTO dto = validBase()
                    .minHoursBeforeBooking(-1)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("minHoursBeforeBooking"));
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 1, 3, 12, 24, 48, 168})
        @DisplayName("R8: minHoursBeforeBooking válidos")
        void r8_validMinHoursBooking(int hours) {
            CompanyConfigurationDTO dto = validBase()
                    .minHoursBeforeBooking(hours)
                    .maxDaysBeforeBooking(null)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("R9/TC-13: maxDaysBeforeBooking=0 → excepción")
        void r9_zeroMaxDays() {
            CompanyConfigurationDTO dto = validBase()
                    .maxDaysBeforeBooking(0)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("maxDaysBeforeBooking"));
        }

        @Test
        @DisplayName("R9: maxDaysBeforeBooking=-5 → excepción")
        void r9_negativeMaxDays() {
            CompanyConfigurationDTO dto = validBase()
                    .maxDaysBeforeBooking(-5)
                    .build();

            assertThrows(InvalidEntityException.class, () -> validator.validate(dto));
        }

        @Test
        @DisplayName("R9: maxDaysBeforeBooking=null → OK (sin límite)")
        void r9_nullMaxDays() {
            CompanyConfigurationDTO dto = validBase()
                    .maxDaysBeforeBooking(null)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("R10: minHoursBeforeCancel=-1 → excepción")
        void r10_negativeMinHoursCancel() {
            CompanyConfigurationDTO dto = validBase()
                    .minHoursBeforeCancel(-1)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("minHoursBeforeCancel"));
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 1, 3, 12, 24, 48})
        @DisplayName("R10: minHoursBeforeCancel válidos")
        void r10_validMinHoursCancel(int hours) {
            CompanyConfigurationDTO dto = validBase()
                    .minHoursBeforeCancel(hours)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("R11/TC-14: maxStrikes=0 → excepción")
        void r11_zeroMaxStrikes() {
            CompanyConfigurationDTO dto = validBase()
                    .maxStrikes(0)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("maxStrikes"));
        }

        @Test
        @DisplayName("R11: maxStrikes=-1 → excepción")
        void r11_negativeMaxStrikes() {
            CompanyConfigurationDTO dto = validBase()
                    .maxStrikes(-1)
                    .build();

            assertThrows(InvalidEntityException.class, () -> validator.validate(dto));
        }

        @Test
        @DisplayName("R11: maxStrikes=null → OK (sin límite)")
        void r11_nullMaxStrikes() {
            CompanyConfigurationDTO dto = validBase()
                    .maxStrikes(null)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }

        @Test
        @DisplayName("R12/TC-15: defaultSlotMinutes=-5 → excepción")
        void r12_negativeSlotMinutes() {
            CompanyConfigurationDTO dto = validBase()
                    .defaultSlotMinutes(-5)
                    .build();

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> validator.validate(dto));
            assertTrue(ex.getMessage().contains("defaultSlotMinutes"));
        }

        @Test
        @DisplayName("R12: defaultSlotMinutes=0 → excepción")
        void r12_zeroSlotMinutes() {
            CompanyConfigurationDTO dto = validBase()
                    .defaultSlotMinutes(0)
                    .build();

            assertThrows(InvalidEntityException.class, () -> validator.validate(dto));
        }

        @ParameterizedTest
        @ValueSource(ints = {15, 20, 30, 45, 50, 60, 90, 120})
        @DisplayName("R12: defaultSlotMinutes válidos del wizard")
        void r12_validSlotMinutes(int minutes) {
            CompanyConfigurationDTO dto = validBase()
                    .defaultSlotMinutes(minutes)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  PAIRWISE: Todas las combinaciones de enums principales
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Pairwise: professionalsPerAppointment × clientsPerAppointment")
    class PairwiseProfessionalsClients {

        @ParameterizedTest
        @MethodSource("allValidProfClientCombinations")
        @DisplayName("Todas las combinaciones prof×client válidas pasan validación")
        void allCombinationsValid(ProfessionalsPerAppointment prof, ClientsPerAppointment client) {
            CompanyConfigurationDTO dto = validBase()
                    .professionalsPerAppointment(prof)
                    .clientsPerAppointment(client)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto),
                    "Falló con prof=" + prof + " client=" + client);
        }

        static Stream<Arguments> allValidProfClientCombinations() {
            Stream.Builder<Arguments> builder = Stream.builder();
            for (ProfessionalsPerAppointment prof : ProfessionalsPerAppointment.values()) {
                for (ClientsPerAppointment client : ClientsPerAppointment.values()) {
                    builder.add(Arguments.of(prof, client));
                }
            }
            return builder.build();
        }
    }

    @Nested
    @DisplayName("Pairwise: ownerType × branchType (con constraints)")
    class PairwiseOwnerBranch {

        @ParameterizedTest
        @MethodSource("validOwnerBranchCombinations")
        @DisplayName("Combinaciones válidas ownerType×branchType pasan validación")
        void validCombinations(OwnerType owner, BranchType branch, Boolean rooms, Boolean employees) {
            CompanyConfigurationDTO dto = validBase()
                    .ownerType(owner)
                    .hasEmployees(employees)
                    .branchType(branch)
                    .hasMultipleRooms(rooms)
                    .build();

            assertDoesNotThrow(() -> validator.validate(dto),
                    "Falló con owner=" + owner + " branch=" + branch + " rooms=" + rooms + " emp=" + employees);
        }

        static Stream<Arguments> validOwnerBranchCombinations() {
            return Stream.of(
                    // INDEPENDENT_ACTOR: hasEmployees must be false
                    Arguments.of(OwnerType.INDEPENDENT_ACTOR, BranchType.SINGLE, false, false),
                    Arguments.of(OwnerType.INDEPENDENT_ACTOR, BranchType.MULTIPLE, true, false),
                    Arguments.of(OwnerType.INDEPENDENT_ACTOR, BranchType.VIRTUAL_ONLY, null, false),
                    Arguments.of(OwnerType.INDEPENDENT_ACTOR, BranchType.MIX, false, false),
                    // COMPANY_OWNER: hasEmployees can be true or false
                    Arguments.of(OwnerType.COMPANY_OWNER, BranchType.SINGLE, false, true),
                    Arguments.of(OwnerType.COMPANY_OWNER, BranchType.MULTIPLE, true, true),
                    Arguments.of(OwnerType.COMPANY_OWNER, BranchType.VIRTUAL_ONLY, null, false),
                    Arguments.of(OwnerType.COMPANY_OWNER, BranchType.MIX, true, true),
                    Arguments.of(OwnerType.COMPANY_OWNER, BranchType.SINGLE, true, false),
                    Arguments.of(OwnerType.COMPANY_OWNER, BranchType.MULTIPLE, false, false)
            );
        }
    }
}
