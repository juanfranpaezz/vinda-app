/**
 * Tests para ProfessionalScheduleModal.
 * 
 * Cubre:
 * - Renderizado del modal
 * - Carga de datos
 * - Vista de calendario vs cards
 * - Interacciones del usuario
 * - Accesibilidad
 */

import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import ProfessionalScheduleModal from '../ProfessionalScheduleModal';
import * as scheduleAPI from '../../../services/api/scheduleAPI';

// Mock del API que usa el modal (getOwnerProfessionalSchedules)
vi.mock('../../../services/api/scheduleAPI', () => ({
  getOwnerProfessionalSchedules: vi.fn(),
}));

// Mock de Calendar component
vi.mock('../../Calendar', () => ({
  default: ({ events }) => (
    <div data-testid="calendar-component">
      {events?.length > 0 && (
        <div data-testid="calendar-events">
          {events.map((event, idx) => (
            <div key={idx} data-testid={`calendar-event-${idx}`}>
              {event.title}
            </div>
          ))}
        </div>
      )}
    </div>
  ),
}));

// Mock de calculateSlotHeight y useRemPerMinute
vi.mock('../../../config/scheduleConfig', () => ({
  calculateSlotHeight: (minutes, remPerMinute = 0.05) => {
    const height = minutes * remPerMinute;
    return Math.max(0.5, Math.min(height, 8));
  },
  useRemPerMinute: () => 0.05, // Tablet por defecto
}));

describe('ProfessionalScheduleModal', () => {
  const defaultProps = {
    isOpen: true,
    onClose: vi.fn(),
    professionalId: 1,
    professionalName: 'Dr. Juan Pérez',
    companyId: 1,
  };

  const mockAppointments = [
    {
      id: 1,
      clientName: 'Cliente 1',
      startAt: '2024-12-30T10:00:00Z',
      endAt: '2024-12-30T11:00:00Z',
      status: 'CONFIRMED',
      modality: 'IN_PERSON',
      durationMinutes: 60,
    },
    {
      id: 2,
      clientName: 'Cliente 2',
      startAt: '2024-12-30T14:00:00Z',
      endAt: '2024-12-30T15:00:00Z',
      status: 'PENDING',
      modality: 'VIRTUAL',
      durationMinutes: 60,
    },
  ];

  const mockAvailableSchedule = [
    {
      weekday: 1, // Lunes
      startTime: '09:00',
      endTime: '17:00',
    },
    {
      weekday: 2, // Martes
      startTime: '09:00',
      endTime: '17:00',
    },
  ];

  const mockScheduleResponse = [
    {
      appointments: mockAppointments,
      company: { id: 1, name: 'Test Company', color: '#0f3a5a' },
      professionalSchedules: [],
      roomScheduleAssignments: [],
    },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
    // getOwnerProfessionalSchedules retorna response.data; el backend devuelve array de 1 elemento
    scheduleAPI.getOwnerProfessionalSchedules.mockResolvedValue(mockScheduleResponse);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('Renderizado', () => {
    it('debe renderizar el modal cuando isOpen es true', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(screen.getByText(/Horarios/)).toBeInTheDocument();
        expect(screen.getByText('Dr. Juan Pérez')).toBeInTheDocument();
      });
    });

    it('NO debe renderizar el modal cuando isOpen es false', () => {
      render(<ProfessionalScheduleModal {...defaultProps} isOpen={false} />);

      expect(screen.queryByText(/Horarios/)).not.toBeInTheDocument();
    });

    it('debe mostrar el botón de cerrar', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        const closeButton = document.querySelector('.modal-close-btn');
        expect(closeButton).toBeInTheDocument();
      });
    });
  });

  describe('Carga de Datos', () => {
    it('debe cargar schedules al abrir el modal', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(scheduleAPI.getOwnerProfessionalSchedules).toHaveBeenCalledWith(
          1, // companyId
          1, // professionalId
          expect.objectContaining({ startDate: expect.any(String), endDate: expect.any(String) })
        );
      });
    });

    it('debe llamar getOwnerProfessionalSchedules al montar', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(scheduleAPI.getOwnerProfessionalSchedules).toHaveBeenCalled();
      });
    });

    it('debe mostrar loading mientras carga datos', () => {
      scheduleAPI.getOwnerProfessionalSchedules.mockImplementation(
        () => new Promise(() => {}) // Promise que nunca se resuelve
      );

      render(<ProfessionalScheduleModal {...defaultProps} />);

      const loaders = screen.getAllByRole('status', { name: /cargando/i });
      expect(loaders.length).toBeGreaterThan(0);
    });

    it('debe manejar errores al cargar datos', async () => {
      const consoleErrorSpy = vi.spyOn(console, 'error').mockImplementation(() => {});
      scheduleAPI.getOwnerProfessionalSchedules.mockRejectedValue(
        new Error('Error de red')
      );

      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(consoleErrorSpy).toHaveBeenCalled();
      });

      consoleErrorSpy.mockRestore();
    });
  });

  describe('Vista de Calendario', () => {
    it('debe mostrar vista de calendario por defecto', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        const calendarWrapper = document.querySelector('.advanced-calendar-wrapper');
        expect(calendarWrapper).toBeInTheDocument();
      });
    });

    it('debe mostrar eventos en el timeline', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(screen.getByText('Ocupado')).toBeInTheDocument();
        expect(screen.getByText(/Total: 2 turnos/)).toBeInTheDocument();
      });
    });

    it('debe mostrar bloques disponibles en el timeline', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(screen.getByText('Disponible')).toBeInTheDocument();
      });
    });
  });

  describe('Vista de Agenda', () => {
    it('debe mostrar toolbar del calendario', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        const toolbar = document.querySelector('.calendar-toolbar');
        expect(toolbar).toBeInTheDocument();
      });
    });

    it('debe mostrar total de turnos al cargar', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(screen.getByText(/Total: 2 turnos/)).toBeInTheDocument();
      });
    });
  });

  describe('Filtros de Fecha', () => {
    it('debe cargar schedules al montar con rango de fechas', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(scheduleAPI.getOwnerProfessionalSchedules).toHaveBeenCalledWith(
          1,
          1,
          expect.objectContaining({ startDate: expect.any(String), endDate: expect.any(String) })
        );
      });
    });
  });

  describe('Interacciones', () => {
    it('debe cerrar el modal cuando se hace click en el overlay', async () => {
      const onClose = vi.fn();
      render(<ProfessionalScheduleModal {...defaultProps} onClose={onClose} />);

      await waitFor(() => {
        const overlay = document.querySelector('.modal-overlay');
        expect(overlay).toBeInTheDocument();
      });

      const overlay = document.querySelector('.modal-overlay');
      fireEvent.click(overlay);

      expect(onClose).toHaveBeenCalled();
    });

    it('debe cerrar el modal cuando se hace click en el botón de cerrar', async () => {
      const user = userEvent.setup();
      const onClose = vi.fn();
      render(<ProfessionalScheduleModal {...defaultProps} onClose={onClose} />);

      await waitFor(() => {
        const closeButton = document.querySelector('.modal-close-btn');
        return closeButton;
      });

      const closeButton = document.querySelector('.modal-close-btn');
      await user.click(closeButton);

      expect(onClose).toHaveBeenCalled();
    });

    it('debe mostrar contenido de turnos cargados', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(screen.getByText(/Total: 2 turnos/)).toBeInTheDocument();
      });
    });
  });

  describe('Accesibilidad', () => {
    it('debe tener calendario con rol application', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        const calendar = document.querySelector('[aria-label="Calendario Avanzado"]');
        expect(calendar).toBeInTheDocument();
        expect(calendar).toHaveAttribute('role', 'application');
      });
    });

    it('debe tener selector de vista con aria-label', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        const tablist = screen.getByRole('tablist', { name: /selector de vista/i });
        expect(tablist).toBeInTheDocument();
      });
    });

    it('debe tener botones del toolbar focusables', async () => {
      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        const todayBtn = screen.getByRole('button', { name: /ir al d[ií]a de hoy/i });
        expect(todayBtn).toBeInTheDocument();
        todayBtn.focus();
        expect(todayBtn).toHaveFocus();
      });
    });
  });

  describe('Edge Cases', () => {
    it('debe manejar appointments vacíos', async () => {
      scheduleAPI.getOwnerProfessionalSchedules.mockResolvedValue([
        { appointments: [], company: { id: 1, name: 'Test', color: '#333' } },
      ]);

      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(screen.getByText(/Total: 0 turnos/)).toBeInTheDocument();
      });
    });

    it('debe manejar respuesta con appointments vacíos', async () => {
      scheduleAPI.getOwnerProfessionalSchedules.mockResolvedValue([
        { appointments: [], company: { id: 1, name: 'Test', color: '#333' } },
      ]);

      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(screen.getByText(/Horarios/)).toBeInTheDocument();
      });
    });

    it('debe manejar appointments sin clientName', async () => {
      const appointmentsWithoutName = [
        {
          id: 1,
          startAt: '2024-12-30T10:00:00Z',
          endAt: '2024-12-30T11:00:00Z',
          status: 'CONFIRMED',
          modality: 'IN_PERSON',
        },
      ];

      scheduleAPI.getOwnerProfessionalSchedules.mockResolvedValue([
        {
          appointments: appointmentsWithoutName,
          company: { id: 1, name: 'Test', color: '#333' },
        },
      ]);

      render(<ProfessionalScheduleModal {...defaultProps} />);

      await waitFor(() => {
        expect(screen.getByText(/Horarios/)).toBeInTheDocument();
      });
    });
  });
});

