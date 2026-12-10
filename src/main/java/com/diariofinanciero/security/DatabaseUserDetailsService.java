package com.diariofinanciero.security;

import com.diariofinanciero.domain.AppUser;
import com.diariofinanciero.service.UsuarioAuthService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {

    private final UsuarioAuthService usuarioAuthService;

    public DatabaseUserDetailsService(UsuarioAuthService usuarioAuthService) {
        this.usuarioAuthService = usuarioAuthService;
    }

    @Override
    public UserDetails loadUserByUsername(String email)
            throws UsernameNotFoundException {

        AppUser appUser = usuarioAuthService.buscarPorEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "Usuario o contraseña incorrectos."));

        return User.withUsername(appUser.getEmail())
                .password(appUser.getPasswordHash())
                .roles(appUser.getRole())
                .build();
    }
}
