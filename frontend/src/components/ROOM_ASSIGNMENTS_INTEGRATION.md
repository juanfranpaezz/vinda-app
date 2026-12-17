# Sistema de Asignación de Profesionales a Salas - Frontend

## 📦 Componentes Implementados

### 1. **RoomAssignmentNotification** (Professional)
Notificación visual cuando el owner asigna al profesional a una sala.

**Ubicación**: `frontend/src/components/professional/RoomAssignmentNotification.jsx`

**Uso**:
```jsx
import RoomAssignmentNotification from './components/professional/RoomAssignmentNotification';

// En NotificationBell o página de notificaciones
{notification.type === 'ROOM_SCHEDULE_ASSIGNED' && (
  <RoomAssignmentNotification 
    notification={notification}
    onAction={(action) => {
      if (action === 'accepted') {
        // Refresh calendario
        loadCalendar();
      }
    }}
  />
)}
```

**Features**:
- ✅ Muestra detalles completos (sala, sucursal, empresa, horarios)
- ✅ Botones Aceptar/Rechazar
- ✅ Modal inline para motivo de rechazo
- ✅ Loading states
- ✅ Responsive design
- ✅ Animaciones smooth

---

### 2. **ScheduleChangeRequestModal** (Professional)
Modal para solicitar cambios en una asignación ya aceptada.

**Ubicación**: `frontend/src/components/professional/ScheduleChangeRequestModal.jsx`

**Uso**:
```jsx
import ScheduleChangeRequestModal from './components/professional/ScheduleChangeRequestModal';

const [showModal, setShowModal] = useState(false);
const [selectedAssignment, setSelectedAssignment] = useState(null);

// En calendario o lista de asignaciones
<button onClick={() => {
  setSelectedAssignment(assignment);
  setShowModal(true);
}}>
  Solicitar cambio
</button>

{showModal && (
  <ScheduleChangeRequestModal
    assignment={selectedAssignment}
    onClose={() => setShowModal(false)}
    onSuccess={() => {
      // Refresh lista de solicitudes
      loadChangeRequests();
    }}
  />
)}
```

**Features**:
- ✅ 3 tipos de cambio: CANCEL, MODIFY_TIME, REMOVE_DAY
- ✅ Validaciones en tiempo real
- ✅ Muestra info actual de la asignación
- ✅ Campos dinámicos según tipo de cambio
- ✅ Textarea obligatorio para razón

---

### 3. **OwnerChangeRequestsPanel** (Owner)
Panel para gestionar solicitudes de cambio pendientes.

**Ubicación**: `frontend/src/components/owner/OwnerChangeRequestsPanel.jsx`

**Uso**:
```jsx
import OwnerChangeRequestsPanel from './components/owner/OwnerChangeRequestsPanel';

// En dashboard o página de gestión de salas
<OwnerChangeRequestsPanel companyId={currentCompanyId} />
```

**Features**:
- ✅ Lista de solicitudes pendientes con badge de contador
- ✅ Expand/collapse para revisión
- ✅ Campo de respuesta (opcional para aprobar, recomendado para rechazar)
- ✅ Botones Aprobar/Rechazar
- ✅ Auto-refresh después de acción
- ✅ Estados vacíos informativos

---

## 🔗 Integración con Sistema Existente

### A. NotificationBell.jsx

Agregar manejo de notificaciones de room assignment:

```jsx
import RoomAssignmentNotification from './professional/RoomAssignmentNotification';

// En el render de notificaciones
const renderNotificationContent = (notification) => {
  switch (notification.type) {
    case 'ROOM_SCHEDULE_ASSIGNED':
      return (
        <RoomAssignmentNotification 
          notification={notification}
          onAction={handleNotificationAction}
        />
      );
    
    case 'ROOM_ASSIGNMENT_ACCEPTED':
    case 'ROOM_ASSIGNMENT_REJECTED':
      // Notificaciones informativas para owner
      return <div className="info-notification">{notification.message}</div>;
    
    case 'ROOM_ASSIGNMENT_CHANGE_REQUESTED':
      return (
        <div className="alert-notification">
          {notification.message}
          <button onClick={() => navigate('/owner/change-requests')}>
            Ver solicitudes
          </button>
        </div>
      );
    
    // ... otros tipos
    default:
      return <div>{notification.message}</div>;
  }
};
```

### B. Calendar.jsx (Professional)

Mostrar horarios de múltiples fuentes con estilos diferenciados:

```jsx
import { professionalAPI } from '../../utils/api';

const loadCalendarEvents = async () => {
  try {
    // 1. Horarios propios (manuales)
    const ownSchedules = await professionalAPI.getSchedule();
    
    // 2. Horarios de asignaciones aceptadas
    const roomAssignments = await professionalAPI.getAcceptedRoomAssignments();
    
    // 3. Turnos
    const appointments = await professionalAPI.getAppointments();
    
    const events = [
      // Horarios propios - Azul
      ...ownSchedules.map(schedule => ({
        id: `schedule-${schedule.id}`,
        title: 'Disponible',
        start: schedule.startTime,
        end: schedule.endTime,
        backgroundColor: '#3b82f6',
        borderColor: '#2563eb',
        editable: true,
        extendedProps: { source: 'MANUAL', scheduleId: schedule.id }
      })),
      
      // Asignaciones de sala - Verde
      ...roomAssignments.map(assignment => ({
        id: `assignment-${assignment.id}`,
        title: `📍 ${assignment.roomName}`,
        start: assignment.startTime,
        end: assignment.endTime,
        backgroundColor: '#10b981',
        borderColor: '#059669',
        editable: false, // ✅ No draggable
        extendedProps: { 
          source: 'ROOM_ASSIGNMENT', 
          assignmentId: assignment.id,
          roomName: assignment.roomName,
          branchName: assignment.branchName
        }
      })),
      
      // Appointments - Naranja
      ...appointments.map(apt => ({ /* ... */ }))
    ];
    
    setEvents(events);
  } catch (error) {
    console.error('Error loading calendar:', error);
  }
};
```

**Context menu para eventos de ROOM_ASSIGNMENT**:

```jsx
import ScheduleChangeRequestModal from './professional/ScheduleChangeRequestModal';

const [changeRequestModal, setChangeRequestModal] = useState({ show: false, assignment: null });

const handleEventClick = (info) => {
  const { source, assignmentId } = info.event.extendedProps;
  
  if (source === 'ROOM_ASSIGNMENT') {
    // Mostrar menú contextual
    const menu = [
      {
        label: '📋 Ver detalles',
        action: () => showAssignmentDetails(assignmentId)
      },
      {
        label: '✏️ Solicitar cambio',
        action: () => {
          // Cargar assignment completo
          const assignment = roomAssignments.find(a => a.id === assignmentId);
          setChangeRequestModal({ show: true, assignment });
        }
      }
    ];
    
    showContextMenu(menu, info.jsEvent);
  } else if (source === 'MANUAL') {
    // Menu normal para horarios propios
    showEditMenu(info);
  }
};

// En el render
{changeRequestModal.show && (
  <ScheduleChangeRequestModal
    assignment={changeRequestModal.assignment}
    onClose={() => setChangeRequestModal({ show: false, assignment: null })}
    onSuccess={loadCalendarEvents}
  />
)}
```

### C. Owner Dashboard/RoomManagement

Agregar panel de solicitudes:

```jsx
import OwnerChangeRequestsPanel from '../components/owner/OwnerChangeRequestsPanel';

// En la página de gestión de salas o dashboard
<div className="management-grid">
  <div className="left-panel">
    {/* Gestión de salas, horarios, etc */}
  </div>
  
  <div className="right-panel">
    <OwnerChangeRequestsPanel companyId={currentCompany.id} />
  </div>
</div>
```

---

## 🎨 Estilos y Temas

Todos los componentes usan:
- Variables CSS estándar (puedes sobrescribir en tu tema global)
- Responsive design mobile-first
- Animaciones smooth con CSS transitions
- Estados de loading/disabled claros

**Colores principales**:
```css
/* Asignaciones de sala */
--room-assignment-gradient: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
--room-assignment-bg: #10b981;

/* Acciones */
--approve-color: #10b981;
--reject-color: #ef4444;
--pending-color: #f59e0b;
```

---

## 📱 UX/UI Decisions

1. **Notificación destacada**: Usa gradiente llamativo para que el profesional no la ignore
2. **Info completa upfront**: Muestra todos los detalles antes de decidir
3. **Razón obligatoria para rechazar**: Mejora comunicación owner-profesional
4. **Context menu en calendario**: Acceso rápido a acciones sin salir del calendario
5. **Badge de contador**: Owner ve de un vistazo cuántas solicitudes pendientes tiene
6. **Inline editing**: Panel de owner permite aprobar/rechazar sin modales adicionales

---

## 🔄 Flujo Completo

```
OWNER                          PROFESIONAL
  |                                |
  |-- Asigna a sala ------------> |
  |                                |-- Recibe notificación 📍
  |                                |-- Ve detalles
  |                                |-- [Acepta]
  |<-- Notif: "Aceptado" -----    |
  |                                |-- Horarios en calendario ✓
  |                                |
  |                                |-- Necesita cambio
  |                                |-- Solicita cambio ✏️
  |<-- Notif: "Solicitud" -----   |
  |-- Ve en panel                  |
  |-- [Aprueba]                    |
  |-- Cambio aplicado ----------> |-- Notif: "Aprobado" ✓
                                   |-- Calendario actualizado
```

---

## ✅ Testing Checklist

- [ ] Profesional recibe notificación al ser asignado
- [ ] Acepta asignación → horarios aparecen en calendario
- [ ] Rechaza asignación → owner recibe notificación
- [ ] Horarios de sala NO son draggables en calendario
- [ ] Context menu funciona en eventos de sala
- [ ] Modal de solicitud valida campos correctamente
- [ ] Owner ve solicitudes pendientes con contador
- [ ] Aprobar solicitud aplica cambio y notifica
- [ ] Rechazar solicitud sin razón muestra error
- [ ] Todo responsive en mobile

---

## 🚀 Próximas Mejoras (Opcionales)

1. **WebSocket real-time**: Auto-refresh cuando llega notificación
2. **Historial de solicitudes**: Ver aprobadas/rechazadas pasadas
3. **Bulk actions**: Aprobar/rechazar múltiples a la vez
4. **Filtros avanzados**: Por sala, profesional, tipo de cambio
5. **Analytics**: Dashboard de métricas (aceptación rate, tiempo promedio de respuesta)

---

**Autor**: Lead/Staff Engineer VINDA  
**Fecha**: 2025-01-03  
**Versión**: 1.0.0

