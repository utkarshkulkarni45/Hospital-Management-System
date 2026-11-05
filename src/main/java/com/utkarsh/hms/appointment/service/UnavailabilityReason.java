package com.utkarsh.hms.appointment.service;

/**
 * Why a slot cannot be taken. Availability and booking share these values so the
 * message a patient sees is the same fact the booking path enforced.
 */
public enum UnavailabilityReason {
    DOCTOR_UNAVAILABLE("This doctor is not taking bookings right now"),
    NO_WORKING_HOURS("The doctor does not work at this time"),
    NOT_ON_GRID("The time does not line up with the doctor's %d-minute schedule"),
    SLOT_TOO_LONG("A %d-minute consultation does not fit before the session ends"),
    ON_LEAVE("The doctor is on approved leave at this time"),
    ALREADY_BOOKED("This slot is already booked"),
    SLOT_IN_THE_PAST("That slot has already passed");

    private final String template;

    UnavailabilityReason(String template) {
        this.template = template;
    }

    public String describe(int consultationMinutes) {
        return String.format(template, consultationMinutes);
    }
}
