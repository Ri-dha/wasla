package iq.wasla.common.rls;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A JPA transaction manager that tells PostgreSQL who is acting, so row-level security
 * policies can use it. At the start of every transaction it sets the transaction-local
 * settings {@code wasla.user_id}, {@code wasla.role} and {@code wasla.system}; PostgreSQL
 * discards them when the transaction ends, so pooled connections never leak a user.
 */
public class RlsJpaTransactionManager extends JpaTransactionManager {

    private static final String SET_CONTEXT = """
            select set_config('wasla.user_id', ?, true),
                   set_config('wasla.role', ?, true),
                   set_config('wasla.system', ?, true)
            """;

    public RlsJpaTransactionManager(EntityManagerFactory emf) {
        super(emf);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        DataSource dataSource = getDataSource();
        Object resource = dataSource == null ? null : TransactionSynchronizationManager.getResource(dataSource);
        if (!(resource instanceof ConnectionHolder holder)) {
            throw new CannotCreateTransactionException("No JDBC connection bound; cannot apply row-level security context");
        }
        String userId = "";
        String role = "";
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
            userId = jwt.getSubject();
            String claim = jwt.getClaimAsString("role");
            role = claim == null ? "" : claim;
        }
        try {
            Connection connection = holder.getConnection();
            try (PreparedStatement ps = connection.prepareStatement(SET_CONTEXT)) {
                ps.setString(1, userId);
                ps.setString(2, role);
                ps.setString(3, RlsContext.isSystem() ? "on" : "off");
                ps.execute();
            }
        } catch (SQLException e) {
            throw new CannotCreateTransactionException("Could not apply row-level security context", e);
        }
    }
}
