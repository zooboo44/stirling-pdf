package stirling.software.accounts.core;

/** Declared from least to most access, so {@link #includes} can compare positions. */
public enum SpaceRole {
    VIEWER,
    EDITOR,
    OWNER;

    public boolean includes(SpaceRole required) {
        return compareTo(required) >= 0;
    }
}
