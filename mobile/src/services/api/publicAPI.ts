import { httpClient } from './httpClient';
import type {
  BranchPublicDTO,
  ServiceWallDTO,
  BranchServiceAvailabilityDTO,
  CompanyPublicDTO,
  BranchRatingSummaryDTO,
  ProfessionalRatingSummaryDTO,
} from '../../types/api';

export const publicAPI = {
  getPublicCompanyById(companyId: number): Promise<CompanyPublicDTO> {
    return httpClient
      .get<CompanyPublicDTO>(`/api/public/companies/${companyId}`)
      .then((r) => r.data);
  },

  /** Resumen de ratings por sucursal (público). */
  getBranchesRatingSummaryBatch(
    branchIds: number[]
  ): Promise<Record<string, BranchRatingSummaryDTO>> {
    if (!branchIds.length) return Promise.resolve({});
    const qs = branchIds.map((id) => `ids=${encodeURIComponent(id)}`).join('&');
    return httpClient
      .get<Record<string, BranchRatingSummaryDTO>>(`/api/ratings/branches/summary?${qs}`)
      .then((r) => r.data ?? {});
  },

  /** Resumen de ratings de un profesional (público, sin auth). */
  getProfessionalRatingSummary(
    professionalId: number
  ): Promise<ProfessionalRatingSummaryDTO> {
    return httpClient
      .get<ProfessionalRatingSummaryDTO>(`/api/ratings/professional/${professionalId}/summary`)
      .then((r) => r.data);
  },

  getBranch(branchId: number): Promise<BranchPublicDTO> {
    return httpClient
      .get<BranchPublicDTO>(`/api/branches/${branchId}`)
      .then((r) => r.data);
  },

  getBranchServices(branchId: number): Promise<ServiceWallDTO[]> {
    return httpClient
      .get<ServiceWallDTO[]>(`/api/branches/${branchId}/services`)
      .then((r) => r.data);
  },

  getCompanyBranches(companyId: number): Promise<BranchPublicDTO[]> {
    return httpClient
      .get<BranchPublicDTO[]>(`/api/public/companies/${companyId}/branches`)
      .then((r) => r.data);
  },

  /** Returns confirmed booking count for a branch in the last 7 days. Returns null on error. */
  getBranchBookingsThisWeek(branchId: number): Promise<number | null> {
    return httpClient
      .get<{ bookingsThisWeek: number }>(
        `/api/public/social-proof/branch/${branchId}/bookings-this-week`
      )
      .then((r) => r.data?.bookingsThisWeek ?? null)
      .catch(() => null);
  },

  getBranchServiceAvailability(
    branchId: number,
    serviceId: number,
    params: {
      startDate: string;
      endDate: string;
      professionalId?: number;
    }
  ): Promise<BranchServiceAvailabilityDTO> {
    const search = new URLSearchParams();
    search.append('startDate', params.startDate);
    search.append('endDate', params.endDate);
    if (params.professionalId != null) {
      search.append('professionalId', String(params.professionalId));
    }
    return httpClient
      .get<BranchServiceAvailabilityDTO>(
        `/api/availability/branch/${branchId}/service/${serviceId}?${search.toString()}`
      )
      .then((r) => r.data);
  },
};
