/**
 * Main Calendar Component
 * Reusable calendar component that adapts to different contexts
 */

import React, { useMemo, useState } from 'react';
import { useCalendarView } from './hooks/useCalendarView';
import { useResponsive } from './hooks/useResponsive';
import WeekView from './views/WeekView';
import DayView from './views/DayView';
import MonthView from './views/MonthView';
import AgendaListView from './views/AgendaListView';
import ResourcesView from './views/ResourcesView';
import CalendarToolbar from './components/CalendarToolbar';
import './Calendar.css';

/**
 * Calendar Component
 * @param {Object} props - Calendar props
 */
const Calendar = ({
  events = [],
  availability = [],
  defaultView = 'week',
  startDate,
  endDate,
  containerHeight = 'auto',
  containerWidth = '100%',
  density: densityProp = 'comfortable',
  canCreate = true,
  canEdit = true,
  canDelete = true,
  canDragDrop = true,
  onEventClick,
  onEventCreate,
  onEventUpdate,
  onEventDelete,
  onDateChange,
  filters,
  onFiltersChange,
  resources = [],
  timezone,
  locale = 'es-AR',
  minTime = '08:00',
  maxTime = '20:00',
  slotDuration = 15,
  /** Mapa yyyy-MM-dd → { type: 'holiday'|'company_closure', name?: string } para feriados / cierres */
  blockedCalendarInfo = null,
}) => {
  // Density state — controlled by parent initial value, managed internally
  const [density, setDensity] = useState(densityProp);

  // Initialize view state
  const viewState = useCalendarView({
    defaultView,
    initialDate: startDate || new Date(),
  });

  // Responsive detection
  const responsive = useResponsive();

  // Auto-adjust view based on screen size
  const effectiveView = useMemo(() => {
    // En móviles o contenedores muy pequeños, forzar vista de día
    if (responsive.isMobile && viewState.currentView === 'week') {
      return 'day';
    }
    // Si el contenedor es menor a 1000px de ancho, también forzar día para mejor UX
    if (responsive.size.width > 0 && responsive.size.width < 1000 && viewState.currentView === 'week') {
      return 'day';
    }
    return viewState.currentView;
  }, [responsive.isMobile, responsive.size.width, viewState.currentView]);

  //  FIX: Notify parent of date changes - memoizar para evitar re-renders innecesarios
  const dateRangeKey = useMemo(() => {
    return `${viewState.dateRange.startDate?.getTime() || ''}-${viewState.dateRange.endDate?.getTime() || ''}`;
  }, [viewState.dateRange.startDate, viewState.dateRange.endDate]);
  
  React.useEffect(() => {
    if (onDateChange && viewState.dateRange.startDate && viewState.dateRange.endDate) {
      onDateChange(viewState.dateRange.startDate, viewState.dateRange.endDate);
    }
  }, [dateRangeKey, onDateChange]);

  //  FIX CRÍTICO: Memoizar viewProps para evitar nuevas referencias en cada render
  const viewProps = useMemo(() => ({
    events,
    availability,
    dateRange: viewState.dateRange,
    density,
    canCreate,
    canEdit,
    canDelete,
    canDragDrop,
    onEventClick,
    onEventCreate,
    onEventUpdate,
    onEventDelete,
    filters,
    timezone,
    locale,
    minTime,
    maxTime,
    slotDuration,
    responsive,
    blockedCalendarInfo,
  }), [
    events,
    availability,
    viewState.dateRange,
    density,
    canCreate,
    canEdit,
    canDelete,
    canDragDrop,
    onEventClick,
    onEventCreate,
    onEventUpdate,
    onEventDelete,
    filters,
    timezone,
    locale,
    minTime,
    maxTime,
    slotDuration,
    responsive,
    blockedCalendarInfo,
  ]);

  // Render appropriate view
  const renderView = () => {
    switch (effectiveView) {
      case 'week':
        return <WeekView {...viewProps} />;
      case 'day':
        return <DayView {...viewProps} />;
      case 'month':
        return <MonthView {...viewProps} onDateChange={(date) => viewState.goToDate(date)} />;
      case 'agenda':
        return <AgendaListView {...viewProps} />;
      case 'resources':
        return <ResourcesView {...viewProps} resources={resources} />;
      default:
        return <WeekView {...viewProps} />;
    }
  };

  const containerStyle = {
    width: containerWidth,
    height: containerHeight,
    display: 'flex',
    flexDirection: 'column',
    overflow: 'hidden',
  };

  return (
    <div className="calendar-container" style={containerStyle} ref={responsive.containerRef}>
      <CalendarToolbar
        currentView={effectiveView}
        onViewChange={viewState.setCurrentView}
        currentDate={viewState.currentDate}
        onToday={viewState.goToToday}
        onPrevious={viewState.goToPrevious}
        onNext={viewState.goToNext}
        onDateChange={viewState.goToDate}
        density={density}
        onDensityChange={setDensity}
        filters={filters}
        onFiltersChange={onFiltersChange}
        canCreate={canCreate}
        onCreateClick={onEventCreate ? () => onEventCreate(new Date(), new Date()) : undefined}
        responsive={responsive}
      />
      <div className="calendar-content">
        {renderView()}
      </div>
    </div>
  );
};

export default Calendar;

