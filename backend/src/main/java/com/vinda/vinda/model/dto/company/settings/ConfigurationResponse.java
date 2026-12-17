package com.vinda.vinda.model.dto.company.settings;

import com.vinda.vinda.model.enums.BranchType;
import com.vinda.vinda.model.enums.ClientsPerAppointment;
import com.vinda.vinda.model.enums.OwnerType;
import com.vinda.vinda.model.enums.ProfessionalsPerAppointment;

public record ConfigurationResponse(
        OwnerType ownerType,
        Boolean ownerIsProfessional,
        Boolean hasEmployees,
        BranchType branchType,
        Boolean hasMultipleRooms,
        ProfessionalsPerAppointment professionalsPerAppointment,
        ClientsPerAppointment clientsPerAppointment,
        int minProfessionalsRequired
) {}
