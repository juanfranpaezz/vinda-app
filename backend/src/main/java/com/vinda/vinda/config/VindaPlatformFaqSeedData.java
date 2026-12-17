package com.vinda.vinda.config;

import java.util.List;

/**
 * Contenido inicial FAQ plataforma (Fase 3). Texto ES según plan PO; EN equivalente.
 */
public final class VindaPlatformFaqSeedData {

    private VindaPlatformFaqSeedData() {}

    public record CategoryDef(String slug, String nameEs, String nameEn, int order) {}

    public record FaqDef(String categorySlug, String key, int order, String qEs, String aEs, String qEn, String aEn) {}

    public static final List<CategoryDef> CATEGORIES = List.of(
            new CategoryDef("general", "General", "General", 1),
            new CategoryDef("clients", "Para clientes", "For clients", 2),
            new CategoryDef("businesses", "Para empresas", "For businesses", 3),
            new CategoryDef("appointments", "Turnos y políticas", "Appointments & policies", 4),
            new CategoryDef("privacy", "Privacidad y seguridad", "Privacy & security", 5)
    );

    public static final List<FaqDef> FAQS = List.of(
            g("what-is-vinda", 1, "¿Qué es VINDA?", "VINDA es una plataforma de gestión de turnos y reservas que conecta empresas de servicios con sus clientes. Permite organizar agendas, recibir reservas online, gestionar equipos y comunicarse, todo desde un solo lugar.", "What is VINDA?", "VINDA is a scheduling and booking platform that connects service businesses with their clients. You can manage calendars, accept online bookings, coordinate teams, and communicate—all in one place."),
            g("is-it-free", 2, "¿Es gratis usar VINDA?", "Para clientes, VINDA es 100% gratuito. Para empresas, ofrecemos planes adaptados al tamaño de tu negocio.", "Is VINDA free to use?", "For clients, VINDA is 100% free. For businesses, we offer plans tailored to your size."),
            g("how-to-register", 3, "¿Cómo creo una cuenta?", "Desde la página principal, tocá 'Registrarse' y seguí los pasos. Podés crear una cuenta como cliente (para sacar turnos) o como empresa (para recibir reservas).", "How do I create an account?", "From the home page, tap Register and follow the steps. You can sign up as a client (to book appointments) or as a business (to receive bookings)."),
            g("available-countries", 4, "¿En qué países está disponible VINDA?", "VINDA está disponible para empresas y clientes de cualquier país. La plataforma se adapta automáticamente a la zona horaria de cada sucursal.", "In which countries is VINDA available?", "VINDA is available to businesses and clients worldwide. The platform adapts to each branch’s time zone automatically."),
            g("is-it-safe", 5, "¿Es seguro usar VINDA?", "Sí. Todas las conexiones están cifradas, tus datos personales están protegidos y nunca compartimos tu información con terceros sin tu consentimiento.", "Is VINDA safe to use?", "Yes. Connections are encrypted, your personal data is protected, and we never share your information with third parties without your consent."),
            g("contact-support", 6, "¿Cómo contacto al soporte de VINDA?", "Podés escribirnos desde esta sección de ayuda o enviar un email a soporte@vinda.com. Respondemos en un plazo máximo de 24 horas hábiles.", "How do I contact VINDA support?", "You can reach us from this help section or email soporte@vinda.com. We respond within 24 business hours."),
            g("what-businesses", 7, "¿Qué tipos de negocio pueden usar VINDA?", "Cualquier negocio que trabaje con turnos, reservas o gestión de horarios: peluquerías, consultorios médicos, gimnasios, estudios de yoga, spas, clínicas, espacios de coworking, centros de capacitación, y más.", "What kinds of businesses can use VINDA?", "Any business that runs on appointments, bookings, or schedules: salons, clinics, gyms, yoga studios, spas, coworking spaces, training centers, and more."),
            c("how-to-book", 1, "¿Cómo busco y reservo un turno?", "Desde el buscador, escribí el nombre de la empresa, profesional o servicio. Elegí un resultado, seleccioná el servicio y horario disponible, y confirmá tu reserva.", "How do I search and book an appointment?", "Use search to find a business, professional, or service. Pick a result, choose a service and an available time, and confirm your booking."),
            c("cancel-reschedule", 2, "¿Puedo cancelar o reprogramar un turno?", "Sí, desde 'Mis Turnos' podés cancelar o reprogramar. Cada empresa define sus propias reglas de anticipación mínima, que te serán indicadas antes de confirmar.", "Can I cancel or reschedule?", "Yes, from My Appointments. Each business sets its own minimum notice rules, shown before you confirm."),
            c("what-if-no-show", 3, "¿Qué pasa si no asisto a mi turno?", "Dependiendo de la política de cada empresa, podrían registrarte una inasistencia. Algunas empresas aplican un sistema de penalizaciones después de cierta cantidad de ausencias.", "What if I don’t show up?", "Depending on the business policy, it may count as a no-show. Some businesses apply penalties after repeated absences."),
            c("book-for-family", 4, "¿Puedo reservar un turno para un familiar?", "Sí. Desde tu perfil podés registrar familiares, y al confirmar un turno elegir para quién es la reserva.", "Can I book for a family member?", "Yes. Add family members in your profile and choose who the appointment is for when you book."),
            c("how-waitlist", 5, "¿Cómo funciona la lista de espera?", "Si no hay horarios disponibles, podés anotarte en la lista de espera. Cuando se libere un turno, te enviaremos una notificación para que lo reserves.", "How does the waitlist work?", "If no slots are available, join the waitlist. When a slot opens, we’ll notify you so you can book."),
            c("rate-professional", 6, "¿Puedo calificar a un profesional después de mi turno?", "Sí. Después de cada turno completado podés dejar una calificación con estrellas y un comentario sobre tu experiencia.", "Can I rate a professional after my visit?", "Yes. After each completed appointment you can leave a star rating and a comment."),
            c("what-are-credits", 7, "¿Qué son los paquetes de créditos?", "Algunas empresas ofrecen paquetes prepagos. Comprás un paquete de créditos y los usás para reservar turnos, en algunos casos con descuento.", "What are credit packages?", "Some businesses sell prepaid credit packages you use to book appointments, sometimes at a discount."),
            c("fixed-classes-client", 8, "¿Cómo me inscribo a una clase fija?", "Desde el perfil de la empresa, en la sección de servicios, podés inscribirte a clases con horario fijo semanal. Tu lugar queda reservado automáticamente cada semana.", "How do I enroll in a fixed class?", "From the business profile, in Services, you can enroll in weekly fixed-time classes. Your spot is reserved each week automatically."),
            b("register-business", 1, "¿Cómo registro mi negocio en VINDA?", "Tocá 'Registrarse como empresa' y seguí el asistente de configuración. En pocos minutos vas a tener tu perfil listo para recibir reservas.", "How do I register my business?", "Tap Register as a business and follow the setup wizard. In minutes your profile can start receiving bookings."),
            b("cost-for-businesses", 2, "¿Cuánto cuesta VINDA para mi empresa?", "VINDA ofrece planes adaptados al tamaño de tu negocio. Contactanos para más información sobre precios y funcionalidades.", "How much does VINDA cost for my business?", "VINDA offers plans tailored to your size. Contact us for pricing and features."),
            b("multiple-branches", 3, "¿Puedo tener múltiples sucursales?", "Sí. Desde la configuración de tu empresa podés agregar tantas sucursales como necesites, cada una con su dirección, horarios, salas y equipo.", "Can I have multiple branches?", "Yes. In company settings you can add as many branches as you need, each with address, hours, rooms, and team."),
            b("configure-schedules", 4, "¿Cómo configuro los horarios de mi equipo?", "Desde el panel de tu empresa, en la sección de empleados, podés asignar horarios semanales a cada profesional, crear patrones de horario y gestionar excepciones.", "How do I set my team’s schedules?", "From your company panel, in the staff section, assign weekly schedules, patterns, and exceptions per professional."),
            b("manage-absences", 5, "¿Puedo gestionar las ausencias de mi equipo?", "Sí. Los profesionales pueden solicitar ausencias y vos las aprobás o rechazás. También podés registrar ausencias directamente desde el panel de gestión.", "Can I manage team absences?", "Yes. Professionals can request time off; you approve or decline. You can also record absences from the management panel."),
            b("share-profile", 6, "¿Cómo comparto mi perfil con mis clientes?", "Desde la sección 'Link de reservas' podés copiar tu enlace directo o descargar un código QR para compartir por WhatsApp, redes sociales o imprimir.", "How do I share my profile with clients?", "From Booking link, copy your direct URL or download a QR code to share via WhatsApp, social media, or print."),
            a("last-minute-booking", 1, "¿Qué es un turno de última hora?", "Es un turno reservado con poca anticipación, dentro del plazo mínimo configurado por la empresa. Algunas empresas los permiten, con o sin cargo adicional.", "What is a last-minute appointment?", "A booking made with little notice, inside the business’s minimum window. Some allow it, with or without an extra fee."),
            a("strike-system", 2, "¿Qué es el sistema de penalizaciones?", "Es un sistema que registra inasistencias. Si acumulás varias, la empresa puede bloquearte temporalmente. Cada empresa configura sus propias reglas y límites.", "What is the penalty system?", "It tracks no-shows. After several, a business may temporarily restrict you. Each business sets its own rules."),
            a("max-active-appts", 3, "¿Puedo tener más de un turno activo en una empresa?", "Depende de la configuración de cada empresa. Algunas permiten múltiples turnos simultáneos y otras limitan a uno por cliente.", "Can I have more than one active appointment?", "It depends on the business. Some allow multiple concurrent bookings; others limit you to one."),
            a("payment-methods", 4, "¿Qué opciones de pago hay?", "Actualmente el pago se coordina directamente con cada empresa. Las opciones disponibles dependen del negocio que elijas.", "What payment options exist?", "Payment is arranged directly with each business. Options depend on the business you choose."),
            p("data-protection", 1, "¿Cómo protegen mis datos personales?", "Utilizamos conexiones cifradas y seguimos las mejores prácticas de seguridad. Tus datos solo se comparten con las empresas donde tenés reservas activas, y nunca con terceros.", "How is my personal data protected?", "We use encryption and security best practices. Data is shared only with businesses where you have active bookings—not sold to third parties."),
            p("delete-account", 2, "¿Puedo eliminar mi cuenta?", "Sí, podés solicitar la eliminación de tu cuenta y todos tus datos desde la configuración de tu perfil.", "Can I delete my account?", "Yes. Request account and data deletion from your profile settings."),
            p("who-sees-info", 3, "¿Quién puede ver mi información personal?", "Solo las empresas donde tenés turnos o membresías activas pueden ver tu nombre y datos de contacto. Tu información no es visible para otros usuarios.", "Who can see my personal information?", "Only businesses where you have active appointments or memberships can see your name and contact details—not other users.")
    );

    private static FaqDef g(String key, int o, String qEs, String aEs, String qEn, String aEn) {
        return new FaqDef("general", key, o, qEs, aEs, qEn, aEn);
    }

    private static FaqDef c(String key, int o, String qEs, String aEs, String qEn, String aEn) {
        return new FaqDef("clients", key, o, qEs, aEs, qEn, aEn);
    }

    private static FaqDef b(String key, int o, String qEs, String aEs, String qEn, String aEn) {
        return new FaqDef("businesses", key, o, qEs, aEs, qEn, aEn);
    }

    private static FaqDef a(String key, int o, String qEs, String aEs, String qEn, String aEn) {
        return new FaqDef("appointments", key, o, qEs, aEs, qEn, aEn);
    }

    private static FaqDef p(String key, int o, String qEs, String aEs, String qEn, String aEn) {
        return new FaqDef("privacy", key, o, qEs, aEs, qEn, aEn);
    }
}
