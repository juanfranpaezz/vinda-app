import * as yup from 'yup';

/**
 * Centralized validation schemas using Yup.
 * Reusable schemas for form validation across the application.
 */

// Email validation schema
export const emailSchema = yup
  .string()
  .email('Ingresá un email válido (ej: tu@email.com)')
  .required('El email es obligatorio');

// Password validation schema
export const passwordSchema = yup
  .string()
  .min(8, 'La contraseña debe tener al menos 8 caracteres')
  .required('La contraseña es obligatoria');

/**
 * Argentine phone number regex.
 * Accepts common local and international formats:
 *   +54 9 11 1234-5678   (international mobile)
 *   +54 11 1234-5678     (international landline)
 *   +54 9 351 123-4567   (international mobile, interior)
 *   011 1234-5678        (local AMBA landline)
 *   011 15 1234-5678     (local AMBA mobile)
 *   15 1234-5678         (local mobile, short)
 *   351 123-4567         (local interior landline)
 *
 * After stripping +54, leading 0, whitespace and separators the number must have
 * between 10 and 11 digits (11 when the mobile "9" is explicit).
 */
const ARG_PHONE_REGEX = /^(\+54[\s-]?)?(9[\s-]?)?(\(0?[1-9]{1,4}\)|0?[1-9]{1,4})[\s-]?(15[\s-]?)?[0-9]{3,4}[\s-]?[0-9]{4}$/;

// Phone validation schema (required for registration)
export const phoneSchema = yup
  .string()
  .required('El teléfono es obligatorio')
  .matches(
    ARG_PHONE_REGEX,
    'Ingresá un teléfono argentino válido (ej: +54 11 1234-5678 o 011 15 1234-5678)',
  );

// Phone validation schema (optional, for profile updates)
export const phoneSchemaOptional = yup
  .string()
  .nullable()
  .transform((value) => value || null)
  .matches(
    ARG_PHONE_REGEX,
    'Ingresá un teléfono argentino válido (ej: +54 11 1234-5678 o 011 15 1234-5678)',
  );

// Name validation schema
export const nameSchema = yup
  .string()
  .trim()
  .min(2, 'Debe tener al menos 2 caracteres')
  .required('Este campo es obligatorio');

// Login form schema
export const loginSchema = yup.object({
  email: emailSchema,
  password: yup
    .string()
    .required('La contraseña es obligatoria'),
});

// Register form schema
export const registerSchema = yup.object({
  firstName: yup
    .string()
    .trim()
    .min(2, 'El nombre debe tener al menos 2 caracteres')
    .required('Ingresá tu nombre'),
  lastName: yup
    .string()
    .trim()
    .min(2, 'El apellido debe tener al menos 2 caracteres')
    .required('Ingresá tu apellido'),
  email: emailSchema,
  phone: phoneSchema,
  password: passwordSchema,
  confirmPassword: yup
    .string()
    .required('Confirmá tu contraseña')
    .oneOf([yup.ref('password')], 'Las contraseñas no coinciden'),
});

// Appointment form schema
export const appointmentSchema = yup.object({
  startAt: yup
    .date()
    .required('Fecha y hora de inicio es obligatoria')
    .min(new Date(), 'La fecha debe ser futura'),
  endAt: yup
    .date()
    .required('Fecha y hora de fin es obligatoria')
    .min(yup.ref('startAt'), 'La fecha de fin debe ser posterior a la de inicio'),
  modality: yup
    .string()
    .oneOf(['IN_PERSON', 'VIRTUAL'], 'Modalidad inválida')
    .required('Modalidad es obligatoria'),
});

// Profile update schema
export const profileUpdateSchema = yup.object({
  fullName: yup
    .string()
    .trim()
    .min(2, 'El nombre completo debe tener al menos 2 caracteres'),
  phone: phoneSchemaOptional,
  birthDate: yup
    .date()
    .nullable()
    .max(new Date(), 'La fecha de nacimiento no puede ser futura'),
});

export default {
  emailSchema,
  passwordSchema,
  phoneSchema,
  phoneSchemaOptional,
  nameSchema,
  loginSchema,
  registerSchema,
  appointmentSchema,
  profileUpdateSchema,
};

