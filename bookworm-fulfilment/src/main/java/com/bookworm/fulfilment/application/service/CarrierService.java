package com.bookworm.fulfilment.application.service;

import com.bookworm.api.model.ActiveStatus;
import com.bookworm.api.model.CarrierRequest;
import com.bookworm.api.model.CarrierResponse;
import com.bookworm.api.model.PageOfCarrierResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.fulfilment.domain.model.Carrier;
import com.bookworm.fulfilment.domain.model.ReturnShipment;
import com.bookworm.fulfilment.domain.model.ReturnShipmentStatus;
import com.bookworm.fulfilment.domain.model.Shipment;
import com.bookworm.fulfilment.domain.model.ShipmentStatus;
import com.bookworm.fulfilment.domain.repository.CarrierRepository;
import com.bookworm.fulfilment.domain.repository.ReturnShipmentRepository;
import com.bookworm.fulfilment.domain.repository.ShipmentRepository;
import com.bookworm.fulfilment.web.mapper.CarrierMapper;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Carriers (SH18 to SH21). Codes are unique; a carrier that still has open shipments cannot be deleted. */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CarrierService {

    private static final List<ShipmentStatus> OPEN_SHIPMENT = List.of(ShipmentStatus.HANDED_OVER,
            ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERY_FAILED);
    private static final List<ReturnShipmentStatus> OPEN_RETURN = List.of(ReturnShipmentStatus.PICKUP_SCHEDULED,
            ReturnShipmentStatus.IN_TRANSIT);

    private final CarrierRepository carriers;
    private final ShipmentRepository shipments;
    private final ReturnShipmentRepository returnShipments;
    private final CarrierMapper mapper;

    @Transactional(readOnly = true)
    public PageOfCarrierResponse list(ActiveStatus status, Pageable pageable) {
        Specification<Carrier> spec = Specs.all();
        if (status != null) {
            spec = spec.and(Specs.eq("status", com.bookworm.common.model.ActiveStatus.valueOf(status.name())));
        }
        Page<Carrier> page = carriers.findAll(spec, pageable);
        return mapper.toPageOfCarrierResponse(page);
    }

    public CarrierResponse create(CarrierRequest request, CallerPrincipal caller) {
        Carrier c = mapper.toEntity(request);
        if (carriers.existsByCode(c.getCode())) {
            throw new DomainException(ErrorCode.CARRIER_CODE_ALREADY_EXISTS);
        }
        carriers.saveAndFlush(c);
        log.info("Carrier {} created by {}", c.getId(), caller.logId());
        return mapper.toCarrierResponse(c);
    }

    public CarrierResponse update(UUID id, CarrierRequest request, Long expectedVersion, CallerPrincipal caller) {
        Carrier c = require(id);
        Versions.check(c, expectedVersion);
        // Checked before the update: a query after it would flush the new code and hit the unique constraint first.
        if (carriers.findByCode(request.code()).filter(o -> !o.getId().equals(id)).isPresent()) {
            throw new DomainException(ErrorCode.CARRIER_CODE_ALREADY_EXISTS);
        }
        mapper.update(request, c);
        carriers.saveAndFlush(c);
        log.info("Carrier {} updated by {}", id, caller.logId());
        return mapper.toCarrierResponse(c);
    }

    public void delete(UUID id, Long expectedVersion, CallerPrincipal caller) {
        Carrier c = require(id);
        Versions.check(c, expectedVersion);
        boolean open = shipments.exists(Specs.<Shipment>eq("carrier.id", id).and(Specs.in("status", OPEN_SHIPMENT)))
                || returnShipments.exists(Specs.<ReturnShipment>eq("carrier.id", id).and(Specs.in("status", OPEN_RETURN)));
        if (open) {
            log.warn("Delete of carrier {} refused: open shipments", id);
            throw new DomainException(ErrorCode.CARRIER_IN_USE);
        }
        carriers.delete(c);
        log.info("Carrier {} deleted by {}", id, caller.logId());
    }

    private Carrier require(UUID id) {
        return carriers.findById(id).orElseThrow(() -> DomainException.notFound("Carrier"));
    }
}
