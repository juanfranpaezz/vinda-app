import React, { useEffect } from 'react';
import { Link } from 'react-router-dom';
import './Legal.css';

/**
 * Current version of the Terms of Service document.
 * Increment this integer when ToS is updated.
 * Must stay in sync with TosAcceptanceFilter.CURRENT_TOS_VERSION (backend).
 */
export const CURRENT_TOS_VERSION = 1;

const LAST_UPDATED = '6 de mayo de 2026';

export default function TermsOfService() {
  useEffect(() => {
    window.scrollTo(0, 0);
    document.title = 'Términos y Condiciones — VINDA';
    return () => { document.title = 'VINDA'; };
  }, []);

  return (
    <div className="legal-page">
      <div className="legal-container">

        <header className="legal-header">
          <Link to="/" className="legal-back">← Volver</Link>
          <div className="legal-logo">VINDA</div>
          <h1 className="legal-title">Términos y Condiciones</h1>
          <p className="legal-meta">Última actualización: {LAST_UPDATED}</p>
        </header>

        {/* Disclaimer visibilidad legal: AI-drafted V1, pendiente revisión abogado post-launch.
            Brief exige disclaimer destacado al inicio per task 2026-05-06. */}
        <div className="legal-disclaimer">
          <strong>Versión 1.0 — Borrador asistido por IA.</strong> Este documento fue redactado con asistencia de inteligencia artificial como punto de partida. Está sujeto a revisión por abogado especializado (derecho contractual + Ley 24.240 Consumidor) post-launch. Última actualización: {LAST_UPDATED}. Contacto: <a href="mailto:soporte@vinda.app">soporte@vinda.app</a>.
        </div>

        <div className="legal-intro">
          <p>
            {/* CUIT y domicilio confirmados con constancia Monotributo Cat A 2026-04-01 */}
            Estos Términos y Condiciones ("Términos") regulan el acceso y uso de la plataforma <strong>VINDA</strong>, operada por Juan Francisco Páez (CUIT 20-45500278-9), con domicilio en Arenales 2808, Mar del Plata, Buenos Aires, Argentina (CP 7600). Sitio web: <a href="https://vinda.app" target="_blank" rel="noopener noreferrer">vinda.app</a>. Contacto: <a href="mailto:soporte@vinda.app">soporte@vinda.app</a>.
          </p>
          <p>
            Al crear una cuenta o usar VINDA aceptás estos Términos y la <Link to="/privacy">Política de Privacidad</Link>. Si no estás de acuerdo, no uses el servicio.
          </p>
        </div>

        <section className="legal-section">
          <h2>1. Definiciones</h2>
          <ul>
            <li><strong>VINDA:</strong> La plataforma de gestión de turnos y asistente AI, incluyendo el sitio web vinda.app, la aplicación móvil, el canal WhatsApp oficial y todos los servicios asociados.</li>
            <li><strong>Negocio (o Tenant):</strong> La persona física o jurídica que contrata un plan de suscripción de VINDA para gestionar sus turnos, servicios, agenda y relación con sus clientes.</li>
            <li><strong>Consumidor:</strong> La persona física que usa VINDA para descubrir servicios y reservar turnos en uno o más Negocios de la red VINDA, sin pagar directamente a VINDA por el uso básico.</li>
            <li><strong>Usuario:</strong> Término genérico que incluye tanto a Negocios como a Consumidores.</li>
            <li><strong>Asistente AI:</strong> El componente de inteligencia artificial de VINDA, basado en modelos de lenguaje (Anthropic Claude), que interpreta mensajes y propone o gestiona reservas.</li>
            <li><strong>Cuenta Ghost:</strong> Cuenta de Consumidor mínima creada con teléfono y nombre, a elección explícita del titular, al primer contacto vía WhatsApp.</li>
            <li><strong>Período de Prueba / Trial:</strong> Los primeros treinta (30) días calendario desde el alta de un Negocio en cualquier plan pago, sin cobro.</li>
            <li><strong>Datos Personales:</strong> Cualquier información que permita identificar a una persona física, en los términos de la Ley 25.326.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>2. Aceptación y capacidad legal</h2>

          <h3>2.1 Capacidad</h3>
          <p>
            Para usar VINDA como Negocio, debés ser mayor de 18 años y tener capacidad legal para contratar conforme al Código Civil y Comercial de la Nación Argentina.
          </p>
          <p>
            Para usar VINDA como Consumidor, debés ser mayor de 13 años. Menores de 18 años requieren supervisión y consentimiento de un adulto responsable (Ley 25.326 Art. 7).
          </p>

          <h3>2.2 Aceptación</h3>
          <p>La aceptación opera en el momento en que:</p>
          <ul>
            <li>Completás el proceso de registro de cuenta (Negocio o Consumidor); o</li>
            <li>Enviás el primer mensaje a VINDA por WhatsApp y optás por continuar; o</li>
            <li>Reservás un turno a través de cualquier canal de VINDA.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>3. Tipos de cuenta</h2>

          <h3>3.1 Cuenta Negocio</h3>
          <p>Creada por quien desea ofrecer sus servicios con agenda a través de VINDA. Incluye:</p>
          <ul>
            <li>Panel de administración web.</li>
            <li>Gestión de servicios, staff, disponibilidad y clientes.</li>
            <li>Asistente AI (según plan) para atención y reservas por WhatsApp, app y web.</li>
            <li>Participación en la Red VINDA (planes ASISTENTE o superior).</li>
          </ul>
          <p>Un Negocio actúa como Encargado del Tratamiento de Datos de sus propios clientes y es responsable de informarles que usa VINDA como herramienta.</p>

          <h3>3.2 Cuenta Consumidor</h3>
          <p>Creada por una persona física que reserva turnos. El uso básico es gratuito. Incluye:</p>
          <ul>
            <li>Reserva en uno o múltiples Negocios desde una única cuenta.</li>
            <li>Historial personal de turnos (visible solo para el titular).</li>
            <li>Control granular de permisos por negocio.</li>
            <li>Cuenta Ghost como alternativa simplificada (ver Sección 4.3).</li>
          </ul>
          <p>
            El acceso cross-negocio del Consumidor se rige por el principio de privacidad total entre Negocios: <strong>cada Negocio ve únicamente la relación del Consumidor con él, jamás con otros Negocios</strong>.
          </p>
        </section>

        <section className="legal-section">
          <h2>4. Cuenta y registro</h2>

          <h3>4.1 Registro de Negocio</h3>
          <p>Para crear una Cuenta Negocio debés proveer nombre del negocio, nombre y apellido del titular, teléfono, email de contacto, y elegir un plan de suscripción. La información debe ser veraz, completa y actualizada.</p>

          <h3>4.2 Registro de Consumidor</h3>
          <p>Al registrarse como Consumidor se requiere número de teléfono (validado por OTP) y email. La primera reserva puede realizarse sin email, completando el perfil en un plazo razonable post-registro.</p>

          <h3>4.3 Cuenta Ghost (opt-in explícito)</h3>
          <p>Si interactuás con VINDA por primera vez por WhatsApp, se te ofrecerán tres opciones explícitas:</p>
          <ol>
            <li><strong>SÍ — crear cuenta mínima</strong> (teléfono + nombre): permite reservar en sesiones futuras.</li>
            <li><strong>SÓLO ESTE TURNO</strong>: se procesa la reserva puntual sin guardar datos adicionales.</li>
            <li><strong>NO</strong>: no se crea ningún registro.</li>
          </ol>
          <p>
            La Cuenta Ghost solo almacena teléfono y nombre. Podés activarla como cuenta completa mediante un link enviado por VINDA, o solicitar su eliminación escribiendo a <a href="mailto:privacy@vinda.app">privacy@vinda.app</a> o respondiendo "BORRAR" por WhatsApp.
          </p>

          <h3>4.4 Seguridad de la cuenta</h3>
          <p>
            Sos responsable de mantener la confidencialidad de tu contraseña y de las actividades realizadas desde tu cuenta. Debés notificarnos inmediatamente ante uso no autorizado a <a href="mailto:soporte@vinda.app">soporte@vinda.app</a>.
          </p>

          <h3>4.5 Reservas presenciales (walk-in)</h3>
          <p>
            Si un Negocio te agenda presencialmente sin que hayas usado VINDA antes, recibirás un mensaje de WhatsApp solicitando tu autorización. Tenés 72 horas para confirmar o rechazar. Si no respondés, el registro se auto-revoca y solo queda válido el turno puntual creado, sin permisos futuros.
          </p>
        </section>

        <section className="legal-section">
          <h2>5. Suscripción y pago — Negocios</h2>

          <h3>5.1 Planes disponibles</h3>
          <p>VINDA ofrece cuatro planes de suscripción para Negocios:</p>
          <ul>
            <li><strong>ESENCIAL:</strong> Funcionalidades base de agenda. Sin AI por WhatsApp. Límite de 50 turnos/mes.</li>
            <li><strong>ASISTENTE:</strong> AI por WhatsApp + app. Participación en Red VINDA.</li>
            <li><strong>SECRETARIA:</strong> Todo ASISTENTE + funcionalidades avanzadas de staff y reportes.</li>
            <li><strong>OFICINA:</strong> Plan completo para equipos y locales de mayor volumen.</li>
          </ul>
          <p>
            Los precios, límites exactos y funcionalidades de cada plan se encuentran en <Link to="/pricing">vinda.app/pricing</Link>. VINDA puede actualizar los planes con aviso previo según la Sección 13.
          </p>

          <h3>5.2 Período de Prueba (Trial 30 días)</h3>
          <p>
            Todo plan pago incluye un período de prueba gratuito de <strong>treinta (30) días calendario</strong> desde el alta. Durante el trial no se realiza ningún cobro. Al finalizar, el plan se activa y se cobra la suscripción mensual correspondiente, salvo que el Negocio cancele antes.
          </p>

          <h3>5.3 Facturación</h3>
          <p>
            Durante la fase MVP, la facturación es gestionada manualmente por VINDA. El Negocio recibirá una comunicación con los datos de pago antes del vencimiento del trial o del período vigente. VINDA emitirá la documentación fiscal conforme a las obligaciones impositivas aplicables en Argentina.
          </p>

          <h3>5.4 Cancelación y reembolsos</h3>
          <ul>
            <li>El Negocio puede cancelar su plan en cualquier momento escribiendo a <a href="mailto:soporte@vinda.app">soporte@vinda.app</a>.</li>
            <li>La cancelación tiene efecto al finalizar el período de facturación pagado vigente.</li>
            <li><strong>Durante el trial (primeros 30 días):</strong> no se factura, por lo tanto no hay cargo a reembolsar.</li>
            <li><strong>Luego del trial:</strong> no se realizan reembolsos por períodos parciales, salvo fallo técnico imputable a VINDA que haya impedido el uso del servicio por más de setenta y dos (72) horas consecutivas en un período de facturación.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>6. Uso aceptable y prohibiciones</h2>

          <h3>6.1 Uso permitido</h3>
          <p>VINDA puede usarse exclusivamente para:</p>
          <ul>
            <li>Gestionar turnos y agenda de un Negocio legítimamente constituido.</li>
            <li>Reservar turnos como Consumidor para uso personal o de dependientes autorizados.</li>
            <li>Integrar VINDA con herramientas propias (Google Calendar, etc.) mediante los mecanismos oficiales.</li>
          </ul>

          <h3>6.2 Prohibiciones</h3>
          <p>Queda expresamente prohibido:</p>
          <ul>
            <li>Spam y mensajes masivos no solicitados vía los canales de VINDA.</li>
            <li>Abuso de WhatsApp Business API fuera de los casos aprobados por Meta.</li>
            <li>Scraping, automatización no autorizada o acceso masivo a datos de la plataforma.</li>
            <li>Ingeniería inversa o decompilación del software de VINDA.</li>
            <li>Uso para actividades ilegales (fraude, suplantación, lavado de activos).</li>
            <li>Venta, cesión o sublicencia del acceso a VINDA a terceros.</li>
            <li>Introducción de malware, código dañino o ataques de denegación de servicio.</li>
            <li>Perfilar o analizar datos cross-negocio de Consumidores infringiendo la Ley 25.326 Art. 5.2.</li>
            <li>Usar información de Consumidores para fines distintos a la prestación del servicio de agenda.</li>
            <li>Hacerse pasar por VINDA o por otro Usuario.</li>
          </ul>

          <h3>6.3 Responsabilidad del Negocio</h3>
          <p>
            El Negocio es responsable de obtener el consentimiento válido de sus propios clientes antes de ingresar sus datos en VINDA. El incumplimiento puede resultar en suspensión inmediata de la cuenta sin derecho a reembolso.
          </p>
        </section>

        <section className="legal-section">
          <h2>7. Propiedad intelectual de VINDA</h2>

          <h3>7.1 Marca en trámite</h3>
          <p>
            <strong>VINDA</strong> está en proceso de registro de marca ante el Instituto Nacional de la Propiedad Industrial (INPI) de Argentina: Acta 4689050 (Clase 42) y Acta 4689051 (Clase 35). Queda prohibido el uso de la marca VINDA o denominaciones similares sin autorización escrita expresa.
          </p>

          <h3>7.2 Software y plataforma</h3>
          <p>
            {/* CUIT incluido en PI para trazabilidad de titularidad ante INPI */}
            El software, algoritmos, diseño, código fuente e interfaces de VINDA son propiedad exclusiva de Juan Francisco Páez (CUIT 20-45500278-9), protegidos por la Ley 11.723 y tratados internacionales. Se concede al Usuario una licencia limitada, personal, no exclusiva, no transferible para usar el Servicio conforme a estos Términos.
          </p>

          <h3>7.3 Datos del Usuario</h3>
          <p>
            El Usuario conserva la propiedad de los datos que carga en VINDA. Al hacerlo, otorga a VINDA una licencia limitada para procesarlos y almacenarlos exclusivamente a los fines de prestar el Servicio.
          </p>
        </section>

        <section className="legal-section">
          <h2>8. Datos personales</h2>

          <h3>8.1 Remisión a la Política de Privacidad</h3>
          <p>
            El tratamiento de Datos Personales se rige íntegramente por la <Link to="/privacy">Política de Privacidad de VINDA</Link>, que forma parte integrante e indivisible de estos Términos.
          </p>

          <h3>8.2 Aislamiento multi-tenant (invariante)</h3>
          <p>VINDA garantiza aislamiento estricto de datos entre Negocios:</p>
          <ul>
            <li>Cada Negocio accede únicamente a los datos de su propia relación con cada Consumidor.</li>
            <li>Ningún Negocio puede ver, inferir ni acceder a la actividad de un Consumidor con otros Negocios.</li>
            <li>Esta separación es una garantía arquitectónica y contractual: su violación constituiría un incumplimiento grave de estos Términos y de la Ley 25.326.</li>
          </ul>

          <h3>8.3 Control del Consumidor</h3>
          <p>
            Toda habilitación de un Negocio para acceder a los datos de un Consumidor requiere un registro de consentimiento explícito generado por el Consumidor. El Consumidor puede revocar permisos granulares en cualquier momento desde su perfil o escribiendo a <a href="mailto:privacy@vinda.app">privacy@vinda.app</a>.
          </p>
        </section>

        <section className="legal-section">
          <h2>9. Disponibilidad del servicio</h2>
          <p>
            VINDA se esfuerza por mantener el Servicio disponible de manera continua, pero <strong>no garantiza ningún nivel específico de disponibilidad (uptime) ni establece un SLA formal en esta etapa</strong>. El Servicio se presta en modalidad "best-effort".
          </p>
          <ul>
            <li>VINDA puede suspender el Servicio para mantenimiento notificando con al menos veinticuatro (24) horas de antelación cuando sea posible.</li>
            <li>VINDA depende de proveedores externos (Vultr, Meta/WhatsApp, Anthropic, Google, Mercado Pago, Resend). Sus interrupciones pueden afectar el Servicio sin que sea imputable a VINDA.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>10. Suspensión y cancelación</h2>

          <h3>10.1 Suspensión por VINDA</h3>
          <p>VINDA puede suspender o cancelar una cuenta en los siguientes casos:</p>
          <ul>
            <li>Violación de la Sección 6 (uso aceptable).</li>
            <li>Incumplimiento de pago, con aviso previo de siete (7) días corridos.</li>
            <li>Actividades que pongan en riesgo la seguridad de otros Usuarios.</li>
            <li>Falsedad de datos declarados en el registro.</li>
            <li>Orden judicial o requerimiento de autoridad competente.</li>
          </ul>

          <h3>10.2 Cancelación voluntaria</h3>
          <p>El Negocio puede cancelar su plan según la Sección 5.4. El Consumidor puede solicitar la eliminación de su cuenta en cualquier momento escribiendo a <a href="mailto:privacy@vinda.app">privacy@vinda.app</a> o desde la app, con efecto en un plazo máximo de diez (10) días hábiles.</p>
        </section>

        <section className="legal-section">
          <h2>11. Limitación de responsabilidad</h2>
          <p>En la máxima medida permitida por la legislación argentina, VINDA no será responsable por:</p>
          <ul>
            <li>Pérdidas de ingresos, lucro cesante o daños indirectos derivados del uso o imposibilidad de uso del Servicio.</li>
            <li>Actos u omisiones de proveedores externos (Meta, Anthropic, Google, Vultr, Mercado Pago).</li>
            <li>Errores del Asistente AI que resulten en reservas incorrectas, siempre que VINDA haya actuado con la diligencia razonable esperada.</li>
          </ul>
          <p>
            La responsabilidad total acumulada de VINDA hacia un Negocio queda limitada al monto equivalente a las sumas efectivamente pagadas en los <strong>seis (6) meses anteriores</strong> al evento que origina el reclamo, o al equivalente de dos (2) meses del plan vigente, el que sea mayor. Para Consumidores, cuyo uso básico es gratuito, la responsabilidad queda limitada al mínimo permitido por la legislación argentina aplicable.
          </p>
          <p>El Servicio se presta "tal como está" (as-is) y "según disponibilidad" (as-available).</p>
        </section>

        <section className="legal-section">
          <h2>12. Indemnización</h2>
          <p>El Usuario se compromete a defender, indemnizar y mantener indemne a VINDA frente a cualquier reclamo derivado de:</p>
          <ul>
            <li>El incumplimiento de estos Términos por parte del Usuario.</li>
            <li>El uso indebido o ilegal del Servicio.</li>
            <li>La violación de derechos de terceros (incluyendo datos personales) por parte del Usuario.</li>
            <li>Datos incorrectos, falsos o ilegalmente obtenidos ingresados en VINDA.</li>
          </ul>
        </section>

        <section className="legal-section">
          <h2>13. Modificaciones a estos Términos</h2>
          <p>
            VINDA puede modificar estos Términos en cualquier momento. Para cambios sustanciales, notificará con al menos <strong>treinta (30) días calendario</strong> de antelación por email, WhatsApp y banner en la app.
          </p>
          <p>
            Si un Usuario no está de acuerdo, puede cancelar su cuenta antes de la fecha de entrada en vigencia. El uso continuado implica aceptación.
          </p>
        </section>

        <section className="legal-section">
          <h2>14. Ley aplicable y jurisdicción</h2>
          <p>Estos Términos se rigen exclusivamente por las leyes de la <strong>República Argentina</strong>, en particular:</p>
          <ul>
            <li><strong>Ley 25.326</strong> de Protección de Datos Personales y su Decreto Reglamentario 1558/2001.</li>
            <li><strong>Código Civil y Comercial de la Nación</strong> (Ley 26.994).</li>
            <li><strong>Ley 11.723</strong> de Propiedad Intelectual.</li>
            <li><strong>Ley 24.240</strong> de Defensa del Consumidor (en lo aplicable a Consumidores finales).</li>
          </ul>
          <p>
            <strong>Jurisdicción:</strong> Las partes se someten a la jurisdicción exclusiva de los <strong>Tribunales Ordinarios de la Ciudad Autónoma de Buenos Aires</strong>.
          </p>
        </section>

        <section className="legal-section">
          <h2>15. Resolución de conflictos</h2>
          <p>
            Ante cualquier reclamo, el Usuario debe comunicarse primero con VINDA a <a href="mailto:soporte@vinda.app">soporte@vinda.app</a>. VINDA responderá dentro de los <strong>cinco (5) días hábiles</strong>.
          </p>
          <p>
            Si la controversia no se resuelve por contacto directo, las partes intentarán mediación prejudicial conforme a la Ley 26.589.
          </p>
          <p>
            Nada en esta sección restringe el derecho del Consumidor a presentar reclamos ante la Dirección de Defensa del Consumidor de CABA o ante la <strong>AAIP</strong>: <a href="https://www.argentina.gob.ar/aaip" target="_blank" rel="noopener noreferrer">argentina.gob.ar/aaip</a>.
          </p>
        </section>

        <section className="legal-section">
          <h2>16. Contacto VINDA</h2>
          <ul>
            <li><strong>Soporte general:</strong> <a href="mailto:soporte@vinda.app">soporte@vinda.app</a></li>
            <li><strong>Privacidad y datos personales:</strong> <a href="mailto:privacy@vinda.app">privacy@vinda.app</a></li>
            <li><strong>Responsable:</strong> Juan Francisco Páez (CUIT 20-45500278-9)</li>
            <li><strong>Domicilio:</strong> Arenales 2808, Mar del Plata, Buenos Aires, Argentina (CP 7600)</li>
            <li><strong>Sitio web:</strong> <a href="https://vinda.app" target="_blank" rel="noopener noreferrer">vinda.app</a></li>
          </ul>
          {/* Jurisdicción CABA mantenida como sede contractual pactada — domicilio fiscal es Mar del Plata */}
          <p><em>VINDA — Última actualización: {LAST_UPDATED}. República Argentina — Ley 25.326 y CCyCN. Jurisdicción: Tribunales Ordinarios de CABA.</em></p>
        </section>

        <footer className="legal-footer">
          <Link to="/privacy" className="legal-footer-link">Política de Privacidad</Link>
          <Link to="/" className="legal-footer-link">Inicio</Link>
        </footer>

      </div>
    </div>
  );
}
