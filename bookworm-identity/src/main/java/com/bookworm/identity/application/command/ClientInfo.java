package com.bookworm.identity.application.command;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** Network facts of the HTTP request, passed in by the web layer. */
public record ClientInfo(String ipAddress, String userAgent) {

    public static final ClientInfo UNKNOWN = new ClientInfo(null, null);

    /** The address as {@link InetAddress}, or null when absent or not an IP literal (no DNS lookup happens). */
    public InetAddress inet() {
        if (ipAddress == null || !ipAddress.matches("[0-9a-fA-F:.]{2,45}")) {
            return null;
        }
        try {
            return InetAddress.getByName(ipAddress);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    /** User agent cut to the column length. */
    public String agent() {
        return userAgent == null ? null : userAgent.substring(0, Math.min(255, userAgent.length()));
    }
}
