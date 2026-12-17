/**
 * Type definitions for Calendar component
 * Using JSDoc for type annotations (TypeScript-like)
 */

/**
 * @typedef {Object} Appointment
 * @property {string} id
 * @property {string} startAt - ISO 8601 date string
 * @property {string} endAt - ISO 8601 date string
 * @property {string} status - PENDING | CONFIRMED | CANCELLED | COMPLETED | NO_SHOW
 * @property {string} modality - IN_PERSON | VIRTUAL | HYBRID
 * @property {string} [clientName]
 * @property {string} [clientEmail]
 * @property {string} [professionalName]
 * @property {string} [companyId]
 * @property {string} [branchId]
 * @property {string} [branchName]
 * @property {string} [roomId]
 * @property {string} [roomName]
 * @property {number} [durationMinutes]
 * @property {string} [notes]
 * @property {string} [cancellationReason]
 */

/**
 * @typedef {Object} AvailabilityBlock
 * @property {number} weekday - 1=Lun, 2=Mar, ..., 7=Dom
 * @property {string} startTime - "HH:MM"
 * @property {string} endTime - "HH:MM"
 * @property {boolean} [isActive]
 */

/**
 * @typedef {Object} Resource
 * @property {string} id
 * @property {string} name
 * @property {string} [branchId]
 * @property {string} [branchName]
 * @property {string} [description]
 * @property {number} [capacity]
 */

/**
 * @typedef {Object} CalendarFilters
 * @property {string[]} [professionalIds]
 * @property {string[]} [branchIds]
 * @property {string[]} [roomIds]
 * @property {string[]} [statuses]
 * @property {string[]} [serviceTypeIds]
 * @property {string} [clientId]
 * @property {string} [startDate] - ISO date string
 * @property {string} [endDate] - ISO date string
 */

/**
 * @typedef {('week'|'day'|'month'|'agenda'|'resources')} CalendarView
 */

/**
 * @typedef {('compact'|'comfortable')} DensityMode
 */

/**
 * @typedef {Object} Conflict
 * @property {string} type - 'PROFESSIONAL' | 'RESOURCE' | 'BUFFER_TIME'
 * @property {Appointment} conflictingAppointment
 * @property {string} reason
 */

/**
 * @typedef {Object} CalendarProps
 * @property {Appointment[]} events
 * @property {AvailabilityBlock[]} [availability]
 * @property {CalendarView} [defaultView='week']
 * @property {Date} [startDate]
 * @property {Date} [endDate]
 * @property {string|number} [containerHeight='auto']
 * @property {string|number} [containerWidth='100%']
 * @property {DensityMode} [density='comfortable']
 * @property {boolean} [canCreate=true]
 * @property {boolean} [canEdit=true]
 * @property {boolean} [canDelete=true]
 * @property {boolean} [canDragDrop=true]
 * @property {Function} [onEventClick]
 * @property {Function} [onEventCreate]
 * @property {Function} [onEventUpdate]
 * @property {Function} [onEventDelete]
 * @property {Function} [onDateChange]
 * @property {CalendarFilters} [filters]
 * @property {Function} [onFiltersChange]
 * @property {Resource[]} [resources]
 * @property {string} [timezone]
 * @property {string} [locale='es-AR']
 * @property {string} [minTime='08:00']
 * @property {string} [maxTime='20:00']
 * @property {number} [slotDuration=15]
 */

export {};

