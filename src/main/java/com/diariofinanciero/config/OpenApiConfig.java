package com.diariofinanciero.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI diarioFinancieroOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Diario Financiero API")
                        .version("1.0.0")
                        .description("Contrato OpenAPI para endpoints REST bajo /api/** de Diario Financiero."))
                .servers(List.of(new Server().url("/").description("Servidor de la aplicación")));
    }
}
