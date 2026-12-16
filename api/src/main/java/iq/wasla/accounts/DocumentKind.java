package iq.wasla.accounts;

public enum DocumentKind {
    TRADE_LICENCE,
    NATIONAL_ID;

    public static DocumentKind forRole(UserRole role) {
        return role == UserRole.BRAND ? TRADE_LICENCE : NATIONAL_ID;
    }
}
