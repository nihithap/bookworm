package com.bookworm.ordering.application.service;

import com.bookworm.api.model.ApproveReturnRequest;
import com.bookworm.api.model.CreateReturnRequest;
import com.bookworm.api.model.PageOfReturnResponse;
import com.bookworm.api.model.RejectReturnRequest;
import com.bookworm.api.model.ReturnLineRequest;
import com.bookworm.api.model.ReturnReasonResponse;
import com.bookworm.api.model.ReturnResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.SortParser;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.common.persistence.Versions;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.contracts.port.StorePolicyPort.PolicyView;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.FulfilmentType;
import com.bookworm.ordering.domain.model.OrderLine;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.model.ReturnLine;
import com.bookworm.ordering.domain.model.ReturnReason;
import com.bookworm.ordering.domain.model.ReturnRequest;
import com.bookworm.ordering.domain.model.ReturnStatus;
import com.bookworm.ordering.domain.repository.CustomerOrderRepository;
import com.bookworm.ordering.domain.repository.ReturnLineRepository;
import com.bookworm.ordering.domain.repository.ReturnReasonRepository;
import com.bookworm.ordering.domain.repository.ReturnRequestRepository;
import com.bookworm.ordering.domain.service.NumberGenerator;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Returns (RT1 to RT7). A member can return physical lines of a DELIVERED order inside the store's return
 * window, up to the quantity not already covered by another return that was not rejected. Support approves or
 * rejects; pickup, receipt and refund arrive later as events (see {@code OrderEventListener}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ReturnService {

    private static final Set<ReturnStatus> OPEN = EnumSet.of(ReturnStatus.REQUESTED, ReturnStatus.APPROVED,
            ReturnStatus.PICKUP_SCHEDULED, ReturnStatus.IN_TRANSIT, ReturnStatus.RECEIVED);
    private static final Map<String, String> SORTS = Map.of("createdAt", "createdAt");

    private final CustomerOrderRepository orders;
    private final ReturnRequestRepository returns;
    private final ReturnLineRepository returnLines;
    private final ReturnReasonRepository reasons;
    private final StorePolicyPort storePolicy;
    private final OrderLifecycle lifecycle;
    private final OrderAssembler assembler;

    // ------------------------------------------------------------------ RT1

    public ReturnResponse create(CallerPrincipal caller, UUID orderId, CreateReturnRequest request) {
        UUID memberId = caller.requireMember();
        CustomerOrder order = orders.lockById(orderId).filter(o -> o.getMemberId().equals(memberId))
                .orElseThrow(() -> DomainException.notFound("Order"));
        PolicyView policy = storePolicy.forStore(order.getStoreId());
        if (!policy.returnAllowed()) {
            throw new DomainException(ErrorCode.RETURN_NOT_ALLOWED);
        }
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new DomainException(ErrorCode.RETURN_ORDER_NOT_DELIVERED);
        }
        Instant deliveredAt = assembler.deliveredAt(order);
        if (policy.returnWindowDays() != null && deliveredAt != null
                && Instant.now().isAfter(deliveredAt.plus(Duration.ofDays(policy.returnWindowDays())))) {
            throw new DomainException(ErrorCode.RETURN_WINDOW_EXPIRED);
        }
        ReturnReason reason = reasons.findByCode(request.reasonCode())
                .orElseThrow(() -> new DomainException(ErrorCode.RETURN_REASON_INVALID));

        Map<UUID, OrderLine> byId = order.getLines().stream().collect(Collectors.toMap(OrderLine::getId, l -> l));
        Map<UUID, Integer> wanted = new HashMap<>();
        for (ReturnLineRequest l : request.lines()) {
            if (wanted.merge(l.orderLineId(), l.quantity(), Integer::sum) != l.quantity()) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "A line appears twice");
            }
        }
        ReturnRequest r = new ReturnRequest();
        for (Map.Entry<UUID, Integer> e : wanted.entrySet()) {
            OrderLine line = byId.get(e.getKey());
            if (line == null) {
                throw DomainException.of(ErrorCode.ORDER_LINE_NOT_FOUND, "orderLineId", e.getKey());
            }
            if (line.getFulfilmentType() == FulfilmentType.DIGITAL) {
                throw DomainException.of(ErrorCode.RETURN_LINE_NOT_RETURNABLE, "orderLineId", line.getId());
            }
            if (e.getValue() > line.getQuantity() - alreadyReturned(line.getId())) {
                throw DomainException.of(ErrorCode.RETURN_QUANTITY_EXCEEDED, "orderLineId", line.getId());
            }
            ReturnLine rl = new ReturnLine();
            rl.setOrderLine(line);
            rl.setQuantity(e.getValue());
            r.addReturnLine(rl);
        }
        r.setCustomerOrder(order);
        r.setReason(reason);
        r.setComment(request.comment() == null || request.comment().isBlank() ? null : request.comment().strip());
        r.setStatus(ReturnStatus.REQUESTED);
        String number;
        do {
            number = NumberGenerator.next("RT");
        } while (returns.existsByRequestNumber(number));
        r.setRequestNumber(number);
        returns.saveAndFlush(r);
        lifecycle.recordCreated(r);
        lifecycle.move(order, OrderStatus.RETURN_REQUESTED, "Return " + number + " requested");
        log.info("Return {} created for order {} by member {}", r.getId(), orderId, memberId);
        return assembler.returnResponse(r);
    }

    private int alreadyReturned(UUID orderLineId) {
        return returnLines.findByOrderLineId(orderLineId).stream()
                .filter(l -> l.getReturnRequest().getStatus() != ReturnStatus.REJECTED)
                .mapToInt(ReturnLine::getQuantity).sum();
    }

    // ------------------------------------------------------------------ RT2 - RT4, RT7

    @Transactional(readOnly = true)
    public List<ReturnResponse> listForOrder(CallerPrincipal caller, UUID orderId) {
        CustomerOrder order = orders.findById(orderId).orElseThrow(() -> DomainException.notFound("Order"));
        if (!OrderService.isSupport(caller) && !(caller.isMember() && order.getMemberId().equals(caller.memberId()))) {
            throw DomainException.notFound("Order");
        }
        return assembler.returnResponses(returns.findByCustomerOrderId(orderId));
    }

    @Transactional(readOnly = true)
    public PageOfReturnResponse list(CallerPrincipal caller, String status, UUID orderId, String sort, int page, int size) {
        var spec = Specs.<ReturnRequest>eq("status", status == null ? null : ReturnStatus.valueOf(status))
                .and(Specs.eq("customerOrder.id", orderId));
        if (!OrderService.isSupport(caller)) {
            spec = spec.and(Specs.eq("customerOrder.memberId", caller.requireMember()));
        }
        Sort s = SortParser.parse(sort, SORTS, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
        Page<ReturnRequest> p = returns.findAll(spec, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), s));
        return new PageOfReturnResponse(p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages(),
                assembler.returnResponses(p.getContent()));
    }

    @Transactional(readOnly = true)
    public ReturnResponse get(CallerPrincipal caller, UUID returnId) {
        return assembler.returnResponse(visible(caller, returnId));
    }

    @Transactional(readOnly = true)
    public List<ReturnReasonResponse> reasons() {
        return reasons.findAll(Sort.by("code")).stream()
                .map(r -> new ReturnReasonResponse(r.getCode(), r.getDescription())).toList();
    }

    // ------------------------------------------------------------------ RT5, RT6

    public ReturnResponse approve(CallerPrincipal caller, UUID returnId, ApproveReturnRequest request, Long expectedVersion) {
        ReturnRequest r = requested(returnId);
        Versions.check(r, expectedVersion);
        lifecycle.move(r, ReturnStatus.APPROVED, request == null ? null : request.note());
        log.info("Return {} approved by {}", returnId, caller.logId());
        return assembler.returnResponse(r);
    }

    public ReturnResponse reject(CallerPrincipal caller, UUID returnId, RejectReturnRequest request, Long expectedVersion) {
        ReturnRequest r = requested(returnId);
        Versions.check(r, expectedVersion);
        lifecycle.move(r, ReturnStatus.REJECTED, request == null ? null : request.reason());
        reopenOrderIfIdle(r.getCustomerOrder());
        log.info("Return {} rejected by {}", returnId, caller.logId());
        return assembler.returnResponse(r);
    }

    /** After a rejection the order goes back to DELIVERED when no other return of it is still open. */
    void reopenOrderIfIdle(CustomerOrder order) {
        boolean anyOpen = returns.findByCustomerOrderId(order.getId()).stream().anyMatch(x -> OPEN.contains(x.getStatus()));
        if (!anyOpen) {
            lifecycle.move(order, OrderStatus.DELIVERED, "No open return");
        }
    }

    private ReturnRequest requested(UUID returnId) {
        ReturnRequest r = returns.findById(returnId).orElseThrow(() -> DomainException.notFound("Return"));
        if (r.getStatus() != ReturnStatus.REQUESTED) {
            throw new DomainException(ErrorCode.RETURN_INVALID_STATE);
        }
        return r;
    }

    private ReturnRequest visible(CallerPrincipal caller, UUID returnId) {
        ReturnRequest r = returns.findById(returnId).orElseThrow(() -> DomainException.notFound("Return"));
        CustomerOrder o = r.getCustomerOrder();
        if (OrderService.isSupport(caller) || (caller.isMember() && o.getMemberId().equals(caller.memberId()))) {
            return r;
        }
        throw DomainException.notFound("Return");
    }
}
