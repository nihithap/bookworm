package com.bookworm.fulfilment.application.service;

import com.bookworm.api.model.BookMini;
import com.bookworm.api.model.DigitalEntitlementResponse;
import com.bookworm.api.model.DownloadLinkResponse;
import com.bookworm.api.model.PageOfDigitalEntitlementResponse;
import com.bookworm.api.model.RevokeEntitlementRequest;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.OrderingPorts.OrderLineView;
import com.bookworm.contracts.port.OrderingPorts.OrderQueryPort;
import com.bookworm.fulfilment.config.FulfilmentProperties;
import com.bookworm.fulfilment.domain.model.DigitalDownload;
import com.bookworm.fulfilment.domain.model.DigitalEntitlement;
import com.bookworm.fulfilment.domain.model.EntitlementStatus;
import com.bookworm.fulfilment.domain.repository.DigitalDownloadRepository;
import com.bookworm.fulfilment.domain.repository.DigitalEntitlementRepository;
import com.bookworm.fulfilment.domain.service.FulfilmentCodes;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * eBook entitlements (SH8, SH9, SH17). An entitlement is granted for each digital order line when the order is
 * confirmed and revoked when the order is cancelled or by support. Each download is logged; links are signed
 * with HMAC-SHA256 and live a few minutes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class DigitalEntitlementService {

    private static final Pattern IP_LITERAL = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");
    /** Used when no download secret is configured; links then stop working at restart. */
    private static final String RANDOM_KEY = UUID.randomUUID() + UUID.randomUUID().toString();

    private final DigitalEntitlementRepository entitlements;
    private final DigitalDownloadRepository downloads;
    private final OrderQueryPort orders;
    private final CatalogQueryPort catalog;
    private final FulfilmentProperties properties;

    // ------------------------------------------------------------------ SH8

    @Transactional(readOnly = true)
    public PageOfDigitalEntitlementResponse list(CallerPrincipal caller, EntitlementStatus status, int page, int size) {
        UUID memberId = caller.requireMember();
        Specification<DigitalEntitlement> spec = Specs.<DigitalEntitlement>eq("memberId", memberId);
        if (status != null) {
            spec = spec.and(Specs.eq("status", status));
        }
        Page<DigitalEntitlement> result = entitlements.findAll(spec, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "grantedAt")));
        return new PageOfDigitalEntitlementResponse(result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages(), responses(result.getContent()));
    }

    // ------------------------------------------------------------------ SH9

    /** Records the download and returns a signed link. Only the owner may call this. */
    public DownloadLinkResponse download(CallerPrincipal caller, UUID entitlementId, String clientIp) {
        UUID memberId = caller.requireMember();
        DigitalEntitlement e = entitlements.findById(entitlementId).filter(x -> x.getMemberId().equals(memberId))
                .orElseThrow(() -> DomainException.notFound("Entitlement"));
        Instant now = Instant.now();
        if (e.getStatus() == EntitlementStatus.EXPIRED || (e.getExpiresAt() != null && !e.getExpiresAt().isAfter(now))) {
            throw new DomainException(ErrorCode.ENTITLEMENT_EXPIRED);
        }
        if (e.getStatus() != EntitlementStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ENTITLEMENT_NOT_ACTIVE);
        }
        long used = downloadsUsed(entitlementId);
        if (e.getMaxDownloads() != null && used >= e.getMaxDownloads()) {
            throw new DomainException(ErrorCode.ENTITLEMENT_DOWNLOAD_LIMIT_REACHED);
        }
        DigitalDownload d = new DigitalDownload();
        d.setDigitalEntitlement(e);
        d.setIpAddress(parseIp(clientIp));
        downloads.save(d);
        Instant expires = now.plus(Duration.ofMinutes(properties.downloadLinkMinutes()));
        String signature = FulfilmentCodes.hmac(key(), entitlementId + "|" + expires.getEpochSecond() + "|" + d.getId());
        String url = properties.downloadBaseUrl() + "/" + entitlementId + "?token=" + d.getId() + "&exp="
                + expires.getEpochSecond() + "&sig=" + signature;
        log.info("Download {} issued for entitlement {}", d.getId(), entitlementId);
        Integer remaining = e.getMaxDownloads() == null ? null : (int) Math.max(0, e.getMaxDownloads() - used - 1);
        return new DownloadLinkResponse(url, expires, remaining);
    }

    // ------------------------------------------------------------------ SH17

    public DigitalEntitlementResponse revoke(CallerPrincipal caller, UUID entitlementId, RevokeEntitlementRequest request,
                                             Long expectedVersion) {
        DigitalEntitlement e = entitlements.findById(entitlementId).orElseThrow(() -> DomainException.notFound("Entitlement"));
        Versions.check(e, expectedVersion);
        if (e.getStatus() != EntitlementStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ENTITLEMENT_NOT_ACTIVE);
        }
        e.setStatus(EntitlementStatus.REVOKED);
        e.setRevokedAt(Instant.now());
        entitlements.saveAndFlush(e);
        log.info("Entitlement {} revoked by {}: {}", entitlementId, caller.logId(), request == null ? null : request.reason());
        return responses(List.of(e)).get(0);
    }

    // ------------------------------------------------------------------ order events

    /** One entitlement per digital line of the order; repeating the call changes nothing. */
    public void grantForOrder(UUID orderId) {
        orders.findOrder(orderId).ifPresent(order -> {
            for (OrderLineView line : order.lines()) {
                if (!line.digital() || entitlements.existsByOrderLineId(line.orderLineId())) {
                    continue;
                }
                DigitalEntitlement e = new DigitalEntitlement();
                e.setOrderLineId(line.orderLineId());
                e.setMemberId(order.memberId());
                e.setEditionId(line.editionId());
                e.setMaxDownloads(properties.maxDownloads());
                entitlements.saveAndFlush(e);
                log.info("Entitlement {} granted for order {}", e.getId(), orderId);
            }
        });
    }

    public void revokeForOrder(UUID orderId) {
        orders.findOrder(orderId).ifPresent(order -> {
            for (OrderLineView line : order.lines()) {
                entitlements.findByOrderLineId(line.orderLineId()).filter(e -> e.getStatus() == EntitlementStatus.ACTIVE)
                        .ifPresent(e -> {
                            e.setStatus(EntitlementStatus.REVOKED);
                            e.setRevokedAt(Instant.now());
                            entitlements.saveAndFlush(e);
                            log.info("Entitlement {} revoked with cancelled order {}", e.getId(), orderId);
                        });
            }
        });
    }

    // ------------------------------------------------------------------ helpers

    private long downloadsUsed(UUID entitlementId) {
        return downloads.count(Specs.<DigitalDownload>eq("digitalEntitlement.id", entitlementId));
    }

    private List<DigitalEntitlementResponse> responses(Collection<DigitalEntitlement> list) {
        List<UUID> lineIds = list.stream().map(DigitalEntitlement::getOrderLineId).toList();
        List<UUID> editionIds = list.stream().map(DigitalEntitlement::getEditionId).distinct().toList();
        Map<UUID, UUID> orderOfLine = orders.orderIdsOfLines(lineIds);
        Map<UUID, UUID> bookOfEdition = catalog.bookIdsOfEditions(editionIds);
        Map<UUID, BookMini> books = catalog.bookMinis(bookOfEdition.values());
        Instant now = Instant.now();
        Map<UUID, Integer> used = new HashMap<>();
        list.forEach(e -> used.put(e.getId(), (int) downloadsUsed(e.getId())));
        return list.stream().map(e -> {
            EntitlementStatus status = e.getStatus() == EntitlementStatus.ACTIVE && e.getExpiresAt() != null
                    && !e.getExpiresAt().isAfter(now) ? EntitlementStatus.EXPIRED : e.getStatus();
            return new DigitalEntitlementResponse(e.getId(), orderOfLine.get(e.getOrderLineId()),
                    books.get(bookOfEdition.get(e.getEditionId())), e.getEditionId(),
                    com.bookworm.api.model.EntitlementStatus.valueOf(status.name()), e.getGrantedAt(), e.getExpiresAt(),
                    used.get(e.getId()), e.getMaxDownloads(), e.getVersion() == null ? null : e.getVersion().intValue());
        }).toList();
    }

    private String key() {
        String secret = properties.downloadSecret();
        return secret == null || secret.isBlank() ? RANDOM_KEY : secret;
    }

    private static InetAddress parseIp(String text) {
        if (text == null || !IP_LITERAL.matcher(text).matches()) {
            return null;
        }
        try {
            return InetAddress.getByName(text);
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
