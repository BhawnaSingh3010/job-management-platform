package com.jobplatform.model;

/**
 * EXAMPLE FILE (already complete) - read it before writing your own classes.
 *
 * Why an enum and not a String?
 *  - A String status could be "open", "OPEN", "Opne"... an enum allows only valid values.
 *  - The compiler checks it for you, and switch statements can cover every case.
 *
 * Enums in Java are full classes: they can have fields, constructors and methods.
 */
public enum JobStatus {
    DRAFT("Draft"),
    OPEN("Open for applications"),
    CLOSED("Closed");

    private final String displayName;

    JobStatus(String displayName) {   // enum constructors are always private
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Business rule lives next to the data it is about.
     * DRAFT -> OPEN -> CLOSED is allowed; going backwards is not.
     */
    public boolean canTransitionTo(JobStatus next) {
        return switch (this) {
            case DRAFT -> next == OPEN || next == CLOSED;
            case OPEN -> next == CLOSED;
            case CLOSED -> false;
        };
    }
}
