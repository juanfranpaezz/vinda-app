# 🧪 Testing Guide - VINDA Frontend

## 🎯 Propósito

Este documento describe cómo escribir y ejecutar tests para el frontend de VINDA.

---

## 📦 Stack de Testing

| Herramienta | Propósito | Versión |
|-------------|-----------|---------|
| Vitest | Framework de testing | Latest |
| @testing-library/react | Testing de componentes React | Latest |
| @testing-library/jest-dom | Matchers DOM | Latest |
| @testing-library/user-event | Simulación de interacciones | Latest |
| jsdom | Entorno DOM para tests | Latest |

---

## 🚀 Inicio Rápido

### **Instalar Dependencias**

```bash
cd frontend
npm install
```

### **Ejecutar Tests**

```bash
# Todos los tests
npm test

# Modo watch (re-ejecuta al cambiar archivos)
npm test -- --watch

# UI interactiva
npm run test:ui

# Con cobertura
npm run test:coverage
```

---

## 📁 Estructura de Tests

```
frontend/src/
├── config/
│   └── __tests__/
│       └── scheduleConfig.test.js        ✅ Tests de configuración
├── components/
│   └── owner/
│       └── __tests__/
│           └── ProfessionalScheduleModal.test.jsx  ✅ Tests de componentes
└── test/
    └── setup.js                          ✅ Configuración global
```

**Convención:** Tests deben estar en `__tests__/` o tener extensión `.test.js`/`.test.jsx`.

---

## ✍️ Escribiendo Tests

### **Estructura Básica**

```javascript
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import MyComponent from '../MyComponent';

describe('MyComponent', () => {
  beforeEach(() => {
    // Setup antes de cada test
  });

  it('debe renderizar correctamente', () => {
    render(<MyComponent />);
    expect(screen.getByText('Hello')).toBeInTheDocument();
  });
});
```

### **Testing de Componentes React**

```javascript
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

it('debe manejar clicks', async () => {
  const user = userEvent.setup();
  const handleClick = vi.fn();
  
  render(<Button onClick={handleClick}>Click me</Button>);
  
  const button = screen.getByRole('button', { name: /click me/i });
  await user.click(button);
  
  expect(handleClick).toHaveBeenCalledTimes(1);
});
```

### **Testing de Hooks**

```javascript
import { renderHook, act } from '@testing-library/react';
import { useRemPerMinute } from '../../config/scheduleConfig';

it('debe actualizar cuando cambia el viewport', async () => {
  global.innerWidth = 500; // Mobile
  const { result } = renderHook(() => useRemPerMinute());
  
  expect(result.current).toBe(0.04);
  
  act(() => {
    global.innerWidth = 1920; // Desktop
    window.dispatchEvent(new Event('resize'));
  });
  
  await waitFor(() => {
    expect(result.current).toBe(0.06);
  });
});
```

### **Mocking de APIs**

```javascript
import * as api from '../../utils/api';

vi.mock('../../utils/api', () => ({
  getAppointments: vi.fn(),
}));

it('debe cargar appointments', async () => {
  api.getAppointments.mockResolvedValue([
    { id: 1, clientName: 'Cliente 1' },
  ]);
  
  render(<AppointmentList />);
  
  await waitFor(() => {
    expect(screen.getByText('Cliente 1')).toBeInTheDocument();
  });
});
```

---

## 🎯 Tests Existentes

### **✅ scheduleConfig.test.js**

**Cubre:**
- `calculateSlotHeight()` - Cálculo de alturas
- `getRemPerMinute()` - Valores responsive
- `useRemPerMinute()` - Hook con resize listeners
- Límites min/max
- Edge cases (duraciones 0, negativas, etc.)

**Ejecutar:**
```bash
npm test scheduleConfig
```

---

### **✅ ProfessionalScheduleModal.test.jsx**

**Cubre:**
- Renderizado del modal
- Carga de datos (appointments, availableSchedule)
- Vista de calendario vs cards
- Interacciones (clicks, filtros)
- Accesibilidad (ARIA labels, keyboard navigation)
- Edge cases (datos vacíos, errores)

**Ejecutar:**
```bash
npm test ProfessionalScheduleModal
```

---

## 📊 Cobertura de Código

### **Ver Cobertura**

```bash
npm run test:coverage
```

**Reporte generado en:** `coverage/index.html`

### **Objetivo de Cobertura**

- **Mínimo:** 70% para código crítico
- **Ideal:** 80%+ para componentes principales
- **Excluir:** Componentes UI simples, mocks, configuraciones

---

## 🧪 Tipos de Tests

### **1. Unit Tests**

Testean funciones/hooks aislados.

```javascript
describe('calculateSlotHeight', () => {
  it('debe calcular altura correcta', () => {
    expect(calculateSlotHeight(60, 0.05)).toBe(3);
  });
});
```

---

### **2. Component Tests**

Testean componentes React.

```javascript
describe('AppointmentCard', () => {
  it('debe mostrar información del appointment', () => {
    render(<AppointmentCard appointment={mockAppointment} />);
    expect(screen.getByText('Cliente 1')).toBeInTheDocument();
  });
});
```

---

### **3. Integration Tests**

Testean flujos completos.

```javascript
describe('AppointmentFormModal', () => {
  it('debe crear appointment completo', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    
    render(<AppointmentFormModal onSubmit={onSubmit} />);
    
    // Llenar formulario
    await user.type(screen.getByLabelText(/fecha/i), '2024-12-30');
    await user.type(screen.getByLabelText(/hora/i), '10:00');
    
    // Enviar
    await user.click(screen.getByRole('button', { name: /crear/i }));
    
    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        startAt: expect.any(String),
      })
    );
  });
});
```

---

## 🚨 Mejores Prácticas

### **✅ DO**

- Usar `screen.getByRole()` en lugar de `getByText()` cuando sea posible
- Usar `waitFor()` para operaciones asíncronas
- Mockear dependencias externas (APIs, módulos)
- Limpiar después de cada test (`afterEach`)
- Usar nombres descriptivos para tests

### **❌ DON'T**

- No testear implementación interna (estado interno, métodos privados)
- No hacer tests que dependan de otros tests
- No usar `container.querySelector()` directamente (usar `screen`)
- No hacer tests demasiado complejos (dividir en múltiples tests)

---

## 🔧 Configuración

### **vite.config.js**

```javascript
export default defineConfig({
  test: {
    globals: true,
    environment: 'jsdom',
    setupFiles: './src/test/setup.js',
    css: true,
  },
});
```

### **src/test/setup.js**

Configuración global:
- `@testing-library/jest-dom` matchers
- Mocks globales (matchMedia, ResizeObserver)
- Cleanup automático

---

## 📝 Convenciones

### **Naming**

- Tests: `*.test.js` o `*.test.jsx`
- Archivos de test: En `__tests__/` o junto al código
- Describe blocks: Nombre del componente/función
- It blocks: "debe [acción esperada]"

### **Estructura**

```javascript
describe('ComponentName', () => {
  describe('Feature/Behavior', () => {
    it('debe hacer algo específico', () => {
      // Arrange
      // Act
      // Assert
    });
  });
});
```

---

## 🐛 Troubleshooting

### **Error: "Cannot find module"**

**Solución:** Verificar que las dependencias estén instaladas:
```bash
npm install
```

### **Error: "window is not defined"**

**Solución:** Verificar que `environment: 'jsdom'` esté en `vite.config.js`.

### **Tests muy lentos**

**Solución:**
- Usar `vi.mock()` para mockear módulos pesados
- Evitar renderizar componentes complejos innecesariamente
- Usar `screen.getByRole()` en lugar de queries complejas

---

## 📚 Recursos

- [Vitest Documentation](https://vitest.dev/)
- [React Testing Library](https://testing-library.com/react)
- [Testing Library User Event](https://testing-library.com/docs/user-event/intro)

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 1.0.0

