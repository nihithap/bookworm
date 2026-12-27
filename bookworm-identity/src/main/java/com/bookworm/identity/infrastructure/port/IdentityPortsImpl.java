package com.bookworm.identity.infrastructure.port;

import com.bookworm.common.error.DomainException;
import com.bookworm.contracts.port.IdentityPorts.AddressView;
import com.bookworm.contracts.port.IdentityPorts.GuestSessionPort;
import com.bookworm.contracts.port.IdentityPorts.MemberAddressPort;
import com.bookworm.contracts.port.IdentityPorts.MemberProfilePort;
import com.bookworm.contracts.port.ReferenceDataPort;
import com.bookworm.identity.domain.model.GuestSession;
import com.bookworm.identity.domain.model.GuestSessionStatus;
import com.bookworm.identity.domain.model.Member;
import com.bookworm.identity.domain.repository.AddressRepository;
import com.bookworm.identity.domain.repository.GuestSessionRepository;
import com.bookworm.identity.domain.repository.MemberRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Implements the identity module's ports for the other modules. Each call joins the caller's transaction. */
@Component
@RequiredArgsConstructor
public class IdentityPortsImpl implements GuestSessionPort, MemberAddressPort, MemberProfilePort {

    private final GuestSessionRepository guestSessions;
    private final AddressRepository addresses;
    private final MemberRepository members;
    private final ReferenceDataPort referenceData;

    @Override
    @Transactional(readOnly = true)
    public boolean isActive(UUID guestSessionId) {
        return guestSessions.findById(guestSessionId)
                .filter(g -> g.getStatus() == GuestSessionStatus.ACTIVE && g.getExpiresAt().isAfter(Instant.now()))
                .isPresent();
    }

    @Override
    @Transactional
    public void markConverted(UUID guestSessionId, UUID memberId) {
        GuestSession g = guestSessions.findById(guestSessionId).orElseThrow(() -> DomainException.notFound("Guest session"));
        g.setStatus(GuestSessionStatus.CONVERTED);
        g.setConvertedMember(members.getReferenceById(memberId));
        g.setConvertedAt(Instant.now());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AddressView> find(UUID memberId, UUID addressId) {
        return addresses.findById(addressId)
                .filter(a -> a.getMember().getId().equals(memberId))
                .map(a -> {
                    var area = referenceData.postalArea(a.getPostalAreaId()).orElse(null);
                    return new AddressView(a.getId(), memberId, a.getLabel(), a.getRecipientName(), a.getPhone(),
                            a.getLine1(), a.getLine2(), a.getPostalAreaId(),
                            area == null ? null : area.pincode(), area == null ? null : area.city(),
                            area == null ? null : area.state(), area == null ? null : area.countryIso2(),
                            a.isDefault(), a.getVersion());
                });
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> displayNames(Collection<UUID> memberIds) {
        Map<UUID, String> out = new HashMap<>();
        for (Member m : members.findAllById(memberIds)) {
            String last = m.getLastName();
            out.put(m.getId(), last == null || last.isBlank() ? m.getFirstName()
                    : m.getFirstName() + " " + last.charAt(0) + ".");
        }
        return out;
    }
}
