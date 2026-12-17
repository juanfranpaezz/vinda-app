import { useState, useEffect, useRef } from 'react';
import { ownerAPI } from '../../../services/api/ownerAPI';
import { holidayConfigAPI } from '../../../services/api/holidayConfigAPI';
import { getServices } from '../../../services/api/serviceAPI';
import { showToast } from '../../../utils/showToast';
import logger from '../../../utils/logger';

/**
 * Hook that loads and manages the shared data for RoomScheduleModal:
 * - blocked dates (holidays)
 * - professionals + their services map
 * - available services
 * - existing appointments (for calendar preview)
 */
const useRoomScheduleData = ({ isOpen, room, currentCompany }) => {
  // ── Holidays ────────────────────────────────────────────────────────────────
  const [blockedDatesSet, setBlockedDatesSet] = useState(null);
  const holidayLoadedRef = useRef(false);

  // ── Professionals ────────────────────────────────────────────────────────────
  const [availableProfessionals, setAvailableProfessionals] = useState([]);
  const [professionalServices, setProfessionalServices] = useState({}); // { professionalId: [serviceIds] }

  // ── Services ────────────────────────────────────────────────────────────────
  const [availableServices, setAvailableServices] = useState([]);

  // ── Existing appointments (preview) ─────────────────────────────────────────
  const [existingAppointments, setExistingAppointments] = useState([]);
  const [loadingExisting, setLoadingExisting] = useState(false);

  // ── Load on open ────────────────────────────────────────────────────────────
  useEffect(() => {
    if (isOpen && room) {
      loadServices();
      loadProfessionals();
      loadExistingAppointments();
    }
  }, [isOpen, room]); // eslint-disable-line react-hooks/exhaustive-deps

  // ── Load holidays once per modal open ───────────────────────────────────────
  useEffect(() => {
    if (!isOpen || !currentCompany?.companyId) return;
    if (holidayLoadedRef.current) return;
    holidayLoadedRef.current = true;

    const loadHolidays = async () => {
      try {
        const cfg = await holidayConfigAPI.getConfig(currentCompany.companyId);

        const excludedSet = new Set(cfg.excludedDates || []);
        const officialBlocked = (cfg.holidays || [])
          .filter(h => !excludedSet.has(h.date))
          .map(h => h.date);

        const thisYear = new Date().getFullYear();
        const customBlocked = [];
        for (const c of (cfg.customBlockedDates || [])) {
          customBlocked.push(c.date);
          if (c.repeatYearly) {
            const parts = c.date.split('-');
            if (parts.length === 3) {
              customBlocked.push(`${thisYear + 1}-${parts[1]}-${parts[2]}`);
            }
          }
        }

        setBlockedDatesSet(new Set([...officialBlocked, ...customBlocked]));
      } catch {
        setBlockedDatesSet(new Set());
      }
    };

    loadHolidays();
  }, [isOpen, currentCompany?.companyId]);

  // Reset holiday flag when modal closes
  useEffect(() => {
    if (!isOpen) {
      holidayLoadedRef.current = false;
      setBlockedDatesSet(null);
    }
  }, [isOpen]);

  // ── Loaders ─────────────────────────────────────────────────────────────────
  const loadProfessionals = async () => {
    if (!currentCompany?.companyId) return;
    try {
      const data = await ownerAPI.getProfessionals(currentCompany.companyId);
      const professionals = data.map(prof => ({
        id: prof.id,
        name: prof.fullName,
        email: prof.email,
      }));
      setAvailableProfessionals(professionals);

      const servicesMap = {};
      await Promise.all(
        professionals.map(async (prof) => {
          try {
            const services = await ownerAPI.getProfessionalServices(prof.id);
            servicesMap[prof.id] = services.map(s => s.id);
          } catch (error) {
            logger.error('Error loading services for professional', error, { professionalId: prof.id });
            servicesMap[prof.id] = [];
          }
        })
      );
      setProfessionalServices(servicesMap);
    } catch (error) {
      logger.error('Error al cargar profesionales', error);
      showToast('Error al cargar profesionales: ' + error.message, 'error');
      setAvailableProfessionals([]);
    }
  };

  const loadServices = async () => {
    if (!currentCompany?.companyId) return;
    try {
      const data = await getServices(currentCompany.companyId);
      setAvailableServices(data.filter(s => s.isActive));
    } catch (error) {
      logger.error('Error al cargar servicios', error);
      showToast('Error al cargar servicios: ' + error.message, 'error');
      setAvailableServices([]);
    }
  };

  const loadExistingAppointments = async () => {
    if (!room?.id) return;
    setLoadingExisting(true);
    try {
      const now = new Date();
      const start = new Date(now);
      start.setMonth(start.getMonth() - 1);
      const end = new Date(start);
      end.setMonth(end.getMonth() + 3);

      const appointments = await ownerAPI.getRoomAppointments(
        room.id,
        start.toISOString().split('T')[0],
        end.toISOString().split('T')[0]
      );

      const formatted = (appointments || []).map(apt => {
        const startTime = apt.startTime?.substring(0, 5) || '00:00';
        const endTime = apt.endTime?.substring(0, 5) || '00:00';
        const [sH, sM] = startTime.split(':').map(Number);
        const [eH, eM] = endTime.split(':').map(Number);
        return {
          id: `existing-${apt.id}`,
          date: apt.date,
          start: startTime,
          end: endTime,
          startMinutes: sH * 60 + sM,
          endMinutes: eH * 60 + eM,
          startAt: `${apt.date}T${apt.startTime}`,
          endAt: `${apt.date}T${apt.endTime}`,
          title: apt.status === 'AVAILABLE' ? 'Disponible' : (apt.clientName || 'Ocupado'),
          client: apt.clientName || 'Disponible',
          status: apt.status || 'AVAILABLE',
          color: '#9ca3af',
          customColor: '#9ca3af',
          isExisting: true,
        };
      });
      setExistingAppointments(formatted);
    } catch (error) {
      logger.error('[useRoomScheduleData] Error loading existing appointments', error);
      setExistingAppointments([]);
    } finally {
      setLoadingExisting(false);
    }
  };

  return {
    blockedDatesSet,
    availableProfessionals,
    professionalServices,
    availableServices,
    existingAppointments,
    loadingExisting,
    reloadExistingAppointments: loadExistingAppointments,
  };
};

export default useRoomScheduleData;
