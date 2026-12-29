package com.kriyaniti.Expense.erp;

/** Where the sign-in is kept. On the phone this is {@link Session}. */
public interface TokenStore {
    String baseUrl();
    String accessToken();
    String refreshToken();
    /** Phone time (ms) after which the access token should not be used. */
    long accessExpiresAt();
    void saveTokens(String access, String refresh, long accessExpiresAt);
    void clearTokens();
}
