package com.diariofinanciero.repository;

import com.diariofinanciero.domain.PagoProgramado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PagoProgramadoRepository extends JpaRepository<PagoProgramado, Long> {

    @Query("""
            SELECT p
            FROM PagoProgramado p
            JOIN FETCH p.cuenta
            LEFT JOIN FETCH p.categoria
            WHERE p.fechaVencimiento BETWEEN :desde AND :hasta
            ORDER BY p.pagado ASC, p.fechaVencimiento ASC, p.id ASC
            """)
    List<PagoProgramado> findEnPeriodoConRelaciones(
            @Param("desde") LocalDate desde,
            @Param("hasta") LocalDate hasta
    );

    @Query("""
            SELECT p
            FROM PagoProgramado p
            JOIN FETCH p.cuenta
            LEFT JOIN FETCH p.categoria
            WHERE p.pagado = false
              AND p.fechaVencimiento < :fecha
            ORDER BY p.fechaVencimiento ASC, p.id ASC
            """)
    List<PagoProgramado> findPendientesAntesDe(@Param("fecha") LocalDate fecha);

    @Query("""
            SELECT p
            FROM PagoProgramado p
            JOIN FETCH p.cuenta
            LEFT JOIN FETCH p.categoria
            WHERE p.id = :id
            """)
    Optional<PagoProgramado> findByIdConRelaciones(@Param("id") Long id);
}
