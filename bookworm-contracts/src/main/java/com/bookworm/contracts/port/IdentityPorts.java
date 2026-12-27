package com.bookworm.contracts.port;

import com.bookworm.common.security.CallerPrincipal;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Ports implemented by the identity module. */
public final class IdentityPorts {

    private IdentityPorts() {
    }

    /** A saved address with its postal area resolved. */
    public record AddressView(UUID id, UUID memberId, String label, String recipientName, String phone,
                              String line1, String line2, UUID postalAreaId, String pincode, String city,
                              String state, String countryIso2, boolean isDefault, Long version) {
    }

    public interface MemberAddressPort {

        /** The address, only when it belongs to the member. */
        Optional<AddressView> find(UUID memberId, UUID addressId);
    }

    public interface MemberProfilePort {

        /** First name plus the initial of the last name, never the email. */
        Map<UUID, String> displayNames(Collection<UUID> memberIds);
    }

    /** Turns the credentials of a request into a caller. Implemented by identity, used by the web edge. */
    public interface CallerResolverPort {

        /** Verifies a member access token. Throws UNAUTHENTICATED when it is malformed, forged or expired. */
        CallerPrincipal fromAccessToken(String jwt);

        /** Resolves an X-Guest-Token. Throws CART_GUEST_SESSION_INVALID when it is unknown, expired or converted. */
        CallerPrincipal fromGuestToken(String token);
    }

    public interface GuestSessionPort {

        boolean isActive(UUID guestSessionId);

        void markConverted(UUID guestSessionId, UUID memberId);
    }
}
