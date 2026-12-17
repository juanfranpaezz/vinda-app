import { httpClient } from './httpClient';
import type { UnifiedSearchResponseDTO } from '../../types/api';

export interface SearchParams {
  q?: string;
  type?: 'ALL' | 'COMPANY' | 'BRANCH' | 'PROFESSIONAL';
  page?: number;
  pageSize?: number;
  latitude?: number;
  longitude?: number;
  radiusKm?: number;
  minRating?: number;
  sortBy?: string;
  onlyAvailable?: boolean;
}

export const searchAPI = {
  search(params: SearchParams): Promise<UnifiedSearchResponseDTO> {
    const search = new URLSearchParams();
    if (params.q) search.append('q', params.q);
    if (params.type) search.append('type', params.type);
    if (params.page != null) search.append('page', String(params.page));
    if (params.pageSize != null) search.append('pageSize', String(params.pageSize));
    if (params.latitude != null) search.append('latitude', String(params.latitude));
    if (params.longitude != null) search.append('longitude', String(params.longitude));
    if (params.radiusKm != null) search.append('radiusKm', String(params.radiusKm));
    if (params.minRating != null) search.append('minRating', String(params.minRating));
    if (params.sortBy) search.append('sortBy', params.sortBy);
    if (params.onlyAvailable != null) search.append('onlyAvailable', String(params.onlyAvailable));
    const query = search.toString();
    return httpClient
      .get<UnifiedSearchResponseDTO>(`/api/search${query ? `?${query}` : ''}`)
      .then((r) => r.data);
  },
};
