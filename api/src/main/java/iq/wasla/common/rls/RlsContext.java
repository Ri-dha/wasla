package iq.wasla.common.rls;

import java.util.function.Supplier;

import org.springframework.transaction.support.TransactionTemplate;

/**
 * Holds the "system" flag that lets trusted server code run outside a user's row-level
 * security scope (sign-up, login, token refresh, email verification, scheduled jobs).
 *
 * <p>The flag is read when a transaction begins, so always use {@link #asSystem} rather than
 * setting it inside a transaction that is already running.
 */
public final class RlsContext {

    private static final ThreadLocal<Boolean> SYSTEM = ThreadLocal.withInitial(() -> false);

    private RlsContext() {
    }

    public static boolean isSystem() {
        return SYSTEM.get();
    }

    /** Runs {@code work} in a new transaction with {@code wasla.system = 'on'}. */
    public static <T> T asSystem(TransactionTemplate tx, Supplier<T> work) {
        boolean previous = SYSTEM.get();
        SYSTEM.set(true);
        try {
            return tx.execute(status -> work.get());
        } finally {
            SYSTEM.set(previous);
        }
    }

    public static void asSystem(TransactionTemplate tx, Runnable work) {
        asSystem(tx, () -> {
            work.run();
            return null;
        });
    }
}
