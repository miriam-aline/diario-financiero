package com.diariofinanciero.security;

import com.diariofinanciero.repository.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import jakarta.servlet.RequestDispatcher;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:rbac_qa_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "springdoc.api-docs.enabled=true",
        "springdoc.swagger-ui.enabled=true"
})
@ActiveProfiles("qa")
class RbacSecurityTest {

    private static final String ADMIN_PASS = "QaAdmin_" + UUID.randomUUID();
    private static final String USER_PASS = "QaUser_" + UUID.randomUUID();
    private static final String AUDITOR_PASS = "QaAuditor_" + UUID.randomUUID();

    @DynamicPropertySource
    static void qaProperties(DynamicPropertyRegistry registry) {
        registry.add("QA_ADMIN_PASSWORD", () -> ADMIN_PASS);
        registry.add("QA_USER_PASSWORD", () -> USER_PASS);
        registry.add("QA_AUDITOR_PASSWORD", () -> AUDITOR_PASS);
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private AppUserRepository appUserRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    @DisplayName("Perfil QA siembra ADMIN, USER y AUDITOR con autenticación real")
    void perfilQaSiembraYAutenticaTresRoles() throws Exception {
        assertEquals("ADMIN", appUserRepository.findByEmail("admin@diario.qa").orElseThrow().getRole());
        assertEquals("USER", appUserRepository.findByEmail("usuario@diario.qa").orElseThrow().getRole());
        assertEquals("AUDITOR", appUserRepository.findByEmail("auditor@diario.qa").orElseThrow().getRole());

        MvcResult adminLogin = mockMvc.perform(post("/login")
                        .with(csrf())
                        .param("email", "admin@diario.qa")
                        .param("password", ADMIN_PASS))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(authenticated().withRoles("ADMIN"))
                .andReturn();

        MockHttpSession adminSession = (MockHttpSession) adminLogin.getRequest().getSession(false);
        assertNotNull(adminSession);
        mockMvc.perform(get("/respaldo").session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs").session(adminSession))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "auditor@diario.qa", roles = "AUDITOR")
    @DisplayName("AUDITOR puede consultar vistas/API de lectura pero recibe 403 en mutaciones, respaldos y OpenAPI")
    void matrizPermisosAuditor() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/movimientos")).andExpect(status().isOk());
        mockMvc.perform(get("/api/graficas")).andExpect(status().isOk());
        mockMvc.perform(get("/exportar/movimientos.csv")).andExpect(status().isOk());

        mockMvc.perform(get("/movimientos/nuevo")).andExpect(status().isForbidden());
        mockMvc.perform(post("/movimientos").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/diario").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(get("/respaldo")).andExpect(status().isForbidden());
        mockMvc.perform(post("/respaldo/crear").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isForbidden());
        mockMvc.perform(get("/swagger-ui.html")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "usuario@diario.qa", roles = "USER")
    @DisplayName("USER opera finanzas y capturas pero recibe 403 en respaldos y OpenAPI/Swagger")
    void matrizPermisosUser() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/movimientos/nuevo")).andExpect(status().isOk());
        mockMvc.perform(get("/api/graficas")).andExpect(status().isOk());

        mockMvc.perform(get("/respaldo")).andExpect(status().isForbidden());
        mockMvc.perform(post("/respaldo/crear").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isForbidden());
        mockMvc.perform(get("/swagger-ui.html")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@diario.qa", roles = "ADMIN")
    @DisplayName("ADMIN tiene acceso a operación financiera, respaldos y documentación técnica")
    void matrizPermisosAdmin() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/movimientos/nuevo")).andExpect(status().isOk());
        mockMvc.perform(get("/api/graficas")).andExpect(status().isOk());
        mockMvc.perform(get("/respaldo")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "usuario@diario.qa", roles = "USER")
    @DisplayName("La ruta /error con código 403 renderiza la vista personalizada Acceso denegado")
    void paginaError403Personalizada() throws Exception {
        mockMvc.perform(get("/error")
                        .accept(MediaType.TEXT_HTML)
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 403))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Acceso denegado")));
    }
}
