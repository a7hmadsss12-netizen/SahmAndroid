package com.sahm.download;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.SocketException;
import java.io.IOException;

/** Retry only transient failures, never denial, authentication or rate limiting. */
final class InstagramConnectionPolicy {
    static final int MAX_ATTEMPTS = 2;

    static boolean retryStatus(int status) {
        return status == 408 || status == 500 || status == 502
                || status == 503 || status == 504;
    }

    static boolean retryException(IOException error) {
        return error instanceof SocketTimeoutException
                || error instanceof ConnectException
                || error instanceof SocketException;
    }
}
