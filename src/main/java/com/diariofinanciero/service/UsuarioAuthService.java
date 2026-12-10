package com.diariofinanciero.service;

import com.diariofinanciero.domain.AppUser;
import com.diariofinanciero.repository.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class UsuarioAuthService {

    private final AppUserRepository repository;

    public UsuarioAuthService(AppUserRepository repository) {
        this.repository = repository;
    }

    /**
     * Busca un usuario por su correo normalizado para procesos de autenticación.
     */
    public Optional<AppUser> buscarPorEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }
        return repository.findByEmail(email.trim().toLowerCase(Locale.ROOT));
    }
}
