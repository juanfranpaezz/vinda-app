package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.CreditTransactionType;
import com.vinda.vinda.repository.ClientCreditPackageRepository;
import com.vinda.vinda.repository.CreditPackageRepository;
import com.vinda.vinda.repository.CreditPackageServiceRepository;
import com.vinda.vinda.repository.CreditTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Lógica core de membresía con créditos.
 *
 * Responsabilidades:
 * - Compra de paquetes
 * - Consumo de créditos al reservar
 * - Devolución de créditos al cancelar (en plazo, o por cancelación de owner/profesional)
 * - Expiración automática de créditos vencidos
 * - Consulta de créditos disponibles
 * - Cálculo de pago diferencial (créditos insuficientes → paga la diferencia)
 */
@Slf4j
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class CreditServiceImpl implements com.vinda.vinda.service.CreditService {

    private final ClientCreditPackageRepository clientCreditPackageRepository;
    private final CreditPackageRepository creditPackageRepository;
    private final CreditPackageServiceRepository creditPackageServiceRepository;
    private final CreditTransactionRepository creditTransactionRepository;
    private final CreditExpiryHelper creditExpiryHelper;

    private static final int LOW_CREDIT_THRESHOLD = 2;
    private static final int EXPIRATION_WARNING_DAYS = 5;

    // ==================== COMPRA ====================

    /**
     * Un cliente compra un paquete de créditos.
     * Valida que no tenga otro del mismo tipo activo.
     */
    @Transactional
    public ClientCreditPackage purchasePackage(UserAccount client, Company company, Long creditPackageId,
                                                boolean autoRenew) {
        CreditPackage template = creditPackageRepository.findById(creditPackageId)
                .orElseThrow(() -> new EntityNotFoundException("CreditPackage", creditPackageId));

        if (!Boolean.TRUE.equals(template.getIsActive())) {
            throw new BadRequestException("Este paquete no está disponible");
        }

        Optional<ClientCreditPackage> existing = clientCreditPackageRepository
                .findByClientIdAndCompanyIdAndCreditPackageIdAndIsActive(
                        client.getId(), company.getId(), creditPackageId, true);
        if (existing.isPresent()) {
            throw new BadRequestException("Ya tenés un paquete de este tipo activo. "
                    + "Esperá a que venza o se agoten los créditos para comprar otro.");
        }

        LocalDate now = LocalDate.now();
        ClientCreditPackage purchase = ClientCreditPackage.builder()
                .client(client)
                .company(company)
                .creditPackage(template)
                .totalCredits(template.getTotalCredits())
                .usedCredits(0)
                .purchaseDate(now)
                .expirationDate(now.plusDays(template.getValidityDays()))
                .isPaid(false)
                .isActive(true)
                .autoRenew(autoRenew)
                .build();

        purchase = clientCreditPackageRepository.save(purchase);

        recordTransaction(purchase, CreditTransactionType.PURCHASE,
                template.getTotalCredits(), purchase.getRemainingCredits(),
                null, "Compra de paquete: " + template.getName());

        log.info("Paquete comprado: cliente={}, paquete={}, créditos={}, vence={}",
                client.getId(), template.getName(), template.getTotalCredits(), purchase.getExpirationDate());
        return purchase;
    }

    /**
     * Owner/admin marca un paquete como pagado.
     * (MVP manual — sin pasarela de pago)
     */
    @Transactional
    public ClientCreditPackage markAsPaid(Long clientCreditPackageId) {
        ClientCreditPackage ccp = clientCreditPackageRepository.findById(clientCreditPackageId)
                .orElseThrow(() -> new EntityNotFoundException("ClientCreditPackage", clientCreditPackageId));

        if (Boolean.TRUE.equals(ccp.getIsPaid())) {
            throw new BadRequestException("Este paquete ya está marcado como pagado");
        }

        ccp.setIsPaid(true);
        ccp = clientCreditPackageRepository.save(ccp);
        log.info("Paquete marcado como pagado: ID={}", clientCreditPackageId);
        return ccp;
    }

    // ==================== CONSUMO ====================

    /**
     * Consume créditos para una reserva.
     * Busca el paquete más cercano a vencer (FIFO por expiración).
     *
     * @return CreditTransaction creada, o null si no se pudo consumir
     */
    @Transactional
    public CreditTransaction consumeCredits(UserAccount client, Company company,
                                             Long serviceId, Appointment appointment) {
        List<ClientCreditPackage> usable = clientCreditPackageRepository.findUsablePackages(
                client.getId(), company.getId(), LocalDate.now());

        if (usable.isEmpty()) {
            throw new BadRequestException("No tenés créditos disponibles para este servicio");
        }

        PackageWithCost match = findBestPackageWithCost(usable, serviceId);
        if (match == null) {
            throw new BadRequestException("Ninguno de tus paquetes activos cubre este servicio");
        }

        if (!match.pkg.hasEnoughCredits(match.creditCost)) {
            throw new BadRequestException(
                    "No tenés suficientes créditos. Necesitás " + match.creditCost
                            + " pero tenés " + match.pkg.getRemainingCredits());
        }

        match.pkg.useCredits(match.creditCost);
        clientCreditPackageRepository.save(match.pkg);

        CreditTransaction tx = recordTransaction(match.pkg, CreditTransactionType.USAGE,
                match.creditCost, match.pkg.getRemainingCredits(),
                appointment, "Reserva de turno #" + appointment.getId());

        log.info("Créditos consumidos: cliente={}, servicio={}, costo={}, restantes={}",
                client.getId(), serviceId, match.creditCost, match.pkg.getRemainingCredits());
        return tx;
    }

    /**
     * Calcula el costo en créditos de un servicio para un cliente.
     * Busca en los paquetes usables del cliente cuál cubre ese servicio.
     */
    @Transactional(readOnly = true)
    public int getCreditCostForService(UserAccount client, Long companyId, Long serviceId) {
        List<ClientCreditPackage> usable = clientCreditPackageRepository.findUsablePackages(
                client.getId(), companyId, LocalDate.now());

        for (ClientCreditPackage ccp : usable) {
            Optional<CreditPackageService> cps = creditPackageServiceRepository
                    .findByCreditPackageIdAndServiceId(ccp.getCreditPackage().getId(), serviceId);
            if (cps.isPresent()) {
                return cps.get().getCreditCost();
            }
        }

        throw new BadRequestException("Ninguno de tus paquetes activos cubre este servicio");
    }

    /**
     * Verifica si un cliente puede pagar un servicio con créditos.
     *
     * NOTE: NOT readOnly — findUsablePackages uses PESSIMISTIC_WRITE lock which is
     * incompatible with read-only transactions in Hibernate and throws PessimisticLockException.
     * Returns false instead of throwing when no packages exist (defensive — empty company setup).
     */
    @Transactional
    public boolean canPayWithCredits(Long clientId, Long companyId, Long serviceId) {
        List<ClientCreditPackage> usable = clientCreditPackageRepository.findUsablePackages(
                clientId, companyId, LocalDate.now());

        for (ClientCreditPackage ccp : usable) {
            Optional<CreditPackageService> cps = creditPackageServiceRepository
                    .findByCreditPackageIdAndServiceId(ccp.getCreditPackage().getId(), serviceId);
            if (cps.isPresent() && ccp.hasEnoughCredits(cps.get().getCreditCost())) {
                return true;
            }
        }
        return false;
    }

    // ==================== DEVOLUCIÓN ====================

    /**
     * Devuelve créditos al cliente.
     * Se usa cuando:
     * - El cliente cancela dentro del plazo permitido
     * - El owner/profesional cancela un turno que el cliente pagó con créditos
     */
    @Transactional
    public CreditTransaction refundCredits(Appointment appointment) {
        if (appointment.getCreditTransactionId() == null) {
            return null;
        }

        CreditTransaction originalTx = creditTransactionRepository.findById(appointment.getCreditTransactionId())
                .orElse(null);
        if (originalTx == null) {
            log.warn("Transacción de crédito no encontrada para turno {}", appointment.getId());
            return null;
        }

        ClientCreditPackage ccp = originalTx.getClientCreditPackage();
        ccp.refundCredits(originalTx.getCreditsAmount());
        clientCreditPackageRepository.save(ccp);

        CreditTransaction refundTx = recordTransaction(ccp, CreditTransactionType.REFUND,
                originalTx.getCreditsAmount(), ccp.getRemainingCredits(),
                appointment, "Devolución por cancelación de turno #" + appointment.getId());

        log.info("Créditos devueltos: {} créditos para turno {}, nuevo saldo: {}",
                originalTx.getCreditsAmount(), appointment.getId(), ccp.getRemainingCredits());
        return refundTx;
    }

    // ==================== CONSULTA ====================

    @Transactional(readOnly = true)
    public List<ClientCreditPackage> getClientPackages(Long clientId, Long companyId) {
        return clientCreditPackageRepository.findByClientIdAndCompanyIdAndIsActive(clientId, companyId, true);
    }

    @Transactional(readOnly = true)
    public List<ClientCreditPackage> getCompanyClientPackages(Long companyId) {
        return clientCreditPackageRepository.findByCompanyIdAndIsActive(companyId, true);
    }

    @Transactional(readOnly = true)
    public List<ClientCreditPackage> getAllClientPackages(Long clientId) {
        return clientCreditPackageRepository.findByClientIdAndIsActive(clientId, true);
    }

    @Transactional(readOnly = true)
    public List<CreditTransaction> getTransactionHistory(Long clientCreditPackageId, Long callerUserId) {
        ClientCreditPackage pkg = clientCreditPackageRepository.findById(clientCreditPackageId)
                .orElseThrow(() -> new EntityNotFoundException("ClientCreditPackage", clientCreditPackageId));

        // R-MT-02: ownership check — return 404 (not 403) to avoid confirming existence
        // of packages belonging to other clients (IDOR CWE-639, CVSS 5.3).
        if (pkg.getClient() == null || !pkg.getClient().getId().equals(callerUserId)) {
            throw new EntityNotFoundException("ClientCreditPackage", clientCreditPackageId);
        }

        return creditTransactionRepository.findByClientCreditPackageIdOrderByCreatedAtDesc(clientCreditPackageId);
    }

    // ==================== EXPIRACIÓN AUTOMÁTICA ====================

    /**
     * Job diario: expira paquetes vencidos y registra la transacción de expiración.
     */
    /**
     * Job diario: expira paquetes vencidos (ayer o antes) y registra la transacción.
     */
    @Scheduled(cron = "0 0 1 * * *", zone = "America/Argentina/Buenos_Aires")
    public void expirePackages() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        List<ClientCreditPackage> expired = clientCreditPackageRepository.findExpiringOn(yesterday);

        int count = 0;
        for (ClientCreditPackage ccp : expired) {
            try {
                if (creditExpiryHelper.expireSinglePackage(ccp)) {
                    count++;
                }
            } catch (Exception e) {
                log.error("Error expirando paquete ID={}: {}", ccp.getId(), e.getMessage(), e);
            }
        }
        if (count > 0) {
            log.info("Expiración diaria: {} paquetes procesados", count);
        }
    }

    /**
     * Job diario: identifica paquetes que vencen en N días para notificaciones.
     * Retorna la lista para que el NotificationService los procese.
     */
    @Transactional(readOnly = true)
    public List<ClientCreditPackage> getPackagesExpiringIn(int days) {
        return clientCreditPackageRepository.findExpiringOn(LocalDate.now().plusDays(days));
    }

    /**
     * Identifica paquetes con pocos créditos restantes.
     */
    @Transactional(readOnly = true)
    public List<ClientCreditPackage> getPackagesWithLowCredits() {
        return clientCreditPackageRepository.findWithLowCredits(LocalDate.now(), LOW_CREDIT_THRESHOLD);
    }

    // ==================== PAGO MIXTO (créditos parciales + diferencia) ====================

    /**
     * Calcula cómo se repartiría el pago entre créditos y efectivo.
     * Redondea el monto en efectivo a favor de la empresa (CEILING).
     *
     * @return PartialPaymentResult con el desglose, o null si el servicio no está cubierto por ningún paquete
     */
    @Transactional(readOnly = true)
    public PartialPaymentResult calculatePartialPayment(Long clientId, Long companyId,
                                                         Long serviceId, java.math.BigDecimal servicePrice) {
        List<ClientCreditPackage> usable = clientCreditPackageRepository.findUsablePackages(
                clientId, companyId, LocalDate.now());

        for (ClientCreditPackage ccp : usable) {
            Optional<CreditPackageService> cps = creditPackageServiceRepository
                    .findByCreditPackageIdAndServiceId(ccp.getCreditPackage().getId(), serviceId);
            if (cps.isEmpty()) continue;

            int creditCost = cps.get().getCreditCost();
            int available = ccp.getRemainingCredits();
            int toUse = Math.min(available, creditCost);
            int deficit = creditCost - toUse;

            java.math.BigDecimal cashDue = java.math.BigDecimal.ZERO;
            if (deficit > 0 && servicePrice != null && creditCost > 0) {
                cashDue = servicePrice
                        .multiply(java.math.BigDecimal.valueOf(deficit))
                        .divide(java.math.BigDecimal.valueOf(creditCost), 2, java.math.RoundingMode.CEILING);
            }

            return new PartialPaymentResult(creditCost, available, toUse, deficit, cashDue);
        }
        return null;
    }

    /**
     * Consume créditos parciales: usa los que el cliente tenga disponibles
     * (puede ser menos que el costo total del servicio).
     * El caller se encarga de cobrar la diferencia en efectivo.
     *
     * @return CreditTransaction creada, o null si no hay paquete que cubra el servicio
     */
    @Transactional
    public CreditTransaction consumeCreditsPartial(UserAccount client, Company company,
                                                    Long serviceId, Appointment appointment) {
        List<ClientCreditPackage> usable = clientCreditPackageRepository.findUsablePackages(
                client.getId(), company.getId(), LocalDate.now());

        // Batch load CreditPackageService entries — avoids N+1 (1 query instead of 1 per package)
        List<Long> packageIds = usable.stream()
                .map(ccp -> ccp.getCreditPackage().getId())
                .collect(Collectors.toList());
        Map<Long, CreditPackageService> cpsByPackageId = new HashMap<>();
        if (!packageIds.isEmpty()) {
            creditPackageServiceRepository.findByCreditPackageIdIn(packageIds).stream()
                    .filter(cps -> cps.getService().getId().equals(serviceId))
                    .forEach(cps -> cpsByPackageId.putIfAbsent(cps.getCreditPackage().getId(), cps));
        }

        for (ClientCreditPackage ccp : usable) {
            CreditPackageService cpsEntity = cpsByPackageId.get(ccp.getCreditPackage().getId());
            if (cpsEntity == null) continue;

            int creditCost = cpsEntity.getCreditCost();
            int toUse = Math.min(ccp.getRemainingCredits(), creditCost);
            if (toUse <= 0) continue;

            ccp.useCredits(toUse);
            clientCreditPackageRepository.save(ccp);

            String desc = toUse < creditCost
                    ? "Pago parcial: " + toUse + "/" + creditCost + " créditos para turno #" + appointment.getId()
                    : "Reserva de turno #" + appointment.getId();

            CreditTransaction tx = recordTransaction(ccp, CreditTransactionType.USAGE,
                    toUse, ccp.getRemainingCredits(), appointment, desc);

            log.info("Créditos consumidos (parcial): cliente={}, servicio={}, usados={}/{}, restantes={}",
                    client.getId(), serviceId, toUse, creditCost, ccp.getRemainingCredits());
            return tx;
        }
        return null;
    }

    // ==================== HELPERS INTERNOS ====================

    /**
     * Busca el mejor paquete para consumir créditos de un servicio.
     * Prioriza: el que vence primero (FIFO por expiración).
     */
    private record PackageWithCost(ClientCreditPackage pkg, int creditCost) {}

    /**
     * Selecciona el paquete que vence primero, cubre el servicio, Y tiene suficientes créditos.
     * Retorna el paquete junto con su costo específico para ese servicio.
     */
    private PackageWithCost findBestPackageWithCost(List<ClientCreditPackage> packages, Long serviceId) {
        PackageWithCost best = null;

        for (ClientCreditPackage ccp : packages) {
            Optional<CreditPackageService> cps = creditPackageServiceRepository
                    .findByCreditPackageIdAndServiceId(ccp.getCreditPackage().getId(), serviceId);

            if (cps.isPresent() && ccp.hasEnoughCredits(cps.get().getCreditCost())) {
                if (best == null || ccp.getExpirationDate().isBefore(best.pkg.getExpirationDate())) {
                    best = new PackageWithCost(ccp, cps.get().getCreditCost());
                }
            }
        }
        return best;
    }

    private CreditTransaction recordTransaction(ClientCreditPackage ccp, CreditTransactionType type,
                                                 int amount, int balanceAfter,
                                                 Appointment appointment, String description) {
        CreditTransaction tx = CreditTransaction.builder()
                .clientCreditPackage(ccp)
                .type(type)
                .creditsAmount(amount)
                .balanceAfter(balanceAfter)
                .appointment(appointment)
                .description(description)
                .build();

        return creditTransactionRepository.save(tx);
    }
}
