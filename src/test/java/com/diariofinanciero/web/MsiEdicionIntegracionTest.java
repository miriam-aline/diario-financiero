package com.diariofinanciero.web;

import com.diariofinanciero.domain.CompraMSI;
import com.diariofinanciero.service.CompraMSIService;
import com.diariofinanciero.service.CuentaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:msi_edicion_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
class MsiEdicionIntegracionTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private CompraMSIService compraMSIService;

    @Autowired
    private CuentaService cuentaService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    @WithMockUser(username = "usuario@ejemplo.com")
    @DisplayName("GET /recurrentes renderiza formulario de edición MSI y POST /recurrentes/msi/{id}/editar actualiza la compra")
    void renderizaYEditaCompraMsi() throws Exception {
        Long cuentaId = cuentaService.listarTodas().getFirst().getId();
        CompraMSI creada = compraMSIService.crear(
                "Pantalla",
                new BigDecimal("10020.00"),
                12,
                6,
                cuentaId,
                null,
                LocalDate.of(2026, 8, 1)
        );

        mockMvc.perform(get("/recurrentes"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("js-msi-edit-trigger")))
                .andExpect(content().string(containsString("data-action=\"/recurrentes/msi/" + creada.getId() + "/editar\"")))
                .andExpect(content().string(containsString("data-fecha-ultimo-pago=\"2027-01-01\"")))
                .andExpect(content().string(containsString("Fecha último pago")))
                .andExpect(content().string(containsString("data-monto-mensualidad=\"835.00\"")))
                .andExpect(content().string(containsString("Pago mensual (MXN)")))
                .andExpect(content().string(containsString("id=\"edit-msi-dialog\"")))
                .andExpect(content().string(containsString("id=\"msi-search-input\"")));

        mockMvc.perform(post("/recurrentes/msi/" + creada.getId() + "/editar")
                        .with(csrf())
                        .param("descripcion", "Pantalla 55\"")
                        .param("montoMensualidad", "1000.00")
                        .param("numeroMensualidades", "12")
                        .param("mensualidadesPagadas", "7")
                        .param("cuentaId", String.valueOf(cuentaId))
                        .param("fechaUltimoPago", "2027-03-01"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/recurrentes"))
                .andExpect(flash().attribute("tabActiva", "msi"))
                .andExpect(flash().attributeExists("mensajeExito"));

        CompraMSI actualizada = compraMSIService.listarTodas().stream()
                .filter(c -> c.getId().equals(creada.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Pantalla 55\"", actualizada.getDescripcion());
        assertEquals(new BigDecimal("12000.00"), actualizada.getMontoTotal());
        assertEquals(7, actualizada.getMensualidadesPagadas());
        assertEquals(LocalDate.of(2026, 9, 1), actualizada.getFechaPrimerCargo());
        assertEquals(LocalDate.of(2027, 3, 1), actualizada.getFechaUltimoPago());
    }
}
