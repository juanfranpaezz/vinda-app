package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Room;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para Room.
 * Permite consultar salones del sistema.
 * 
 * Aplica Repository Pattern para encapsular acceso a datos.
 */
@Repository
public interface RoomRepository extends JpaRepository<Room, Long> {

    /**
     * Obtiene todos los salones de una sucursal.
     * 
     * @param branch Sucursal
     * @return Lista de salones
     */
    List<Room> findByBranch(Branch branch);

    /**
     * Obtiene todos los salones activos de una sucursal.
     * 
     * @param branch Sucursal
     * @return Lista de salones activos
     */
    List<Room> findByBranchAndIsActiveTrue(Branch branch);

    /**
     * Obtiene todos los salones activos.
     * 
     * @return Lista de salones activos
     */
    List<Room> findByIsActiveTrue();

    /**
     * Obtiene salones de una sucursal filtrados por estado.
     * 
     * @param branch Sucursal
     * @param isActive Estado activo
     * @return Lista de salones
     */
    List<Room> findByBranchAndIsActive(Branch branch, Boolean isActive);

    /**
     * Obtiene una sala con PESSIMISTIC_WRITE lock.
     * Serializa la generación de appointments por sala para evitar slots duplicados.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Room r WHERE r.id = :id")
    Optional<Room> findByIdWithLock(@Param("id") Long id);

    /**
     * Obtiene una sala por sucursal y nombre.
     *
     * @param branch Sucursal
     * @param name Nombre de la sala
     * @return Optional con la sala si existe
     */
    Optional<Room> findByBranchAndName(Branch branch, String name);

    /**
     * Pricing V4 (D6.1 2026-04-28): devuelve los conteos de salas activas POR sucursal activa
     * de la empresa, ordenados desc. El primer elemento (índice 0) es el máximo. Lista vacía
     * si la empresa no tiene salas/sucursales activas.
     *
     * <p>Evita N+1 al validar {@code MAX_SALAS_POR_SUCURSAL} en {@code EntitlementService}:
     * 1 query devuelve todos los conteos, el caller toma el primero.
     *
     * <p>Por qué "max" lógico: el plan se ajusta a la sucursal más cargada (UX wizard 5.9).
     * Si una sucursal tiene 5 salas y otra 2, el plan necesita soportar al menos 5.
     *
     * @param companyId id de la empresa
     * @return lista de conteos de salas por sucursal, ordenada de mayor a menor; vacía si no hay salas
     */
    @Query("SELECT COUNT(r.id) " +
           "FROM Room r " +
           "WHERE r.branch.company.id = :companyId " +
           "  AND r.isActive = true " +
           "  AND r.branch.isActive = true " +
           "GROUP BY r.branch.id " +
           "ORDER BY COUNT(r.id) DESC")
    List<Long> activeRoomsCountPerBranchDesc(@Param("companyId") Long companyId);
}

