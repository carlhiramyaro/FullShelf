package org.example.backend.shop;

/**
 * What Carl has switched a shop to from the admin screen. Set by hand, never by
 * a date: nothing in the system locks a shop on its own.
 *
 * OWNER_LOCKED takes away the owner's screens but leaves the till working, so
 * a shop that has not paid keeps keying sales and its ledger stays right.
 * FULL_LOCKED also stops the till.
 */
public enum ShopStatus {
    ACTIVE,
    REMINDER,
    OWNER_LOCKED,
    FULL_LOCKED;

    public boolean blocksOwner() {
        return this == OWNER_LOCKED || this == FULL_LOCKED;
    }

    public boolean blocksTill() {
        return this == FULL_LOCKED;
    }

    /** Alerts are texts Carl pays for; a locked shop gets none. */
    public boolean blocksSms() {
        return blocksOwner();
    }
}
