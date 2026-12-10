
package com.diariofinanciero.service;

import com.diariofinanciero.domain.AppUser;
import com.diariofinanciero.repository.AppUserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class RegistrationService {

    private final AppUserRepository repository;
    private final PasswordEncoder passwordEncoder;

    public RegistrationService(
            AppUserRepository repository,
            PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public void register(String email, String password, String confirmation) {
        if (email == null || password == null || confirmation == null) {
            throw new IllegalArgumentException("Completa todos los campos.");
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        if (normalizedEmail.isBlank()
                || normalizedEmail.length() > 254
                || !normalizedEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Introduce un correo válido.");
        }

        if (password.length() < 12 || password.length() > 72) {
            throw new IllegalArgumentException(
                    "La contraseña debe tener entre 12 y 72 caracteres.");
        }

        if (!password.equals(confirmation)) {
            throw new IllegalArgumentException("Las contraseñas no coinciden.");
        }

        if (repository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException(
                    "Ya existe una cuenta con ese correo.");
        }

        String hash = passwordEncoder.encode(password);
        repository.save(new AppUser(normalizedEmail, hash));
    }
}
