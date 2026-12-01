package com.portfolio.cepfx.client;

import java.net.SocketTimeoutException;

final class ClientExceptions {

    private ClientExceptions() {
    }

    static boolean isTimeout(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof SocketTimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
