package com.diariofinanciero.config;

import com.diariofinanciero.domain.AppUser;
import com.diariofinanciero.domain.RolUsuario;
import com.diariofinanciero.repository.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Configuration
@Profile("qa")
public class QaSeedConfig {

    private static final Logger log = LoggerFactory.getLogger(QaSeedConfig.class);
    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MAX_PASSWORD_LENGTH = 72;

    private record QaCuentaSpec(String email, RolUsuario rol, String propiedad) {
    }

    private static final List<QaCuentaSpec> CUENTAS_QA = List.of(
            new QaCuentaSpec("admin@diario.qa", RolUsuario.ADMIN, "QA_ADMIN_PASSWORD"),
            new QaCuentaSpec("usuario@diario.qa", RolUsuario.USER, "QA_USER_PASSWORD"),
            new QaCuentaSpec("auditor@diario.qa", RolUsuario.AUDITOR, "QA_AUDITOR_PASSWORD")
    );

    @Bean
    @Transactional
    public ApplicationRunner inicializarUsuariosQa(
            AppUserRepository repository,
            PasswordEncoder passwordEncoder,
            Environment environment
    ) {
        return args -> {
            int creadasOActualizadas = 0;
            for (QaCuentaSpec spec : CUENTAS_QA) {
                String password = environment.getProperty(spec.propiedad());
                if (password == null || password.isBlank()) {
                    continue;
                }
                if (password.length() < MIN_PASSWORD_LENGTH || password.length() > MAX_PASSWORD_LENGTH) {
                    throw new IllegalStateException(
                            "La variable " + spec.propiedad() + " debe tener entre 12 y 72 caracteres.");
                }
                String hash = passwordEncoder.encode(password);
                AppUser usuario = repository.findByEmail(spec.email())
                        .map(existente -> {
                            existente.actualizarCredenciales(hash, spec.rol());
                            return existente;
                        })
                        .orElseGet(() -> new AppUser(spec.email(), hash, spec.rol()));
                repository.save(usuario);
                creadasOActualizadas++;
                log.info("Perfil QA listo: {} con rol {}", spec.email(), spec.rol());
            }

            if (creadasOActualizadas == 0) {
                log.warn("Perfil 'qa' activo sin variables QA_ADMIN_PASSWORD / QA_USER_PASSWORD / QA_AUDITOR_PASSWORD; no se sembraron usuarios de prueba.");
            }
        };
    }
}
