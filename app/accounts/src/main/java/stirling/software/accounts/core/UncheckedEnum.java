package stirling.software.accounts.core;

import org.hibernate.dialect.Dialect;
import org.hibernate.type.descriptor.converter.spi.BasicValueConverter;
import org.hibernate.type.descriptor.java.EnumJavaType;
import org.hibernate.type.descriptor.jdbc.JdbcType;

/**
 * Keeps Hibernate from giving an enum column a check constraint. H2 can no longer evaluate one once
 * the connection that created the table is closed, and from then on refuses every write to it.
 */
abstract class UncheckedEnum<E extends Enum<E>> extends EnumJavaType<E> {

    private UncheckedEnum(Class<E> type) {
        super(type);
    }

    @Override
    public String getCheckCondition(
            String columnName,
            JdbcType jdbcType,
            BasicValueConverter<E, ?> converter,
            Dialect dialect) {
        return null;
    }

    static class Role extends UncheckedEnum<AccountRole> {
        Role() {
            super(AccountRole.class);
        }
    }

    static class MemberRole extends UncheckedEnum<SpaceRole> {
        MemberRole() {
            super(SpaceRole.class);
        }
    }

    static class Outcome extends UncheckedEnum<AccountEvent.Outcome> {
        Outcome() {
            super(AccountEvent.Outcome.class);
        }
    }
}
