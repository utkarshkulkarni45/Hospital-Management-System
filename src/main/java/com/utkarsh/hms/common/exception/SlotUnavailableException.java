package com.utkarsh.hms.common.exception;

/**
 * Raised when the requested slot is not one the doctor can actually be seen at,
 * as judged by the shared slot rules: outside working hours, on leave, in the
 * past, or already booked.
 */
public class SlotUnavailableException extends ApiRequestException {

    public SlotUnavailableException(String message) {
        super(409, message);
    }
}
