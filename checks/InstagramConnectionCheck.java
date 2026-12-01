package com.sahm.download;

import java.io.IOException;
import java.net.SocketTimeoutException;
import javax.net.ssl.SSLHandshakeException;

public class InstagramConnectionCheck {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Instagram retry policy");
    }
    public static void main(String[] args) {
        for (int status : new int[]{408,500,502,503,504})
            check(InstagramConnectionPolicy.retryStatus(status));
        for (int status : new int[]{200,302,400,401,403,404,429,451})
            check(!InstagramConnectionPolicy.retryStatus(status));
        check(InstagramConnectionPolicy.retryException(new SocketTimeoutException()));
        check(!InstagramConnectionPolicy.retryException(new SSLHandshakeException("certificate")));
        check(!InstagramConnectionPolicy.retryException(new IOException("login required")));
        check(InstagramConnectionPolicy.MAX_ATTEMPTS == 2);
    }
}
