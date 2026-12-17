package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.holiday.CalendarDayInfoDTO;
import com.vinda.vinda.model.dto.holiday.HolidayDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyHolidayConfig;
import com.vinda.vinda.model.entity.CompanyExcludedHoliday;
import com.vinda.vinda.repository.CompanyCustomBlockedDateRepository;
import com.vinda.vinda.repository.CompanyHolidayConfigRepository;
import com.vinda.vinda.repository.CompanyExcludedHolidayRepository;
import com.vinda.vinda.repository.CompanyRepository;
import de.focus_shift.jollyday.core.Holiday;
import de.focus_shift.jollyday.core.HolidayManager;
import de.focus_shift.jollyday.core.ManagerParameters;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Servicio de feriados para la plataforma.
 *
 * Fuente primaria: Jollyday (datos embebidos locales, sin internet).
 * Fuente fallback: Nager.Date REST API (requiere internet).
 * Fallback final:  Set vacío (no bloquea generación por error en APIs externas).
 *
 * Los resultados de la fuente primaria se cachean con Spring Cache ("holidays").
 * TTL en Redis: 30 días. En memoria (dev): hasta reinicio.
 *
 * Integración principal: {@link #isHolidayForCompany(LocalDate, Company)}
 * que lee la configuración de la empresa y aplica exclusiones.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HolidayService {

    private final CompanyHolidayConfigRepository   holidayConfigRepository;
    private final CompanyExcludedHolidayRepository  excludedHolidayRepository;
    private final CompanyCustomBlockedDateRepository customBlockedDateRepository;
    private final CompanyRepository companyRepository;
    private final RestTemplate restTemplate;

    // ─────────────────────────────────────────────────────────────────────────
    // API pública principal
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Determina si una fecha es feriado para la empresa dada, considerando
     * su configuración (considerHolidays, countryCode) y sus exclusiones.
     *
     * @return true si el día debe bloquearse para generación de turnos
     */
    public boolean isHolidayForCompany(LocalDate date, Company company) {
        if (company == null) return false;

        Optional<CompanyHolidayConfig> configOpt = holidayConfigRepository.findByCompanyId(company.getId());

        // Sin configuración o configuración en modo "no considerar" → nunca bloquear
        if (configOpt.isEmpty() || Boolean.FALSE.equals(configOpt.get().getConsiderHolidays())) {
            return false;
        }

        CompanyHolidayConfig config = configOpt.get();
        String countryCode = config.getCountryCode() != null ? config.getCountryCode() : "AR";

        // Verificar primero fechas personalizadas bloqueadas (exactas o de repetición anual)
        if (customBlockedDateRepository.isBlockedOn(company.getId(), date)) {
            return true;
        }

        Set<LocalDate> holidays = getHolidaysForYear(countryCode, date.getYear());

        if (!holidays.contains(date)) return false;

        // Es feriado oficial → verificar si la empresa lo excluyó (quiere trabajar igual)
        boolean isExcluded = excludedHolidayRepository.existsByCompanyIdAndDate(company.getId(), date);
        return !isExcluded;
    }

    /**
     * Devuelve la lista de feriados de un país para un año dado.
     * Resultado cacheado con Spring Cache ("holidays").
     * Clave: "AR-2026", "US-2026", etc.
     */
    @Cacheable(value = "holidays", key = "#countryCode.toUpperCase() + '-' + #year")
    public Set<LocalDate> getHolidaysForYear(String countryCode, int year) {
        log.info("[HolidayService] Obteniendo feriados para {}  año {}", countryCode, year);

        Set<LocalDate> holidays = getFromJollyday(countryCode, year);
        if (!holidays.isEmpty()) {
            log.info("[HolidayService] Jollyday: {} feriados para {} en {}", holidays.size(), countryCode, year);
            return holidays;
        }

        log.warn("[HolidayService] Jollyday devolvió vacío para {}. Intentando Nager.Date…", countryCode);
        holidays = getFromNagerDate(countryCode, year);
        if (!holidays.isEmpty()) {
            log.info("[HolidayService] Nager.Date: {} feriados para {} en {}", holidays.size(), countryCode, year);
            return holidays;
        }

        log.warn("[HolidayService] Ambas fuentes fallaron para {} {}. Retornando vacío (safe fallback).", countryCode, year);
        return Collections.emptySet();
    }

    /**
     * Información de días bloqueados para el calendario de reserva (Fase 7A).
     * Solo incluye días en que la empresa no atiende: feriado oficial (con nombre) o cierre de empresa.
     */
    public Map<String, CalendarDayInfoDTO> getCalendarInfoForCompany(Long companyId, LocalDate start, LocalDate end) {
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null) return Collections.emptyMap();

        Optional<CompanyHolidayConfig> configOpt = holidayConfigRepository.findByCompanyId(companyId);
        if (configOpt.isEmpty() || Boolean.FALSE.equals(configOpt.get().getConsiderHolidays())) {
            return Collections.emptyMap();
        }

        String countryCode = configOpt.get().getCountryCode() != null ? configOpt.get().getCountryCode() : "AR";
        Map<String, CalendarDayInfoDTO> result = new LinkedHashMap<>();

        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (!isHolidayForCompany(d, company)) continue;

            if (customBlockedDateRepository.isBlockedOn(companyId, d)) {
                result.put(d.toString(), new CalendarDayInfoDTO("company_closure", null));
                continue;
            }

            final LocalDate currentDate = d;
            List<HolidayDTO> withNames = getHolidaysWithNamesForYear(countryCode, d.getYear());
            String name = withNames.stream()
                    .filter(h -> h.date().equals(currentDate))
                    .map(HolidayDTO::name)
                    .findFirst()
                    .orElse("Feriado");
            result.put(d.toString(), new CalendarDayInfoDTO("holiday", name));
        }
        return result;
    }

    /**
     * Devuelve los feriados con nombre para mostrar en la UI.
     * No cacheado (para la UI se llama puntualmente).
     */
    public List<HolidayDTO> getHolidaysWithNamesForYear(String countryCode, int year) {
        try {
            HolidayManager manager = HolidayManager.getInstance(
                    ManagerParameters.create(countryCode.toLowerCase()));
            Set<Holiday> holidays = manager.getHolidays(year);
            return holidays.stream()
                    .sorted()
                    .map(h -> new HolidayDTO(h.getDate(), h.getDescription(new Locale("es", "AR"))))
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("[HolidayService] No se pudo obtener nombres de feriados para {}: {}", countryCode, e.getMessage());
            // Fallback a Nager con nombres
            return getFromNagerDateWithNames(countryCode, year);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Fuentes de datos
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Fuente primaria: Jollyday (datos XML embebidos en el jar, sin internet).
     * Soporta AR, US, ES, MX, BR y 100+ países más.
     */
    private Set<LocalDate> getFromJollyday(String countryCode, int year) {
        try {
            HolidayManager manager = HolidayManager.getInstance(
                    ManagerParameters.create(countryCode.toLowerCase()));
            return manager.getHolidays(year)
                    .stream()
                    .map(Holiday::getDate)
                    .collect(Collectors.toSet());
        } catch (Exception e) {
            log.warn("[HolidayService] Jollyday falló para {} {}: {}", countryCode, year, e.getMessage());
            return Collections.emptySet();
        }
    }

    /**
     * Fuente fallback: Nager.Date REST API.
     * Requiere acceso a internet en el servidor.
     * Timeout: 3s conexión, 5s lectura (configurado en RestTemplate bean).
     */
    private Set<LocalDate> getFromNagerDate(String countryCode, int year) {
        try {
            String url = String.format("https://date.nager.at/api/v3/PublicHolidays/%d/%s", year, countryCode.toUpperCase());
            NagerHolidayDTO[] holidays = restTemplate.getForObject(url, NagerHolidayDTO[].class);
            if (holidays != null) {
                return Arrays.stream(holidays)
                        .map(h -> LocalDate.parse(h.date()))
                        .collect(Collectors.toSet());
            }
        } catch (Exception e) {
            log.warn("[HolidayService] Nager.Date falló para {} {}: {}", countryCode, year, e.getMessage());
        }
        return Collections.emptySet();
    }

    private List<HolidayDTO> getFromNagerDateWithNames(String countryCode, int year) {
        try {
            String url = String.format("https://date.nager.at/api/v3/PublicHolidays/%d/%s", year, countryCode.toUpperCase());
            NagerHolidayDTO[] holidays = restTemplate.getForObject(url, NagerHolidayDTO[].class);
            if (holidays != null) {
                return Arrays.stream(holidays)
                        .map(h -> new HolidayDTO(LocalDate.parse(h.date()), h.localName() != null ? h.localName() : h.name()))
                        .sorted(Comparator.comparing(HolidayDTO::date))
                        .collect(Collectors.toList());
            }
        } catch (Exception e) {
            log.warn("[HolidayService] Nager.Date (con nombres) falló para {} {}: {}", countryCode, year, e.getMessage());
        }
        return Collections.emptyList();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // DTOs internos
    // ─────────────────────────────────────────────────────────────────────────

    /** DTO para parsear respuesta JSON de Nager.Date. */
    private record NagerHolidayDTO(String date, String localName, String name, Boolean global) {}
}
