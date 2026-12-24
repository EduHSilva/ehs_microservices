package com.edu.silva.gateway;

public record UserSessionSnapshot(String status, int tokenVersion) {

    static final UserSessionSnapshot NOT_FOUND = new UserSessionSnapshot("DELETED", -1);

    boolean isActive() {
        return "OK".equalsIgnoreCase(status);
    }
}
