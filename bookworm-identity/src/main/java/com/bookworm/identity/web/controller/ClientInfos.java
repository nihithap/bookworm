package com.bookworm.identity.web.controller;

import com.bookworm.identity.application.command.ClientInfo;
import jakarta.servlet.http.HttpServletRequest;

/** Reads the network facts the identity service records for guest sessions, logins and refreshes. */
final class ClientInfos {

    private ClientInfos() {
    }

    static ClientInfo of(HttpServletRequest request) {
        return new ClientInfo(request.getRemoteAddr(), request.getHeader("User-Agent"));
    }
}
