
package com.diariofinanciero.domain;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "app_users")
@SuppressFBWarnings(
        value = "CT_CONSTRUCTOR_THROW",
        justification = "Domain constructors validate required values and are not subclassable finalizer-sensitive types"
)
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 20)
    private String role = "USER";

    protected AppUser() {
    }

    public AppUser(String email, String passwordHash) {
        this(email, passwordHash, RolUsuario.USER);
    }

    public AppUser(String email, String passwordHash, RolUsuario rol) {
        if (rol == null) {
            throw new IllegalArgumentException("El rol de usuario es obligatorio");
        }
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = rol.name();
    }

    public void actualizarCredenciales(String passwordHash, RolUsuario rol) {
        if (rol == null) {
            throw new IllegalArgumentException("El rol de usuario es obligatorio");
        }
        this.passwordHash = passwordHash;
        this.role = rol.name();
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getRole() {
        return role;
    }
}
