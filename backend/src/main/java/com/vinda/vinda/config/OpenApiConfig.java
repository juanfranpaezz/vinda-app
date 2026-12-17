package com.vinda.vinda.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Configuración de OpenAPI 3 (Swagger) para documentación de la API.
 * Proporciona documentación interactiva y pruebas de endpoints.
 */
@Configuration
public class OpenApiConfig {

    @Value("${server.port:8080}")
    private String serverPort;

    @Bean
    public OpenAPI vindaOpenAPI() {
        final String securitySchemeName = "bearerAuth";
        
        return new OpenAPI()
                .info(new Info()
                        .title("VINDA API")
                        .description("""
                                API REST para el sistema de gestión de turnos multi-profesional VINDA.
                                
                                ## Autenticación
                                La API utiliza JWT (JSON Web Tokens) para autenticación. 
                                Para usar los endpoints protegidos:
                                1. Registra un usuario o inicia sesión en `/api/auth/login`
                                2. Copia el token JWT del campo `accessToken` en la respuesta
                                3. Haz clic en el botón "Authorize" arriba y pega el token
                                
                                ## Roles
                                - **CLIENT**: Cliente que puede solicitar turnos
                                - **PROFESSIONAL**: Profesional que atiende pacientes
                                - **OWNER**: Dueño de empresa que gestiona profesionales
                                
                                ## Endpoints Públicos
                                Algunos endpoints no requieren autenticación:
                                - `/api/auth/register` - Registro de usuarios
                                - `/api/auth/login` - Inicio de sesión
                                - `/api/professionals` - Listado público de profesionales
                                - `/api/professionals/{id}` - Perfil público de profesional
                                - `/api/professionals/{id}/availability/**` - Disponibilidad pública
                                
                                ## Rate Limiting
                                Los endpoints de autenticación tienen rate limiting para prevenir abuso.
                                """)
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("VINDA Support")
                                .email("support@vinda.com"))
                        .license(new License()
                                .name("Proprietary")
                                .url("https://vinda.com/license")))
                .servers(List.of(
                        new Server()
                                .url("http://localhost:" + serverPort)
                                .description("Servidor de desarrollo"),
                        new Server()
                                .url("https://api.vinda.com")
                                .description("Servidor de producción")
                ))
                .addSecurityItem(new SecurityRequirement()
                        .addList(securitySchemeName))
                .components(new Components()
                        .addSecuritySchemes(securitySchemeName,
                                new SecurityScheme()
                                        .name(securitySchemeName)
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("JWT token obtenido del endpoint /api/auth/login")));
    }
}

