import { httpClient } from '../httpClient';

/**
 * Helper compartido: descarga un blob desde el endpoint de reports.
 */
async function downloadReportBlob(companyId, format, { startDate, endDate, branchId, professionalId }) {
  const params = {
    type: 'appointments',
    format,
    startDate,
    endDate,
  };
  if (branchId != null && branchId !== '') {
    params.branchId = branchId;
  }
  if (professionalId != null && professionalId !== '') {
    params.professionalId = professionalId;
  }

  const response = await httpClient.get(
    `/owner/companies/${companyId}/reports/export`,
    { params, responseType: 'blob' },
  );
  const blob = response.data;
  const ct = response.headers['content-type'] || '';
  if (ct.includes('application/json') || (blob.type && blob.type.includes('application/json'))) {
    const text = await blob.text();
    const j = JSON.parse(text);
    throw new Error(j.message || j.error || j.detail || 'No se pudo exportar');
  }
  return { blob, startDate, endDate };
}

/**
 * Descarga CSV de turnos (owner). Misma ventana de fechas que el selector de periodo en stats.
 */
export async function downloadOwnerAppointmentsCsv(companyId, options) {
  const { blob, startDate, endDate } = await downloadReportBlob(companyId, 'csv', options);
  const url = URL.createObjectURL(blob);
  try {
    const a = document.createElement('a');
    a.href = url;
    a.download = `vinda_turnos_${companyId}_${startDate}_${endDate}.csv`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  } finally {
    URL.revokeObjectURL(url);
  }
}

/**
 * Descarga PDF de turnos (owner). Mismo set de filtros que CSV.
 */
export async function downloadOwnerAppointmentsPdf(companyId, options) {
  const { blob, startDate, endDate } = await downloadReportBlob(companyId, 'pdf', options);
  const url = URL.createObjectURL(blob);
  try {
    const a = document.createElement('a');
    a.href = url;
    a.download = `vinda_turnos_${companyId}_${startDate}_${endDate}.pdf`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  } finally {
    URL.revokeObjectURL(url);
  }
}
