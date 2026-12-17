# ♿ Accessibility - Documentación Técnica

## 🎯 Propósito

Este módulo mejora la **accesibilidad** del timeline de appointments. Garantiza que:

- ✅ Screen readers pueden anunciar información de eventos
- ✅ Keyboard navigation funciona correctamente
- ✅ ARIA labels descriptivos
- ✅ Focus management apropiado
- ✅ Cumple con WCAG 2.1 Level AA

---

## 📦 Componentes

### **AccessibleTimelineEvent**

Componente accesible para eventos del timeline (appointments ocupados).

**Características:**
- ✅ `role="button"` - Identifica como botón interactivo
- ✅ `tabIndex={0}` - Focusable con Tab
- ✅ `aria-label` - Descripción completa para screen readers
- ✅ `aria-describedby` - Referencia a notas adicionales
- ✅ Keyboard handlers (Enter, Space)
- ✅ Focus styles visibles

**Uso:**
```javascript
<AccessibleTimelineEvent
  appointment={appointment}
  startTime="10:00"
  durationMins={60}
  onClick={handleClick}
  style={eventStyle}
  id="appointment-1"
  tabIndex={0}
/>
```

**ARIA Label generado:**
```
"Turno con Juan Pérez, 10:00, duración 1 hora, Presencial, estado CONFIRMED"
```

---

### **AccessibleTimelineBlock**

Componente accesible para bloques disponibles del timeline.

**Características:**
- ✅ `role="region"` - Identifica como región de contenido
- ✅ `aria-label` - Descripción del horario disponible
- ✅ `aria-live="polite"` - Anuncia cambios sin interrumpir

**Uso:**
```javascript
<AccessibleTimelineBlock
  block={scheduleBlock}
  startTime="09:00"
  endTime="17:00"
  style={blockStyle}
/>
```

**ARIA Label generado:**
```
"Horario disponible de 09:00 a 17:00"
```

---

## ⌨️ Keyboard Navigation

### **Eventos del Timeline**

**Teclas soportadas:**
- `Tab` - Navegar entre eventos
- `Enter` - Activar evento (mostrar detalles)
- `Space` - Activar evento (mostrar detalles)
- `Arrow Keys` - (Futuro: navegar entre eventos en la misma columna)

**Implementación:**
```javascript
const handleKeyDown = (e) => {
  if (e.key === 'Enter' || e.key === ' ') {
    e.preventDefault();
    onClick(e);
  }
};
```

---

## 🎨 Focus Management

### **Focus Styles**

Los elementos accesibles tienen estilos de focus visibles:

```css
.timeline-event-block.accessible:focus,
.timeline-event-block.accessible:focus-visible {
  outline: 3px solid #3b82f6;
  outline-offset: 2px;
  box-shadow: 0 0 0 2px rgba(59, 130, 246, 0.5);
}
```

**Características:**
- Outline azul visible (3px)
- Box shadow para mejor visibilidad
- Offset para no sobreponer contenido

---

## 📢 Screen Reader Support

### **ARIA Labels**

Cada evento tiene un `aria-label` descriptivo que incluye:
- Cliente
- Hora de inicio
- Duración
- Modalidad (Virtual/Presencial)
- Estado (Pendiente/Confirmado/etc.)

**Ejemplo:**
```javascript
ariaLabel = "Turno con Juan Pérez, 10:00, duración 1 hora, Presencial, estado CONFIRMED"
```

### **Notas Adicionales**

Si el appointment tiene notas, se incluyen con `aria-describedby`:

```javascript
{appointment?.notes && (
  <span id={`${id}-notes`} className="sr-only">
    Notas: {appointment.notes}
  </span>
)}
```

---

## 🧪 Testing

### **Test Manual con Screen Reader**

1. **Test con NVDA (Windows) o VoiceOver (Mac):**
   - Abrir ProfessionalScheduleModal
   - Activar screen reader
   - Navegar con Tab
   - **Resultado esperado:** Screen reader anuncia cada evento con información completa

2. **Test de Keyboard Navigation:**
   - Abrir ProfessionalScheduleModal
   - Usar Tab para navegar entre eventos
   - Presionar Enter o Space en un evento
   - **Resultado esperado:** Se muestra el alert con detalles

3. **Test de Focus Visible:**
   - Abrir ProfessionalScheduleModal
   - Usar Tab para navegar
   - **Resultado esperado:** Outline azul visible en el evento enfocado

---

## 📊 Mejoras de Accesibilidad

### **Antes (Sin Accesibilidad):**
```javascript
// ❌ PROBLEMA: No accesible
<div
  className="timeline-event-block"
  onClick={handleClick}
  title="Cliente - 10:00"
>
  <span>●</span>
</div>
```

**Problemas:**
- ❌ No focusable con teclado
- ❌ Sin ARIA labels
- ❌ Screen readers no pueden anunciar información
- ❌ No cumple WCAG 2.1

### **Después (Con Accesibilidad):**
```javascript
// ✅ SOLUCIÓN: Accesible
<AccessibleTimelineEvent
  appointment={appointment}
  startTime="10:00"
  durationMins={60}
  onClick={handleClick}
  tabIndex={0}
  aria-label="Turno con Juan Pérez, 10:00, duración 1 hora, Presencial, estado CONFIRMED"
/>
```

**Beneficios:**
- ✅ Focusable con teclado
- ✅ ARIA labels descriptivos
- ✅ Screen readers pueden anunciar información
- ✅ Cumple WCAG 2.1 Level AA

---

## 🚨 Reglas NO NEGOCIABLES

### ❌ NUNCA usar divs clickeables sin role="button"

```javascript
// ❌ MAL
<div onClick={handleClick}>Evento</div>

// ✅ BIEN
<div role="button" tabIndex={0} onClick={handleClick}>Evento</div>
```

### ✅ SIEMPRE proporcionar ARIA labels descriptivos

```javascript
// ❌ MAL
<div aria-label="Evento">Evento</div>

// ✅ BIEN
<div aria-label="Turno con Juan Pérez, 10:00, duración 1 hora, Presencial, estado CONFIRMED">
  Evento
</div>
```

### ✅ SIEMPRE hacer elementos interactivos focusables

```javascript
// ❌ MAL
<div onClick={handleClick}>Evento</div>

// ✅ BIEN
<div role="button" tabIndex={0} onClick={handleClick}>Evento</div>
```

### ✅ SIEMPRE proporcionar estilos de focus visibles

```css
/* ✅ CORRECTO */
.element:focus {
  outline: 3px solid #3b82f6;
  outline-offset: 2px;
}
```

---

## 📝 Changelog

### v1.0.0 (2024-12-30) - Initial Release
- ✅ `AccessibleTimelineEvent` - Eventos accesibles
- ✅ `AccessibleTimelineBlock` - Bloques accesibles
- ✅ ARIA labels descriptivos
- ✅ Keyboard navigation (Enter, Space)
- ✅ Focus styles visibles
- ✅ Screen reader support
- ✅ Integración en ProfessionalScheduleModal

---

## ❓ FAQ

### ¿Por qué usar role="button" en lugar de <button>?

**Respuesta:** Los eventos del timeline tienen posicionamiento absoluto y estilos complejos. Usar `div` con `role="button"` permite mantener el diseño mientras proporciona semántica accesible.

### ¿Funciona con todos los screen readers?

**Sí**, los ARIA labels y roles son estándar y funcionan con:
- NVDA (Windows)
- JAWS (Windows)
- VoiceOver (Mac/iOS)
- TalkBack (Android)
- Orca (Linux)

### ¿Puedo usar Arrow Keys para navegar?

**Sí**, pero requiere implementación adicional en el componente padre para manejar la navegación entre eventos. Por ahora, Tab/Enter/Space son suficientes para WCAG 2.1 Level AA.

### ¿Qué pasa si el appointment no tiene cliente?

**Respuesta:** El ARIA label usa "Cliente" como fallback:

```javascript
const clientName = appointment?.clientName || 'Cliente';
```

---

## 🔗 Referencias

- [WCAG 2.1 Guidelines](https://www.w3.org/WAI/WCAG21/quickref/)
- [ARIA Authoring Practices](https://www.w3.org/WAI/ARIA/apg/)
- [MDN: ARIA](https://developer.mozilla.org/en-US/docs/Web/Accessibility/ARIA)

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 1.0.0

