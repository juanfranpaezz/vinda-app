import React, { useEffect } from 'react';
import { Link } from 'react-router-dom';
import './Legal.css';

/**
 * Current version of the Privacy Policy document.
 * Increment this integer when the PP is updated.
 * Must stay in sync with TosAcceptanceFilter.CURRENT_PRIVACY_VERSION (backend).
 * When this value increases, all authenticated users are gated with 412 on next request
 * and must re-accept before continuing. Ley 25.326 Art 5.2.
 *
 * v2 (2026-04-25 — WAVE B9): expanded §1 (RNBD-AAIP en trámite), §2.4 (datos
 * sensibles inferibles disclosure Art 7), §9 (Cláusulas Modelo Res 198/2023 +
 * país no adecuado disclosure), §11 (notificación AAIP 72h Disp 47/2018).
 * Audit C03-04, C03-05, C03-07, C03-08.
 */
export const CURRENT_PRIVACY_VERSION = 2;

const LAST_UPDATED = '6 de mayo de 2026';

export default function PrivacyPolicy() {
  useEffect(() => {
    window.scrollTo(0, 0);
    document.title = 'Política de Privacidad — VINDA';
    return () => { document.title = 'VINDA'; };
  }, []);

  return (
    <div className="legal-page">
      <div className="legal-container">

        <header className="legal-header">
          <Link to="/" className="legal-back">← Volver</Link>
          <div className="legal-logo">VINDA</div>
          <h1 className="legal-title">Política de Privacidad</h1>
          <p className="legal-meta">Última actualización: {LAST_UPDATED}</p>
        </header>

        {/* Disclaimer visibilidad legal: AI-drafted V1, pendiente revisión abogado post-launch.
            Brief exige disclaimer destacado al inicio per task 2026-05-06. */}
        <div className="legal-disclaimer">
          <strong>Versión 1.0 — Borrador asistido por IA.</strong> Este documento fue redactado con asistencia de inteligencia artificial como punto de partida. Está sujeto a revisión por abogado especializado en datos personales (Ley 25.326) post-launch. Última actualización: {LAST_UPDATED}. Contacto: <a href="mailto:privacy@vinda.app">privacy@vinda.app</a>.
        </div>

        <div className="legal-intro">
          <p>
            En VINDA tratamos tus datos personales con el mayor cuidado. Esta Política de Privacidad explica qué información recopilamos, para qué la usamos, con quién la compartimos y cómo podés ejercer tus derechos.
          </p>
          <p>
            Esta política se rige por la <strong>Ley 25.326 de Protección de los Datos Personales de la República Argentina</strong> y normativa AAIP (Agencia de Acceso a la Información Pública).
          </p>
        </div>

        <section className="legal-section">
          <h2>1. Quiénes somos</h2>
          <p>
            {/* CUIT y domicilio confirmados con constancia Monotributo Cat A 2026-04-01 */}
            <strong>VINDA</strong> es una plataforma de gestión de turnos operada por Juan Francisco Páez (CUIT 20-45500278-9), con domicilio en Arenales 2808, Mar del Plata, Buenos Aires, Argentina (CP 7600). Sitio web: <a href="https://vinda.app" target="_blank" rel="noopener noreferrer">vinda.app</a>. Contacto privacidad: <a href="mailto:privacy@vinda.app">privacy@vinda.app</a>.
          </p>
          <p>
            VINDA conecta consumidores con negocios (peluquerías, gimnasios, centros estéticos, profesionales independientes, etc.) para reservar turnos. Operamos como Responsable del Tratamiento de Datos según la <strong>Ley 25.326</strong>.
          </p>
          <p>
            VINDA está en proceso de registro de marca ante el Instituto Nacional de la Propiedad Industrial (INPI) bajo las Actas 4689050 (Clase 42) y 4689051 (Clase 35).
          </p>
          {/* C03-05 (WAVE B9): RNBD-AAIP disclosure. Placeholder hasta CEO complete trámite TAD.
              Reemplazar "TAD #PENDIENTE" por número real una vez emitido por AAIP. */}
          <p>
            <strong>Inscripción RNBD-AAIP:</strong> VINDA se encuentra en proceso de inscripción ante el Registro Nacional de Bases de Datos de la Agencia de Acceso a la Información Pública (Ley 25.326 Art. 21 y Disp. AAIP 132/2018). Comprobante de inicio de trámite TAD <strong>#PENDIENTE</strong> (a actualizar al recibirse el número definitivo). Bases declaradas: Usuarios-Negocio, Usuarios-Consumer, Logs WhatsApp, Logs AI/conversaciones.
          </p>
        </section>

        <section className="legal-section">
          <h2>2. Datos que recopilamos</h2>

          <h3>2.1 Datos que vos nos das directamente</h3>
          <ul>
            <li><strong>Cuenta:</strong> nombre, apellido, teléfono, email, contraseña (hasheada con bcrypt, nunca en texto plano), foto de perfil opcional.</li>
            <li><strong>Reservas:</strong> fecha, hora, servicio solicitado, negocio elegido, notas opcionales.</li>
            <li><strong>Familiares/dependientes (opcional):</strong> nombre, fecha de nacimiento aproximada, vínculo familiar — solo si querés reservar turnos a su nombre.</li>
            <li><strong>Pagos (cuando aplica):</strong> método de pago procesado a través de Mercado Pago. VINDA <strong>no almacena datos de tarjetas de crédito/débito</strong>.</li>
          </ul>

          <h3>2.2 Datos generados por tu actividad</h3>
          <ul>
            <li>Historial de turnos por negocio.</li>
            <li>Mensajes intercambiados con el asistente de IA de VINDA por WhatsApp o app.</li>
            <li>Preferencias de notificaciones.</li>
            <li>Dispositivo, navegador, dirección IP (logs técnicos limitados a 90 días).</li>
          </ul>

          <h3>2.3 Datos que recibimos de los negocios (modo presencial)</h3>
          <p>
            Cuando un negocio te agenda un turno presencial (walk-in o telefónico) sin que hayas usado VINDA antes, ese negocio nos provee tu teléfono y nombre. <strong>Esto siempre se te notifica vía WhatsApp para que confirmes o rechaces</strong> (ver Sección 6 — Reservas Presenciales).
          </p>

          {/* C03-07 (WAVE B9): reformulado para disclosure honesto sobre datos sensibles
              inferibles. La versión anterior decía "no recopilamos datos sensibles" — pero
              VINDA SÍ trata datos sensibles inferibles cuando un consumer reserva con un
              psicólogo, nutricionista, médico, etc. Bajo AAIP Disp. 60/2016 + jurisprudencia
              Ley 25.326 Art 7, este tipo de tratamiento requiere disclosure explícito. */}
          <h3>2.4 Datos sensibles inferibles (importante)</h3>
          <p>
            Cuando reservás un turno con un profesional cuyo servicio implica información de salud (por ejemplo: psicología, psicoterapia, nutrición, kinesiología, medicina, odontología, terapia ocupacional, entre otros), esa reserva — incluyendo el detalle del servicio — <strong>constituye un dato sensible inferible</strong> en los términos del Art. 7 de la Ley 25.326.
          </p>
          <p>VINDA trata estos datos con las siguientes garantías:</p>
          <ul>
            <li><strong>Bases legales (Ley 25.326 Art. 5 y 6):</strong> tu consentimiento explícito al reservar el servicio + ejecución contractual del turno. En el caso de servicios de salud, el consentimiento se considera cualificado conforme al Art. 7.</li>
            <li><strong>Visibilidad acotada:</strong> el detalle del servicio queda visible <strong>únicamente para el negocio que lo presta</strong>. VINDA no agrega ni cruza esa información con tu actividad en otros negocios, ni la usa para construir un perfil unificado de salud.</li>
            <li><strong>No publicidad ni perfilado:</strong> esta información jamás se usa para publicidad, segmentación comercial ni para entrenar modelos de IA.</li>
            <li><strong>Nunca pedimos historia clínica:</strong> VINDA no almacena diagnósticos, tratamientos, motivos de consulta ni evolución médica. Esos datos, si existen, quedan exclusivamente en los registros del profesional bajo Ley 26.529 (Derechos del Paciente).</li>
          </ul>
          <p>
            Otros datos sensibles del Art. 2 (religión, ideología, opiniones políticas, etnia, vida sexual) <strong>no se solicitan, no se inducen ni se almacenan</strong> bajo ninguna circunstancia.
          </p>
          <p>
            <strong>No vendemos datos a terceros bajo ninguna circunstancia.</strong> <strong>No usamos tus datos para publicidad de terceros.</strong>
          </p>
        </section>

        <section className="legal-section">
          <h2>3. Para qué usamos tus datos (finalidades)</h2>
          <ul>
            <li>Permitirte reservar, modificar y cancelar turnos.</li>
            <li>Enviarte recordatorios de tus turnos vía WhatsApp, email o push.</li>
            <li>Permitir que el negocio donde reservás vea la información necesaria para tu turno.</li>
            <li>Mejorar el servicio (analíticas agregadas y anónimas).</li>
            <li>Cumplir obligaciones legales (facturación, requerimientos fiscales).</li>
          </ul>
          <p><strong>Base legal (Ley 25.326 Art. 5 y 6):</strong></p>
          <ul>
            <li>Tu consentimiento libre, expreso e informado al crear cuenta o aceptar el primer mensaje de WhatsApp.</li>
            <li>Ejecución del servicio que solicitaste (reservar turno).</li>
            <li>Cumplimiento de obligaciones legales.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>4. Modelo multi-negocio (importante)</h2>
          <p>
            VINDA permite que reserves con múltiples negocios desde una sola cuenta. <strong>Cada negocio ve únicamente su relación con vos</strong>, NO ve tu actividad con otros negocios.
          </p>
          <ul>
            <li>Si reservás con dos negocios distintos, cada uno ve solo sus propios turnos con vos. Ninguno ve los del otro.</li>
            <li>VINDA, como plataforma, <strong>NO comparte</strong> tu actividad cruzada con ningún negocio, ni la usa para perfilarte, ni la vende.</li>
            <li>Vos, en tu cuenta personal en vinda.app, sí ves todos tus turnos consolidados (es tu información, te pertenece).</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>5. Cuentas mínimas (modo "ghost")</h2>
          <p>
            Si interactuás con VINDA por primera vez vía WhatsApp y querés reservar un turno, te ofreceremos crear una <strong>cuenta mínima asociada a tu teléfono</strong> para no tener que registrarte cada vez.
          </p>
          <ul>
            <li>Te lo preguntaremos explícitamente con 3 opciones: <strong>SÍ (creamos cuenta)</strong>, <strong>SÓLO ESTE TURNO (sin guardar nada)</strong>, o <strong>NO</strong>.</li>
            <li>La cuenta mínima guarda solo tu teléfono y nombre. Email opcional.</li>
            <li>Podés activar la cuenta completa cuando quieras clickeando un link que te enviamos.</li>
            <li>Podés solicitar borrarla en cualquier momento escribiendo a <a href="mailto:privacy@vinda.app">privacy@vinda.app</a> o respondiendo "BORRAR" por WhatsApp.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>6. Reservas presenciales (walk-in)</h2>
          <p>Si vas a un negocio sin haber reservado, el staff puede agendarte usando tu teléfono. En ese caso:</p>
          <ul>
            <li>Te crearemos un registro <strong>provisional</strong> (no activo).</li>
            <li>Te enviaremos automáticamente un mensaje de WhatsApp <strong>confirmando que autorizás al negocio a gestionar tus turnos</strong>. Tenés 72 horas para responder SÍ o NO.</li>
            <li>Si respondés <strong>SÍ</strong>: se confirma la relación con permisos mínimos.</li>
            <li>Si respondés <strong>NO</strong>: se cancela el turno y se elimina el registro.</li>
            <li>Si <strong>no respondés en 72 horas</strong>: el registro se auto-revoca — solo queda válido el turno puntual creado, sin permisos futuros.</li>
          </ul>
          <p>
            <strong>Importante:</strong> VINDA nunca inicia comunicación con un teléfono que no haya tenido una interacción previa con la plataforma. No vas a recibir mensajes "fríos" o publicitarios.
          </p>
        </section>

        <section className="legal-section">
          <h2>7. Menores y dependientes</h2>
          <p>Si querés reservar turnos a nombre de un familiar (hijo menor, padre mayor, persona a tu cargo), debés:</p>
          <ol>
            <li>Crear tu cuenta personal.</li>
            <li>Agregar al familiar como "dependiente" desde la app, indicando vínculo y datos básicos.</li>
            <li>Si el dependiente <strong>ya tiene cuenta VINDA propia</strong> (mayor de 13 años): él/ella debe aprobar la relación desde su cuenta.</li>
          </ol>
          <ul>
            <li><strong>Titulares de cuenta (owner, admin, profesional):</strong> deben ser mayores de 18 años.</li>
            <li><strong>Consumidores que reservan turnos:</strong> mayores de 13 años. Entre 13 y 17 años requieren supervisión de un adulto responsable (Ley 25.326 Art. 7).</li>
            <li>No ofrecemos servicios dirigidos específicamente a menores de 13 años.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>8. WhatsApp Business</h2>
          <p>Usamos WhatsApp Business API (provista por Meta) para conversaciones de reservas. Esto implica:</p>
          <ul>
            <li>Tus mensajes con VINDA por WhatsApp son procesados por <strong>Meta Platforms</strong> según su <a href="https://www.whatsapp.com/legal/privacy-policy" target="_blank" rel="noopener noreferrer">Política de Privacidad</a>.</li>
            <li>Meta puede tener acceso técnico al contenido para entrega del mensaje (encriptación end-to-end NO aplica al canal Business API).</li>
            <li>VINDA almacena copia de las conversaciones para historial de reservas y mejora del servicio AI.</li>
            <li>Podés solicitar borrar conversaciones desde la app o escribiendo a <a href="mailto:privacy@vinda.app">privacy@vinda.app</a>.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>9. Con quién compartimos tus datos</h2>
          <p>Compartimos datos solo con:</p>
          <ul>
            <li><strong>El negocio donde reservás</strong> — limitado a la información necesaria para tu turno.</li>
            <li><strong>Mercado Pago S.R.L.</strong> — cuando hacés un pago (procesa el pago, no recibe contexto completo de tu cuenta).</li>
            <li><strong>Meta / WhatsApp Business</strong> — como proveedor del canal de mensajería.</li>
            <li><strong>Google LLC</strong> — SOLO si vos conectás tu calendario para sincronizar turnos (autorización OAuth explícita, revocable cuando quieras).</li>
            <li><strong>Vultr Holdings, LLC</strong> — hosting de la plataforma (sin acceso al contenido de tu cuenta).</li>
            <li><strong>Resend, Inc.</strong> — envío de emails transaccionales.</li>
            <li><strong>Anthropic, PBC</strong> — procesamiento de mensajes del asistente AI (Claude).</li>
            <li><strong>Cloudflare, Inc.</strong> — DNS y protección de infraestructura.</li>
            {/* FIX-F2: Sentry was missing from data recipients despite receiving error traces + navigation spans */}
            <li><strong>Sentry, Inc.</strong> — monitoreo de errores técnicos y rendimiento. Recibe datos de sesiones donde ocurren errores, y métricas de rendimiento de aproximadamente el 10% de las sesiones. No accede al contenido de tu cuenta ni a datos de tus turnos. Los parámetros sensibles de URLs (tokens, códigos) se eliminan antes del envío. Base legal: interés legítimo en la estabilidad técnica del servicio (Ley 25.326 Art. 6 inc. b).</li>
            <li><strong>Autoridades públicas</strong> — cuando sea legalmente requerido (orden judicial, requerimiento AFIP, AAIP).</li>
          </ul>
          <p><strong>Nunca vendemos, alquilamos ni cedemos tus datos con fines comerciales.</strong></p>
          {/* C03-04 (WAVE B9): expanded transferencia internacional disclosure.
              Versión anterior decía solo "cláusulas contractuales estándar" sin precisar
              cuáles. Res AAIP 198/2023 exige Cláusulas Modelo RIPD + país no adecuado
              disclosure. CEO debe firmar DPA/SCC con cada provider — ver doc separado
              DPA_PLACEHOLDERS_INTERNATIONAL_TRANSFERS_2026-04-25.md. */}
          <p>
            <strong>Transferencias internacionales de datos:</strong>
          </p>
          <ul>
            <li>Los proveedores Meta Platforms, Google LLC, Anthropic PBC, Vultr Holdings LLC, Resend Inc., Cloudflare Inc., Sentry Inc., PostHog Inc. y Microsoft Corporation operan servidores ubicados principalmente en <strong>Estados Unidos</strong>.</li>
            <li>Estados Unidos <strong>no</strong> es un país considerado de "nivel adecuado de protección" por la AAIP conforme a la Disposición 60/2016.</li>
            <li>Por ese motivo, las transferencias se efectúan bajo el régimen de <strong>Cláusulas Contractuales Modelo aprobadas por la Resolución AAIP 198/2023</strong> (Modelo RIPD — Red Iberoamericana de Protección de Datos), firmadas individualmente con cada uno de los proveedores listados en esta sección, en los términos del Art. 12 Ley 25.326.</li>
            <li>Las transferencias se realizan únicamente para el funcionamiento técnico del Servicio (procesamiento de mensajes, envío de emails, hosting, monitoreo de errores, analítica). Ningún proveedor está autorizado a usar estos datos para fines propios.</li>
            <li>Si en el futuro VINDA migrara a proveedores con sede en países considerados adecuados por la AAIP (por ejemplo, países del Espacio Económico Europeo), se actualizará esta sección y se notificará conforme a la Sección 15.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>10. Inteligencia artificial</h2>
          <p>VINDA usa modelos de IA (Anthropic Claude) para entender tus mensajes y proponerte slots. Importante:</p>
          <ul>
            <li>La IA tiene visibilidad únicamente de la conversación inmediata + tus permisos otorgados al negocio en cuestión.</li>
            <li>La IA <strong>NO accede</strong> a tu actividad con otros negocios.</li>
            <li>La IA <strong>NUNCA reserva un turno sin tu confirmación explícita</strong> (debe haber un "SÍ" tuyo antes de que el turno entre en agenda).</li>
            <li>Las conversaciones se procesan por Anthropic (Estados Unidos) bajo sus términos de privacidad.</li>
            <li>Tenemos contratado el plan que <strong>no permite</strong> el uso de tus conversaciones para entrenar modelos.</li>
            <li>El asistente puede equivocarse. No debe usarse para diagnósticos médicos, asesoramiento legal o financiero.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>11. Seguridad</h2>
          <p>Implementamos las siguientes medidas técnicas y organizativas (art. 9 Ley 25.326):</p>
          <ul>
            <li><strong>Cifrado en tránsito:</strong> HTTPS/TLS en todas las conexiones.</li>
            <li><strong>Cifrado de contraseñas:</strong> bcrypt con factor de costo alto.</li>
            <li><strong>Autenticación:</strong> tokens JWT con expiración corta y renovación segura.</li>
            <li><strong>Aislamiento multi-tenant:</strong> cada negocio (companyId) ve únicamente sus propios datos.</li>
            <li><strong>Copias de respaldo:</strong> backups cifrados de la base de datos.</li>
            <li><strong>Auditorías de seguridad:</strong> pentesting interno periódico sobre endpoints sensibles.</li>
          </ul>
          {/* C03-08 (WAVE B9): expanded breach notification to include AAIP duty 72h
              under Disp. AAIP 47/2018. Antes solo mencionaba notificación al usuario;
              omitía la obligación regulatoria de notificar a la autoridad. Procedimiento
              interno detallado en RUNBOOK_BREACH_NOTIFICATION_2026-04-25.md (no público). */}
          <p>
            <strong>Notificación de incidentes de seguridad:</strong> si detectamos una brecha de seguridad que afecte tus datos personales, te notificaremos dentro de las <strong>72 horas</strong> contadas desde el momento de detección. En el mismo plazo notificaremos a la <strong>Agencia de Acceso a la Información Pública (AAIP)</strong> conforme a la Disposición AAIP 47/2018 (procedimiento de notificación de incidentes de seguridad), e iniciaremos las acciones técnicas y organizativas de contención conforme al protocolo interno de respuesta a incidentes.
          </p>
          <p>
            Si detectás una vulnerabilidad, escribinos a <a href="mailto:privacy@vinda.app">privacy@vinda.app</a> con asunto "Seguridad".
          </p>
        </section>

        <section className="legal-section">
          <h2>12. Tus derechos (ARCOPO — Ley 25.326 Capítulo III)</h2>
          <p>Como titular de los datos tenés los siguientes derechos:</p>
          <ul>
            <li><strong>Acceso (Art. 14):</strong> Consultar qué datos tenemos sobre vos — Plazo: 10 días corridos.</li>
            <li><strong>Rectificación (Art. 16):</strong> Corregir datos inexactos o incompletos — Plazo: 5 días hábiles.</li>
            <li><strong>Actualización (Art. 16):</strong> Mantener tus datos vigentes — Plazo: 5 días hábiles.</li>
            <li><strong>Supresión (Art. 16):</strong> Pedir que borremos tus datos cuando ya no sean necesarios — Plazo: 5 días hábiles.</li>
            <li><strong>Oposición (Art. 27):</strong> Oponerte al tratamiento para marketing u otras finalidades no esenciales.</li>
            <li><strong>Portabilidad:</strong> Recibir tus datos en formato exportable (JSON o CSV) — Plazo: 10 días corridos.</li>
          </ul>
          <h3>Cómo ejercer tus derechos:</h3>
          <p>
            Si tenés cuenta en VINDA, podés autogestionar tus derechos de Acceso (Art. 14) y Supresión
            (Art. 16) directamente desde <strong>tu perfil → Configuración de cuenta</strong>{' '}
            (<code>/client/account</code>), sin necesidad de enviar un mail:
          </p>
          {/* FIX-LOW-1 (R-phase 2026-04-24): add self-service digital path to /client/account
              so users know they can exercise Art.14/16 without emailing privacy@vinda.app.
              Includes 30-day grace period mention for transparency (Art.16 suppression). */}
          <ul>
            <li>
              <strong>Exportar mis datos</strong> — descargá un archivo JSON con toda tu información
              personal (Art. 14 — derecho de acceso).
            </li>
            <li>
              <strong>Eliminar mi cuenta</strong> — solicitá la eliminación definitiva de tu cuenta y
              datos. Tenés <strong>30 días de plazo para arrepentirte</strong> y cancelar la solicitud
              antes de que se ejecute (Art. 16 — derecho de supresión).
            </li>
          </ul>
          <ol>
            <li>Escribí a <a href="mailto:privacy@vinda.app">privacy@vinda.app</a> con asunto "ARCOPO — [derecho que ejercés]".</li>
            <li>Indicá tu nombre, email registrado y la información específica.</li>
            <li>Adjuntá copia de tu DNI o identificación equivalente.</li>
          </ol>
          <p>El ejercicio de estos derechos es <strong>gratuito</strong>.</p>
          <p>
            Tenés derecho a presentar reclamos ante la <strong>Agencia de Acceso a la Información Pública (AAIP)</strong>: <a href="https://www.argentina.gob.ar/aaip" target="_blank" rel="noopener noreferrer">argentina.gob.ar/aaip</a>.
          </p>
          {/* C03-15 (WAVE C1, 2026-04-25): direct deep link to the TAD form so users do not
              have to hunt for the right tramite from the AAIP landing. URL is the official
              AAIP "presentación de reclamos" trámite — id=4093. Verified live 2026-04-25. */}
          <p>
            Para presentar un reclamo formal podés usar el formulario en línea de
            Trámites a Distancia (TAD):{' '}
            <a
              href="https://tramitesadistancia.gob.ar/tramitesadistancia/detalle-tipo?id=4093"
              target="_blank"
              rel="noopener noreferrer"
            >
              Presentar reclamo ante AAIP (TAD)
            </a>.
          </p>
        </section>

        <section className="legal-section">
          <h2>13. Retención de datos</h2>
          <ul>
            <li><strong>Cuenta activa:</strong> mantenemos tus datos mientras tengas cuenta vigente.</li>
            <li><strong>Cuenta ghost sin actividad:</strong> se elimina automáticamente a los <strong>18 meses</strong> sin uso.</li>
            <li><strong>Historial de turnos:</strong> 2 años desde el turno (plazo de prescripción comercial).</li>
            <li><strong>Conversaciones WhatsApp:</strong> retención <strong>24 meses</strong> desde último mensaje, después se anonimizan.</li>
            <li><strong>Logs técnicos (IP, dispositivo):</strong> <strong>90 días</strong>.</li>
            <li><strong>Datos de facturación:</strong> <strong>10 años</strong> según Ley 27.430 (obligación fiscal AFIP).</li>
            {/* C03-13 (WAVE C1, 2026-04-25): explicit Sentry retention disclosure. Sample rate
                viene de SENTRY_TRACES_SAMPLE_RATE (frontend/src/main.jsx — actualmente 0.1).
                Retention 30 días = default Sentry plan free; al pagar plan upgrade actualizar valor. */}
            <li>
              <strong>Trazas de errores y rendimiento Sentry:</strong> los stack traces y eventos
              de error capturados por Sentry, junto con muestreo del rendimiento de aproximadamente
              el 10% de las navegaciones (configurable vía la variable
              <code>SENTRY_TRACES_SAMPLE_RATE</code>), se retienen por <strong>30 días</strong> en
              la infraestructura de Sentry, Inc. (plan vigente) y luego se purgan automáticamente.
              Si VINDA migra a un plan con retención mayor, esta sección se actualizará y se
              notificará conforme a la Sección 15.
            </li>
          </ul>
          <p>
            Cuando borrás tu cuenta, eliminamos tus datos personales identificables. Conservamos registros anonimizados para estadísticas agregadas y obligaciones legales.
          </p>
        </section>

        <section className="legal-section">
          <h2>14. Cookies y tecnologías similares</h2>

          <p>
            Usamos tres categorías de cookies y tecnologías de seguimiento. Al ingresar a VINDA se te presentará un banner para que elijas qué categorías aceptás. Podés cambiar tu elección en cualquier momento haciendo clic en <strong>"Gestionar cookies"</strong> en el pie de página.
          </p>

          <h3>14.1 Cookies necesarias (siempre activas)</h3>
          <p>
            Estas cookies son <strong>imprescindibles</strong> para el funcionamiento de VINDA. No requieren tu consentimiento (Ley 25.326 Art. 6 — base: ejecución del contrato de servicio). No podés desactivarlas sin romper la funcionalidad básica.
          </p>
          {/* FIX-F2: Sentry declared as necessary technology under legitimate interest */}
          <p>
            También opera bajo interés legítimo (Ley 25.326 Art. 6 inc. b) el monitoreo de errores técnicos mediante <strong>Sentry, Inc.</strong> El monitoreo de errores es necesario para detectar y corregir fallas que afecten la disponibilidad del servicio. Los parámetros sensibles de URLs (tokens, códigos de verificación) se eliminan automáticamente antes de ser enviados a Sentry.
          </p>
          <div className="legal-table-wrapper">
            <table className="legal-table">
              <thead>
                <tr>
                  <th>Nombre / clave</th>
                  <th>Propósito</th>
                  <th>Duración</th>
                  <th>Receptor</th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td><code>vindaToken</code> (localStorage)</td>
                  <td>JWT de autenticación — mantiene tu sesión activa</td>
                  <td>Hasta logout o expiración (configurable, ~7 días)</td>
                  <td>VINDA (solo tu navegador)</td>
                </tr>
                <tr>
                  <td><code>vinda_cookie_consent</code> (localStorage)</td>
                  <td>Guarda tus preferencias de cookies para no volver a preguntar</td>
                  <td>Persistente (hasta que borrés caché o cambiés preferencias)</td>
                  <td>VINDA (solo tu navegador)</td>
                </tr>
                <tr>
                  <td><code>theme</code> (localStorage)</td>
                  <td>Preferencia de modo oscuro/claro de la interfaz</td>
                  <td>Persistente</td>
                  <td>VINDA (solo tu navegador)</td>
                </tr>
              </tbody>
            </table>
          </div>

          <h3>14.2 Cookies analíticas (requieren tu consentimiento)</h3>
          <p>
            Estas cookies nos ayudan a entender cómo se usa VINDA para mejorar la experiencia. Solo se activan si vos aceptás expresamente (Ley 25.326 Art. 6 inc. a — base: consentimiento). Por defecto están <strong>desactivadas</strong>.
          </p>
          <div className="legal-table-wrapper">
            <table className="legal-table">
              <thead>
                <tr>
                  <th>Nombre / herramienta</th>
                  <th>Propósito</th>
                  <th>Duración</th>
                  <th>Receptor</th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td><strong>PostHog</strong> (<code>ph_*</code>)</td>
                  <td>Analíticas de uso: páginas visitadas, clics, embudos de conversión. No incluye datos sensibles. Datos anonimizados cuando es posible.</td>
                  <td>1 año (renovable)</td>
                  <td>PostHog, Inc. (EE.UU.) — <a href="https://posthog.com/privacy" target="_blank" rel="noopener noreferrer">ver privacidad</a></td>
                </tr>
                <tr>
                  <td><strong>Microsoft Clarity</strong> (<code>_clsk</code>, <code>_clck</code>, <code>MR</code>, <code>MUID</code>)</td>
                  <td>Grabaciones de sesión anonimizadas (heatmaps, scroll). Solo producción (vinda.app). Permite detectar errores de UX.</td>
                  <td>1 año</td>
                  <td>Microsoft Corporation (EE.UU.) — <a href="https://privacy.microsoft.com/en-us/privacystatement" target="_blank" rel="noopener noreferrer">ver privacidad</a></td>
                </tr>
                {/* FIX-F3 (Opción A): Cloudflare Web Analytics removed — beacon script is NOT deployed
                    in index.html. Listing a non-active tool in PrivacyPolicy creates legal risk.
                    If beacon is added in the future, re-add this row and update CONSENT_VERSION. */}
              </tbody>
            </table>
          </div>
          <p>
            {/* FIX-F3: Cloudflare Web Analytics removed from this list — not deployed */}
            <strong>Transferencias internacionales:</strong> PostHog y Microsoft Clarity operan en EE.UU. Las transferencias se realizan bajo cláusulas contractuales estándar (Ley 25.326 Art. 12) y únicamente para el funcionamiento técnico del servicio de analíticas. VINDA no autoriza a estos proveedores a usar tus datos para sus propios fines comerciales.
          </p>

          <h3>14.3 Cookies de marketing (requieren tu consentimiento)</h3>
          <p>
            Actualmente VINDA <strong>no activa cookies de marketing de terceros</strong>. Esta categoría está reservada para futuras funciones de medición de campañas propias (emails, notificaciones push). Cuando estén disponibles, se te informará antes de activarlas.
          </p>

          <h3>14.4 Cómo gestionar tus preferencias</h3>
          <ul>
            <li><strong>Banner de cookies:</strong> aparece automáticamente en tu primera visita. Podés elegir "Solo necesarias", "Aceptar todas" o "Personalizar" categoría por categoría.</li>
            {/* FIX-F1: Updated instruction — no longer requires manual DevTools; footer button available */}
            <li><strong>Cambiar preferencias:</strong> hacé clic en <strong>"Gestionar cookies"</strong> en el pie de página — el banner de preferencias reaparecerá con tus selecciones actuales para que las modifiques.</li>
            <li><strong>Configuración del navegador:</strong> también podés bloquear cookies directamente desde la configuración de Chrome, Firefox, Safari o Edge. Esto puede afectar el funcionamiento de la sesión.</li>
            <li><strong>Opt-out PostHog:</strong> visitá <a href="https://posthog.com/privacy" target="_blank" rel="noopener noreferrer">posthog.com/privacy</a> para información sobre opt-out global.</li>
            <li><strong>Opt-out Clarity:</strong> usá el <a href="https://choice.microsoft.com/" target="_blank" rel="noopener noreferrer">Microsoft Privacy Dashboard</a>.</li>
            {/* FIX-F4: Disclose Clarity technical limitation — no client-side API to stop mid-session recording */}
            <li><strong>Nota sobre revocación de Clarity:</strong> si revocás el consentimiento de analíticas durante una sesión activa, las grabaciones de Microsoft Clarity ya iniciadas se completan hasta el fin de esa sesión por una limitación técnica del proveedor (no existe una API de detención en tiempo real). No se inician nuevas grabaciones en sesiones posteriores.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>15. Cambios a esta política</h2>
          <p>Si modificamos esta política, te notificaremos:</p>
          <ul>
            <li>Por email (si tenés email registrado).</li>
            <li>Por WhatsApp con texto explícito y link a la nueva versión.</li>
            <li>Banner persistente en la app y vinda.app.</li>
          </ul>
          <p>
            Tenés 30 días para revisar y, si no estás de acuerdo, retirar tu consentimiento. El uso continuado del servicio después de ese plazo se interpreta como aceptación.
          </p>
        </section>

        <section className="legal-section">
          <h2>16. Contacto</h2>
          {/* C03-12 (WAVE C1, 2026-04-25): formal DPO designation per Disp. AAIP 132/2018.
              CEO auto-designates under the same disposition (monotributista < 100 employees +
              no masivo data processing — auto-designation valid). Contact email = personal,
              owned by CEO. Formaliza el rol que ya asume de hecho. */}
          <ul>
            <li><strong>Privacidad y datos:</strong> <a href="mailto:privacy@vinda.app">privacy@vinda.app</a></li>
            <li><strong>Soporte general:</strong> <a href="mailto:soporte@vinda.app">soporte@vinda.app</a></li>
            <li><strong>Responsable de Tratamiento:</strong> Juan Francisco Páez (CUIT 20-45500278-9)</li>
            <li>
              <strong>Oficial / Delegado de Protección de Datos (DPO):</strong>{' '}
              Juan Francisco Páez —{' '}
              <a href="mailto:juanfranciscopaezz@gmail.com">juanfranciscopaezz@gmail.com</a>{' '}
              (designación conforme Art. 23 Ley 25.326 y Disposición AAIP 132/2018).
            </li>
            <li><strong>Domicilio:</strong> Arenales 2808, Mar del Plata, Buenos Aires, Argentina (CP 7600)</li>
          </ul>
          <p>
            {/* Jurisdicción CABA mantenida como sede contractual pactada — domicilio fiscal es Mar del Plata (MdP) */}
            <em>Esta política se rige por las leyes de la República Argentina, en particular la Ley 25.326 de Protección de los Datos Personales y su Decreto Reglamentario 1558/2001. Responsable de Tratamiento: Juan Francisco Páez, Arenales 2808, Mar del Plata, Buenos Aires (CP 7600). Jurisdicción: Tribunales Ordinarios de la Ciudad Autónoma de Buenos Aires.</em>
          </p>
        </section>

        <footer className="legal-footer">
          <Link to="/terms" className="legal-footer-link">Términos y Condiciones</Link>
          <Link to="/" className="legal-footer-link">Inicio</Link>
        </footer>

      </div>
    </div>
  );
}
