package com.diariofinanciero.repository;

import com.diariofinanciero.domain.PlanPeriodo;
import com.diariofinanciero.domain.TipoPeriodo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlanPeriodoRepository extends JpaRepository<PlanPeriodo, Long> {

    Optional<PlanPeriodo> findByAnioMesAndTipoPeriodo(String anioMes, TipoPeriodo tipoPeriodo);

    List<PlanPeriodo> findByAnioMes(String anioMes);
}
