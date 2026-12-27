package com.bookworm.fulfilment.application.service;

import com.bookworm.api.model.PageOfShippingZoneResponse;
import com.bookworm.api.model.ShippingZoneRequest;
import com.bookworm.api.model.ShippingZoneResponse;
import com.bookworm.api.model.ZonePostalAreasRequest;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.ReferenceDataPort;
import com.bookworm.contracts.port.ReferenceDataPort.PostalAreaView;
import com.bookworm.fulfilment.domain.model.ShippingZone;
import com.bookworm.fulfilment.domain.model.ZonePostalArea;
import com.bookworm.fulfilment.domain.repository.RateRuleRepository;
import com.bookworm.fulfilment.domain.repository.ShippingZoneRepository;
import com.bookworm.fulfilment.domain.repository.ZonePostalAreaRepository;
import com.bookworm.fulfilment.web.mapper.ShippingZoneMapper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shipping zones (SH22 to SH26). A pincode belongs to at most one zone, so zones never overlap. A zone that an
 * active rate rule uses cannot be deleted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ShippingZoneService {

    private final ShippingZoneRepository zones;
    private final ZonePostalAreaRepository zoneAreas;
    private final RateRuleRepository rateRules;
    private final ReferenceDataPort referenceData;
    private final ShippingZoneMapper mapper;

    /** The list carries the pincode count only; SH24 and SH26 also list the pincodes. */
    @Transactional(readOnly = true)
    public PageOfShippingZoneResponse list(Pageable pageable) {
        Page<ShippingZone> page = zones.findAll(pageable);
        return new PageOfShippingZoneResponse(page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages(), page.getContent().stream().map(z -> response(z, false)).toList());
    }

    public ShippingZoneResponse create(ShippingZoneRequest request, CallerPrincipal caller) {
        ShippingZone z = mapper.toEntity(request);
        if (zones.existsByCode(z.getCode())) {
            throw new DomainException(ErrorCode.ZONE_CODE_ALREADY_EXISTS);
        }
        zones.saveAndFlush(z);
        log.info("Shipping zone {} created by {}", z.getId(), caller.logId());
        return response(z, true);
    }

    public ShippingZoneResponse update(UUID id, ShippingZoneRequest request, Long expectedVersion, CallerPrincipal caller) {
        ShippingZone z = require(id);
        Versions.check(z, expectedVersion);
        // Checked before the update: a query after it would flush the new code and hit the unique constraint first.
        if (zones.findByCode(request.code()).filter(o -> !o.getId().equals(id)).isPresent()) {
            throw new DomainException(ErrorCode.ZONE_CODE_ALREADY_EXISTS);
        }
        mapper.update(request, z);
        zones.saveAndFlush(z);
        log.info("Shipping zone {} updated by {}", id, caller.logId());
        return response(z, true);
    }

    public void delete(UUID id, Long expectedVersion, CallerPrincipal caller) {
        ShippingZone z = require(id);
        Versions.check(z, expectedVersion);
        if (!rateRules.findByShippingZoneId(id).isEmpty()) {
            log.warn("Delete of shipping zone {} refused: used by rate rules", id);
            throw new DomainException(ErrorCode.ZONE_IN_USE);
        }
        zones.delete(z);
        log.info("Shipping zone {} deleted by {}", id, caller.logId());
    }

    /** SH26. The zone's pincodes become exactly the requested set. */
    public ShippingZoneResponse replacePostalAreas(UUID id, ZonePostalAreasRequest request, CallerPrincipal caller) {
        ShippingZone z = zones.findWithDetailsById(id).orElseThrow(() -> DomainException.notFound("Shipping zone"));
        Map<UUID, PostalAreaView> wanted = new HashMap<>();
        List<String> unknown = new ArrayList<>();
        for (String pincode : request.pincodes()) {
            referenceData.postalAreaByPincode(pincode).ifPresentOrElse(a -> wanted.put(a.id(), a), () -> unknown.add(pincode));
        }
        if (!unknown.isEmpty()) {
            throw new DomainException(ErrorCode.ZONE_POSTAL_AREA_NOT_FOUND, "Unknown pincodes",
                    Map.of("pincodes", new TreeSet<>(unknown)));
        }
        List<String> taken = new ArrayList<>();
        for (UUID areaId : wanted.keySet()) {
            zoneAreas.findByPostalAreaId(areaId).filter(za -> !za.getShippingZone().getId().equals(id))
                    .ifPresent(za -> taken.add(wanted.get(areaId).pincode()));
        }
        if (!taken.isEmpty()) {
            throw new DomainException(ErrorCode.ZONE_POSTAL_AREA_CONFLICT, "Pincodes belong to another zone",
                    Map.of("pincodes", new TreeSet<>(taken)));
        }
        Set<UUID> current = new TreeSet<>();
        for (ZonePostalArea za : List.copyOf(z.getPostalAreas())) {
            if (wanted.containsKey(za.getPostalAreaId())) {
                current.add(za.getPostalAreaId());
            } else {
                z.removeZonePostalArea(za);
            }
        }
        zones.saveAndFlush(z);
        for (UUID areaId : wanted.keySet()) {
            if (!current.contains(areaId)) {
                ZonePostalArea za = new ZonePostalArea();
                za.setPostalAreaId(areaId);
                z.addZonePostalArea(za);
            }
        }
        zones.saveAndFlush(z);
        log.info("Shipping zone {} now covers {} pincodes (by {})", id, wanted.size(), caller.logId());
        return response(z, true);
    }

    private ShippingZone require(UUID id) {
        return zones.findWithDetailsById(id).orElseThrow(() -> DomainException.notFound("Shipping zone"));
    }

    private ShippingZoneResponse response(ShippingZone z, boolean withPincodes) {
        ShippingZoneResponse base = mapper.toShippingZoneResponse(z);
        List<String> pincodes = List.of();
        if (withPincodes) {
            pincodes = z.getPostalAreas().stream().map(za -> referenceData.postalArea(za.getPostalAreaId()))
                    .flatMap(java.util.Optional::stream).map(PostalAreaView::pincode).sorted().toList();
        }
        return new ShippingZoneResponse(base.id(), base.code(), base.name(), z.getPostalAreas().size(), pincodes,
                base.createdAt(), base.createdBy(), base.updatedAt(), base.updatedBy(), base.version());
    }
}
