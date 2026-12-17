/**
 * Alineado a CompanyStatsService.dateRange (backend): rangos en fecha local.
 * @param {string} period TODAY | THIS_WEEK | THIS_MONTH | LAST_3_MONTHS
 * @returns {{ startDate: string, endDate: string }} YYYY-MM-DD
 */
export function statsPeriodToDateRange(period) {
  const today = new Date();
  const y = today.getFullYear();
  const m = today.getMonth();
  const d = today.getDate();
  const pad = (n) => String(n).padStart(2, '0');
  const toISO = (date) =>
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;

  const endDate = toISO(today);
  let start;

  if (period === 'TODAY') {
    start = new Date(y, m, d);
  } else if (period === 'THIS_WEEK') {
    const day = today.getDay();
    const offsetToMonday = day === 0 ? -6 : 1 - day;
    start = new Date(y, m, d + offsetToMonday);
  } else if (period === 'THIS_MONTH') {
    start = new Date(y, m, 1);
  } else if (period === 'LAST_3_MONTHS') {
    start = new Date(y, m - 2, 1);
  } else {
    start = new Date(y, m, 1);
  }

  return { startDate: toISO(start), endDate };
}
