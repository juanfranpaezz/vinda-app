/**
 * BatchAssignWarningModal — tests del prompt batch (N profs × 1 servicio).
 *
 * Cubre Bug A (2026-05-28): el modal nuevo creado para soportar el voto Q2=B Batch
 * (modo clásico multi-prof) — un único modal lista a todos los profesionales sin
 * el servicio, con CTA "Asignar a todos y continuar".
 *
 * SENTINEL_SD5_TESTS_BATCH_2026_05_28.
 */
import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import BatchAssignWarningModal from '../BatchAssignWarningModal';

describe('BatchAssignWarningModal (Bug A — batch modo clásico)', () => {
  const baseProps = {
    show: true,
    pendingProfessionals: [
      { id: 1, name: 'Laura Sánchez' },
      { id: 2, name: 'Pedro Gómez' },
      { id: 3, name: 'María López' },
    ],
    selectedService: { id: 10, name: 'Sesión Psicológica' },
    onCancel: vi.fn(),
    onConfirm: vi.fn(),
  };

  it('NO renderiza si show=false', () => {
    const { container } = render(<BatchAssignWarningModal {...baseProps} show={false} />);
    expect(container.firstChild).toBeNull();
  });

  it('NO renderiza si no hay profesionales pendientes', () => {
    const { container } = render(<BatchAssignWarningModal {...baseProps} pendingProfessionals={[]} />);
    expect(container.firstChild).toBeNull();
  });

  it('NO renderiza si no hay servicio seleccionado', () => {
    const { container } = render(<BatchAssignWarningModal {...baseProps} selectedService={null} />);
    expect(container.firstChild).toBeNull();
  });

  it('renderiza header + nombre del servicio + lista de profesionales', () => {
    render(<BatchAssignWarningModal {...baseProps} />);
    expect(screen.getByText('Profesionales sin capacitación')).toBeInTheDocument();
    // El servicio aparece en el body
    expect(screen.getByText(/"Sesión Psicológica"/)).toBeInTheDocument();
    // Los 3 profs aparecen como bullet list
    expect(screen.getByText('Laura Sánchez')).toBeInTheDocument();
    expect(screen.getByText('Pedro Gómez')).toBeInTheDocument();
    expect(screen.getByText('María López')).toBeInTheDocument();
  });

  it('muestra "Asignar a todos y continuar" cuando hay 2+ profesionales', () => {
    render(<BatchAssignWarningModal {...baseProps} />);
    expect(screen.getByText('Asignar a todos y continuar')).toBeInTheDocument();
  });

  it('muestra "Asignar servicio y continuar" cuando hay 1 solo profesional (defensa)', () => {
    render(
      <BatchAssignWarningModal {...baseProps} pendingProfessionals={[{ id: 1, name: 'Laura' }]} />
    );
    expect(screen.getByText('Asignar servicio y continuar')).toBeInTheDocument();
  });

  it('invoca onConfirm al clickear el CTA', () => {
    const onConfirm = vi.fn();
    render(<BatchAssignWarningModal {...baseProps} onConfirm={onConfirm} />);
    fireEvent.click(screen.getByText('Asignar a todos y continuar'));
    expect(onConfirm).toHaveBeenCalledTimes(1);
  });

  it('invoca onCancel al clickear Cancelar', () => {
    const onCancel = vi.fn();
    render(<BatchAssignWarningModal {...baseProps} onCancel={onCancel} />);
    fireEvent.click(screen.getByText('Cancelar'));
    expect(onCancel).toHaveBeenCalledTimes(1);
  });
});
